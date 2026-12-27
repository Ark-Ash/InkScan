package ink.scan;

import java.util.Arrays;

public final class PageFitTest {
    static final int W=704,H=920;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static int[] page(double top,double bottom,boolean red,int lines){
        int[] p=new int[W*H];Arrays.fill(p,0xffdadada);
        for(int j=0;j<lines;j++){
            int mid=70+j*41;
            double slope=Math.tan(Math.toRadians(top+(bottom-top)*mid/H));
            for(int x=61;x<W-61;x++){
                int y=mid+(int)Math.round((x-W/2)*slope);
                p[y*W+x]=red?0xffc69797:0xffaeaeae;
                if(x%25<3)for(int k=0;k<18;k++)p[(y-k)*W+x]=0xff393939;
            }
        }
        return p;
    }
    static void measure(double top,double bottom,boolean red){
        int[] p=page(top,bottom,red,20);
        PageFit fit=PageFit.analyze(p,W,H);
        System.out.println("slopes "+fit.top+" "+fit.bottom);
        check(Math.abs(fit.top-top)<.25&&Math.abs(fit.bottom-bottom)<.25,"horizontal rules");
        PageFit.Map m=fit.map(W,H,0,true,ScanPlan.full());
        check(Math.abs(m.dst[0]-m.dst[6])<.02&&Math.abs(m.dst[2]-m.dst[4])<.02,"vertical edges leaned");
        float[] crop={.12f,.13f,.85f,.13f,.85f,.76f,.12f,.76f};
        PageFit.Map cut=fit.map(W,H,-13,true,crop);
        float[] q=cut.sourceBox(),unit=ScanPlan.full();
        for(int i=0;i<8;i+=2){
            float[] pos=cut.point(q[i],q[i+1]);
            check(Math.abs(pos[0]-unit[i]*cut.width)<.01&&Math.abs(pos[1]-unit[i+1]*cut.height)<.01,"trim inverse");
        }
        for(int y=70;y<880;y+=41){
            double rise=Math.tan(Math.toRadians(top+(bottom-top)*y/H))*W/2;
            double l=m.point(0,(y-rise)/H)[1],r=m.point(1,(y+rise)/H)[1];
            check(Math.abs(l-r)<W*.005,"residual tilt");
        }
    }
    public static void main(String[] args){
        measure(-2.8,-.82,true);measure(1.95,1.95,false);measure(-.08,.03,false);
        int[] p=page(4,4,true,1);
        PageFit f=PageFit.analyze(p,W,H);
        check(f.top==0&&f.bottom==0,"isolated stroke rotated a page");
        Arrays.fill(p,0xffeeeeee);
        for(int y=0;y<H;y++)Arrays.fill(p,y*W,y*W+3+y/64,0xff282425);
        for(int x=205;x<415;x++)for(int k=1;k<=12;k++)p[(H-k)*W+x]=0xff232323;
        f=PageFit.analyze(p,W,H);
        PageFit.Map smart=f.map(W,H,0,true,ScanPlan.full()),keep=f.map(W,H,0,false,ScanPlan.full());
        check(smart.width<=W-15&&smart.width>=W-22&&smart.height<=H-12,"table fringe");
        check(keep.width==W&&keep.height==H,"keep borders");
        check(keep.outline.length>8,"mask desk outside paper");
        // Glare can leave the outer few pixels bright while a strip of desk
        // remains visible just inside the corner.
        for(int y=H-96;y<H;y++)Arrays.fill(p,y*W,y*W+6,0xffeeeeee);
        f=PageFit.analyze(p,W,H);
        float[] outline=f.map(W,H,0,false,ScanPlan.full()).outline;
        check(outline[3*258+8]>14,"reflected light interrupts paper mask");
        for(int y=H-15;y<H;y++)Arrays.fill(p,y*W,(y+1)*W,0xff282425);
        outline=PageFit.analyze(p,W,H).map(W,H,0,false,ScanPlan.full()).outline;
        for(int i=0;i<outline.length;i+=2)
            check(outline[i]>=2&&outline[i+1]<=H-14,"desk visible where two edges meet");
        int[] blank=new int[W*H];Arrays.fill(blank,0xffeeeeee);
        blank[W*60]=0xff121212;
        f=PageFit.analyze(blank,W,H);
        check(f.map(W,H,0,true,ScanPlan.full()).width==W,"edge dot cropped");
        Arrays.fill(blank,0xff202020);
        check(PageFit.analyze(blank,W,H).map(W,H,0,true,ScanPlan.full()).width==W,"dark scene cropped");
        ScanPlan plan=new ScanPlan(null,1).withFit(f).withAngle(20).withSmart(false);
        check(plan.angle==20&&!plan.smart&&plan.withMode(2).angle==20,"settings lost");
        check(!plan.sameAs(plan.withAngle(0))&&!plan.sameAs(plan.withSmart(true)),"missing dirty check");
        PageFit.Map m=plan.mapping(W,H);
        check(m.height>H&&m.width>W,"keep corners on manual rotation");
        check(Math.abs(Math.toDegrees(Math.atan2(m.dst[3]-m.dst[1],m.dst[2]-m.dst[0]))-2)<.02,"manual rotation");
        System.out.println("PageFitTest OK");
    }
}
