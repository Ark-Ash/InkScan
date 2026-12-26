package ink.scan;
import java.text.SimpleDateFormat;
import java.util.Date;
public final class LangTest {
    static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args) {
        for(boolean en:new boolean[]{false,true,false,true}){
            Lang.configure(en,false);
            check(Lang.t("设置","Settings").equals(en?"Settings":"设置"));
            check(Lang.pages(1).equals(en?"1 page":"1 页"));
            check(Lang.pages(2).equals(en?"2 pages":"2 页"));
            String title=new SimpleDateFormat(Lang.datePattern(),Lang.locale()).format(new Date(0));
            check(title.startsWith(en?"Scan ":"扫描笔记 "));
            check(Lang.ocr().equals("chi_sim+eng"));
            Lang.configure(en,true);
            check(Lang.ocr().equals("eng"));
            check(Lang.ocrLabel().equals(en?"English only":"仅英文"));
        }
        System.out.println("LangTest OK");
    }
}
