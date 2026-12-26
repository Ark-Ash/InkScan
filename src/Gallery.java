package ink.scan;

import android.content.*;
import android.graphics.*;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import static ink.scan.Lang.t;

final class Gallery {
    static final int ALL=-1;
    static List<File> sources(Book b,int index,boolean original){
        if(index==ALL&&!original)return b.pages();
        String id=b.ids.get(index);
        return Collections.singletonList(original?b.original(id):b.page(id));
    }

    static String title(String title){
        String clean=title.replaceAll("[^\\p{L}\\p{N}_ .-]+","_").replaceFirst("^[ .]+","").trim();
        if(clean.isEmpty())clean="InkScan";
        if(clean.codePointCount(0,clean.length())>48)clean=clean.substring(0,clean.offsetByCodePoints(0,48));
        return clean;
    }

    static String stem(String title,int index,boolean original){
        return title(title)+(original?"-original":"")+String.format(Locale.ROOT,"-%04d",index+1);
    }

    interface Slot {
        OutputStream open()throws IOException;
        void publish()throws IOException;
        void discard();
    }
    static void write(Slot slot,File source,boolean convert)throws IOException{
        boolean ok=false;
        try{
            try(OutputStream out=slot.open()){
                if(out==null)throw new IOException(t("无法写入相册","Cannot write to Photos"));
                if(convert){
                    Bitmap image=Imaging.read(source,3400);
                    try{
                        if(!image.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException(t("图片编码失败","Image encoding failed"));
                    }finally{image.recycle();}
                }else if(Files.copy(source.toPath(),out)==0)throw new IOException(t("图片为空","Empty image"));
            }
            slot.publish();ok=true;
        }finally{if(!ok)slot.discard();}
    }

    static void save(Context context,File source,String stem,boolean original)throws IOException{
        String mime="image/jpeg",ext=".jpg";
        boolean convert=false;
        if(original){
            // Imported originals have a .src suffix regardless of their real format.
            BitmapFactory.Options info=new BitmapFactory.Options();info.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(source.getAbsolutePath(),info);
            if(info.outWidth<=0||info.outHeight<=0)throw new IOException(t("无法读取原图","Cannot read original"));
            String type=info.outMimeType;
            if("image/png".equals(type)){mime=type;ext=".png";}
            else if("image/webp".equals(type)){mime=type;ext=".webp";}
            else if("image/heif".equals(type)||"image/heic".equals(type)){mime=type;ext=".heic";}
            else if("image/gif".equals(type)){mime=type;ext=".gif";}
            else if(!mime.equals(type))convert=true;
        }
        Slot slot=Build.VERSION.SDK_INT>=29?modern(context.getContentResolver(),stem+ext,mime)
                :legacy(context,stem,ext,mime);
        write(slot,source,convert);
    }

    private static Slot modern(ContentResolver resolver,String name,String mime)throws IOException{
        ContentValues values=new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,name);
        values.put(MediaStore.MediaColumns.MIME_TYPE,mime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,Environment.DIRECTORY_PICTURES+"/InkScan/");
        values.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri uri=resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException(t("无法新建照片","Could not create photo"));
        return new Slot(){
            public OutputStream open()throws IOException{return resolver.openOutputStream(uri,"w");}
            public void publish()throws IOException{
                ContentValues done=new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING,0);
                if(resolver.update(uri,done,null,null)!=1)throw new IOException(t("照片保存失败","Could not publish photo"));
            }
            public void discard(){resolver.delete(uri,null,null);}
        };
    }

    static File reserve(File dir,String stem,String ext)throws IOException{
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())throw new IOException(t("无法创建相册","Cannot create album"));
        for(int i=0;i<10000;i++){
            File dest=new File(dir,stem+(i==0?"":" ("+i+")")+ext);
            if(dest.createNewFile())return dest;
        }
        throw new IOException(t("同名照片过多","Too many duplicate names"));
    }
    @SuppressWarnings("deprecation")
    private static Slot legacy(Context context,String stem,String ext,String mime)throws IOException{
        File root=Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
        File dest=reserve(new File(root,"InkScan"),stem,ext);
        return new Slot(){
            public OutputStream open()throws IOException{return new FileOutputStream(dest);}
            public void publish(){
                MediaScannerConnection.scanFile(context,new String[]{dest.getAbsolutePath()},new String[]{mime},null);
            }
            public void discard(){dest.delete();}
        };
    }
}
