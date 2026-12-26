package ink.scan;
import java.nio.file.*;

public final class ReleaseTest {
    public static void main(String[] args)throws Exception{
        String manifest=Files.readString(Path.of("AndroidManifest.xml"));
        if(!manifest.contains("versionCode=\"12\"")||!manifest.contains("versionName=\"1.0\""))
            throw new AssertionError("Release name or upgrade code");
        String main=Files.readString(Path.of("src/Main.java"));
        String nav=main.substring(main.indexOf("LinearLayout quick=quickBar"),main.indexOf("setSelecting(false);",main.indexOf("LinearLayout quick=quickBar")));
        if(nav.split("fill\\(quick,",-1).length!=4||!nav.contains("i_scan_text")||!nav.contains("i_layout_grid")||!nav.contains("this::settings"))
            throw new AssertionError("Three home tools");
        if(!main.contains("ArkAsh")||!main.contains("i_crop"))throw new AssertionError("Release author or crop");
        System.out.println("ReleaseTest OK");
    }
}
