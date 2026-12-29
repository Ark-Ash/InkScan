package ink.scan;
import java.nio.file.*;
public final class DesignTest {
    static double lum(int c){
        double sum=0;
        for(double weight:new double[]{.0722,.7152,.2126}){
            double v=(c&255)/255.;sum+=weight*(v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4));c>>=8;
        }
        return sum+.05;
    }
    public static void main(String[] args)throws Exception{
        for(boolean dark:new boolean[]{true,false}){
            Design d=new Design(dark);
            for(int fg:new int[]{d.ink,d.sub,d.accent,Design.danger(dark)})for(int bg:new int[]{d.bg,d.tile,d.tint})
                if(Math.max(lum(fg),lum(bg))/Math.min(lum(fg),lum(bg))<4.5)throw new AssertionError("contrast");
        }
        for(int width:new int[]{280,320,375,411,600,768,1024}){
            if(Design.sheetWidth(width)>520||Design.sheetWidth(width)>width-20)throw new AssertionError("sheet width");
            if(Design.sheetHeight(width)>width-32||Design.sheetHeight(width)<width*.74f)throw new AssertionError("sheet height");
        }
        if(!Design.compactChoices(320,2f)||Design.compactChoices(375,1f))throw new AssertionError("font scaling");
        if(Design.columns(320,1)!=3||Design.columns(400,1)!=4||Design.columns(400,1.35f)>3||Design.TOUCH<48)throw new AssertionError();
        for(String name:new String[]{"Main","Capture","ScanReview","Edit"})
            if(!Files.readString(Path.of("src",name+".java")).contains("setSelected("))throw new AssertionError(name);
        System.out.println("DesignTest OK");
    }
}
