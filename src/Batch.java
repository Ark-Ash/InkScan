package ink.scan;

import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class Batch {
    static String unique(Set<String> used,String stem){
        String name=stem;
        for(int i=2;!used.add(name.toLowerCase(Locale.ROOT));i++)name=stem+" ("+i+")";
        return name;
    }

    static boolean erase(File root,Book b){
        try{
            File dir=b.dir;
            if(!root.getCanonicalFile().equals(dir.getCanonicalFile().getParentFile())
                    ||Files.isSymbolicLink(dir.toPath())||!new Book(dir).yes("trash"))return false;
            File[] files=dir.listFiles();
            if(files==null)return false;
            for(File f:files)if(!f.isFile()||Files.isSymbolicLink(f.toPath()))return false;
            for(File f:files)if(!f.getName().equals("meta")&&!f.getName().endsWith(".jpg")&&!f.delete())return false;
            for(File f:files)if(f.getName().endsWith(".jpg")&&!f.delete())return false;
            return new File(dir,"meta").delete()&&dir.delete();
        }catch(IOException|SecurityException e){return false;}
    }

    static void pdf(ContentResolver resolver,Uri tree,String name,Book book)throws IOException{
        Uri folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        Uri file=DocumentsContract.createDocument(resolver,folder,"application/pdf",name+".pdf");
        if(file==null)throw new IOException();
        boolean saved=false;
        try{
            try(OutputStream out=resolver.openOutputStream(file,"w")){
                if(out==null)throw new IOException();
                Imaging.pdf(book.pages(),out);
            }
            saved=true;
        }finally{
            if(!saved)DocumentsContract.deleteDocument(resolver,file);
        }
    }
}
