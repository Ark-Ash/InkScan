package ink.scan;

import java.io.*;
import java.util.*;

// Run the same detector, classifier and shutter used by Capture with original presentation times.
public final class Replay {
    static float[] rotate(float[] q){
        if(q==null)return null;
        float[] p=new float[8];
        for(int i=0;i<8;i+=2){p[(i+2)%8]=1-q[i+1];p[(i+3)%8]=q[i];}
        return p;
    }
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.US);
        Vision v=new Vision();
        int count=0,shots=0,detections=0,last=0;
        long nanos=0;
        int hold=args.length>2?Integer.parseInt(args[2]):600;
        int saveMs=args.length>3?Integer.parseInt(args[3]):0;
        int savedAt=-10000;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(args[0])))){
            while(true){
                int ms;
                try{ms=in.readInt();}catch(EOFException e){break;}
                int w=in.readInt(),h=in.readInt();
                byte[] luma=new byte[w*h];in.readFully(luma);
                if(args.length>1&&count>0&&ms-last<Integer.parseInt(args[1]))continue;
                last=ms;
                long start=System.nanoTime();
                float[] q=v.detectPreview(luma,w,h,ms);
                boolean fire=v.analyze(q,luma,w,h,ms,hold)&&ms-savedAt>=saveMs;
                nanos+=System.nanoTime()-start;
                float[] view=rotate(v.outline());
                if(fire&&(!v.fresh()||view==null||v.state()!=Vision.State.READY))throw new AssertionError("stale shot");
                if(view!=null)detections++;
                System.out.printf("%d %s %.2f %d",ms,v.state(),v.progress(),fire?1:0);
                if(view!=null)for(float value:view)System.out.printf(" %.4f",value);
                System.out.println();
                if(fire){
                    shots++;v.saved();savedAt=ms;
                    byte[] upright=new byte[luma.length];
                    for(int y=0;y<h;y++)for(int x=0;x<w;x++)upright[x*h+h-1-y]=luma[y*w+x];
                    float[] refined=Vision.detectStill(upright,h,w,view);
                    System.err.printf("Crop estimate at %d: %s%n",ms,Arrays.toString(refined));
                }
                count++;
            }
        }
        System.err.printf("%s: %d frames, %d boxes, %d shutters, %.2f ms/frame%n",args[0],count,detections,shots,nanos/1e6/count);
    }
}
