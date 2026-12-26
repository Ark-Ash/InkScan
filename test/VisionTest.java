package ink.scan;

import java.util.Arrays;
import java.util.Random;
import java.awt.Polygon;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;

public final class VisionTest {
    static final int W = 640, H = 480;
    static final float[] PAGE = {.16f,.13f, .84f,.08f, .92f,.89f, .10f,.92f};

    static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
    }

    static byte[] page(float[] points, int bg, int fg, int content) {
        Polygon mask = new Polygon();
        for (int i=0; i<8; i+=2) mask.addPoint(Math.round(points[i]*W),Math.round(points[i+1]*H));
        byte[] frame = new byte[W*H*3/2];
        Random noise = new Random(1);
        for(int y=0; y<H; y++) for(int x=0; x<W; x++) {
            int v = bg;
            if(mask.contains(x,y)) {
                v = fg;
                if(content>0 && x>155 && x<465 && y>130 && y<350
                        && (y+content*7)%21<4 && x%23<19) v = 37;
            }
            frame[y*W+x] = (byte)(v + noise.nextInt(7)-3 - x/20);
        }
        return frame;
    }

    static void corners(String name, float[] expected, float[] actual, float tolerance) {
        System.out.println(name + " " + Arrays.toString(actual));
        check(actual!=null, name+" undetected");
        for (int i=0; i<8; i++) check(Math.abs(actual[i]-expected[i])<tolerance, name+" corner "+i);
    }

    static void screenshot(String path) throws Exception {
        BufferedImage img = ImageIO.read(new File(path));
        int w=img.getWidth(), h=1608;
        byte[] pixels=new byte[w*h];
        for(int y=0; y<h; y++) for(int x=0; x<w; x++) {
            int rgb=img.getRGB(x,y+348);
            pixels[y*w+x]=(byte)(((rgb>>16&255)*77+(rgb>>8&255)*150+(rgb&255)*29)>>8);
        }
        check(Vision.sharp(pixels,w,h),"notebook sharp");
        float[] live=Vision.detect(pixels,w,h);
        Vision gate=new Vision();
        int hits=0;
        for(int ms=0;ms<=2300;ms+=100)if(gate.update(live,pixels,w,h,ms)){gate.saved();hits++;}
        check(hits==1,"notebook should trigger exactly once");
        float[] jitter=live.clone();jitter[0]+=.007f;jitter[3]-=.005f;
        for(int ms=2400;ms<=4000;ms+=100)
            check(!gate.update(jitter,pixels,w,h,ms),"repeat notebook after slight drift");
        corners("notebook",new float[]{.045f,.095f,.76f,.11f,.83f,.92f,.008f,.93f},
                Vision.detect(pixels,w,h),.045f);
        byte[] rotated=new byte[w*h];
        for(int y=0;y<h;y++) for(int x=0;x<w;x++) rotated[x*h+h-1-y]=pixels[y*w+x];
        corners("rotated notebook",new float[]{.07f,.008f,.905f,.045f,.89f,.76f,.08f,.83f},
                Vision.detect(rotated,h,w),.045f);
    }

    static void quality() {
        byte[] a=page(PAGE,65,224,1);
        Vision v=new Vision();
        for(int hold:new int[]{400,600,1000,1500}){
            for(int t=0;t<hold;t+=100)check(!v.update(PAGE,a,W,H,t,hold),"early shutter");
            check(v.update(PAGE,a,W,H,hold,hold),"delay "+hold);
            v.reset();
        }
        check(!v.update(PAGE,a,W,H,0),"first frame");
        check(!v.update(PAGE,a,W,H,2100),"should not fire after preview froze");
        byte[] blank=page(PAGE,65,224,0);
        for(int j=0;j<H;j++)for(int i=0;i<42;i++)blank[j*W+i]=(byte)(i%4<2?12:240);
        v.reset();
        for(int t=0;t<1100;t+=100)check(!v.update(PAGE,blank,W,H,t),"desk texture is not sharp handwriting");
        v.reset();
        float[] clipped=PAGE.clone();clipped[0]=0;
        for(int t=0;t<1100;t+=100)check(!v.update(clipped,a,W,H,t),"missing corner");
        corners("faint edge",PAGE,Vision.detect(page(PAGE,213,224,1),W,H),.028f);
        v.reset();
        for(int t=0;t<600;t+=100)v.update(PAGE,a,W,H,t);
        check(v.update(PAGE,a,W,H,600),"initial capture");v.saved();
        // A phone shadow can slide across the writing without a page turn.
        byte[] shadow=a.clone();
        for(int j=0;j<H;j++)for(int i=0;i<W;i++){
            int k=j*W+i;shadow[k]=(byte)((a[k]&255)*(.68+.32*i/W));
        }
        for(int t=700;t<=2400;t+=100)check(!v.update(PAGE,shadow,W,H,t),"shadow caused duplicate");
        // Same text, small error in a fluctuating corner estimate.
        float[] jitter=PAGE.clone();jitter[0]+=.009f;jitter[3]+=.005f;
        for(int t=2500;t<=3800;t+=100)check(!v.update(jitter,a,W,H,t),"corner jitter duplicate");
    }

    static void sequence(){
        int hits=0;
        Vision v=new Vision();
        for(int page=0;page<100;page++){
            Random rng=new Random(page);
            byte[] y=page(PAGE,70,218,0);
            for(int j=110;j<360;j+=19)for(int x=144;x<500;x+=14){
                int start=j+rng.nextInt(9);
                if(rng.nextBoolean())for(int r=0;r<6;r++)Arrays.fill(y,(start+r)*W+x,(start+r)*W+x+11,(byte)39);
            }
            long t=page*1600;
            v.update(null,y,W,H,t);
            int before=hits;
            for(int i=1;i<16;i++){
                if(v.update(PAGE,y,W,H,t+100*i)){hits++;v.saved();}
            }
            check(hits==before+1,"miss or duplicate on page "+page+" count="+hits);
        }
        System.out.println(hits+" synthetic sheets, one shutter each");
    }

    static void shutter() {
        Vision v=new Vision();
        byte[] a=page(PAGE,52,235,1), b=page(PAGE,52,235,2);
        byte[] soft=new byte[W*H];
        for(int y=5;y<H-5;y++) for(int x=5;x<W-5;x++) {
            int sum=0;
            for(int j=-5;j<=5;j++) for(int i=-5;i<=5;i++) sum+=a[(y+j)*W+x+i]&255;
            soft[y*W+x]=(byte)(sum/121);
        }
        check(Vision.sharp(a,W,H),"sharp text");
        check(!Vision.sharp(soft,W,H),"defocused text");
        for (int t=0;t<600;t+=100) check(!v.update(PAGE,a,W,H,t),"too early");
        check(v.update(PAGE,a,W,H,600),"stable");
        check(v.update(PAGE,a,W,H,650),"retry unsaved frame");
        v.saved();
        for (int t=700;t<=3000;t+=100) check(!v.update(PAGE,a,W,H,t),"duplicate");
        for (int t=3100;t<3700;t+=100) check(!v.update(PAGE,b,W,H,t),"page change");
        check(v.update(PAGE,b,W,H,3700),"second page");
        v.reset();
        check(!v.update(PAGE,b,W,H,3800),"reset");
        check(!v.update(PAGE,soft,W,H,4400),"blur");
        check(!v.update(PAGE,b,W,H,4500),"recover");
        check(!v.update(null,b,W,H,5100),"absent page");
        check(!v.update(PAGE,b,W,H,5200),"recover");
        float[] moved=PAGE.clone();
        moved[0]+=.07f;
        check(!v.update(moved,b,W,H,5800),"camera moved");
        v.update(moved,b,W,H,6000);v.update(moved,b,W,H,6200);
        check(v.update(moved,b,W,H,6400),"steady again");
        v.saved();
        byte[] answer=b.clone();
        for(int y=360;y<383;y++)for(int x=200;x<266;x++)answer[y*W+x]=25;
        check(!v.update(null,b,W,H,6500),"turn");
        check(!v.update(PAGE,answer,W,H,6700),"not yet");
        v.update(PAGE,answer,W,H,6900);v.update(PAGE,answer,W,H,7160);
        check(v.update(PAGE,answer,W,H,7400),"sparse answer on new sheet");
    }

    public static void main(String[] args) throws Exception {
        if(args.length>0) screenshot(args[0]);
        float[] rough=PAGE.clone();
        for(int i=0;i<8;i++)rough[i]+=(i%3==0?.009f:-.008f);
        corners("rechecked still",PAGE,Vision.refine(page(PAGE,60,225,1),W,H,rough),.004f);
        corners("perspective",PAGE,Vision.detect(page(PAGE,60,225,1),W,H),.02f);
        corners("light table",PAGE,Vision.detect(page(PAGE,200,232,1),W,H),.025f);
        float[] tilted={.27f,.06f,.87f,.30f,.74f,.95f,.12f,.63f};
        corners("tilted",tilted,Vision.detect(page(tilted,77,179,0),W,H),.025f);
        check(Vision.detect(page(PAGE,135,135,0),W,H)==null,"empty desk");
        check(Vision.detect(new byte[0],W,H)==null,"truncated frame");
        byte[] clutter=new byte[W*H];
        new Random(25).nextBytes(clutter);
        check(Vision.detect(clutter,W,H)==null,"random clutter");
        sequence();
        quality();
        shutter();
        System.out.println("VisionTest OK");
    }
}
