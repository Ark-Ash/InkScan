package ink.scan;

import java.util.Locale;

/** Display language and recognition language are independent. Never translate user data. */
final class Lang {
    private static volatile boolean english, englishOcr;
    static void configure(boolean ui,boolean ocr){english=ui;englishOcr=ocr;}
    static boolean english(){return english;}
    static boolean englishOcr(){return englishOcr;}
    static String t(String zh,String en){return english?en:zh;}
    static Locale locale(){return english?Locale.US:Locale.CHINA;}
    static String datePattern(){return t("扫描笔记 MM月dd日 HH.mm","'Scan' yyyy-MM-dd HH.mm");}
    static String pages(int n){return n+t(" 页",n==1?" page":" pages");}
    static String ocr(){return englishOcr?"eng":"chi_sim+eng";}
    static String ocrLabel(){return englishOcr?t("仅英文","English only"):t("中英文","Chinese & English");}
}
