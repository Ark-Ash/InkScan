package ink.scan;
public final class TrackingTest {
    static final float[] q=VisionTest.PAGE;
    static final byte[] pixels=VisionTest.page(q,65,224,1);
    static boolean step(Vision v,float[] box,long t){return v.analyze(box,pixels,VisionTest.W,VisionTest.H,t,600);}
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        Vision v=new Vision();
        float[] bad=q.clone();bad[2]-=.26f;bad[4]-=.28f;
        check(!step(v,bad,0)&&v.outline()==null,"do not flash an isolated corner");
        for(int t=20;t<=520;t+=100)check(!step(v,q,t),"early");
        check(!step(v,bad,550)&&!v.fresh()&&v.outline()[2]==q[2],"one outlier");
        check(!step(v,null,610)&&v.outline()!=null,"short gap");
        check(!step(v,q,680)&&!step(v,q,730),"confirm after gap");
        check(step(v,q,905),"resume");
        v.saved();
        check(!step(v,null,1149)&&v.outline()==null,"lost page");
        v.restart();
        for(int t=1150;t<2050;t+=50)check(!step(v,q,t),"same page after focus");
        v=new Vision();
        check(!step(v,bad,0)&&v.outline()==null,"do not flash an isolated corner");
        for(int t=20;t<=520;t+=100)step(v,q,t);
        check(!step(v,null,700)&&!step(v,null,790)&&!step(v,q,870),"stale capture");
        float[] clipped=q.clone();clipped[0]=0;
        for(int t=900;t<1900;t+=50)check(!step(v,clipped,t),"clipped");
        v=new Vision();
        for(int t=0;t<1800;t+=50){
            float[] p=q.clone();
            float dx=(float)Math.sin(t*.006)*.06f;
            for(int i=0;i<8;i+=2)p[i]+=dx;
            check(!step(v,p,t),"moving page");
        }
        PageTrack fast=new PageTrack();
        check(!fast.observe(q,0)&&!fast.observe(q,18)&&fast.observe(q,44),"slow stable lock");
        v=new Vision();
        for(int t=0;t<=100;t+=50)step(v,v.detectPreview(pixels,VisionTest.W,VisionTest.H,t),t);
        check(v.fresh(),"stable page");
        byte[] empty=new byte[pixels.length];
        check(v.detectPreview(empty,VisionTest.W,VisionTest.H,120)==null,"tracking a missing page");
        check(Vision.detectStill(pixels,VisionTest.W,VisionTest.H,null)!=null,"still lost valid page");
        check(v.detectPreview(new byte[0],VisionTest.W,VisionTest.H,125)==null,"truncated data");
        check(!Vision.hasBorder(q,empty,VisionTest.W,VisionTest.H),"internal rule accepted");
        float[] edge=q.clone();edge[1]=edge[3]=.012f;
        check(Vision.clipped(edge)&&!Vision.clipped(q),"edge margin");
        System.out.println("TrackingTest OK");
    }
}
