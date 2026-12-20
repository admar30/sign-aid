"""Map cropped training videos onto the same coordinates used by Android Vision.scan."""
import concurrent.futures
import json
import time
import zlib

import cv2
import mediapipe as mp
import numpy as np

from banz_clips import BASE, CACHE
from daily import features
from turns import sample

FACE=[26+i for i in (36,45,19,24,30,48,54,51,57,8)]
detector=None


def start():
    global detector
    cv2.setNumThreads(1)
    options=mp.tasks.vision.HolisticLandmarkerOptions(
        base_options=mp.tasks.BaseOptions(model_asset_path=str(CACHE/"holistic.task")))
    detector=mp.tasks.vision.HolisticLandmarker.create_from_options(options)


def convert(r,w,h):
    if len(r.pose_landmarks)<17 or len(r.face_landmarks)<335:
        return None
    if not (r.left_hand_landmarks or r.right_hand_landmarks):
        return None
    xy=np.zeros((136,2),dtype="f")
    for target,i in zip((0,5,6,7,8,9,10),(0,11,12,13,14,15,16)):
        pt=r.pose_landmarks[i]
        if i<=12 and (pt.visibility<.55 or not 0<pt.x<1 or not 0<pt.y<1):
            return None
        xy[target]=pt.x*w,pt.y*h
    for side,hand in enumerate((r.left_hand_landmarks,r.right_hand_landmarks)):
        for i in range(21):
            pt=hand[i] if hand else r.pose_landmarks[15+side]
            if hand and not (0<pt.x<1 and 0<pt.y<1):
                return None
            xy[94+side*21+i]=pt.x*w,pt.y*h
    for target,i in zip(FACE,(33,263,105,334,1,61,291,0,17,152)):
        pt=r.face_landmarks[i]
        xy[target]=pt.x*w,pt.y*h
    return xy


def extract(item):
    path=BASE/(item["key"]+".mp4")
    out=path.with_suffix(".npy")
    if out.exists():
        return int(np.load(out).any())
    if not path.exists():
        return 0
    if zlib.crc32(path.read_bytes())!=item["crc"]:
        raise ValueError("Source changed")
    frames=[]
    cap=cv2.VideoCapture(str(path))
    try:
        while True:
            ok,img=cap.read()
            if not ok:
                break
            h,w=img.shape[:2]
            rgb=mp.Image(image_format=mp.ImageFormat.SRGB,data=cv2.cvtColor(img,cv2.COLOR_BGR2RGB))
            xy=convert(detector.detect(rgb),w,h)
            if xy is not None:
                frames.append(xy)
    finally:
        cap.release()
    seq=sample(features(np.stack(frames))) if frames else np.zeros((48,106),dtype="f")
    np.save(out,seq)
    return int(seq.any())


if __name__=="__main__":
    import sys
    items=json.loads((BASE/("live.json" if "--live" in sys.argv else "held.json" if "--test" in sys.argv else "jobs.json")).read_text())
    start_time=time.time()
    with concurrent.futures.ProcessPoolExecutor(max_workers=3,initializer=start) as pool:
        total=0
        for i,ok in enumerate(pool.map(extract,items),1):
            total+=ok
            if i%25==0 or i==len(items):
                print(i,total,round(time.time()-start_time,1),flush=True)
