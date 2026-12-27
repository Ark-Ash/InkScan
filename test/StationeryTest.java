package ink.scan;

import java.util.Arrays;

public class StationeryTest {
    static final int W=600,H=840;
    static int gray(int y){return 0xff000000|y*0x10101;}
    static int value(int c){return (c>>8)&255;}
    static int red(int c){return (c>>16&255)-value(c);}
    static void require(boolean ok,String why){if(!ok)throw new AssertionError(why);}

    static void ruling(){
        int[] p=new int[W*H];
        Arrays.fill(p,gray(205));
        for(int x=35;x<W-35;x++){
            int j=(126+x/140)*W+x;
            p[j]=gray(175)+0x090000;
            p[j+W]=gray(193)+0x060000;
            p[j+W*31]=gray(174);
            p[j+W*44]=gray(191)+0x020000;
        }
        p[127*W+190]=gray(42);
        p[60*W+190]=0xffb02c32;
        Pixels.apply(p,W,H,1,0,0);
        int c=p[127*W+200];
        require(red(c)>=48,"weak red rule turned gray: "+red(c));
        require(red(p[158*W+200])==0&&red(p[171*W+200])==0,"neutral guide tinted");
        require(red(p[127*W+190])==0&&value(p[127*W+190])<40,"black pen tinted at crossing");
        require((p[60*W+190]>>16&255)>=212,"printed red heading darkened");
    }

    static void wideRuling(){
        int w=W*3,h=H*3;
        int[] p=new int[w*h];Arrays.fill(p,gray(205));
        for(int y=180;y<186;y++)Arrays.fill(p,y*w+100,(y+1)*w-100,gray(174)+0x090000);
        for(int y=220;y<285;y++)Arrays.fill(p,y*w+100,(y+1)*w-100,0xffc8b052);
        Pixels.apply(p,w,h,1,0,0);
        for(int y=180;y<186;y++)require(red(p[y*w+240])>45,"gray core in a wide rule");
        for(int y=220;y<285;y++){
            int c=p[y*w+240];
            require(value(c)-(c&255)>60,"yellow highlighter edge lost");
        }
    }

    static void shadow(){
        int[] p=new int[W*H];
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            double u=(x-230)/92.,v=(y-742)/60.;
            int light=(int)(214-155*Math.exp(-.5*(u*u+v*v)));
            if(y<766&&y%28<14&&x%22<3)light=light/3;
            p[y*W+x]=gray(light);
        }
        for(int mode:new int[]{2,3,4,5,6,7,8,1}){
            int[] out=p.clone();
            Pixels.apply(out,W,H,mode,0,0);
            long sum=0,n=0;
            for(int y=696;y<800;y++)for(int x=160;x<282;x++)if(x%22>=6&&x%22<=18){
                sum+=value(out[y*W+x]);n++;
            }
            require(sum/n>=247,"shadow retained, filter "+mode+" white="+sum/n);
            require(value(out[730*W+221])<120,"ink lost in shade, filter "+mode);
        }
    }

    static void display(){
        int[] p=new int[W*H];Arrays.fill(p,gray(43));
        for(int y=100;y<482;y++)Arrays.fill(p,y*W+100,y*W+482,gray(239));
        Pixels.apply(p,W,H,1,0,0);
        require(value(p[150*W+30])<85,"dark display blown out");
        require(value(p[150*W+250])>210,"white window lost");

        // After perspective correction the window occupies most of the center.
        Arrays.fill(p,gray(129));
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            if(x<74||x>=W-74||y<48||y>=H-48)p[y*W+x]=gray(98);
            if(y>135&&y<700&&x>110&&x<486)p[y*W+x]=gray(236);
        }
        Pixels.apply(p,W,H,1,0,0);
        require(value(p[233*W+50])<135,"cropped display rim washed out");
    }

    static void edge(){
        int[] p=new int[W*H];Arrays.fill(p,gray(206));
        for(int y=0;y<460;y++){
            p[y*W]=gray(40);
            p[y*W+1]=gray(70);
            p[y*W+5]=gray(66);
        }
        Arrays.fill(p,332*W,332*W+52,gray(50));
        p[520*W]=gray(35);
        Pixels.apply(p,W,H,1,0,0);
        require(value(p[271*W])>=245&&value(p[271*W+1])>=245,"dark outside fringe");
        require(value(p[271*W+5])<70,"inner margin erased");
        require(value(p[332*W])<70&&value(p[520*W])<70,"mark at page edge erased");
    }

    static void ink(){
        int[] p=new int[W*H];Arrays.fill(p,gray(220));
        int[] edge={220,210,187,173,138,173,187,210,220};
        for(int y=100;y<200;y++)for(int x=0;x<edge.length;x++)p[y*W+80+x]=gray(edge[x]);
        int[] mono=p.clone();
        Pixels.apply(mono,W,H,2,0,0);
        int pos=140*W+80;
        require(value(mono[pos+4])<65&&value(mono[pos+1])>245,"mono washed out pen");
        Pixels.apply(p,W,H,1,0,0);
        int step=value(p[pos+3])-value(p[pos+4]);
        require(step>=135,"soft pen transition: "+step);
        require(value(p[pos+1])>=245&&value(p[pos+4])<=38,"halo or gray center");
    }

    public static void main(String[] args){
        if(args.length==0||args[0].equals("red"))ruling();
        if(args.length==0||args[0].equals("wide"))wideRuling();
        if(args.length==0||args[0].equals("shadow"))shadow();
        if(args.length==0||args[0].equals("display"))display();
        if(args.length==0||args[0].equals("ink"))ink();
        if(args.length==0||args[0].equals("edge"))edge();
        System.out.println("StationeryTest OK");
    }
}
