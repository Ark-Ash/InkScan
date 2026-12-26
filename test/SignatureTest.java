package ink.scan;

import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;


public final class SignatureTest {
    static void check(boolean yes,String reason){ if(!yes)throw new AssertionError(reason); }
    static int onWhite(int c) {
        int a=c>>>24;
        int out=0xff000000;
        for(int s=0;s<=16;s+=8)out|=(255-a+(((c>>>s)&255)*a+127)/255)<<s;
        return out;
    }
    public static void main(String[] args)throws Exception{
        for(int c:new int[]{0xff000000,0xff12274d,0xff0d43ac,0xffbf1420,0x801a40ff,0x15000000})
            check(SignatureInk.clear(c,16)==c,"preserve ink and alpha");
        check(SignatureInk.clear(0x00ffffff,20)==0,"empty");
        check(SignatureInk.clear(0xffffffff,0)==0,"white");
        check(SignatureInk.clear(0xfff9f7fa,16)==0,"warm paper");
        check(SignatureInk.clear(0xffd8d8d8,0)!=0,"light ink");
        check(SignatureInk.clear(0xffd8d8d8,50)==0,"adjust strength");
        for(int tol=0;tol<=60;tol++){
            int last=255;
            for(int i=0;i<256;i++){
                int a=SignatureInk.clear(0xff000000+i*0x010101,tol)>>>24;
                check(a<=last,"inverted edge");last=a;
            }
        }
        int edge=SignatureInk.clear(0xffaaaaaa,0);
        check((edge>>>24)==85&&(edge&0xffffff)==0,"no white halo");
        int[] pixels=new int[120*90];
        check(SignatureInk.bounds(pixels,120,90)==null,"blank");
        pixels[28*120+46]=0xff000000;
        pixels[74*120+80]=0x80002255;
        int[] b=SignatureInk.bounds(pixels,120,90);
        check(b[0]<46&&b[1]<28&&b[2]>80&&b[3]>74,"bounds + padding");
        pngRoundTrip();
        if(args.length>0)sample(new File(args[0]));
        System.out.println("SignatureTest OK");
    }
    private static void pngRoundTrip()throws Exception{
        BufferedImage tile=new BufferedImage(5,1,BufferedImage.TYPE_INT_ARGB);
        int[] colors={0xffffffff,0xffaaaaaa,0xff000000,0xff1644be,0x55111111};
        for(int x=0;x<colors.length;x++)tile.setRGB(x,0,SignatureInk.clear(colors[x],0));
        java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();
        check(ImageIO.write(tile,"png",data),"PNG writer");
        BufferedImage decoded=ImageIO.read(new java.io.ByteArrayInputStream(data.toByteArray()));
        check(decoded.getRGB(0,0)==0,"no white rectangle");
        check(decoded.getRGB(1,0)==0x55000000,"soft alpha preserved");
        for(int i=2;i<5;i++)check(decoded.getRGB(i,0)==colors[i],"PNG ink fidelity");
        BufferedImage page=new BufferedImage(5,1,BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g=page.createGraphics();
        g.setColor(new java.awt.Color(0x665544));g.fillRect(0,0,5,1);
        g.drawImage(decoded,0,0,null);g.dispose();
        check(page.getRGB(0,0)==0xff665544,"original text visible underneath");
        check(page.getRGB(2,0)==0xff000000,"solid pen stroke");
        System.out.println("Transparent PNG and overlay OK");
    }
    static void sample(File file)throws Exception{
        BufferedImage img=ImageIO.read(file);
        int w=img.getWidth(),h=img.getHeight();
        int[] pix=img.getRGB(0,0,w,h,null,0,w);
        int ink=0,clear=0,partial=0,preserved=0,restored=0;
        for(int c:pix){
            int a=c>>>24;
            if(a==0)clear++;else if(a==255)ink++;else partial++;
            int clean=SignatureInk.clear(c,16);
            if(a==0)check(clean==0,"transparent background became visible");
            if(a>0&&clean==c)preserved++;
            int white=onWhite(c);
            int back=SignatureInk.clear(white,0);
            if(a==0)check(back==0,"white paper not removed");
            if(a==255&&back==c)restored++;
        }
        System.out.println("size="+w+"x"+h+" clear="+clear+" ink="+ink+" partial="+partial+" ink kept="+preserved+" restored solids="+restored);
        check(clear>0&&ink>0&&restored>=ink*.98,"signature on white");
    }
}
