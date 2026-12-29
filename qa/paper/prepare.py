"""Prepare local SmartDoc 2015 parquet shards from the mirror in SMARTDOC-LICENSE.txt."""
import sys
from pathlib import Path as P
import numpy as np,cv2 as cv,pyarrow.parquet as pq
P("public").mkdir(exist_ok=True)
cols=['image','corners','clip','frame_index','rejected']
def save(rr,prefix,step):
 labels=[]
 for j,r in enumerate(rr):
  if j%step or r['rejected']:continue
  im=cv.imdecode(np.frombuffer(r['image']['bytes'],np.uint8),cv.IMREAD_REDUCED_GRAYSCALE_2)
  assert im.shape==(540,960)
  name=prefix+'-'+str(j)
  P('public/'+name+'.y').write_bytes(im.tobytes())
  pts=(np.asarray(r['corners'])/[1920,1080]).ravel().tolist()
  labels.append([name,r['clip'],r['frame_index'],*pts])
 P('public/'+prefix+'.txt').write_text(''.join(' '.join(map(str,row))+'\n' for row in labels))

if __name__=='__main__':
 data=P(sys.argv[1])
 save(pq.read_table(next(data.glob("sample-00000*.parquet")),columns=cols).to_pylist(),"train",3)
 if "--evaluate" in sys.argv:
  for i in [1,4,7,10,13]:
   f=pq.ParquetFile(next(data.glob("test-%05d*.parquet"%i)))
   j=1+next(k for k in range(f.num_row_groups) if "paper00" in f.metadata.row_group(k).column(6).statistics.min)
   for prefix,group in [("eval",0),("paper",j)]:
    save(f.read_row_group(group,columns=cols).to_pylist(),prefix+str(i),3)
  keys=[line.split()[0] for path in sorted(P("public").glob("*.txt")) if path.name!="train.txt" for line in path.read_text().splitlines()]
  P("images.txt").write_text("".join("public/"+k+" 960 540\n" for k in keys))
