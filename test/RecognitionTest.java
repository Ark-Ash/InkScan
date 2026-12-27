package ink.scan;
import java.util.*;
public final class RecognitionTest {
    static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);}
    public static void main(String[] args){
        List<Recognition.Word> words=new ArrayList<>();
        words.add(new Recognition.Word("Total",10,100,120,132));
        words.add(new Recognition.Word("001",510,102,560,131));
        words.add(new Recognition.Word("New",10,14,65,42));
        words.add(new Recognition.Word("York",77,13,135,43));
        words.add(new Recognition.Word("Qty",260,16,310,44));
        words.add(new Recognition.Word("Cost",500,14,570,41));
        String table=Recognition.table(words);
        check(table.equals("New York\tQty\tCost\nTotal\t\t001"),table);
        check(Recognition.tableText("```tsv\n001\\t2\n```").equals("001\t2"),"escaped tabs");
        check(Recognition.tableText("| A | B |\n|---|---|\n| 1 | 2 |").equals("A\tB\n1\t2"),"markdown");
        check(Recognition.tableText("\t001\t\n\tB\t").equals("\t001\t\n\tB\t"),"empty columns");
        check(Recognition.invoice("General\n发 票 号 码 00123\n价税合计 234.00\nTAX 15").equals("发 票 号 码 00123\n价税合计 234.00\nTAX 15"),"invoice fields");
        check(Recognition.math("notes\nx=2+3\nPage 12\n2026-01-05").equals("x=2+3"),"math lines");
        check(Recognition.questions("Test\n1. Foo\nA. bar\n2、Baz").length==2,"question grouping");
        check(Recognition.cleanFrames("TOTAL 360 |_|\nA\tB\t|_|\nA\t|--|\t002\n|x| 1-2 _").equals("TOTAL 360\nA\tB\nA\t\t002\n|x| 1-2 _"),"line fragments");
        String article="Cats rest here. Dogs play. Cats like nice places. Cats rest together. A short end.";
        String summary=Recognition.summary(article);
        check(summary.length()<article.length()&&summary.contains("Cats")&&article.contains(summary.split("\n")[0]),"extractive summary");
        System.out.println("RecognitionTest OK");
    }
}
