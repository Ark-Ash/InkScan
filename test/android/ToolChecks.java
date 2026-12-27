package ink.scan;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.inspector.WindowInspector;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Integration checks on a disposable emulator, using the installed, signed APK. */
public final class ToolChecks extends Instrumentation {
    Main a;
    Book paper, pair;
    String group;
    final StringBuilder log=new StringBuilder();
    @Override public void onCreate(Bundle b){super.onCreate(b);group=b.getString("group","all");start();}
    void pass(String label){log.append(label).append("\n");android.util.Log.i("ToolChecks",label);}
    static void check(boolean x,String s){if(!x)throw new AssertionError(s);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    View find(View v,String s){
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(s.startsWith("#")&&(s.substring(1).equals(v.getContentDescription())||s.substring(1).equals(v.getClass().getSimpleName())))return v;
        if(s.equals("#edit")&&v instanceof EditText)return v;
        if(v instanceof TextView&&(!(s.equals("Scan")||s.equals("Done"))||((TextView)v).getText().toString().equals(s))&&v.getId()!=android.R.id.title&&!"alertTitle".equals(v.getId()>0&&v.getId()<0x02000000?v.getResources().getResourceEntryName(v.getId()):"")&&((TextView)v).getText().toString().startsWith(s))return v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                View x=find(g.getChildAt(i),s);if(x!=null)return x;
            }
        }
        return null;
    }
    View root(){
        List<View> w=WindowInspector.getGlobalWindowViews();
        for(int i=w.size()-1;i>=0;i--)if(w.get(i).hasWindowFocus())return w.get(i);
        return w.get(w.size()-1);
    }
    void until(BooleanSupplier test,String label){
        long end=SystemClock.uptimeMillis()+20000;boolean[] ok={false};
        do{
            runOnMainSync(()->ok[0]=test.getAsBoolean());
            if(ok[0])return;
            SystemClock.sleep(80);
        }while(SystemClock.uptimeMillis()<end);
        throw new AssertionError("Timed out "+label);
    }
    void visible(String s){until(()->root().hasWindowFocus()&&find(root(),s)!=null,s);}
    void hit(String s){
        visible(s);
        ui(()->{
            View v=find(root(),s);
            while(v!=null){
                if(v.isClickable()){v.performClick();return;}
                if(v.getParent() instanceof ListView){
                    ListView l=(ListView)v.getParent();int i=l.getPositionForView(v);
                    l.performItemClick(v,i,l.getItemIdAtPosition(i));return;
                }
                v=v.getParent() instanceof View?(View)v.getParent():null;
            }
            throw new AssertionError("No click "+s);
        });
    }
    String input(){
        String[] s={""};
        until(()->{
            View w=root();View v=find(w,"#edit");
            if(v==null||!w.hasWindowFocus())return false;
            s[0]=((EditText)v).getText().toString();return true;
        },"editor contents");return s[0];
    }
    void type(String s){visible("#edit");ui(()->((EditText)find(root(),"#edit")).setText(s));}
    void idle(){until(()->!a.busy,"worker");waitForIdleSync();}
    void startTool(Book book,int index,String label){
        ui(()->{a.show(book,index);a.tools();});
        hit(label);
    }
    Bitmap sample(String name){
        Bitmap b=Bitmap.createBitmap(1200,850,Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE); Canvas c=new Canvas(b);Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(55);
        c.drawText(name,65,100,p);
        String[] text={"ITEM","PAPER","TOOLS","TOTAL","TAX"};String[] nums={"PRICE","120","240","360","30"};
        for(int i=0;i<5;i++){c.drawText(text[i],65,230+100*i,p);c.drawText(nums[i],660,230+100*i,p);}
        c.drawText("x + 2 = 10",65,760,p);
        p.setColor(0xffcb1616);c.drawRect(990,350,1100,450,p);
        return b;
    }
    Book book(String name,Bitmap... images)throws Exception{
        Book b=Book.fresh(a);b.meta.setProperty("name",name);
        for(Bitmap x:images){b.add(x,null,0,null);x.recycle();}
        return b;
    }
    void recognize(int k)throws Exception{
        startTool(paper,0,Main.ai()[k]);
        visible("On device"); hit("On device");idle();String s=input();
        pass("OCR "+k+" "+s.substring(0,Math.min(140,s.length())));
        check(s.contains("360")||k==1||k==7,"OCR result");
        if(k==4)check(s.contains("\t"),"Excel columns");
        if(k==1)check(s.contains("=10"),"math output");
        if(k==7)check(s.length()<75&&s.length()>0,"summary");
        if(k==2){
            ActivityMonitor share=addMonitor(new IntentFilter(Intent.ACTION_CHOOSER),new ActivityResult(Activity.RESULT_CANCELED,null),true);
            hit("Choose a translation app");
            if(share.getHits()==0)hit("Share text");
            check(share.getHits()==1,"translation chooser");removeMonitor(share);pass("Translation text handoff");
        }
        if(k==3||k==4){
            if(s.contains("|_|")){
                hit("Clean line fragments");check(!input().contains("|_|"),"line fragment left");
                hit("Undo cleanup");check(input().equals(s),"cleanup undo");
                hit("Clean line fragments");pass("Table line cleanup + undo "+k);
            }
            office(k);
        }
        if(k==4){
            type("A1");ui(()->((EditText)find(root(),"#edit")).setSelection(1));hit("Insert column break");
            check(input().equals("A\t1"),"manual tab");pass("Insert Excel column");
        }
        hit("Close");
    }
    void output(Book src,int pages,String label){
        idle();
        check(a.current!=null&&!a.current.dir.equals(src.dir),label+" missing output");
        Book fresh=new Book(a.current.dir);
        check(fresh.ids.size()==pages,label+" page count");
        for(File f:fresh.pages()){
            Bitmap bmp=BitmapFactory.decodeFile(f.getPath());
            check(bmp!=null&&bmp.getWidth()>0&&bmp.getHeight()>0,label+" unreadable");
            bmp.recycle();
        }
        pass(label+" "+pages+" page(s)");
    }
    void layout()throws Exception{
        startTool(pair,0,"ID layout");hit("Create");output(pair,1,"ID layout");
        startTool(pair,0,"Split book");hit("Create");output(pair,4,"Split book");
        startTool(pair,0,"Stack pages");hit("Create");output(pair,1,"Stack pages");
        startTool(pair,0,"Compress");hit("Small file");output(pair,2,"Compress");
        check(a.page().length()<=pair.pages().get(0).length(),"compression");
        startTool(pair,0,"Enhance all");hit("Notes");output(pair,2,"Enhance all");
        startTool(pair,0,"Split file");hit("Save a page range");type("2-2");hit("OK");output(pair,1,"Split file");
        paper.save();startTool(pair,0,"Merge");hit("Test");output(pair,3,"Merge");
        startTool(paper,0,"Rescan");hit("Pencil");hit("Make copy");output(paper,1,"Rescan");
        Bitmap curved=Bitmap.createBitmap(720,960,Bitmap.Config.ARGB_8888);curved.eraseColor(-1);
        for(int x=32;x<688;x++)for(int y=80;y<=880;y+=40){
            double u=x/360.0-1;
            curved.setPixel(x,y+(int)Math.round(24*(1-u*u)),0xffbbbbbb);
        }
        Book c=book("Curved",curved);
        startTool(c,0,"Flatten");hit("Flatten");output(c,1,"Flatten");
        Bitmap notes=Bitmap.createBitmap(720,1600,Bitmap.Config.ARGB_8888);notes.eraseColor(-1);
        Random rnd=new Random(7);
        for(int y=20;y<1580;y+=28)for(int x=30;x<660;x+=19)
            for(int i=0;i<8;i++){
                int sx=x+rnd.nextInt(13),sy=y-rnd.nextInt(15);
                for(int xx=0;xx<3;xx++)for(int yy=0;yy<4;yy++)notes.setPixel(sx+xx,sy+yy,0xff263147);
            }
        Book overlap=book("Overlapping",Bitmap.createBitmap(notes,0,0,720,960),Bitmap.createBitmap(notes,0,640,720,960));
        notes.recycle();
        startTool(overlap,0,"Stitch");hit("Stitch pages");output(overlap,1,"Stitch");
        startTool(pair,1,"ID photo");hit("25 × 35");hit("Create");output(pair,1,"ID photo");
        int[] wh=Imaging.jpegSize(a.page());check(wh[0]==295&&wh[1]==413,"ID size");
    }
    void qr(){
        startTool(paper,0,"QR code");hit("Create QR");type("InkScan-test-2026");hit("Create");output(paper,1,"QR create");
        ui(a::tools);hit("QR code");hit("Read QR");idle();visible("InkScan-test-2026");hit("Close");pass("QR decode");
    }
    void pdf()throws Exception{
        File file=new File(a.getCacheDir(),"test.pdf");
        for(boolean searchable:new boolean[]{false,true}){
            if(searchable&&!Offline.available(a))continue;
            try(FileOutputStream out=new FileOutputStream(file)){
                if(searchable)Offline.searchable(a,pair.pages(),out);else Imaging.pdf(pair.pages(),out);
            }
            Book reopened=Book.fresh(a);reopened.ingest(a,Uri.fromFile(file),0,false);
            check(reopened.ids.size()==2,"PDF count");
            pass("PDF searchable="+searchable+" reimport");
        }
    }
    Uri destination(String ext,String mime){
        ContentValues values=new ContentValues();
        values.put("_display_name","InkQA-"+System.nanoTime()+"."+ext);
        values.put("mime_type",mime);
        return a.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
    }
    ActivityMonitor picker(String action,Uri uri)throws Exception{
        IntentFilter f=new IntentFilter(action);
        f.addCategory(Intent.CATEGORY_OPENABLE);f.addDataType("*/*");
        return addMonitor(f,new ActivityResult(Activity.RESULT_OK,new Intent().setData(uri)),true);
    }
    byte[] bytes(Uri uri)throws Exception{
        try(InputStream in=a.getContentResolver().openInputStream(uri)){return Cloud.read(in,8000000);}
    }
    void awaitBytes(Uri uri,int n)throws Exception{
        for(int i=0;i<150;i++){
            try{if(bytes(uri).length>n){SystemClock.sleep(150);return;}}catch(FileNotFoundException pending){}
            SystemClock.sleep(100);
        }
        throw new AssertionError("Empty output "+uri);
    }
    void office(int task)throws Exception{
        boolean excel=task==4;
        Uri uri=destination(excel?"xlsx":"docx","application/octet-stream");
        ActivityMonitor monitor=picker(Intent.ACTION_CREATE_DOCUMENT,uri);
        hit("Save as");hit(excel?"Excel (":"Word (");
        awaitBytes(uri,256);removeMonitor(monitor);
        String path=excel?"xl/worksheets/sheet1.xml":"word/document.xml";
        boolean ok=false;
        try(java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(new ByteArrayInputStream(bytes(uri)))){
            for(java.util.zip.ZipEntry e;(e=zip.getNextEntry())!=null;)if(path.equals(e.getName())){
                String xml=new String(Cloud.read(zip,1000000),"UTF-8");
                ok=xml.contains("360")&&xml.contains("PAPER")&&(!excel||xml.matches("(?s).*r=\"B\\d+\"[^>]*><is><t[^>]*>360<.*"));
            }
        }
        check(ok,path);pass("Verified "+path);
    }
    void ioChecks()throws Exception{
        Uri jpeg=destination("jpg","image/jpeg");
        try(OutputStream out=a.getContentResolver().openOutputStream(jpeg)){java.nio.file.Files.copy(paper.pages().get(0).toPath(),out);}
        ActivityMonitor input=picker(Intent.ACTION_OPEN_DOCUMENT,jpeg);
        ui(()->{a.home();a.tools();});hit("Import");hit("Keep full");
        until(()->a.current!=null&&a.current.ids.size()==1,"Image import");idle();removeMonitor(input);pass("Import");
        Uri pdf=destination("pdf","application/pdf");
        ActivityMonitor save=picker(Intent.ACTION_CREATE_DOCUMENT,pdf);
        startTool(pair,0,"PDF");if(Offline.available(a))hit("High-quality");
        awaitBytes(pdf,500);idle();removeMonitor(save);
        Book opened=Book.fresh(a);opened.ingest(a,pdf,0,false);
        check(opened.ids.size()==2,"Export PDF");pass("Export PDF + reimport via content URI");
        startTool(paper,0,"Signature");hit("Create signature");visible("Save PNG");
        ui(()->stroke(find(root(),"#Signature canvas"),.18f,.65f,.65f,.35f));
        Uri png=destination("png","image/png");
        save=picker(Intent.ACTION_CREATE_DOCUMENT,png);hit("Save PNG");awaitBytes(png,80);removeMonitor(save);
        byte[] data=bytes(png);Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length);
        check(b!=null&&b.hasAlpha(),"transparent PNG");
        int ink=0,blank=0;
        for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++){
            if(Color.alpha(b.getPixel(x,y))==0)blank++;else ink++;
        }
        b.recycle();check(ink>0&&blank>0,"signature PNG blank");
        pass("Signed PNG with ink and alpha");hit("#Close");
    }
    void stroke(View v,float x,float y,float u,float z){
        long t=SystemClock.uptimeMillis();
        for(int i=0;i<=10;i++){
            MotionEvent m=MotionEvent.obtain(t,t+i*12,i==0?0:i==10?1:2,(x+(u-x)*i/10)*v.getWidth(),(y+(z-y)*i/10)*v.getHeight(),0);
            v.dispatchTouchEvent(m);m.recycle();
        }
    }
    void camera()throws Exception{
        ActivityMonitor monitor=addMonitor(Capture.class.getName(),null,false);
        ui(()->{a.home();a.tools();});hit("Scan");
        Capture c=(Capture)waitForMonitorWithTimeout(monitor,8000);
        check(c!=null,"Capture unavailable");
        until(()->c.camera!=null&&!c.shooting&&c.active,"camera ready");
        ui(()->c.smart=false);SystemClock.sleep(600);
        hit("#Capture");
        until(()->c.review.visible()&&!c.busy&&!c.shooting,"scan preview");
        hit("Done");
        until(()->a.current!=null&&a.current.ids.size()==1&&a.hasWindowFocus(),"saved camera image");
        check(a.page().length()>1000,"camera image");pass("Camera preview and save");
    }
    void edits()throws Exception{
        for(String name:new String[]{"Cover","Crop","Signature","Watermark","No color","Sharpen","Eraser","Blank test"}){
            Book src=book("Edit-"+name,sample("ORIGINAL"));
            File file=src.pages().get(0);byte[] before=java.nio.file.Files.readAllBytes(file.toPath());
            ActivityMonitor monitor=addMonitor(Edit.class.getName(),null,false);
            startTool(src,0,name.equals("Cover")?"Eraser":name);
            if(name.equals("Signature"))hit("Sign a document");
            if(name.equals("Blank test")){hit("On device");hit("Remove colored");}
            Edit e=(Edit)waitForMonitorWithTimeout(monitor,6000);
            check(e!=null,"Open "+name);
            if(name.equals("Watermark")){type("INKSCAN QA");hit("Apply");}
            until(()->find(root(),"Save")!=null&&find(root(),"Save").getAlpha()==1f,"editor ready");
            SystemClock.sleep(160);
            if(name.equals("Cover"))hit("Cover");
            if(name.equals("Signature")||name.equals("Cover")||name.equals("Eraser")||name.equals("Crop")){
                ui(()->{
                    View v=find(root(),"#Board");float w=(v.getWidth()-2*a.dp(21))/(float)v.getWidth();
                    float h=w*v.getWidth()*850/(1200*v.getHeight());
                    if(name.equals("Crop")){stroke(v,.5f-w/2,.5f-h/2,.5f-w*.4f,.5f-h*.4f);stroke(v,.5f+w/2,.5f+h/2,.5f+w*.4f,.5f+h*.4f);}
                    else if(name.equals("Eraser")||name.equals("Cover"))stroke(v,.5f+w*.30f,.5f-h*.13f,.5f+w*.46f,.5f+h*.08f);
                    else stroke(v,.28f,.44f,.73f,.6f);
                });
            }
            if(name.equals("Cover")){
                hit("Undo");
                ui(()->stroke(find(root(),"#Board"),.3f,.4f,.7f,.6f));
            }
            hit("Save");until(()->a.hasWindowFocus()&&e.isFinishing(),"editor save "+name);
            File after=a.page();
            check(!Arrays.equals(before,java.nio.file.Files.readAllBytes(after.toPath())),name+" unchanged");
            Bitmap bmp=BitmapFactory.decodeFile(after.getPath());
            if(name.equals("Cover"))check(Color.red(bmp.getPixel(600,425))<30&&Color.red(bmp.getPixel(1030,390))>140&&Color.green(bmp.getPixel(1030,390))<70,"cover + undo");
            if(name.equals("Crop"))check(bmp.getWidth()<1200||bmp.getHeight()<850,"no crop");
            if(name.equals("No color")||name.equals("Eraser")||name.equals("Blank test"))
                check(Color.green(bmp.getPixel(1030,390))>180,"red not removed "+name);
            if(name.equals("Blank test"))check(Arrays.equals(before,java.nio.file.Files.readAllBytes(file.toPath())),"overwrote exam");
            bmp.recycle();pass("Saved edit "+name);
        }
    }
    static volatile int mockTask,hits,status=200;
    // A fixture bound to the test process only, never installed in the shipping APK.
    static class MockVision extends javax.net.ssl.HttpsURLConnection {
        final ByteArrayOutputStream request=new ByteArrayOutputStream();
        MockVision(java.net.URL u){super(u);}
        public void connect(){}
        public boolean usingProxy(){return false;}
        public void disconnect(){}
        public String getCipherSuite(){return "test";}
        public java.security.cert.Certificate[] getLocalCertificates(){return null;}
        public java.security.cert.Certificate[] getServerCertificates(){return null;}
        public OutputStream getOutputStream(){return request;}
        public int getResponseCode()throws IOException{
            try{
                if(!getURL().toString().equals("https://inkscan.invalid/v1/chat/completions")||
                        !"Bearer qa-only".equals(getRequestProperty("Authorization")))throw new IOException("route");
                org.json.JSONObject body=new org.json.JSONObject(request.toString("UTF-8"));
                org.json.JSONArray parts=body.getJSONArray("messages").getJSONObject(0).getJSONArray("content");
                if(!"vision-test".equals(body.getString("model"))||
                    !parts.getJSONObject(0).getString("text").endsWith(Cloud.tasks()[mockTask]))throw new IOException("prompt");
                String encoded=parts.getJSONObject(1).getJSONObject("image_url").getString("url").split(",",2)[1];
                byte[] jpeg=android.util.Base64.decode(encoded,0);
                Bitmap image=BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
                if(image==null||image.getWidth()!=1200)throw new IOException("jpeg");
                image.recycle();hits++;return status;
            }catch(Exception ex){throw new IOException(ex);}
        }
        public InputStream getInputStream()throws IOException{
            String response=mockTask==4?"| Name | Cost |\\n|---|---|\\n| Pen | 20 |":"Fixture "+mockTask;
            return new ByteArrayInputStream(("{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\""+response+"\"}]}}]}").getBytes("UTF-8"));
        }
    }
    void fields(View v,List<EditText> fields){
        if(v instanceof EditText)fields.add((EditText)v);
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)fields(g.getChildAt(i),fields);
        }
    }
    void cloud()throws Exception{
        java.net.URL.setURLStreamHandlerFactory(protocol->!"https".equals(protocol)?null:new java.net.URLStreamHandler(){
            @Override protected java.net.URLConnection openConnection(java.net.URL url)throws IOException{
                if(!"inkscan.invalid".equals(url.getHost()))throw new IOException("test endpoint only");
                return new MockVision(url);
            }
        });
        a.getSharedPreferences("ink.scan.vision",0).edit().clear().commit();
        ui(()->Cloud.settings(a));visible("#edit");
        ui(()->{
            List<EditText> edits=new ArrayList<>();fields(root(),edits);
            edits.get(0).setText("https://inkscan.invalid/v1");edits.get(1).setText("vision-test");edits.get(2).setText("qa-only");
        });
        hit("Save");check(Cloud.ready(a),"settings save");
        ui(()->Cloud.ask(a,paper.pages().get(0),0));hit("Cancel");
        check(hits==0,"request before consent");
        for(int task=0;task<9;task++){
            mockTask=task;
            startTool(paper,0,Main.ai()[task]);
            if(Offline.available(a)||task==8)hit("Cloud AI");
            hit("Upload page");
            until(()->find(root(),"#edit")!=null||find(root(),"Settings")!=null,"mock reply");
            check(hits==task+1,"request "+task);
            String got=input();
            check(got.equals(task==4?"Name\tCost\nPen\t20":"Fixture "+task),"mock content "+got);
            hit("Close");pass("Mock vision "+Main.ai()[task]);
        }
        for(int code:new int[]{401,429,500}){
            status=code;ui(()->Cloud.ask(a,paper.pages().get(0),8));hit("Upload page");visible("Settings");hit("Close");
        }
        pass("Mock errors 401,429,500 / cancel");
        a.getSharedPreferences("ink.scan.vision",0).edit().clear().commit();
    }
    void routes()throws Exception{
        Bitmap second=sample("PAGE B");
        new Canvas(second).drawColor(0xff3065ab);
        Book colored=book("Choose-page",sample("PAGE A"),second);
        ui(()->{a.home();a.tools();});hit("ID photo");hit("Choose-page");hit("Page 2");hit("25 × 35");hit("Create");
        output(colored,1,"Pick second page");
        Bitmap photo=BitmapFactory.decodeFile(a.page().getPath());
        check(Color.red(photo.getPixel(100,150))<100,"ID photo used wrong page");photo.recycle();
        Book side=book("Other side",sample("ID SIDE"));
        startTool(paper,0,"ID layout");hit("Other side");hit("Create");output(paper,1,"ID from two books");
        check(new Book(side.dir).ids.size()==1&&new Book(paper.dir).ids.size()==1,"changed source book");
        startTool(colored,0,"Split file");hit("Create a document");hit("Split");idle();
        int n=0;for(Book b:a.library)if(b.get("name").startsWith("Choose-page · 00")&&b.ids.size()==1)n++;
        check(n>=2,"split individual pages");pass("Split into separate books");
        if(Offline.available(a)){
            Bitmap questions=Bitmap.createBitmap(1350,560,Bitmap.Config.ARGB_8888);questions.eraseColor(-1);
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setTextSize(62);
            Canvas c=new Canvas(questions);
            c.drawText("1. What is the capital of France?",60,130,p);c.drawText("2. What is the capital of Spain?",60,260,p);
            Book exam=book("Exam",questions);
            startTool(exam,0,"Mistakes");hit("On device");idle();
            hit("2.");hit("Collect");String s=input();
            check(s.contains("Spain")&&!s.contains("France"),"wrong question");hit("Close");pass("Mistakes, selected question only");
            Lang.configure(false,false);
            Bitmap zh=Bitmap.createBitmap(1500,600,Bitmap.Config.ARGB_8888);zh.eraseColor(-1);
            Canvas page=new Canvas(zh);p.setTextSize(80);
            page.drawText("发票号码 12345678",100,150,p);page.drawText("金额合计 360.00",100,300,p);
            Book chinese=book("中文",zh);
            startTool(chinese,0,"发票识别");hit("本机");idle();String fields=input();
            check(fields.contains("360")&&fields.contains("12345678"),"Chinese invoice");hit("关闭");
            pass("Chinese invoice "+fields);
            Lang.configure(true,true);
        }else{
            startTool(paper,0,"Word");visible("Set up");hit("Cancel");pass("Lite no OCR / cancel setup");
        }
    }
    @Override public void onStart(){
        Bundle b=new Bundle();int code=-1;
        try{
            check(Build.HARDWARE.contains("ranchu")||Build.HARDWARE.contains("goldfish"),"Use disposable emulator");
            a=(Main)startActivitySync(new Intent(getTargetContext(),Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            SharedPreferences service=a.getSharedPreferences("ink.scan.vision",0);
            check(service.getString("address","").isEmpty()||service.getString("address","").startsWith("https://inkscan.invalid/"),"Use a clean disposable emulator");
            service.edit().clear().commit();
            Lang.configure(true,true);
            paper=book("Test",sample("INKSCAN TEST"));
            pair=book("Pair",sample("PAGE ONE"),sample("PAGE TWO"));
            pass("Started "+Build.VERSION.SDK_INT+" OCR="+Offline.available(a));
            if(group.equals("all")||group.equals("io"))ioChecks();
            if(group.equals("all")||group.equals("edits"))edits();
            if(group.equals("all")||group.equals("camera"))camera();
            if(group.equals("all")||group.equals("layout"))layout();
            if(group.equals("all")||group.equals("qr"))qr();
            if(group.equals("all")||group.equals("pdf"))pdf();
            if(Offline.available(a)&&(group.equals("all")||group.equals("ocr"))){
                recognize(0);recognize(3);recognize(4);recognize(5);recognize(1);recognize(7);recognize(2);
            }
            if(group.equals("all")||group.equals("routes"))routes();
            if(group.equals("all")||group.equals("cloud"))cloud();
        }catch(Throwable e){code=0;pass(android.util.Log.getStackTraceString(e));}
        b.putString("report",log.toString());finish(code,b);
    }
}
