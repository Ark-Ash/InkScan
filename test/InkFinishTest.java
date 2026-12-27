package ink.scan;
import java.util.Arrays;

public final class InkFinishTest {
    static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
    public static void main(String[] args){
        int w=100,h=120;
        int[] p=new int[w*h];Arrays.fill(p,0xffffffff);
        for(int y=0;y<h;y++){
            int i=y*w;
            p[i+4]=0xff2a2a2a;
            p[i+5]=0xffa0a0a0;
            p[i+10]=0xffc21b36;p[i+12]=0xfff4b3b5;p[i+18]=0xff6c77ab;
            p[i+20]=0xffe4e4e4;p[i+22]=0xfffafafa;
        }
        int[] old=p.clone();
        Pixels.finishNotes(p,w,h);
        int k=w*32;
        check((p[k+4]&255)<36&&(p[k+4]&255)>8,"black point");
        check((p[k+5]&255)>115&&(p[k+5]&255)<175,"hard threshold");
        check(p[k+20]!=-1&&p[k+22]==old[k+22]&&p[k+32]==-1,"dot or paper changed");
        for(int i:new int[]{10,12,18})check(p[k+i]==old[k+i],"colored ink changed");
        int[] edge=new int[480*360];Arrays.fill(edge,0xffffffff);
        for(int y=35;y<110;y++)for(int x=61;x<=68;x++)edge[y*480+x]=0xffa39595;
        for(int x=20;x<455;x++)edge[150*480+x]=0xffa39595;
        edge[150*480+250]=0xff252222;
        Pixels.apply(edge,480,360,1,0,0);
        int black=edge[36*480+64],cross=edge[150*480+250],rule=edge[150*480+105];
        check((black>>16&255)-(black&255)<10,"red halo on gray pen");
        check((cross>>16&255)<24,"black pen at crossing");
        check((rule>>16&255)-(rule&255)>=50,"faint red line lost");
        Arrays.fill(edge,0xffeeeeee);
        for(int y=40;y<290;y++)edge[y*480]=0xff333333;
        int[] keep=edge.clone();
        Pixels.apply(edge,480,360,1,0,0,true);
        Pixels.apply(keep,480,360,1,0,0,false);
        check((edge[160*480]&255)==255&&(keep[160*480]&255)<64,"keep edges ignored");
        System.out.println("InkFinishTest OK");
    }
}
