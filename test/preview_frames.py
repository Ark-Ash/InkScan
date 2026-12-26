"""Convert the visible 4:3 camera preview in an InkScan portrait recording to timestamped sensor luma.
The primary stream preserves all UI overlays. An optional second stream attenuates the mint outline.
Requires av, numpy and opencv-python. No camera footage is bundled.
"""
import argparse, av, cv2, numpy as np, struct
from contextlib import ExitStack
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("video")
parser.add_argument("streams",nargs="+")
parser.add_argument("--start-ms",type=int,default=0,help="Skip the home screen without rebasing timestamps")
args=parser.parse_args()
count=0
with ExitStack() as stack:
    video=stack.enter_context(av.open(args.video))
    streams=[stack.enter_context(open(f,'wb')) for f in args.streams]
    for frame in video.decode(video=0):
        if round(frame.time*1000)<args.start_ms:continue
        count+=1
        crop=frame.to_ndarray(format="bgr24")
        h,w=crop.shape[:2]
        start=round(.126*h)
        roi=crop[start:start+round(w*4/3)]
        gray=cv2.cvtColor(roi,cv2.COLOR_BGR2GRAY)
        for idx,out in enumerate(streams):
            if idx:
                # Diagnostic sensitivity check only. Estimate the luminance of the covered scene.
                b,g,r=cv2.split(roi)
                delta=cv2.subtract(g,r)
                tint=cv2.medianBlur((delta>17).astype(np.uint8),7)>0
                gray[tint]=np.clip((gray[tint].astype(float)-37)/.8,0,255)
                mask=cv2.dilate((delta>54).astype(np.uint8),np.ones((5,5),np.uint8))
                gray=cv2.inpaint(gray,mask,4,cv2.INPAINT_NS)
            sensor=cv2.rotate(gray,cv2.ROTATE_90_COUNTERCLOCKWISE)
            out.write(struct.pack(">iii",round(frame.time*1000),sensor.shape[1],sensor.shape[0]))
            out.write(sensor.tobytes())
    print(count,"frames from",round(frame.time,3),"s of recording")
