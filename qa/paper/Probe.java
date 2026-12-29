package ink.scan;
import java.nio.file.*;
import java.util.*;
public class Probe{
 public static void main(String[] args)throws Exception{
  for(String line:Files.readAllLines(Paths.get("images.txt"))){
   String[] s=line.split(" ");int w=Integer.parseInt(s[1]),h=Integer.parseInt(s[2]);
   byte[] y=Files.readAllBytes(Paths.get(s[0]+".y"));
   long start=System.nanoTime();
   float[] q=new Vision().detectPreview(y,w,h,100);
   long t=System.nanoTime();
   float[] b=Vision.detectStill(y,w,h,null);long t2=System.nanoTime();
   System.out.println(s[0]+" "+str(q)+" "+str(b)+" "+(t-start)/1000+" "+(t2-t)/1000);
  }
 }
 static String str(float[] q){String s="";for(float v:q==null?new float[8]:q)s+=v+" ";return s.trim();}
}
