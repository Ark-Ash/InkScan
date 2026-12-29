package ink.scan;
import java.nio.file.*;

public final class ReviewTest {
    static void expect(int retry,int replace,int target,int index){
        Capture.Shot s=new Capture.Shot(retry,replace,7);
        if(s.target!=target||s.index!=index)throw new AssertionError("incorrect page number");
    }
    public static void main(String[] args)throws Exception{
        expect(-1,-1,-1,7);expect(6,-1,6,6);expect(-1,3,3,3);
        String source=Files.readString(Path.of("src/Capture.java"));
        if(source.contains("autoCapture")||source.contains("chooseDelay")||source.contains("自动抓拍")
                ||source.contains("snap(true)")||!source.contains("this::snap"))
            throw new AssertionError("manual shutter only");
        int from=source.indexOf("current.detectPreview");
        if(from<0||source.substring(from,source.indexOf("void snap()",from)).contains("snap("))
            throw new AssertionError("unexpected preview capture");
        System.out.println("ReviewTest OK");
    }
}
