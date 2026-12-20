"""Synthetic controls for the new private training material. No downloads needed."""
from contextlib import redirect_stdout
from io import StringIO
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import numpy as np
import banz_clips
import live_training


class LiveTrainingTests(unittest.TestCase):
    def setUp(self):
        temp=TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root=Path(temp.name)
        for name in ("BASE","OUT"):
            mock=patch.object(live_training,name,self.root)
            mock.start()
            self.addCleanup(mock.stop)
        def archived(src,task,part):
            x=np.full((1,48,106),7 if part=="test" else 1,dtype="f")
            return x,[["old","FIRST",src]]
        mock=patch.object(live_training,"get",side_effect=archived)
        mock.start()
        self.addCleanup(mock.stop)
        for path in ("jobs","held"):
            (self.root/(path+".json")).write_text(json.dumps([{"key":path}]))
        self.items=[]
        self.example("a","trans","today",2)
        self.example("b","rec","JULY",3)

    def example(self,key,kind,label,value):
        self.items.append(dict(key=key,task=kind,label=label))
        (self.root/"live.json").write_text(json.dumps(self.items))
        np.save(self.root/(key+".npy"),np.full((48,106),value,dtype="f"))

    def run_fit(self):
        with redirect_stdout(StringIO()):
            live_training.prepare()

    def test_only_valid_samples_go_into_their_task(self):
        self.example("c","rec","BAD",0)
        self.run_fit()
        for task,label in (("phrases","today"),("spell","JULY")):
            name=self.root/("live-"+task+"-train")
            self.assertEqual(np.load(name.with_suffix(".npy")).shape,(2,48,106))
            tags=json.loads(name.with_suffix(".json").read_text())
            self.assertEqual([r[1] for r in tags],["FIRST",label])
        self.assertFalse(list(self.root.glob("*-test.*")))

    def test_held_id_cannot_be_reused(self):
        self.example("held","trans","changed",5)
        with self.assertRaisesRegex(ValueError,"Duplicate clip"):self.run_fit()

    def test_cloned_pose_under_new_id_is_rejected(self):
        self.example("clone","rec","OTHER",7)
        with self.assertRaisesRegex(ValueError,"Duplicate pose"):self.run_fit()

    def test_live_sampling_cannot_target_test_split(self):
        with self.assertRaisesRegex(ValueError,"training only"):
            list(banz_clips.select("rec",test=True,live=True))
