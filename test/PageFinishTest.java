package ink.scan;

import java.util.Arrays;

public final class PageFinishTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static final int W=540,H=720;
    public static void main(String[] args){
        int[] rgb=new int[W*H];
        Arrays.fill(rgb,0xfff5f5f5);
        for(int y=0;y<H;y++){
            if(y%32==10)Arrays.fill(rgb,y*W+35,y*W+W-35,0xffb9544c);
            if(y>=H-170)rgb[y*W+W-1-(y-H+170)]=0xff181818;
        }
        PageFit fit=PageFit.analyze(rgb,W,H);
        check(!fit.hasCompletion(),"thin diagonal mistaken for missing corner");
        for(int y=H-170;y<H;y++)Arrays.fill(rgb,y*W+W-1-(y-H+170),(y+1)*W,0xff64685f);
        fit=PageFit.analyze(rgb,W,H);
        check(fit.hasCompletion()&&fit.lines!=null&&fit.lines.length>=2,"missing lower corner or rules");
        PageFit.Map paper=fit.map(W,H,0,true,ScanPlan.full()),keep=fit.map(W,H,0,false,ScanPlan.full());
        check(paper.width==keep.width&&paper.height==keep.height,"cut off a rectangular strip");
        check(keep.outline.length<paper.outline.length,"cannot disable completion");
        for(float[] line:fit.lines)check(line[0]>.6&&line[2]>.9&&line[1]>.75,"extended unrelated mark");
        for(int y=0;y<H;y++){
            for(int x=0;x<W;x++)rgb[y*W+x]=x<y-H+180?0xff767970:0xfff5f5f5;
        }
        fit=PageFit.analyze(rgb,W,H);
        check(fit.hasCompletion()&&fit.lines==null,"invented lines on blank sheet");
        Arrays.fill(rgb,0xffeeeeee);
        for(int j=0;j<H;j++)Arrays.fill(rgb,j*W+W-62,(j+1)*W,0xffddac50);
        fit=PageFit.analyze(rgb,W,H);
        check(fit.hasCompletion()&&fit.lines==null,"warm desk on a single side");
        byte[] y=new byte[W*H];
        Arrays.fill(y,(byte)22);
        for(int j=40;j<H;j++){
            int edge=Math.max(0,55-j/8);
            Arrays.fill(y,W*j+edge,W*(j+1)-edge,(byte)(j<235?102:j%35==0?125:210));
        }
        float[] open=Vision.detectStill(y,W,H,null);
        check(open!=null&&open[5]==1&&open[7]==1&&open[0]>.01,"clipped last row");
        Arrays.fill(y,(byte)166);
        check(PageRim.find(y,W,H)==null&&new PageLocator(y,W,H).locate()==null,"flat background");
        check(new Vision().detectPreview(new byte[10],W,H,100)==null,"bad sensor buffer");
        float[] panel={.08f,.1f,.92f,.12f,.92f,.62f,.08f,.63f};
        check(!Vision.cutsText(y,W,H,panel),"blank desk");
        for(int row=470;row<680;row+=7)for(int x=60;x<480;x++)
            if(x%9<6)Arrays.fill(y,row*W+x,row*W+x+3,(byte)24);
        check(Vision.cutsText(y,W,H,panel),"text continuing below a printed panel");
        System.out.println("PageFinishTest OK");
    }
}
