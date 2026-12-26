package ink.scan;
import static ink.scan.Lang.t;

import com.googlecode.leptonica.android.Pix;
import com.googlecode.leptonica.android.ReadFile;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.googlecode.tesseract.android.TessPdfRenderer;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class Offline {
    static boolean available(Main a){
        try{return Arrays.asList(a.getAssets().list("")).contains("eng.traineddata");}
        catch(IOException e){return false;}
    }
    private static TessBaseAPI init(Main a)throws IOException{
        File dir=new File(a.getFilesDir(),"tessdata");dir.mkdirs();
        for(String asset:new String[]{"chi_sim.traineddata","eng.traineddata","pdf.ttf"}){
            if(Lang.englishOcr()&&asset.equals("chi_sim.traineddata"))continue;
            File f=new File(dir,asset);if(f.isFile()&&f.length()>100)continue;
            File tmp=new File(dir,asset+".tmp");
            try(InputStream in=a.getAssets().open(asset)){
                Files.copy(in,tmp.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            if(!tmp.renameTo(f))throw new IOException(t("识别资源加载失败","Could not load recognition files"));
        }
        try{
            TessBaseAPI api=new TessBaseAPI();
            if(!api.init(a.getFilesDir().getAbsolutePath()+"/",Lang.ocr())){api.recycle();throw new IOException(t("本机识别初始化失败","Could not start on-device recognition"));}
            api.setVariable("user_defined_dpi","300");
            return api;
        }catch(LinkageError e){throw new IOException(t("此设备不支持内置识别库","On-device recognition is unavailable on this device"));}
    }
    static void read(Main a,File f,int task){
        String[] result={""};
        a.work(t("正在本机识别印刷体 · ","Reading printed text · ")+Lang.ocrLabel()+"…",()->{
            TessBaseAPI api=init(a);
            try{
                api.setImage(f);String s=api.getUTF8Text();
                if(s==null||s.trim().isEmpty())throw new IOException(t("未找到印刷体文字，请检查页面清晰度","No printed text found. Check focus and lighting."));
                result[0]=s.trim();
            }finally{api.recycle();}
        },()->Cloud.editor(a,task,result[0]));
    }
    static void searchable(Main a,List<File> pages,OutputStream out)throws IOException{
        TessBaseAPI api=init(a);File base=new File(a.getCacheDir(),UUID.randomUUID().toString());
        File dest=new File(base+".pdf");
        try{
            TessPdfRenderer pdf=new TessPdfRenderer(api,base.getPath());
            try{
                if(!api.beginDocument(pdf,"InkScan"))throw new IOException(t("无法创建 PDF","Cannot create PDF"));
                for(File page:pages){
                    Pix pix=ReadFile.readFile(page);if(pix==null)throw new IOException(t("无法解码页面","Cannot decode page"));
                    try{if(!api.addPageToDocument(pix,page.getAbsolutePath(),pdf))throw new IOException(t("识别页面失败","Page recognition failed"));}
                    finally{pix.recycle();}
                }
                if(!api.endDocument(pdf))throw new IOException(t("文档写入失败","Could not write the document"));
            }finally{pdf.recycle();}
            Files.copy(dest.toPath(),out);
        }finally{api.recycle();dest.delete();}
    }
}
