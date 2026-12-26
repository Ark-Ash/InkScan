"""Fit a tiny paper-boundary classifier to synthetic 1-D cross sections.
No images or video are required. Run from the project root with numpy and sklearn.
"""
from pathlib import Path
import numpy as np
from sklearn.tree import DecisionTreeClassifier

rng=np.random.default_rng(714)
n=140000
x=np.array([-6,-2,2,6,10])
paper=rng.uniform(100,251,(n,1))
kind=rng.integers(0,8,(n,1))
gradient=rng.normal(0,0.43,(n,1))
v=paper+gradient*x+rng.normal(0,1.8,(n,len(x)))
delta=rng.uniform(8,155,(n,1))
# Paper, sloping light, reversed boundary, ruling, ink strokes, textured desktop.
v-=delta*(x<0)*(kind<=2)
v-=delta*(x>0)*(kind==3)
v-=delta*(abs(x-rng.uniform(-5,7,(n,1)))<rng.uniform(1,4,(n,1)))*(kind==4)
v-=rng.uniform(0,85,v.shape)*(kind==5)
v-=delta*(x<-3)*(kind==6)
v=np.clip(v,0,255).astype(int)
a,b,c,d,e=v.T
features=np.array([c-b,d-a,abs(c-d),abs(b-a),c,abs(d-e),np.minimum(c-b,d-a),abs((c-b)-(d-a))]).T
tree=DecisionTreeClassifier(max_depth=4,min_samples_leaf=300,random_state=1).fit(features,kind[:,0]<=2).tree_
def emit(i):
    if tree.children_left[i]<0:
        return str(round(100*tree.value[i,0,1]/tree.value[i,0].sum()))
    cond=['c-b','d-a','Math.abs(c-d)','Math.abs(b-a)','c','Math.abs(d-e)','Math.min(c-b,d-a)','Math.abs((c-b)-(d-a))'][tree.feature[i]]
    return '('+cond+'<='+str(int(tree.threshold[i]))+'?'+emit(tree.children_left[i])+':'+emit(tree.children_right[i])+')'
print(emit(0))