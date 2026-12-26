package ink.scan;
import java.util.Arrays;
public final class FocusTest {
    static void verify(boolean ok){if(!ok)throw new AssertionError();}
    static void check(float x,float y,int deg,int cx,int cy){
        int[] p=FocusTarget.rect(x,y,deg,180);
        verify(Math.abs((p[0]+p[2])/2-cx)<=1&&Math.abs((p[1]+p[3])/2-cy)<=1);
        verify(p[2]-p[0]==360&&p[3]-p[1]==360);
    }
    public static void main(String[] args){
        check(.25f,.30f,0,-500,-400);
        check(.25f,.30f,90,-400,500);
        check(.25f,.30f,180,500,400);
        check(.25f,.30f,270,400,-500);
        check(0,1,90,820,820);
        for(int d:new int[]{0,90,180,270}){
            check(.5f,.5f,d,0,0);
            for(float x:new float[]{0,.05f,.5f,.99f,1})for(float y:new float[]{0,.5f,1})
                for(int v:FocusTarget.rect(x,y,d,280))verify(v>=-1000&&v<=1000);
        }
        byte[] sheet=new byte[400*300];
        Arrays.fill(sheet,(byte)225);
        for(int y=55;y<100;y++)for(int x=170;x<230;x++)if(y%13<5)sheet[y*400+x]=42;
        float[] target=FocusTarget.ink(sheet,400,300,new float[]{0,0,1,0,1,1,0,1},90);
        verify(target[0]==.75f&&target[1]==.5f);
        FocusTarget af=new FocusTarget();
        int a=af.begin(100);
        verify(!af.locked(120));int b=af.begin(200);
        verify(!af.finish(a,true,240,600));
        verify(af.finish(b,true,400,1500));
        verify(af.locked(1900));
        verify(!af.finish(b,false,2000,1500));
        verify(!af.locked(4000));
        int c=af.begin(4500);
        verify(af.finish(c,false,4600,600)&&!af.locked(4600));
        int e=af.begin(5000);af.reset();
        verify(!af.finish(e,true,5100,600));
        System.out.println("FocusTest OK");
    }
}
