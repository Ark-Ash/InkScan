"""Run after StrokeBench exports training features. No photo or document names in model."""
import struct
from pathlib import Path
import numpy as np
from sklearn.ensemble import ExtraTreesClassifier

rows = np.fromfile('train.dat', dtype='>f4').reshape(-1, 51)
id = rows[:,0].astype(int)
print("Training components", len(id), "pages", np.unique(id))
assert len(set(id)) == 20
assert not set(id).intersection([3335,4546,4547,4548,4549,4557,4558,4559,4690,4691,4692])
model = ExtraTreesClassifier(n_estimators=28,max_depth=14,min_samples_leaf=10,
    max_features=10,class_weight="balanced",n_jobs=4,random_state=23)
model.fit(rows[:,3:],rows[:,2]>0,sample_weight=np.clip(rows[:,1],2,180)**.45)
nodes=bytearray()
roots=[]
for tree in model.estimators_:
    t=tree.tree_
    base=len(nodes)//10
    roots.append(base)
    for i in range(t.node_count):
        f=int(t.feature[i])
        if f>=0: assert t.children_left[i]==i+1
        a,b=t.value[i,0]
        nodes += struct.pack(">bbif",f,round(100*b/(a+b)),base+int(t.children_right[i]),t.threshold[i])
Path("hand_model.bin").write_bytes(struct.pack(">ii",len(nodes)//10,len(roots))+struct.pack(">28i",*roots)+nodes)
print(len(nodes)//10, "nodes")
