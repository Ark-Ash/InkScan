package ink.scan;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class BatchTest{
 public static void main(String[] args)throws Exception{
    Set<String> names=new HashSet<>();
    if(!Batch.unique(names,"a").equals("a")||!Batch.unique(names,"A").equals("A (2)"))throw new AssertionError();
    File root=Files.createTempDirectory("batch-test").toFile();
    Book b=new Book(new File(root,"test"));
    b.ids.add("page");b.save();Files.write(b.page("page").toPath(),new byte[]{1});
    b.meta.setProperty("trash","1");
    if(Batch.erase(root,b)||!b.page("page").exists())throw new AssertionError("restored");
    b.save();
    if(Batch.erase(b.dir,b)||!Batch.erase(root,b)||b.dir.exists())throw new AssertionError("scope");
    root.delete();
    System.out.println("BatchTest OK");
 }
}
