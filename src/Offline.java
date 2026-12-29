package ink.scan;
import static ink.scan.Lang.t;

import com.googlecode.leptonica.android.Pix;
import com.googlecode.leptonica.android.ReadFile;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.googlecode.tesseract.android.TessPdfRenderer;
import com.googlecode.tesseract.android.ResultIterator;
import android.app.AlertDialog;
import android.graphics.Rect;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import static com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
import static com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_WORD;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

final class Offline {
    static boolean available(android.content.Context a){
        try{return Arrays.asList(a.getAssets().list("")).contains("eng.traineddata");}
        catch(IOException e){return false;}
    }
    static TessBaseAPI init(Main a)throws IOException{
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
    static String method(int task){
        switch(task){
            case 1:return t("整页试读手写短公式","Find short equations on the page");
            case 4:return t("校正行倾斜后分列 · 请核对跨行内容","Correct row tilt and group columns · Check wrapped text");
            case 5:return t("提取票据金额、日期等原文行","Find receipt amounts, dates and fields");
            case 6:return t("按题号分组后手动勾选","Group questions and pick mistakes");
            case 7:return t("按关键词摘取原文重点句","Extract key sentences");
            case 8:return t("预览去手写效果，框选修补后另存副本","Preview ink removal, touch up and save a copy");
            default:return t("印刷体 · ","Printed text · ")+Lang.ocrLabel();
        }
    }
    static void choose(Main a,File page,int task){
        if(!LocalTool.supported(task,available(a)))return;
        if(task==1&&Deep.available()){
            ChoiceSheet.show(a,LocalTool.MATH.label(),new ChoiceSheet.Item[]{
                new ChoiceSheet.Item(R.drawable.i_scan_text,t("整页试读","Scan full page"),
                        t("查找页面中的手写短公式","Find short handwritten equations")),
                new ChoiceSheet.Item(R.drawable.i_sigma,t("框选单条公式","Select one formula"),
                        t("在本机转为 LaTeX","Convert to LaTeX on this device"))
            },-1,i->{if(i==0)LocalReview.open(a,page,task);else Deep.open(a,page);});
        }else if(task==8)InkRemoval.open(a,page);
        else if(task==1||task==6)LocalReview.open(a,page,task);
        else read(a,page,task);
    }
    // Keep layout analysis bounded. Large scans and low-memory devices
    // can always fall back to the existing file-based OCR path.
    private static final class Layout {
        int width,height;
        double[] slope;
        byte[] plane;
        static Layout read(File f,boolean table){
            Bitmap bmp=null;
            try{
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inJustDecodeBounds=true;
                BitmapFactory.decodeFile(f.getPath(),opts);
                int w=opts.outWidth,h=opts.outHeight;
                long pixels=(long)w*h;
                if(w<220||h<220||pixels>Math.min(10000000L,Runtime.getRuntime().maxMemory()/28))return null;
                opts.inJustDecodeBounds=false;
                bmp=BitmapFactory.decodeFile(f.getPath(),opts);
                if(bmp==null)return null;
                byte[] gray=new byte[w*h];int[] row=new int[w];
                for(int y=0;y<h;y++){
                    bmp.getPixels(row,0,w,0,y,w,1);
                    for(int x=0;x<w;x++){
                        int c=row[x];
                        gray[y*w+x]=(byte)(((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8);
                    }
                    if(!table&&y+1==h/3&&!Reading.photoHeader(gray,w,h))return null;
                }
                bmp.recycle();bmp=null;
                Layout result=new Layout();
                result.width=w;result.height=h;
                result.slope=Reading.slopes(gray,w,h);
                if(!table){
                    boolean tilted=false;
                    for(double s:result.slope)if(Math.abs(s)>.01)tilted=true;
                    if(!tilted)return null;
                    result.plane=Reading.align(gray,w,h,result.slope);
                }
                return result;
            }catch(RuntimeException|OutOfMemoryError unavailable){return null;}
            finally{if(bmp!=null)bmp.recycle();}
        }
    }
    private static String table(TessBaseAPI api,Layout layout){
        List<Recognition.Word> words=new ArrayList<>();
        ResultIterator it=api.getResultIterator();
        if(it==null)return "";
        try{
            it.begin();
            do{
                String value=it.getUTF8Text(RIL_WORD);
                if(value==null||value.trim().isEmpty())continue;
                Rect r=it.getBoundingRect(RIL_WORD);
                if(r!=null&&!r.isEmpty()){
                    int dy=layout==null?0:Reading.shift(layout.slope,layout.width,layout.height,r.centerX(),r.centerY());
                    words.add(new Recognition.Word(value.trim(),r.left,r.top-dy,r.right,r.bottom-dy));
                }
            }while(it.next(RIL_WORD));
        }finally{it.delete();}
        return Recognition.table(words);
    }
    private static String formulas(TessBaseAPI api,File f,String original){
        String fallback=Recognition.math(original);
        List<String> lines=new ArrayList<>();
        List<Rect> bounds=new ArrayList<>();
        ResultIterator it=api.getResultIterator();
        if(it!=null)try{
            it.begin();
            do{
                String line=it.getUTF8Text(RIL_TEXTLINE);
                if(line==null||line.trim().isEmpty())continue;
                lines.add(line.trim());
                bounds.add(it.getBoundingRect(RIL_TEXTLINE));
            }while(it.next(RIL_TEXTLINE));
        }finally{it.delete();}
        api.clear();
        // Scan JPEGs are already upright. Keep the iterator's coordinate system
        // and sample by a power of two before allocating the analysis plane.
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(f.getPath(),opts);
        int scale=1;
        while(Math.max(opts.outWidth,opts.outHeight)/scale>3200||
                (long)(opts.outWidth/scale)*(opts.outHeight/scale)>Runtime.getRuntime().maxMemory()/40)scale*=2;
        opts.inSampleSize=scale;opts.inJustDecodeBounds=false;
        try{
            Bitmap bitmap=BitmapFactory.decodeFile(f.getPath(),opts);
            if(bitmap==null)return fallback;
            int w=bitmap.getWidth(),h=bitmap.getHeight();
            byte[] gray;
            try{
                gray=new byte[w*h];int[] row=new int[w];
                for(int y=0;y<h;y++){
                    bitmap.getPixels(row,0,w,0,y,w,1);
                    for(int x=0;x<w;x++){
                        int c=row[x];
                        gray[y*w+x]=(byte)(((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8);
                    }
                }
            }finally{bitmap.recycle();}
            Formula page=new Formula(gray,w,h);
            for(int i=0;i<lines.size();i++){
                Rect r=bounds.get(i);if(r==null||r.isEmpty())continue;
                String line=lines.get(i);
                String fixed=page.repair(line,r.left/scale,r.top/scale,(r.right+scale-1)/scale,(r.bottom+scale-1)/scale);
                if(!fixed.equals(line))lines.set(i,fixed);
            }
            String result=Recognition.math(String.join("\n",lines));
            if(result.isEmpty())result=fallback;
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_RAW_LINE);
            List<String> extra=page.integrals((patch,pw,ph)->{
                api.setImage(patch,pw,ph,1,pw);
                return api.getUTF8Text();
            });
            if(!extra.isEmpty()){
                result=(result.isEmpty()?"":result+"\n\n")+String.join("\n",extra);
            }
            return result;
        }catch(RuntimeException|OutOfMemoryError unavailable){return fallback;}
    }
    static String extract(Main a,File f,int task)throws IOException{
        TessBaseAPI api=init(a);
        try{
            Layout layout=task==4||task==0||task==7?Layout.read(f,task==4):null;
            if(layout!=null&&layout.plane!=null)
                api.setImage(layout.plane,layout.width,layout.height,1,layout.width);
            else api.setImage(f);
            String s=api.getUTF8Text();
            if(layout!=null&&layout.plane!=null&&(s==null||s.trim().isEmpty())){
                api.clear();api.setImage(f);s=api.getUTF8Text();
            }
            if(task==1)return formulas(api,f,s==null?"":s);
            if(s==null||s.trim().isEmpty())throw new IOException(t("未找到印刷体文字，请检查页面清晰度","No printed text found. Check focus and lighting."));
            switch(task){
                case 4:return table(api,layout);
                case 5:return Recognition.invoice(s);
                case 7:return Recognition.summary(s);
                default:return s.trim();
            }
        }finally{api.recycle();}
    }
    static void read(Main a,File f,int task){
        String[] result={""};
        a.work(t("正在本机识别印刷体 · ","Reading printed text · ")+Lang.ocrLabel()+"…",()->result[0]=extract(a,f,task),()->{
            String s=result[0];
            if(s.isEmpty()){
                new AlertDialog.Builder(a).setTitle(t("没有找到匹配内容","No matching content"))
                        .setMessage(t("可查看整页印刷文字，或裁剪后重新识别。","Review all printed text or crop the page and try again."))
                        .setNegativeButton(t("取消","Cancel"),null)
                        .setPositiveButton(t("整页文字","Full text"),(d,i)->read(a,f,0)).show();
            }else if(task==6)mistakes(a,Recognition.questions(s),f);
            else Transcription.editor(a,task,s,method(task),f);
        });
    }
    static void mistakes(Main a,String[] questions,File f){
        boolean[] chosen=new boolean[questions.length];
        AlertDialog dlg=new AlertDialog.Builder(a).setTitle(t("勾选错题 · 保留原文","Pick missed questions"))
                .setMultiChoiceItems(questions,chosen,(d,i,on)->chosen[i]=on)
                .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("整理","Collect"),null).show();
        dlg.getButton(-1).setOnClickListener(v->{
            List<String> selected=new ArrayList<>();
            for(int i=0;i<chosen.length;i++)if(chosen[i])selected.add(questions[i]);
            if(selected.isEmpty()){a.toast(t("请至少勾选一道题","Choose at least one question"));return;}
            dlg.dismiss();Transcription.editor(a,6,String.join("\n\n",selected),method(6),f);
        });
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
