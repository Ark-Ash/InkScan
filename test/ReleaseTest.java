package ink.scan;
import java.nio.file.*;

public final class ReleaseTest {
    public static void main(String[] args)throws Exception{
        String manifest=Files.readString(Path.of("AndroidManifest.xml"));
        if(!manifest.contains("versionCode=\"24\"")||!manifest.contains("versionName=\"1.1.9-test\""))
            throw new AssertionError("Release name or upgrade code");
        String main=Files.readString(Path.of("src/Main.java"));
        if(main.contains("Book.find(b,source.quad(id))"))
            throw new AssertionError("Reprocessing should not inherit a previous crop");
        String nav=main.substring(main.indexOf("LinearLayout quick=quickBar"),main.indexOf("setSelecting(false);",main.indexOf("LinearLayout quick=quickBar")));
        if(nav.split("fill\\(quick,",-1).length!=4||!nav.contains("Offline.available(this)?LocalTool.TEXT:LocalTool.MATH")||!nav.contains("route(quickTool.id)")||!nav.contains("i_layout_grid")||!nav.contains("this::settings"))
            throw new AssertionError("Three home tools");
        if(!main.contains("ArkAsh")||!main.contains("i_crop"))throw new AssertionError("Release author or crop");
        System.out.println("ReleaseTest OK");
    }
}
