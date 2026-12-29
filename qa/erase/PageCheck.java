package ink.scan;

import java.io.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Independent check with original proportions and a local contrast threshold, to exclude shadows. */
public class PageCheck {
    static int gray(int c){return StrokeBench.gray(c);}
    static void compare(PrintWriter out,File dir,int id,int mode,StrokeMask.Forest model)throws Exception{
        BufferedImage src=ImageIO.read(new File(dir,id+"/"+mode+".jpg"));
        double scale=Math.min(1.,1600./Math.max(src.getWidth(),src.getHeight()));
        int w=(int)Math.round(scale*src.getWidth()),h=(int)Math.round(scale*src.getHeight());
        BufferedImage image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,0,0,w,h,null);g.dispose();
        int[] p=image.getRGB(0,0,w,h,null,0,w),old=p.clone();
        Pixels.apply(old,w,h,5,0,0);
        StrokeMask data=new StrokeMask(p,w,h,model,null);
        int[] clean=data.clean(p,w,h,60,null);
        int total=0,prior=0,now=0;
        for(int y=h/10;y<h*9/10;y++)for(int x=w/16;x<w*15/16;x++){
            int k=y*w+x;
            if(gray(p[k])>135)continue;
            int peak=0;
            for(int j=y-10;j<=y+10;j+=5)for(int i=x-10;i<=x+10;i+=5)
                peak=Math.max(peak,gray(p[j*w+i]));
            if(peak-gray(p[k])<85)continue;
            total++;
            if(gray(old[k])>=peak-25)prior++;
            if(gray(clean[k])>=peak-25)now++;
        }
        out.println(id+","+mode+","+w+","+h+","+total+","+prior+","+now);
    }
    public static void main(String[] args)throws Exception{
        try(PrintWriter out=new PrintWriter("contrast.csv","UTF-8");InputStream in=new FileInputStream(args[1])){
            StrokeMask.Forest model=new StrokeMask.Forest(in);
            out.println("id,mode,w,h,contrastingDark,oldLightened,newLightened");
            for(int id:StrokeBench.test)for(int mode:new int[]{0,1,2})compare(out,new File(args[0]),id,mode,model);
        }
    }
}
