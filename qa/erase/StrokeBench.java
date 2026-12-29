package ink.scan;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;

public class StrokeBench {
    static final int[] train={3332,3333,4537,4538,4539,4540,4541,4542,4543,4544,4545,4552,4553,4554,4555,4556,4685,4686,4687,4689};
    static final int[] test={3335,4546,4547,4548,4549,4557,4558,4559,4690,4691,4692};
    static final int w=1190,h=1600;
    static File scans;
    static int[] page(int id,int mode)throws Exception{
        BufferedImage src=ImageIO.read(new File(scans,id+"/"+mode+".jpg"));
        BufferedImage out=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=out.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src,0,0,w,h,null);g.dispose();
        return out.getRGB(0,0,w,h,null,0,w);
    }
    static boolean inside(int x,int y){return x>w*.055&&x<w*.94&&y>h*.105&&y<h*.89;}
    static int gray(int c){return ((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;}
    static void samples()throws Exception{
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream("train.dat")))){
            for(int id:train)for(int mode:new int[]{0,1,2}){
                int[] pixels=page(id,mode);
                collect(out,id,pixels,null);
                if(id>=4600||mode==0)continue;
                int[] book=page(new int[]{4685,4686,4687,4689}[id%4],mode);
                byte[] truth=new byte[w*h];
                for(int i=0;i<book.length;i++){
                    int k=(i+1190*((id*37)%180))%book.length;
                    if(gray(book[i])>195&&gray(pixels[k])<160){
                        book[i]=pixels[k];truth[i]=1;
                    }
                }
                collect(out,id,book,truth);
            }
        }
    }
    static void collect(DataOutputStream out,int id,int[] pixels,byte[] truth){
                new StrokeMask(pixels,w,h,null,(x,y,n,f,indices)->{
                    if(!inside(x,y))return;
                    try{
                        int votes=0;
                        if(truth!=null)for(int j=0;j<n;j++)votes+=truth[indices[j]];
                        out.writeFloat(id);out.writeFloat(n);
                        out.writeFloat((truth==null?id<4600:votes>n*.85)?1:0);
                        for(float v:f)out.writeFloat(v);
                    }catch(IOException e){throw new UncheckedIOException(e);}
                });
    }
    static void save(int[] rgb,String name)throws Exception{
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        img.setRGB(0,0,w,h,rgb,0,w);ImageIO.write(img,"jpg",new File(name+".jpg"));
    }
    static void compare(int[] rgb,int[] clean,String name)throws Exception{
        BufferedImage img=new BufferedImage(1200,810,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        BufferedImage src=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        for(int j=0;j<2;j++){
            src.setRGB(0,0,w,h,j==0?rgb:clean,0,w);
            g.drawImage(src,600*j,0,600,810,null);
        }
        g.dispose();ImageIO.write(img,"jpg",new File(name+".jpg"));
    }
    static void test(StrokeMask.Forest forest,int cutoff)throws Exception{
        try(PrintWriter out=new PrintWriter("erase.csv","UTF-8")){
            out.println("kind,id,mode,targetPixels,oldRemoved,newRemoved,printPixels,oldDamaged,newDamaged,ink,likely,ms");
            for(int id:test)for(int mode:new int[]{1,0}){
                int[] p=page(id,mode);
                boolean handwriting=id<4600;
                byte[] labels=new byte[p.length];
                for(int k=0;k<p.length;k++)if(inside(k%w,k/w)&&gray(p[k])<96)labels[k]=(byte)(handwriting?1:2);
                score(out,"photo",id,mode,p,labels,forest,cutoff);
                if(!handwriting||mode==0)continue;
                // Known before/after strokes in synthetic mixtures from held-out sources only.
                int[] book=page(4690+id%3,mode);
                Arrays.fill(labels,(byte)0);
                for(int k=0;k<p.length;k++){
                    if(!inside(k%w,k/w))continue;
                    if(gray(book[k])<96)labels[k]=2;
                    if(gray(book[k])>195&&gray(p[k])<150){
                        book[k]=p[k];if(gray(p[k])<96)labels[k]=1;
                    }
                }
                score(out,"mix",id,mode,book,labels,forest,cutoff);
            }
        }
    }
    static void score(PrintWriter out,String kind,int id,int mode,int[] p,byte[] labels,StrokeMask.Forest forest,int cutoff)throws Exception{
        int[] prior=p.clone();Pixels.apply(prior,w,h,5,0,0);
        long start=System.nanoTime();
        StrokeMask detector=new StrokeMask(p,w,h,forest,null);
        int[] clean=detector.clean(p,w,h,cutoff,null);
        long ms=(System.nanoTime()-start)/1000000;
        int[] n=new int[6];
        for(int k=0;k<clean.length;k++)if(labels[k]>0){
            int i=labels[k]==1?0:3;
            n[i]++;
            if(gray(prior[k])>=165)n[i+1]++;
            if(gray(clean[k])>=165)n[i+2]++;
        }
        out.print(kind+","+id+","+mode);
        for(int v:n)out.print(","+v);
        out.println(","+detector.ink+","+detector.likely+","+ms);
        if(mode==1)compare(p,clean,kind+id);
    }
    public static void main(String[] args)throws Exception{
        scans=new File(args[0]);
        if(args.length==1)samples();
        else try(FileInputStream in=new FileInputStream(args[1])){test(new StrokeMask.Forest(in),Integer.parseInt(args[2]));}
    }
}
