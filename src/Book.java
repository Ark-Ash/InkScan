package ink.scan;
import static ink.scan.Lang.t;
import android.graphics.*;
import android.content.*;
import android.net.Uri;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;

class Book {
    final File dir;
    final Properties meta=new Properties();
    final ArrayList<String> ids=new ArrayList<>();
    Book(File dir){
        this.dir=dir;
        try(InputStream in=new FileInputStream(new File(dir,"meta"))){meta.load(in);}catch(IOException ignored){}
        if(get("name").isEmpty())meta.setProperty("name",new SimpleDateFormat(Lang.datePattern(),Lang.locale()).format(new Date(dir.exists()?dir.lastModified():System.currentTimeMillis())));
        String order=get("order");if(!order.isEmpty())for(String s:order.split(","))if(page(s).exists())ids.add(s);
    }
    static Book fresh(Context c){
        Book b=new Book(new File(c.getFilesDir(),UUID.randomUUID().toString()));
        b.meta.setProperty("name",new SimpleDateFormat(Lang.datePattern(),Lang.locale()).format(new Date()));return b;
    }
    String get(String name){return meta.getProperty(name,"");}
    boolean yes(String name){return "1".equals(get(name));}
    void save() throws IOException {
        dir.mkdirs();meta.setProperty("order",String.join(",",ids));File tmp=new File(dir,"tmp");
        try(OutputStream o=new FileOutputStream(tmp)){meta.store(o,null);}
        Files.move(tmp.toPath(),new File(dir,"meta").toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    File page(String id){return new File(dir,id+".jpg");}
    File original(String id){return new File(dir,id+".src");}
    List<File> pages(){List<File> out=new ArrayList<>();for(String s:ids)out.add(page(s));return out;}
    static void jpeg(Bitmap b,File file)throws IOException{
        File tmp=new File(file.getPath()+".tmp");
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))){if(!b.compress(Bitmap.CompressFormat.JPEG,Imaging.SCAN_JPEG,out))throw new IOException(t("图片编码失败","Could not encode the image"));}
        Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    static float[] find(Bitmap b){return find(b,null);}
    static float[] find(Bitmap b,float[] preview){
        float k=Math.min(1,1240f/Math.max(b.getWidth(),b.getHeight()));
        int w=Math.max(1,Math.round(b.getWidth()*k)),h=Math.max(1,Math.round(b.getHeight()*k));
        if(w<32||h<32)return null;
        Bitmap small=Bitmap.createScaledBitmap(b,w,h,true);
        int[] p=new int[w*h];small.getPixels(p,0,w,0,0,w,h);if(small!=b)small.recycle();
        byte[] y=new byte[p.length];for(int i=0;i<p.length;i++)y[i]=(byte)((77*Color.red(p[i])+150*Color.green(p[i])+29*Color.blue(p[i]))>>8);
        return Vision.detectStill(y,w,h,preview);
    }
    float[] quad(String id){
        String s=get("q"+id);if(s.isEmpty())return null;
        String[] fields=s.split(",");float[] q=new float[8];for(int i=0;i<8;i++)q[i]=Float.parseFloat(fields[i]);return q;
    }
    void add(Bitmap b,float[] q,int mode,File raw)throws IOException{add(b,q,mode,raw,-1);}
    // A copy should retain the JPEG bytes, but never expose a pre-redaction source.
    void copyPage(File source)throws IOException{
        dir.mkdirs();String id=UUID.randomUUID().toString();
        try{
            Files.copy(source.toPath(),page(id).toPath());
            Files.copy(source.toPath(),original(id).toPath());
            ids.add(id);
            save();
        }catch(IOException ex){
            ids.remove(id);page(id).delete();original(id).delete();throw ex;
        }
    }
    void forgetReplacement(){
        String old=get("oldId");
        if(!old.isEmpty()&&!ids.contains(old)){page(old).delete();original(old).delete();meta.remove("q"+old);}
        meta.remove("newId");meta.remove("oldId");
    }
    void undoReplacement()throws IOException{
        String old=get("oldId"),recent=get("newId");int index=ids.indexOf(recent);
        if(index<0||!page(old).exists()||!original(old).exists())throw new IOException();
        String recentQuad=get("q"+recent);meta.remove("q"+recent);
        ids.set(index,old);meta.remove("newId");meta.remove("oldId");
        try{save();}catch(IOException ex){
            if(!recentQuad.isEmpty())meta.setProperty("q"+recent,recentQuad);
            ids.set(index,recent);meta.setProperty("oldId",old);meta.setProperty("newId",recent);throw ex;
        }
        page(recent).delete();original(recent).delete();
    }
    void add(Bitmap b,float[] q,int mode,File raw,int replace)throws IOException{
        add(b,q,mode,raw,replace,null);
    }
    void addScan(Bitmap b,ScanPlan plan,File raw,int replace)throws IOException{
        PageFit.Map geometry=Imaging.mapping(plan,b.getWidth(),b.getHeight());
        float[] q=plan.output(geometry.sourceBox());
        add(b,ScanPlan.valid(q)?q:plan.frame,plan.mode,raw,replace,plan);
    }
    private void add(Bitmap b,float[] q,int mode,File raw,int replace,ScanPlan plan)throws IOException{
        dir.mkdirs();String id=UUID.randomUUID().toString();
        if(replace>=ids.size())throw new IOException(t("找不到待替换的页面","Page to replace not found"));
        String prev=get("oldId"),prevNew=get("newId"),prevQuad=get("q"+prev);
        String replaced=replace<0?null:ids.get(replace);
        boolean committed=false;
        try{
            if(raw!=null)Files.copy(raw.toPath(),original(id).toPath());else jpeg(b,original(id));
            if(q!=null){StringBuilder s=new StringBuilder();for(float v:q)s.append(v).append(',');meta.setProperty("q"+id,s.toString());}
            Bitmap result=plan==null?Imaging.render(b,q,0,mode,0,0):Imaging.renderScan(b,plan);
            try{jpeg(result,page(id));}finally{result.recycle();}
            if(replaced==null)ids.add(id);
            else{ids.set(replace,id);meta.setProperty("newId",id);meta.setProperty("oldId",replaced);}
            if(replaced!=null&&!prev.isEmpty()&&!ids.contains(prev))meta.remove("q"+prev);
            save();committed=true;
        }finally{
            if(!committed){
                if(replaced!=null){ids.set(replace,replaced);meta.setProperty("newId",prevNew);meta.setProperty("oldId",prev);}
                else ids.remove(id);
                if(!prevQuad.isEmpty())meta.setProperty("q"+prev,prevQuad);
                meta.remove("q"+id);page(id).delete();original(id).delete();
            }
        }
        if(replaced!=null&&!prev.isEmpty()&&!ids.contains(prev)){page(prev).delete();original(prev).delete();}
    }
    void ingest(Context c,Uri u,int mode,boolean crop)throws IOException{
        File tmp=File.createTempFile("input","bin",c.getCacheDir());
        try{
            try(InputStream in=c.getContentResolver().openInputStream(u)){if(in==null)throw new IOException(t("无法读取文件","Could not read the file"));Files.copy(in,tmp.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);}
            byte[] head=new byte[4];try(InputStream in=new FileInputStream(tmp)){in.read(head);}
            if(Arrays.equals(head,new byte[]{37,80,68,70})){
                try(ParcelFileDescriptor fd=ParcelFileDescriptor.open(tmp,ParcelFileDescriptor.MODE_READ_ONLY);PdfRenderer pdf=new PdfRenderer(fd)){
                    for(int i=0;i<pdf.getPageCount();i++)try(PdfRenderer.Page p=pdf.openPage(i)){
                        float k=2400f/Math.max(p.getWidth(),p.getHeight());Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(p.getWidth()*k)),Math.max(1,Math.round(p.getHeight()*k)),Bitmap.Config.ARGB_8888);
                        b.eraseColor(-1);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT);add(b,null,mode,null);b.recycle();
                    }
                }
            }else{
                Bitmap b=Imaging.readScan(tmp);
                try{
                    if(crop)addScan(b,Imaging.align(b,ScanPlan.automatic(find(b),mode)),tmp,-1);
                    else add(b,null,mode,tmp);
                }finally{b.recycle();}
            }
        }finally{tmp.delete();}
    }
}
