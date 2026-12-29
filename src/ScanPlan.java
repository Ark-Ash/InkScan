package ink.scan;

import java.util.Arrays;

/** Frame lives on the original photo. Trim lives on the perspective-corrected page. */
final class ScanPlan {
    final float[] detected,frame,trim;
    final int mode,angle; // manual trim in tenths of a degree
    final boolean smart;
    final PageFit fit;

    static float[] full(){return new float[]{0,0,1,0,1,1,0,1};}
    static ScanPlan automatic(float[] q,int mode){
        ScanPlan plan=new ScanPlan(q,mode);
        return Arrays.equals(q,full())?plan.withSmart(false):plan;
    }
    ScanPlan(float[] detected,int mode){
        this(valid(detected)?detected:full(),valid(detected)?detected:full(),full(),mode,PageFit.NONE,0,true);
    }
    private ScanPlan(float[] detected,float[] frame,float[] trim,int mode,PageFit fit,int angle,boolean smart){
        this.fit=fit;this.angle=angle;this.smart=smart;
        this.detected=detected.clone();this.frame=frame.clone();this.trim=trim.clone();this.mode=mode;
    }
    ScanPlan withFit(PageFit f){return new ScanPlan(detected,frame,trim,mode,f,angle,smart);}
    ScanPlan withSmart(boolean s){return new ScanPlan(detected,frame,trim,mode,fit,angle,s);}
    ScanPlan withAngle(int a){return new ScanPlan(detected,frame,trim,mode,fit,Math.max(-60,Math.min(60,a)),smart);}
    PageFit.Map mapping(int w,int h){return fit.map(w,h,angle,smart,trim);}
    ScanPlan withMode(int next){return new ScanPlan(detected,frame,trim,next,fit,angle,smart);}
    ScanPlan withFrame(float[] q){return valid(q)?new ScanPlan(detected,q,trim,mode,PageFit.NONE,angle,smart):this;}
    ScanPlan withTrim(float[] q){
        if(!valid(q)||q[0]!=q[6]||q[1]!=q[3]||q[2]!=q[4]||q[5]!=q[7]||q[0]>=q[2]||q[1]>=q[5])return this;
        return new ScanPlan(detected,frame,q,mode,fit,angle,smart);
    }
    boolean sameAs(ScanPlan other){
        return other!=null&&angle==other.angle&&smart==other.smart&&mode==other.mode&&Arrays.equals(frame,other.frame)&&Arrays.equals(trim,other.trim);
    }

    static boolean valid(float[] q){
        if(q==null||q.length!=8)return false;
        for(float value:q)if(!(value>=0&&value<=1))return false;
        for(int a=0;a<8;a+=2){
            int b=(a+2)%8,c=(a+4)%8;
            float cross=(q[b]-q[a])*(q[c+1]-q[a+1])-(q[b+1]-q[a+1])*(q[c]-q[a]);
            if(cross<.004f)return false;
        }
        return true;
    }
    private static float clamp(float v){return Math.max(0,Math.min(1,v));}

    // Handles 0..3 are corners, 4..7 are sides starting from the top, 8 pans.
    static float[] move(float[] from,int handle,float dx,float dy,boolean rectangle){
        float[] q=from.clone();
        if(handle==8){
            for(int i=0;i<8;i+=2){
                dx=Math.min(1-q[i],Math.max(-q[i],dx));
                dy=Math.min(1-q[i+1],Math.max(-q[i+1],dy));
            }
            for(int i=0;i<8;i+=2){q[i]=clamp(q[i]+dx);q[i+1]=clamp(q[i+1]+dy);}
        }else if(handle>=0&&handle<8){
            int a=handle%4*2,b=(a+2)%8;
            if(handle<4){
                q[a]=clamp(q[a]+dx);q[a+1]=clamp(q[a+1]+dy);
                if(rectangle){
                    int row=a%4==0?b:(a+6)%8,col=a%4==0?(a+6)%8:b;
                    q[row+1]=q[a+1];q[col]=q[a];
                }
            }else if(handle%2==0){
                q[a+1]=clamp(q[a+1]+dy);q[b+1]=clamp(q[b+1]+dy);
            }else{
                q[a]=clamp(q[a]+dx);q[b]=clamp(q[b]+dx);
            }
        }
        if(rectangle&&(q[2]-q[0]<.08f||q[5]-q[1]<.08f))return from;
        return valid(q)?q:from;
    }

    // Map the trim back through the page homography so both preview and export
    // sample the original only once, including for a strongly tilted sheet.
    float[] output(){return output(trim);}
    float[] output(float[] trim){
        if(Arrays.equals(trim,full()))return frame.clone();
        float[] q=frame,result=new float[8];
        double x=q[2]-q[4],y=q[3]-q[5],u=q[6]-q[4],v=q[7]-q[5];
        double sx=q[0]-q[2]+q[4]-q[6],sy=q[1]-q[3]+q[5]-q[7],det=x*v-y*u;
        double g=(sx*v-sy*u)/det,h=(x*sy-y*sx)/det;
        for(int i=0;i<8;i+=2){
            double a=trim[i],b=trim[i+1],den=1+g*a+h*b;
            for(int j=0;j<2;j++){
                double n=(1-a-b)*q[j]+a*(1+g)*q[j+2]+b*(1+h)*q[j+6];
                result[i+j]=clamp((float)(n/den));
            }
        }
        return result;
    }
}
