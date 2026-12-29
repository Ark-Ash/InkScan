package ink.scan;
import java.util.Arrays;

public final class UpgradeTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        int w=600,h=800;
        byte[] paper=new byte[w*h];
        Arrays.fill(paper,(byte)205);
        float[] inside={.2f,.1f,.8f,.1f,.8f,.9f,.2f,.9f};
        float[] q=PageBoundary.protect(paper,w,h,inside);
        check(Arrays.equals(q,ScanPlan.full()),"interior page crop");
        ScanPlan s=ScanPlan.automatic(q,1);
        check(!s.smart&&Arrays.equals(s.withFrame(inside).frame,inside),"manual override");
        Arrays.fill(paper,(byte)44);
        for(int y=80;y<720;y++)Arrays.fill(paper,y*w+120,y*w+480,(byte)225);
        check(Arrays.equals(PageBoundary.protect(paper,w,h,inside),inside),"small high contrast document");
        check(Reading.photoHeader(paper,w,h),"photo header");
        Arrays.fill(paper,(byte)237);
        for(int x=35;x<w-35;x++)for(int y=60;y<700;y+=22){
            int r=y+(int)Math.round(.05*(x-w*.5));
            if(x%22<16)for(int j=0;j<4;j++)paper[(r+j)*w+x]=15;
        }
        double[] slopes=Reading.slopes(paper,w,h);
        for(double v:slopes)check(Math.abs(v-.05)<.006,"row tilt "+v);
        check(!Reading.photoHeader(paper,w,h),"printed paper");
        byte[] src=paper.clone();
        byte[] aligned=Reading.align(paper,w,h,slopes);
        check(Arrays.equals(src,paper),"OCR modified original");
        check(Reading.shift(slopes,w,h,500,300)==10,"word box projection");
        check((aligned[61*w+489]&255)<110,"aligned OCR");
        int[] page=new int[w*h];Arrays.fill(page,0xffefece8);
        for(int y=720;y<790;y++)for(int x=0;x<w;x++)page[y*w+x]=x%2==0?0xff352e2a:0xff802d12;
        check(!Pixels.illustrated(page,w,h),"desk edge");
        for(int y=60;y<230;y++)Arrays.fill(page,y*w+90,y*w+310,0xff176574);
        check(Pixels.illustrated(page,w,h),"colour panel");
        check(Recognition.questions("一、选择\n1. A\n2. B\n二、解答\n1. C").length==2,"section numbering");
        System.out.println("UpgradeTest OK");
    }
}
