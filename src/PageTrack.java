package ink.scan;

/** Stabilize a page in sensor coordinates. A held outline alone can never fire. */
final class PageTrack {
    float[] box;
    private float[] candidate;
    private int repeats;
    private long last=-1,proposedAt=-1;
    private static final int GRACE=240;
    void clear(){box=candidate=null;repeats=0;last=-1;}
    private static float drift(float[] a,float[] b){
        float d=0;
        for(int i=0;i<8;i++)d=Math.max(d,Math.abs(a[i]-b[i]));
        return d;
    }
    private static float area(float[] p){
        return Math.abs((p[4]-p[0])*(p[7]-p[3])-(p[6]-p[2])*(p[5]-p[1]));
    }
    private static boolean folded(float[] a,float[] b){
        if(area(b)>.80f*area(a))return false;
        int fixed=0;
        for(int i=0;i<8;i+=2)if(Math.abs(a[i]-b[i])<.08f&&Math.abs(a[i+1]-b[i+1])<.08f)fixed++;
        return fixed>=2;
    }
    boolean observe(float[] next,long now){
        if(last>=0&&(now<last||now-last>GRACE&&
                (next==null||candidate==null||now-last>850)))clear();
        if(next==null){candidate=null;repeats=0;return false;}
        if(box==null){
            // Do not flash a single bad quadrilateral when the page re-enters the frame.
            if(candidate==null||now-proposedAt>320||drift(next,candidate)>.065f){
                candidate=next;proposedAt=now;return false;
            }
            if(now-proposedAt<(drift(next,candidate)<.018f?40:65))return false;
            box=next.clone();candidate=null;last=now;return true;
        }
        float delta=drift(next,box);
        if(delta>.069f){
            if(candidate==null||drift(next,candidate)>=.04f){
                repeats=0;proposedAt=now;
            }
            repeats++;
            candidate=next;
            // A leaf sweeping over the page can survive many high-fps frames.
            int confirm=folded(box,next)?650:delta>.16f?285:135;
            if(repeats<3||now-proposedAt<confirm)return false;
            box=next.clone();
        }else{
            // A single binding edge can move while the other three sides stay put.
            float motion=0;
            for(int i=0;i<8;i++)motion+=Math.abs(next[i]-box[i]);
            // Avoid following a single wandering side at low preview rates.
            float weight=motion>.12f&&motion>delta*3f?.46f:.16f;
            float dt=Math.min(110,Math.max(16,now-last));
            float alpha=1-(float)Math.pow(1-weight,dt/55f);
            for(int i=0;i<8;i++)box[i]+=alpha*(next[i]-box[i]);
        }
        last=now;candidate=null;repeats=0;
        return true;
    }
}
