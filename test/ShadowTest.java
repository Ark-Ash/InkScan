package ink.scan;
import java.util.Random;
public class ShadowTest{
    static int lum(int c){return ((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;}
    static void test(int scale){
        int w=480*scale,h=680*scale;
        int[] p=new int[w*h];
        Random noise=new Random(223);
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            double sx=x/(double)scale,sy=y/(double)scale;
            double u=(sx-164)/61,v=(sy-615)/48;
            double base=196-139*Math.exp(-(u*u+v*v)/2);
            double ink=sy>100&&sy<636&&sx>48&&sx<438&&sy%22<14&&sx%14<2?.30:0;
            int value=(int)(base*(1-ink))+noise.nextInt(5)-2;
            p[y*w+x]=0xff000000|value<<16|value*95/100<<8|value*90/100;
        }
        Pixels.apply(p,w,h,1,0,0);
        double blank=0,dark=0,lit=0;int nb=0,nd=0;
        for(int y=575*scale;y<655*scale;y++)for(int x=120*scale;x<204*scale;x++){
            int pos=y*w+x;
            if(x/scale%14>=5&&x/scale%14<10){blank+=lum(p[pos]);nb++;}
            if(x/scale%14<2&&y/scale%22<13&&y/scale<636){
                dark+=lum(p[pos]);lit+=lum(p[pos-330*scale*w]);nd++;
            }
        }
        System.out.printf("scale %d shadow background %.1f dark ink %.1f lit ink %.1f%n",scale,blank/nb,dark/nd,lit/nd);
        if(blank/nb<251||dark/nd>112||lit/nd>112||Math.abs(dark-lit)/nd>24)throw new AssertionError("shadow or weak text");
    }
    static void mixedLight(){
        int w=480,h=680;
        int[] p=new int[w*h];
        java.util.Arrays.fill(p,0xffa8c8bd);
        for(int y=470;y<630;y++)for(int x=35;x<250;x++)p[y*w+x]=0xff47655a;
        for(int y=490;y<610;y++)p[y*w+94]=0xff0e244e;
        Pixels.apply(p,w,h,1,0,0);
        if(lum(p[540*w+110])<250)throw new AssertionError("color cast in shadow");
        int pen=p[540*w+94];
        if((pen&255)-(pen>>16&255)<65)throw new AssertionError("blue ink lost in shadow");
    }
    public static void main(String[] args){
        mixedLight();test(1);test(3);test(5);
        System.out.println("ShadowTest OK");
    }
}
