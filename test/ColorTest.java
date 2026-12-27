package ink.scan;
import java.util.Arrays;

public final class ColorTest {
    static final int W=640,H=420;
    static int rgb(int r,int g,int b){return 0xff000000|r<<16|g<<8|b;}
    static int gray(int y){return rgb(y,y,y);}
    static int span(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
    }
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    public static void main(String[] args){
        int[] p=new int[W*H];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            int v=240-x/8;
            p[y*W+x]=rgb(v,v*94/100,v*86/100);
        }
        for(int y=100;y<190;y++)for(int x=62;x<475;x++){
            int v=240-x/8;
            p[y*W+x]=rgb(v,v*92/100,v*39/100);
        }
        for(int y=250;y<330;y++){
            p[y*W+74]=rgb(50,48,44);
            p[y*W+105]=rgb(171,85,79);
            p[y*W+124]=rgb(41,65,124);
            p[y*W+199]=rgb(168,158,145);
        }
        Pixels.apply(p,W,H,1,0,0);
        int yellow=span(p[138*W+188]),red=span(p[266*W+105]),blue=span(p[266*W+124]);
        System.out.println("yellow "+yellow+" red "+red+" blue "+blue);
        check(yellow>80,"a broad highlighter stripe became paper");
        check(red>142&&blue>140,"faded pen colors");
        check(span(p[266*W+74])<8&&span(p[266*W+199])<8,"neutral strokes tinted");
        for(int x=1;x<W-1;x++)check(span(p[364*W+x])<7&&(p[364*W+x]&255)>241,"paper cast");
        int[] q=new int[W*H];Arrays.fill(q,gray(225));
        for(int y=0;y<H;y++){
            int[] edge={225,218,179,114,61,114,179,218,225};
            for(int i=0;i<edge.length;i++)q[y*W+50+i]=gray(edge[i]);
        }
        Pixels.apply(q,W,H,1,0,0);
        int s=100*W+50;
        int contrast=(q[s+2]&255)-(q[s+3]&255);
        System.out.println("edge contrast "+contrast);
        check(contrast>=98,"small lettering remains soft");
        for(int i=1;i<=4;i++)check((q[s+i]&255)<=(q[s+i-1]&255),"ringing");
        for(int n=1;n<=13;n++){
            int[] small=new int[n*n];Arrays.fill(small,gray(215));Pixels.apply(small,n,n,1,0,0);
            check((small[0]&255)>244,"small page");
        }
        int[] shaded=new int[W*H];Arrays.fill(shaded,gray(232));
        for(int y=72;y<79;y++)Arrays.fill(shaded,y*W+80,y*W+500,gray(222));
        shaded[190*W+456]=gray(218);
        Pixels.apply(shaded,W,H,1,0,0);
        check((shaded[75*W+160]&255)>248,"soft bleed-through exaggerated");
        check((shaded[190*W+456]&255)<235,"faint dot removed");
        check(Imaging.detailLimit(192L<<20)==3200,"small heap");
        check(Imaging.detailLimit(256L<<20)==3600,"medium heap");
        check(Imaging.detailLimit(512L<<20)==4096,"large heap");
        check(Imaging.previewLimit(192L<<20)==1920,"small preview");
        check(Imaging.previewLimit(256L<<20)==2400,"medium preview");
        check(Imaging.previewLimit(512L<<20)==2688,"large preview");
        System.out.println("ColorTest OK");
    }
}
