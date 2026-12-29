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
        corners("notebook",new float[]{.045f,.095f,.76f,.11f,.83f,.92f,.008f,.93f},
                Vision.detect(pixels,w,h),.045f);
        byte[] rotated=new byte[w*h];
        for(int y=0;y<h;y++) for(int x=0;x<w;x++) rotated[x*h+h-1-y]=pixels[y*w+x];
        corners("rotated notebook",new float[]{.07f,.008f,.905f,.045f,.89f,.76f,.08f,.83f},
                Vision.detect(rotated,h,w),.045f);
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
        System.out.println("VisionTest OK");
    }
}
