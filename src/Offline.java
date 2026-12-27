package ink.scan;
import static ink.scan.Lang.t;

import com.googlecode.leptonica.android.Pix;
import com.googlecode.leptonica.android.ReadFile;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.googlecode.tesseract.android.TessPdfRenderer;
import com.googlecode.tesseract.android.ResultIterator;
import android.app.AlertDialog;
import android.graphics.Rect;
import static com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_WORD;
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
    static String method(int task){
        switch(task){
            case 1:return t("提取印刷公式行 · 纯文本","Printed equations · Plain text");
            case 2:return t("识别原文后交给翻译应用","Read text for a translation app");
            case 4:return t("按位置分列 · 适合简单表格","Detect columns in simple tables");
            case 5:return t("提取票据金额、日期等原文行","Find receipt amounts, dates and fields");
            case 6:return t("按题号分组后手动勾选","Group questions and pick mistakes");
            case 7:return t("按关键词摘取原文重点句","Extract key sentences");
            case 8:return t("副本去彩笔及手动擦除","Clean a copy and erase by hand");
            default:return t("印刷体 · ","Printed text · ")+Lang.ocrLabel();
        }
    }
    static void choose(Main a,File page,int task){
        boolean local=task==8||available(a);
        String online=Cloud.ready(a)?t("云端 AI · 发送前确认","Cloud AI · Confirm before sending"):t("设置云端 AI · 需个人密钥","Set up cloud AI · Key required");
        if(!local&&Cloud.ready(a)){Cloud.ask(a,page,task);return;}
        if(!local){
            new AlertDialog.Builder(a).setTitle(Cloud.titles()[task])
                    .setMessage(t("精简版不含本机文字识别。可覆盖安装同签名标准版，或配置自己的视觉模型服务。","Lite omits OCR. Install Standard with the same signature for on-device recognition or connect your vision service."))
                    .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("配置服务","Set up"),(d,w)->Cloud.ask(a,page,task)).show();
            return;
        }
        String offline=t("本机 · ","On device · ")+method(task);
        a.choose(Cloud.titles()[task],new String[]{offline,online},choice->{
            if(choice==1)Cloud.ask(a,page,task);
            else if(task==8)exam(a,page);
            else read(a,page,task);
        });
    }
    private static void exam(Main a,File page){
        Book out=Book.fresh(a);
        out.meta.setProperty("name",a.current.get("name")+t(" · 练习卷"," · Practice copy"));
        a.choose(t("另存副本后框选擦除答案","Erase answers on a separate copy"),
            new String[]{t("先去彩笔 · 也会去除彩色印刷","Remove colored ink first · Includes color print"),
                    t("保留原色 · 手动框选擦除","Keep colors · Erase manually")},i->
            a.work(t("正在制作练习卷…","Preparing practice copy…"),()->{
                android.graphics.Bitmap b=Imaging.readScan(page);
                try{out.add(b,null,i==0?5:0,page);}finally{b.recycle();}
            },()->{a.show(out);a.edit(0,6);}));
    }
    private static String table(TessBaseAPI api){
        List<Recognition.Word> words=new ArrayList<>();
        ResultIterator it=api.getResultIterator();
        if(it==null)return "";
        try{
            it.begin();
            do{
                String value=it.getUTF8Text(RIL_WORD);
                if(value==null||value.trim().isEmpty())continue;
                Rect r=it.getBoundingRect(RIL_WORD);
                if(r!=null&&!r.isEmpty())words.add(new Recognition.Word(value.trim(),r.left,r.top,r.right,r.bottom));
            }while(it.next(RIL_WORD));
        }finally{it.delete();}
        return Recognition.table(words);
    }
    static String extract(Main a,File f,int task)throws IOException{
        TessBaseAPI api=init(a);
        try{
            api.setImage(f);String s=api.getUTF8Text();
            if(s==null||s.trim().isEmpty())throw new IOException(t("未找到印刷体文字，请检查页面清晰度","No printed text found. Check focus and lighting."));
            switch(task){
                case 1:return Recognition.math(s);
                case 4:return table(api);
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
                        .setMessage(t("可查看整页印刷文字，或用云端识别复杂版面。","Review all printed text or use cloud AI for complex layouts."))
                        .setNegativeButton(t("取消","Cancel"),null)
                        .setNeutralButton(t("云端识别","Cloud AI"),(d,i)->Cloud.ask(a,f,task))
                        .setPositiveButton(t("整页文字","Full text"),(d,i)->read(a,f,0)).show();
            }else if(task==6)mistakes(a,Recognition.questions(s));
            else Cloud.editor(a,task,s,method(task));
        });
    }
    private static void mistakes(Main a,String[] questions){
        boolean[] chosen=new boolean[questions.length];
        AlertDialog dlg=new AlertDialog.Builder(a).setTitle(t("勾选错题 · 保留原文","Pick missed questions"))
                .setMultiChoiceItems(questions,chosen,(d,i,on)->chosen[i]=on)
                .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("整理","Collect"),null).show();
        dlg.getButton(-1).setOnClickListener(v->{
            List<String> selected=new ArrayList<>();
            for(int i=0;i<chosen.length;i++)if(chosen[i])selected.add(questions[i]);
            if(selected.isEmpty()){a.toast(t("请至少勾选一道题","Choose at least one question"));return;}
            dlg.dismiss();Cloud.editor(a,6,String.join("\n\n",selected));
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
