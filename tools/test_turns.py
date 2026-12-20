"""Private-data-free regressions for the Auslan-Daily reader and partitioning."""
import io
import pickle
import unittest
from zipfile import ZipFile

import numpy as np

from daily import records
from turns import sample,unique_training


def archive(rows):
    data=io.BytesIO()
    with ZipFile(data,"w") as z:
        z.writestr("archive/data.pkl",pickle.dumps(rows,protocol=2))
    return data.getvalue()


def track(n):
    return {"KPS":np.full((5,136,3),n,dtype="<f8"),"BBOX":np.zeros((5,4))}


class DataTests(unittest.TestCase):
    def test_select_signer_in_any_position(self):
        data=archive({
            "video_2_1":{"Onlooker":track(1),"Signer":track(2)},
            "video_2_2_1":{"Signer":track(3),"Onlooker":track(4)},
            "28_5_2023_0":{"A":track(5),"B":track(6),"Signer":track(7)},
        })
        audit={}
        got=dict(records(data,audit))
        self.assertEqual(list(audit.values()),[2,1,3])
        self.assertEqual(list(got),["video_2_1","video_2_2_1","28_5_2023_0"])
        for xy,n in zip(got.values(),(2,3,7)):
            np.testing.assert_array_equal(xy,np.full((5,136,2),n))

    def test_missing_signer_never_falls_back_to_a_bystander(self):
        data=archive({"video_3_1":{"Onlooker":track(1)},"video_3_2":{"Signer":track(2)}})
        self.assertEqual(list(dict(records(data))),["video_3_2"])

    def test_news_ids_and_empty_track(self):
        data=archive({"EA7_1":{"Signer":track(1)},"36_0":{"Signer":track(2)},
                      "EA7_3":{"Signer":{},"Other":track(3)}})
        self.assertEqual(list(dict(records(data))),["EA7_1","36_0"])

    def test_malformed_coordinates(self):
        for value in (np.full((1,136,3),np.nan),np.zeros((2,135,3))):
            with self.assertRaises(ValueError):
                list(records(archive({"video_3_3":{"Signer":{"KPS":value}}})))

    def test_training_excludes_held_duplicates_and_conflicting_targets(self):
        a,b,c=[np.full((48,106),v,"f") for v in (1,2,3)]
        rows=[("a",a,"one"),("b",a.copy(),"one"),("c",b,"two"),
              ("d",b.copy(),"three"),("e",c,"four")]
        self.assertEqual([k for k,_,_ in unique_training(rows,[c.copy()])],["a"])

    def test_drop_missing_frames_and_reject_short_recordings(self):
        a=np.tile(np.arange(5)[:,None],(1,106))
        self.assertFalse(sample(a[:-1]).any())
        seq=sample(a)
        self.assertEqual(seq.shape,(48,106))
        np.testing.assert_allclose(seq[:,0],np.linspace(1,4,48))
