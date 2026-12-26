package ink.scan;

import java.util.Random;
import java.util.Arrays;
import static ink.scan.VisionTest.*;

public final class TurnTest {
    // Same margins, line spacing and ink density, different words.
    static byte[] printed(int seed){
        byte[] y=page(PAGE,70,218,0);
        Random rand=new Random(seed);
        for(int j=112;j<360;j+=16)for(int x=144;x<490;x+=10){
            for(int r=0;r<9;r++)for(int i=0;i<8;i++)
                if(rand.nextInt(4)==0)y[(j+r)*W+x+i]=90;
        }
        return y;
    }
    public static void main(String[] args){
        Vision v=new Vision();
        byte[] a=printed(1),b=printed(2);
        int hits=0;
        for(int t=0;t<3600;t+=60){
            byte[] page=t<1800?a:b;
            if(v.analyze(t==1740?null:PAGE,page,W,H,t,600)){
                check(t>=600&&t<1740&&hits==0||t>=2400&&hits==1,"early or repeat "+t);
                v.saved();hits++;
            }
        }
        check(hits==2,"missed similar printed page");
        v.reset();
        for(int t=0;t<=800;t+=40)v.analyze(PAGE,a,W,H,t,600);
        float[] bad=PAGE.clone();bad[2]-=.23f;bad[4]-=.23f;
        for(int t=820;t<=1020;t+=20){
            check(!v.analyze(bad,a,W,H,t,600),"fired on outlier");
            check(v.outline()!=null&&v.outline()[2]==PAGE[2],"jumped into page");
        }
        v.reset();
        for(int t=0;t<=800;t+=40)v.analyze(PAGE,a,W,H,t,600);
        int[] original=v.snapshot();
        v.reserve(original);
        byte[] hand=a.clone();
        for(int y=247;y<364;y++)Arrays.fill(hand,y*W+152,y*W+248,(byte)72);
        v.analyze(null,hand,W,H,1080,600);
        for(int t=1100;t<2100;t+=50){
            check(!v.analyze(PAGE,hand,W,H,t,600),"finger counted as a page");
        }
        for(int t=2100;t<3100;t+=50){
            check(!v.analyze(PAGE,a,W,H,t,600),"finger removal counted as a page");
        }
        for(int t=3100;t<3850;t+=50)v.analyze(PAGE,b,W,H,t,600);
        check(v.state()==Vision.State.READY,"missed next page during save");
        int[] before=v.reserve(v.snapshot());
        check(before==original,"lost previous signature");
        v.saved(before);
        for(int t=3900;t<4650;t+=50)v.analyze(PAGE,b,W,H,t,600);
        check(v.state()==Vision.State.READY,"write failure must allow retry");
        v.reset();
        for(int t=0;t<500;t+=50)v.update(PAGE,a,W,H,t);
        for(int t=500;t<1100;t+=50)
            check(!v.update(PAGE,b,W,H,t),"time carried across an instant page turn");
        check(v.update(PAGE,b,W,H,1100),"not armed after a full hold");
        System.out.println("TurnTest OK");
    }
}
