package ink.scan;
public final class TrackingTest {
    static final float[] q=VisionTest.PAGE;
    static final byte[] pixels=VisionTest.page(q,65,224,1);
    static void step(Vision v,float[] box,long t){v.analyze(box,pixels,VisionTest.W,VisionTest.H,t);}
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        Vision v=new Vision();
        float[] bad=q.clone();bad[2]-=.26f;bad[4]-=.28f;
        step(v,bad,0);check(v.outline()==null,"isolated corner");
        for(int t=20;t<=520;t+=100)step(v,q,t);
        step(v,bad,550);check(!v.fresh()&&v.outline()[2]==q[2],"one outlier");
        step(v,null,610);check(v.outline()!=null,"short gap");
        step(v,q,680);step(v,q,730);check(v.fresh(),"resume");
        step(v,null,1149);check(v.outline()==null,"lost page");
        v.restart();
        float[] clipped=q.clone();clipped[0]=0;
        for(int t=1200;t<1900;t+=50)step(v,clipped,t);
        check(v.state()==Vision.State.EDGE,"warn if corner is missing");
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
