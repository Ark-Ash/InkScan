import numpy as np,cv2 as cv,sys,json
from pathlib import Path as P
labels={}
for f in P('public').glob('*.txt'):
 for l in f.read_text().splitlines():
  row=l.split()
  labels['public/'+row[0]]=np.array(row[3:],np.float32).reshape(4,2)
def iou(a,b):
 if not a.any():return 0.
 s=cv.intersectConvexConvex(a,b)[0]
 return max(0.,s/(cv.contourArea(a)+cv.contourArea(b)-s))
def numbers(f):
 res={}
 for l in P(f).read_text().splitlines():
  k,*v=l.split()
  res[k]=np.array(v,np.float32)
 return res
if __name__=="__main__":
 for f in sys.argv[1:]:
  res=numbers(f)
  for start,stage in [(0,"preview"),(8,"photo")]:
   groups={}
   for k,row in res.items():
    if not k.startswith("public/"):continue
    value=iou(row[start:start+8].reshape(4,2),labels[k])
    groups.setdefault(k.split("-")[0],[]).append(value)
   values=sum(groups.values(),[])
   print(f,stage,len(values),round(np.mean(values),4),sum(v>=.90 for v in values))
   for k,v in sorted(groups.items()):print(k,len(v),round(np.mean(v),4),sum(x>=.90 for x in v))
