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

        for(int t=0;t<3000;t+=60)v.analyze(PAGE,t<1500?a:b,W,H,t);
        check(v.state()==Vision.State.STEADY&&v.fresh(),"page feedback");
        v.analyze(null,b,W,H,3500);
        check(v.outline()==null&&v.state()==Vision.State.SEARCH,"page gone");
        v.analyze(PAGE,b,W,H,3600);v.analyze(PAGE,b,W,H,3700);
        check(v.fresh(),"next sheet");
        v.restart();check(!v.fresh()&&v.outline()==null,"reset");
        System.out.println("TurnTest OK");
    }
}
