import cv2 as cv, struct, sys
v=cv.VideoCapture(sys.argv[1])
target=2000
with open('replay.y','wb') as out:
 while target<=11000 and v.grab():
  ms=round(v.get(cv.CAP_PROP_POS_MSEC))
  if ms<target:continue
  target+=100
  ok,frame=v.retrieve()
  assert ok and frame.shape[:2]==(1280,626)
  p=cv.rotate(cv.cvtColor(frame[146:932,15:611],cv.COLOR_BGR2GRAY),cv.ROTATE_90_COUNTERCLOCKWISE)
  out.write(struct.pack(">iii",ms,p.shape[1],p.shape[0]))
  out.write(p.tobytes())
