"""Small synthetic fixtures for the extra source and test isolation rules."""
import json
import unittest
from tempfile import TemporaryDirectory
from pathlib import Path
from unittest.mock import patch

import banz_training as banz
from banz_clips import date


class AlignmentTests(unittest.TestCase):
    def test_matching_uses_broadcast_not_clip_number(self):
        self.assertEqual(date("ABC News With Auslan - 02 12 2023|SLT9.mp4"),"2_12_2023")
        self.assertEqual(date("Only_FS|t-0_s-15_g-983_c-3_rgb|0.768|2.224.mp4"),"")

    def test_interval_is_whole_sequence_and_preserves_repeats(self):
        def row(text,language):
            return {"video_name":"ABC News With Auslan - 2 12 2023|sample.mp4",
                    "sign_language_type":language,"fingerspelling":text,"time_interval":[1000,1001]}
        with TemporaryDirectory() as temp,patch.object(banz,"CACHE",Path(temp)):
            data=[row("GG","Auslan"),row("O","Auslan"),row("Q","BSL"),row("5","Auslan")]
            (Path(temp)/"b-rec6.json").write_text(json.dumps(data))
            self.assertEqual(banz.intervals()["2_12_2023"],[(29970,30000,"GG"),(29970,30000,"O")])

    def test_rejects_partial_ambiguous_and_held_out_matches(self):
        import numpy as np
        labels={k:("ok","train","a") for k in ["a","b","c"]}
        def row(k,start,end,split):
            return ["","day","ok",str(start),str(end),"","",k+"_signer",split]
        alignment=[[],row("a",0,100,"train"),row("b",90,190,"train"),row("c",170,270,"test")]
        events={"day":[(10,18,"A"),(88,104,"B"),(91,99,"C"),(169,182,"D")]}
        train=(None,[("a","",""),("b","","")])
        with TemporaryDirectory() as temp,patch.object(banz,"CACHE",Path(temp)),patch.object(banz,"OUT",Path(temp)), \
             patch.object(banz,"rows",return_value=alignment),patch.object(banz,"get",return_value=train), \
             patch.object(banz,"news_annotations",return_value=(labels,[])),patch.object(banz,"intervals",return_value=events):
            np.savez(Path(temp)/"news-features.npz",a=np.ones((100,106),"f"))
            result=list(banz.match_news())
            self.assertEqual([t for k,x,t,s in result],["A"])
            self.assertEqual(json.loads((Path(temp)/"skip-negative.json").read_text()),["a","b"])
