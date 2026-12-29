package ink.scan;

import java.util.Arrays;
import java.util.List;

public final class PhotoRegressionTest {
    static final int W=600,H=800;
    static void check(boolean ok,String issue){if(!ok)throw new AssertionError(issue);}
    static int gray(int n){return 0xff000000|n*0x10101;}

    static void crop(){
        byte[] p=new byte[W*H];
        Arrays.fill(p,(byte)228);
        for(int y=0;y<H;y++)for(int x=0;x<W;x++)
            if(x%12<3&&y%16<10)p[y*W+x]=37;
        float[] inside={.18f,.12f,.82f,.12f,.82f,.89f,.18f,.89f};
        check(PageBoundary.continues(p,W,H,inside),"missed writing outside crop");
        check(PageBoundary.check(p,W,H,inside)==null,"accepted interior rectangle");
        Arrays.fill(p,(byte)230);
        for(int y=0;y<H;y++)Arrays.fill(p,y*W+45,y*W+48,(byte)10);
        check(PageBoundary.check(p,W,H,null)==null,"printed vertical mistaken for binding");
        for(boolean mirror:new boolean[]{false,true}){
            for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                int d=x-43-y/50;
                p[y*W+(mirror?W-1-x:x)]=(byte)(d<0?155:Math.min(230,45+3*d));
            }
            float[] q=PageBoundary.check(p,W,H,null);
            check(q!=null,"missed fold");
            check(Math.abs((mirror?1-q[2]:q[0])-.075)<.015,"wrong shoulder");
            check(Math.abs((mirror?1-q[4]:q[6])-.103)<.015,"lost slope");
        }
    }
    static void ink(){
        int[] a=new int[W*H];Arrays.fill(a,gray(245));
        for(int y=70;y<H-20;y+=18)Arrays.fill(a,y*W+80,y*W+490,gray(37));
        for(int y=182;y<197;y++)Arrays.fill(a,y*W+505,y*W+511,gray(213));
        int dot=163*W+260,check=164*W+243;
        a[dot]=gray(210);a[check]=0xffedaab3;
        for(int mode:new int[]{1,8}){
            int[] p=a.clone();Pixels.apply(p,W,H,mode,0,0);
            check((p[dot]&255)<235,"pale decimal lost "+mode);
            check(((p[check]>>16)&255)-(p[check]&255)>35,"red correction lost "+mode);
            check((p[190*W+507]&255)>245,"diffuse show-through "+mode);
            check((p[70*W+100]&255)<60,"black stroke lost "+mode);
        }
    }
    static void rules(){
        int[] p=new int[W*H];Arrays.fill(p,gray(246));
        int red=0xffc04052;
        Arrays.fill(p,70*W+60,70*W+540,red);
        int[] lone=p.clone();Pixels.apply(lone,W,H,3,0,0);
        check((lone[70*W+220]&255)<165,"isolated underline");
        for(int y=140;y<710;y+=70)Arrays.fill(p,y*W+30,y*W+570,red);
        for(int y=126;y<157;y++){
            p[y*W+270]=gray(25);
            p[y*W+323]=red;
        }
        Arrays.fill(p,167*W+204,167*W+301,gray(25));
        Pixels.apply(p,W,H,3,0,0);
        check((p[140*W+132]&255)>235,"long red guide remains");
        check((p[140*W+270]&255)<47,"black crossing erased");
        check((p[140*W+323]&255)<165,"red crossing erased");
        check((p[167*W+254]&255)<47,"fraction bar erased");
    }
    static void fill(byte[] a,int x,int y,int w,int h){
        for(int j=y;j<y+h;j++)Arrays.fill(a,j*W+x,j*W+x+w,(byte)0);
    }
    static void math(){
        byte[] a=new byte[W*H];Arrays.fill(a,(byte)255);
        fill(a,5,5,16,3);fill(a,7,5,3,24);
        fill(a,25,4,3,27);fill(a,34,6,8,21);fill(a,47,4,3,27);
        fill(a,55,12,12,2);fill(a,55,18,12,2);fill(a,71,6,8,22);
        fill(a,83,4,3,17);fill(a,83,25,3,4);
        Formula page=new Formula(a,W,H);
        check("P(7)=611".equals(page.repair("P(7)=611",0,0,110,33)),"disagreeing glyph count");
        check("Γ(x)=y!".equals(page.repair("P(x)=y1",0,0,110,33)),"shape corrections");
        fill(a,14,6,4,14);fill(a,83,20,3,6);
        check("P(x)=y1".equals(page.repair("P(x)=y1",0,0,110,33)),"legitimate P or digit changed");
        Arrays.fill(a,(byte)255);
        fill(a,109,183,3,31);fill(a,111,183,4,2);fill(a,106,213,5,2);
        fill(a,120,200,72,1);
        fill(a,148,186,5,10);fill(a,158,186,5,10);
        for(int j=0;j<3;j++)fill(a,135+j*14,205,8,9);
        int[] calls={0};
        List<String> value=page.integrals((p,w,h)->calls[0]++==0?"dx":"x+1");
        check(value.contains("∫ dx/(x+1)"),"stacked fraction "+value);
        check(page.integrals((p,w,h)->"dx").isEmpty(),"incomplete denominator accepted");
        check(Recognition.math("Page 6\nΓ(s)\nA→B\n2025-01-01").equals("Γ(s)\nA→B"),"math filter");
    }
    public static void main(String[] args){
        crop();ink();rules();math();
        System.out.println("PhotoRegressionTest OK");
    }
}
