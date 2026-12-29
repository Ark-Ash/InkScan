package ink.scan;

import java.io.*;
import java.util.*;

// Run the same detector, and framing feedback used by Capture with original presentation times.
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
        int count=0,detections=0,last=0;
        long nanos=0;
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
                v.analyze(q,luma,w,h,ms);
                nanos+=System.nanoTime()-start;
                float[] view=rotate(v.outline());
                if(view!=null)detections++;
                System.out.printf("%d %s ",ms,v.state());
                if(view!=null)for(float value:view)System.out.printf(" %.4f",value);
                System.out.println();
                count++;
            }
        }
        System.err.printf("%s: %d frames, %d boxes, %.2f ms/frame%n",args[0],count,detections,nanos/1e6/count);
    }
}
