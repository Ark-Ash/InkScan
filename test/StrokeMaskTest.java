package ink.scan;

import java.util.*;
import java.io.*;
public class StrokeMaskTest {
    public static void main(String[] args)throws Exception{
        int w=240,h=160;
        int[] page=new int[w*h];Arrays.fill(page,0xfff7f4f0);
        for(int y=36;y<130;y++)page[y*w+57]=page[y*w+58]=0xff101010;
        int[] old=page.clone();
        try(InputStream in=new FileInputStream("res/raw/hand_model.bin")){
            StrokeMask data=new StrokeMask(page,w,h,in);
            byte[] pick=new byte[w*h];
            Arrays.fill(pick,(byte)1);
            int[] clean=data.clean(page,w,h,101,pick);
            if((clean[88*w+57]&255)<210)throw new AssertionError("manual");
            Arrays.fill(pick,(byte)-1);
            if(!Arrays.equals(old,data.clean(page,w,h,0,pick)))throw new AssertionError("restore");
            if(!Arrays.equals(old,page))throw new AssertionError("input changed");
            int[] white=new int[w*h];Arrays.fill(white,-1);
            if(!Arrays.equals(white,data.clean(white,w,h,65,null)))throw new AssertionError("white");
        }
        System.out.println("StrokeMaskTest OK");
    }
}
