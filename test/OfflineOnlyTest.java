package ink.scan;

import java.nio.file.*;
import java.util.*;

public final class OfflineOnlyTest {
    static void require(boolean good,String what){if(!good)throw new AssertionError(what);}

    public static void main(String[] args)throws Exception{
        String manifest=Files.readString(Path.of("AndroidManifest.xml"));
        require(manifest.contains("android.permission.INTERNET")&&manifest.contains("android:usesCleartextTraffic=\"false\"")&&!manifest.contains("android.intent.action.TRANSLATE"),"manifest");
        for(boolean ocr:new boolean[]{false,true}){
            Set<Integer> ids=new LinkedHashSet<>();
            for(LocalTool tool:LocalTool.menu(ocr)){
                require(ids.add(tool.id)&&tool.icon!=0&&LocalTool.find(tool.id)==tool,"tool identity");
                require(ocr||!tool.requiresOcr,"unavailable tool");
            }
            require(ids.equals(ocr?Set.of(0,1,3,4,5,6,7,8):Set.of(1,8)),"local menu");
            for(int k=0;k<9;k++)require(ids.contains(k)==LocalTool.supported(k,ocr),"saved action "+k);
            for(int k:Capture.ACTIONS)if(k<0||k>=9)require(LocalTool.supported(k,ocr),"camera "+k);
            for(boolean single:new boolean[]{false,true}){
                int[] idsOut=LocalTool.exports(ocr,single);
                Set<Integer> shown=new HashSet<>();
                for(int id:idsOut)require(shown.add(id),"duplicate export");
                require(shown.contains(5)==ocr&&shown.contains(6)==ocr,"office");
                require(shown.contains(1)!=single&&shown.contains(3)!=single,"page count");
                require(shown.containsAll(Arrays.asList(0,2,4,7)),"offline exports");
            }
        }
        System.out.println("OfflineOnlyTest OK");
    }
}
