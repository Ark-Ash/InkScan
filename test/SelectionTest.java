package ink.scan;

import java.io.File;
import java.util.*;

public class SelectionTest {
    private static void check(boolean value,String msg){
        if(!value)throw new AssertionError(msg);
    }
    private static Book doc(String id,String title,String tag,boolean star,boolean trash){
        Book book=new Book(new File(id));
        book.meta.setProperty("name",title);
        book.meta.setProperty("tag",tag);
        book.meta.setProperty("star",star?"1":"");
        book.meta.setProperty("trash",trash?"1":"");
        book.ids.add("page1");
        return book;
    }
    public static void main(String[] args){
        Book a=doc("a","Notes","math",true,false);
        Book b=doc("b","Notes","music",false,false);
        Book c=doc("c","Review","MATH",true,false);
        Book d=doc("d","Notes","math",true,true);
        List<Book> books=Arrays.asList(a,b,c,d);
        Selection s=new Selection(books,0,"");
        check(s.size()==0&&!s.all(),"initial state");
        s.toggleAll();
        check(s.all()&&s.chosen().equals(Arrays.asList(a,b,c)),"exclude trash");
        check(!s.allStarred(),"partially starred");
        s.toggle(b);
        check(s.allStarred(),"unstar when all selected are starred");
        c.ids.add("page2");
        check(s.pages().equals(Arrays.asList(a.page("page1"),c.page("page1"),c.page("page2"))),"batch PDF page order");
        check(!s.all()&&s.chosen().equals(Arrays.asList(a,c)),"partial deselection and duplicate titles");
        s.toggleAll();
        check(s.all()&&s.size()==3,"partial to all");
        s.toggleAll();
        check(!s.all()&&s.size()==0,"deselect all");
        s=new Selection(books,0,"math");
        s.toggleAll();
        check(s.chosen().equals(Arrays.asList(a,c)),"filter by tag");
        s=new Selection(books,1,"notes");
        s.toggleAll();
        check(s.chosen().equals(Collections.singletonList(a)),"filtered favorites");
        s=new Selection(books,2,"");
        s.toggleAll();
        check(s.chosen().equals(Collections.singletonList(d)),"trash only");
        s=new Selection(books,0,"unknown");
        s.toggleAll();
        check(s.size()==0&&!s.all(),"empty list");
        s=new Selection(books,0,"");
        s.toggle(c);s.toggle(a);
        check(s.chosen().equals(Arrays.asList(a,c)),"list order rather than tap order");
        Collections.reverse(s.rows);
        check(s.chosen().equals(Arrays.asList(c,a)),"preserve after sort");
        Selection restored=new Selection(books,1,"review");
        restored.restore(s.ids());
        check(restored.chosen().equals(Collections.singletonList(c)),"restore only matching ids");
        ArrayList<Book> many=new ArrayList<>();
        for(int i=0;i<1000;i++)many.add(doc("id"+i,"Title","",false,false));
        s=new Selection(many,0,"");
        s.toggleAll();
        check(s.size()==1000&&s.chosen().get(999)==many.get(999),"items below viewport");
        System.out.println("SelectionTest OK");
    }
}
