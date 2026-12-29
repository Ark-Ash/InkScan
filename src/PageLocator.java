package ink.scan;

import java.util.Arrays;

/** Four directed searches on a bounded grayscale image. Coordinates are in sensor order. */
final class PageLocator {
    private static final int MAX=320, KEEP=7;
    private final int w,h;
    private final int[] g;
    private final int[] features=new int[15];
    static final class Line {
        float a,b,score;
        float at(float t){return a*t+b;}
    }
    PageLocator(byte[] data,int width,int height){
        float scale=Math.min(1f,MAX/(float)Math.max(width,height));
        w=Math.round(width*scale);h=Math.round(height*scale);g=new int[w*h];
        int d=Math.round(.3f/scale);
        for(int y=0,i=0;y<h;y++)for(int x=0;x<w;x++,i++){
            int col=Math.min(width-d-1,Math.max(d,(int)((x+.5f)*width/w)));
            int row=Math.min(height-d-1,Math.max(d,(int)((y+.5f)*height/h)));
            int p=row*width+col;
            g[i]=((data[p-d-d*width]&255)+(data[p+d-d*width]&255)+
                    (data[p-d+d*width]&255)+(data[p+d+d*width]&255))>>2;
        }
    }
    private int score(int a,int b,int c,int d,int e,int f,int h){
        if(e-c<3)return 0;
        int[] x=features;
        x[0]=e-c;x[1]=f-b;x[2]=h-a;x[3]=d-c;x[4]=e-d;
        x[5]=Math.abs(a-b);x[6]=Math.abs(b-c);x[7]=Math.abs(e-f);x[8]=Math.abs(f-h);
        x[9]=Math.abs(x[0]-x[1]);x[10]=Math.abs(e+c-2*d);
        x[11]=h-c;x[12]=e-a;x[13]=e-b;x[14]=f-c;
        return PageVotes.score(x);
    }
    private Line[] rays(int n,int size,int step,int inward,int origin){
        // Local maxima from the outside in. Reserve two extra bins for subpixel refinement.
        int end=size*3/5,mid=n/2,pad=mid+3;
        int[] row=new int[size],pts=new int[n*end/2+end],stop=new int[n];
        int count=0;
        for(int y=2;y<n-2;y+=3){
            int p=origin+y*step;
            for(int i=0;i<end+10;i++,p+=inward)row[i]=(g[p-step]+2*g[p]+g[p+step])>>2;
            int last=-10;
            for(int i=4;i<end;i++){
                if(row[i+2]-row[i-2]<3)continue;
                int v=score(row[Math.max(0,i-9)],row[Math.max(0,i-5)],row[i-2],row[i],row[i+2],row[i+5],row[i+9]);
                if(v<42)continue;
                int strength=v+Math.min(35,row[i+2]-row[i-2])-Math.min(42,Math.abs(row[i+2]+row[i-2]-2*row[i])/3);
                if(i<=last+3){
                    if((pts[count-1]&255)>=strength)continue;
                    count--;
                }
                pts[count++]=i*256+strength;last=i;
            }
            stop[y]=count;
        }
        Line[] best=new Line[KEEP];int[] votes=new int[end+2*pad];
        if(count<9)return best;
        for(int turn=-n/3;turn<=n/3;turn++){
            Arrays.fill(votes,0);
            float slope=turn*2f/n;
            int idx=0;
            for(int y=2;y<n-2;y+=3){
                int offset=pad-Math.round(slope*(y-mid));
                while(idx<stop[y]){
                    int point=pts[idx++];votes[(point>>8)+offset]+=point&255;
                }
            }
            for(int k=pad+4;k<pad+size/2+6;k++){
                int weight=votes[k]*2+votes[k-1]+votes[k+1];
                if(weight<1320||votes[k]<votes[k-1]||votes[k]<votes[k+1])continue;
                float peak=k-pad+.5f+(votes[k+1]-votes[k-1])/(float)weight;
                float quality=weight/(1+.35f*Math.abs(slope));
                int slot=KEEP;
                for(int j=0;j<KEEP;j++){
                    Line old=best[j];
                    if(old==null||Math.abs(old.at(mid)-peak)<5&&Math.abs(old.a-slope)<.13f){
                        slot=j;break;
                    }
                }
                if(slot==KEEP)slot--;
                Line old=best[slot];
                if(old!=null&&old.score>=quality)continue;
                while(slot>0&&best[slot-1].score<quality){best[slot]=best[slot-1];slot--;}
                Line next=new Line();next.score=quality;next.a=slope;next.b=peak-slope*mid;best[slot]=next;
            }
        }
        if(inward<0)for(Line l:best)if(l!=null){l.a=-l.a;l.b=size-l.b;}
        return best;
    }
    private boolean corner(float[] p,int i,Line x,Line y){
        if(Math.abs(x.a+y.a)>.67)return false;
        float u=(x.b+x.a*y.b)/(1-x.a*y.a),v=y.at(u);
        if(u<1||v<1||u>w-1||v>h-1)return false;
        p[i]=u/w;p[i+1]=v/h;return true;
    }
    private int sample(float x,float y){
        return g[Math.max(0,Math.min(h-1,(int)y))*w+Math.max(0,Math.min(w-1,(int)x))];
    }
    private float support(float[] p,int i){
        int j=(i+2)%8;
        float x=p[i]*w,y=p[i+1]*h,dx=p[j]*w-x,dy=p[j+1]*h-y;
        float len=(float)Math.hypot(dx,dy),u=-dy/len,v=dx/len;
        int hits=0,reverse=0;
        for(int z=1;z<=30;z++){
            float a=x+dx*z/31,b=y+dy*z/31;
            int near=sample(a+2*u,b+2*v)-sample(a-2*u,b-2*v);
            int far=sample(a+4*u,b+4*v)-sample(a-4*u,b-4*v);
            if(near>=6&&far>=3)hits+=2;
            else if(near>=3&&far>=1)hits++;
            else if(near<-6&&far<-3)reverse++;
        }
        return (hits-reverse)/60f;
    }
    float[] locate(){
        if(Math.min(w,h)<96)return null;
        Line[][] lines={rays(w,h,1,w,0),rays(h,w,w,-1,w-1),
                        rays(w,h,1,-w,(h-1)*w),rays(h,w,w,1,0)};
        for(Line[] array:lines)if(array[0]==null)return null;
        float high=0;
        float[] p=new float[8],best=null;
        for(Line l:lines[3]){
            if(l==null)break;
            for(Line r:lines[1]){
                if(r==null)break;
                if(Math.abs(l.a-r.a)>.48f)continue;
                for(Line t:lines[0]){
                    if(t==null)break;
                    if(!corner(p,0,l,t)||!corner(p,2,r,t))continue;
                    for(Line b:lines[2]){
                        if(b==null)break;
                        if(Math.abs(t.a-b.a)>.48f||!corner(p,4,r,b)||!corner(p,6,l,b))continue;
                        if(p[2]-p[0]<.13f||p[4]-p[6]<.13f||p[7]-p[1]<.14f||p[5]-p[3]<.14f)continue;
                        float area=((p[4]-p[0])*(p[7]-p[3])-(p[5]-p[1])*(p[6]-p[2]))*.5f;
                        if(area<.065||area>.89)continue;
                        float weight=(l.score+r.score+t.score+b.score)*(1+.3f*area);
                        if(weight<=high)continue;
                        float sum=0,min=1;
                        for(int i=0;i<8;i+=2){
                            float s=support(p,i);
                            min=Math.min(s,min);sum+=s;
                            if(s<.22f)break;
                        }
                        if(min<.22f||sum<2.30f)continue;
                        float quality=weight*sum/4;
                        if(quality>high&&ScanPlan.valid(p)){high=quality;best=p.clone();}
                    }
                }
            }
        }
        return best;
    }
}
