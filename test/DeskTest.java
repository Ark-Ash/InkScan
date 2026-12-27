package ink.scan;

import java.util.Arrays;

/** A lit panel can occupy just the upper half of a camera frame. */
public class DeskTest {
    static final int W=480,H=640;
    static final float[] DISPLAY={.1f,.14f,.9f,.16f,.84f,.48f,.16f,.47f};

    static byte[] laptop(){
        byte[] a=new byte[W*H];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            float u=x/(float)W,v=y/(float)H;
            int level=v>.87?125:27;
            if(v>.14+.025*(u-.1)&&v<.47+.015*(u-.16)&&
                u>.1+.18*(v-.14)&&u<.9-.185*(v-.16)){
                level=92;
                if(u>.23&&u<.70&&v>.25&&v<.42)level=239;
                if(x%23<9&&y%15<2)level=172;
            }
            if(v>.55&&v<.69&&y%12<2&&x%23<16)level=150;
            a[y*W+x]=(byte)level;
        }
        return a;
    }

    public static void main(String[] args){
        byte[] a=laptop();
        float[] outside={.1f,.14f,.9f,.16f,.77f,.87f,.23f,.87f};
        VisionTest.corners("exclude keyboard",DISPLAY,Vision.detect(a,W,H),.018f);
        VisionTest.corners("reject stale trapezoid",DISPLAY,Vision.detectStill(a,W,H,outside),.02f);
        byte[] sensor=new byte[a.length];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)sensor[(W-x-1)*H+y]=a[y*W+x];
        VisionTest.corners("rotated display",DISPLAY,Replay.rotate(new Vision().detectPreview(sensor,H,W,0)),.024f);
        Arrays.fill(a,(byte)26);
        for(int y=350;y<H;y++)Arrays.fill(a,y*W,(y+1)*W,(byte)(y>530?184:54));
        VisionTest.check(Vision.detect(a,W,H)==null,"bare desk edge selected");
        System.out.println("DeskTest OK");
    }
}
