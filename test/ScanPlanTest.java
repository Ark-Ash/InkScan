package ink.scan;

import java.util.Arrays;

public final class ScanPlanTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void same(float[] actual,float... expected){
        check(actual.length==expected.length,"size");
        for(int i=0;i<actual.length;i++)check(Math.abs(actual[i]-expected[i])<.0001,Arrays.toString(actual));
    }
    public static void main(String[] args){
        float[] detected={.2f,0,.8f,0,1,1,0,1};
        ScanPlan page=new ScanPlan(detected,1);
        detected[0]=0;
        check(page.frame[0]==.2f,"mutated initial detection");
        same(page.output(),page.frame);
        ScanPlan cut=page.withTrim(new float[]{0,0,1,0,1,.5f,0,.5f});
        // Top side is narrower: half way down the flattened page maps to y=.375.
        same(cut.output(),.2f,0,.8f,0,.875f,.375f,.125f,.375f);
        ScanPlan color=cut.withMode(4);
        check(color.mode==4&&cut.mode==1,"filter modified previous step");
        same(color.output(),cut.output());
        same(color.withFrame(ScanPlan.full()).output(),cut.trim);
        same(color.detected,page.frame);
        check(!ScanPlan.valid(new float[]{0,0,1,1,1,0,0,1}),"crossed edges");
        check(!ScanPlan.valid(new float[]{0,0,1,0,1,1,Float.NaN,1}),"invalid corner");
        same(ScanPlan.move(ScanPlan.full(),0,.22f,.3f,true),.22f,.3f,1,.3f,1,1,.22f,1);
        same(ScanPlan.move(ScanPlan.full(),0,.22f,.3f,false),.22f,.3f,1,0,1,1,0,1);
        same(ScanPlan.move(ScanPlan.full(),4,.3f,.2f,true),0,.2f,1,.2f,1,1,0,1);
        same(ScanPlan.move(cut.trim,8,1,1,true),0,.5f,1,.5f,1,1,0,1);
        same(ScanPlan.move(page.frame,0,1,1,false),page.frame);
        same(new ScanPlan(null,0).output(),ScanPlan.full());
        check(page.sameAs(new ScanPlan(page.frame,1))&&!page.sameAs(cut),"dirty check");
        System.out.println("ScanPlanTest OK");
    }
}
