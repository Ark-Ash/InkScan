package ink.scan;

/** Rear camera, display rotation clockwise. Camera1 uses unrotated [-1000,1000] coordinates. */
final class FocusTarget {
    static int[] rect(float u,float v,int degrees,int radius){
        for(int i=0;i<degrees;i+=90){
            float old=u;u=v;v=1-old;
        }
        int limit=1000-radius;
        int x=Math.max(-limit,Math.min(limit,Math.round(u*2000)-1000));
        int y=Math.max(-limit,Math.min(limit,Math.round(v*2000)-1000));
        return new int[]{x-radius,y-radius,x+radius,y+radius};
    }

    // Find a textured patch well inside the sheet instead of focusing on the binding or an empty margin.
    static float[] ink(byte[] data,int w,int h,float[] q,int degrees){
        float x=.5f,y=.5f;
        int best=-1;
        for(int j=1;j<=3;j++)for(int i=1;i<=3;i++){
            float u=i*.25f,v=j*.25f;
            float px=(1-v)*(q[0]*(1-u)+q[2]*u)+v*(q[6]*(1-u)+q[4]*u);
            float py=(1-v)*(q[1]*(1-u)+q[3]*u)+v*(q[7]*(1-u)+q[5]*u);
            int score=i==2&&j==2?120:0;
            for(int a=-10;a<=10;a++)for(int b=-10;b<=10;b++){
                int col=(int)(w*(px+a*.005f)),row=(int)(h*(py+b*.005f));
                if(col<4||col>=w-4||row<4||row>=h-4)continue;
                int p=row*w+col;
                int dx=Math.abs((data[p-4]&255)-(data[p+4]&255));
                int dy=Math.abs((data[p-4*w]&255)-(data[p+4*w]&255));
                score+=Math.max(0,Math.min(32,Math.max(dx,dy)-4));
            }
            if(score>best){best=score;x=px;y=py;}
        }
        for(int d=0;d<degrees;d+=90){float prior=x;x=1-y;y=prior;}
        return new float[]{x,y};
    }

    private int token;
    private boolean waiting;
    private long until,retryAt;
    int begin(long now){
        waiting=true;until=0;retryAt=now+2700;
        return ++token;
    }
    boolean finish(int id,boolean ok,long now,int delay){
        if(token!=id||!waiting)return false;
        waiting=false;
        until=ok?now+Math.max(1900,delay+900):0;
        return true;
    }
    boolean locked(long now){return now<until;}
    boolean canRetry(long now){return !waiting&&!locked(now)&&now>=retryAt;}
    boolean active(int id){return token==id;}
    void reset(){waiting=false;until=retryAt=0;token++;}
}
