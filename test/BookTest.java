package ink.scan;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class BookTest {
    public static void main(String[] args)throws Exception{
        File folder=Files.createTempDirectory("ink-book-test").toFile();
        try{
            Book b=new Book(folder);
            for(String id:new String[]{"first","old","new","last"}){
                Files.write(b.page(id).toPath(),new byte[]{1});
                Files.write(b.original(id).toPath(),new byte[]{2});
            }
            b.ids.addAll(Arrays.asList("first","new","last"));
            b.meta.setProperty("oldId","old");
            b.meta.setProperty("newId","new");
            b.meta.setProperty("qnew","1,2,3,4,5,6,7,8,");
            b.save();
            Book reopened=new Book(folder);
            reopened.undoReplacement();
            Book restored=new Book(folder);
            if(!restored.ids.equals(Arrays.asList("first","old","last"))||
                    !restored.original("old").exists()||restored.page("new").exists()||
                    restored.original("new").exists()||!restored.get("newId").isEmpty()||
                    !restored.get("qnew").isEmpty())throw new AssertionError("undo after reopening");
            System.out.println("BookTest OK");
        }finally{
            for(File f:folder.listFiles())Files.delete(f.toPath());
            Files.delete(folder.toPath());
        }
    }
}
