package ink.scan;

import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

public class GalleryTest {
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    static class Slot implements Gallery.Slot{
        boolean published,discarded,closed;
        boolean fail;
        ByteArrayOutputStream data=new ByteArrayOutputStream(){
            public void close()throws IOException{closed=true;super.close();}
        };
        public OutputStream open(){return data;}
        public void publish()throws IOException{
            check(closed,"publish before close");
            if(fail)throw new IOException("full");
            published=true;
        }
        public void discard(){discarded=true;}
    }
    public static void main(String[] args)throws Exception{
        File dir=Files.createTempDirectory("gallery").toFile();
        try{
            Book b=new Book(dir);
            b.ids.addAll(Arrays.asList("c","a","b"));
            for(int i=0;i<3;i++)ImageIO.write(new BufferedImage(10+i,14,BufferedImage.TYPE_INT_RGB),"jpeg",b.pages().get(i));
            check(Gallery.sources(b,1,false).equals(Collections.singletonList(b.page("a"))),"pressed page");
            check(Gallery.sources(b,1,true).equals(Collections.singletonList(b.original("a"))),"original");
            List<File> all=Gallery.sources(b,-1,false);
            check(all.equals(Arrays.asList(b.page("c"),b.page("a"),b.page("b"))),"order");
            String name=Gallery.stem("../Scan:/?* #",1,false);
            check(!name.startsWith(".")&&!name.contains("/")&&name.endsWith("0002"),"file name");
            check(Gallery.stem(String.join("",Collections.nCopies(256,"中")),1,true).getBytes("UTF-8").length<220,"long name");
            for(int i=0;i<all.size();i++){
                Slot photo=new Slot();
                Gallery.write(photo,all.get(i),false);
                check(ImageIO.read(new ByteArrayInputStream(photo.data.toByteArray())).getWidth()==10+i,"multi-page order");
            }
            Slot ok=new Slot();
            Gallery.write(ok,all.get(1),false);
            check(ok.published&&!ok.discarded&&Arrays.equals(ok.data.toByteArray(),Files.readAllBytes(all.get(1).toPath())),"re-encoded");
            Slot fail=new Slot();fail.fail=true;
            try{Gallery.write(fail,all.get(0),false);throw new AssertionError("publish failure");}catch(IOException expected){}
            check(!fail.published&&fail.discarded,"pending cleanup");
            Slot missing=new Slot();
            try{Gallery.write(missing,b.original("a"),false);throw new AssertionError("missing source");}catch(IOException expected){}
            check(missing.discarded&&!missing.published,"partial file");
            Slot empty=new Slot();
            Files.createFile(b.original("b").toPath());
            try{Gallery.write(empty,b.original("b"),false);throw new AssertionError("empty photo");}catch(IOException expected){}
            check(empty.discarded&&!empty.published,"empty photo cleanup");
            File first=Gallery.reserve(dir,name,".jpg");
            Files.write(first.toPath(),new byte[]{44});
            File next=Gallery.reserve(dir,name,".jpg");
            check(!first.equals(next)&&Files.readAllBytes(first.toPath())[0]==44,"overwrote existing image");
            ByteArrayOutputStream pdf=new ByteArrayOutputStream();
            Imaging.pdf(Gallery.sources(b,1,false),pdf);
            check(pdf.toString("ISO-8859-1").contains("/Count 1"),"current PDF page");
            System.out.println("GalleryTest OK");
        }finally{for(File f:dir.listFiles())f.delete();dir.delete();}
    }
}
