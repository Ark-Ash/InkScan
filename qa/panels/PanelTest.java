package ink.scan;
import android.app.*;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.graphics.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,application=Ink.class, qualifiers="zh-rCN-w375dp-h812dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PanelTest {
 static <T extends View> T find(View view,Class<T> type){
    if(type.isInstance(view))return type.cast(view);
    if(view instanceof ViewGroup){
      ViewGroup group=(ViewGroup)view;
      for(int i=0;i<group.getChildCount();i++){
         T r=find(group.getChildAt(i),type);if(r!=null)return r;
      }
    }
    return null;
 }
 static int exact(int size){return View.MeasureSpec.makeMeasureSpec(size,View.MeasureSpec.EXACTLY);}
 static void image(Main a,Dialog d,String name)throws Exception{
    View view=d.findViewById(android.R.id.content);
    int w=d.getWindow().getAttributes().width;
    int h=a.dp(a.getResources().getConfiguration().screenHeightDp);
    view.measure(exact(w),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST));
    int height=view.getMeasuredHeight();
    view.layout(0,0,w,height);
    ListView list=find(view,ListView.class);
    System.out.println(name+" panel="+w+"x"+height+" shown="+list.getChildCount()+" of "+list.getCount());
    assertTrue(height<h&&list.getChildCount()>0);
    for(int i=0;i<list.getChildCount();i++)assertTrue(list.getChildAt(i).getHeight()>=a.dp(48));
    int total=a.dp(a.getResources().getConfiguration().screenWidthDp);
    Bitmap b=Bitmap.createBitmap(total,h,Bitmap.Config.ARGB_8888);
    Canvas c=new Canvas(b);
    a.root.measure(exact(total),exact(h));
    a.root.layout(0,0,total,h);
    a.root.draw(c);
    c.drawColor(Color.argb(Math.round(255*d.getWindow().getAttributes().dimAmount),0,0,0));
    c.translate((total-w)/2,h-height-d.getWindow().getAttributes().y);
    view.draw(c);
    if(name.equals("dark")||name.equals("light")){
      Bitmap panel=Bitmap.createBitmap(total,height+a.dp(36),Bitmap.Config.ARGB_8888);
      Canvas isolated=new Canvas(panel);isolated.drawColor(a.bg);isolated.translate((total-w)/2,a.dp(18));view.draw(isolated);
      try(FileOutputStream out=new FileOutputStream(name+"-panel.png")){panel.compress(Bitmap.CompressFormat.PNG,100,out);}
    }
    try(FileOutputStream out=new FileOutputStream(name+".png")){
     b.compress(Bitmap.CompressFormat.PNG,100,out);
    }
 }
 static Dialog current(){Dialog d=ShadowDialog.getLatestDialog();assertTrue(d.isShowing());return d;}
 static Main setup(int theme,boolean en){
    Main a=Robolectric.buildActivity(Main.class).setup().get();
    Lang.configure(en,false);a.theme=theme;a.tools();return a;
 }
 static void tap(Dialog d,int i){
    ListView list=find(d.getWindow().getDecorView(),ListView.class);
    list.performItemClick(list.getChildAt(i-list.getFirstVisiblePosition()),i,i);
    assertFalse(d.isShowing());
 }
 static void selectImport(Main a,int mode) throws Exception {
    a.pick(null);
    Dialog d=current();
    ListView l=find(d.getWindow().getDecorView(),ListView.class);
    assertEquals(3,l.getCount());
    tap(d,mode);
    ShadowActivity.IntentForResult res=Shadows.shadowOf(a).getNextStartedActivityForResult();
    assertEquals(Intent.ACTION_OPEN_DOCUMENT,res.intent.getAction());
    assertTrue(res.intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false));
    assertEquals(mode==2?3:2,res.requestCode);
    assertEquals(mode!=0,a.crop);
    assertArrayEquals(new String[]{"image/*","application/pdf"},res.intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES));
 }
 static void snap(Main a,String name) throws Exception {Dialog d=current();image(a,d,name);d.dismiss();}
 static void checkTheme(Main a,String name) throws Exception{
    int expected=a.bg==Design.NIGHT?R.style.InkAlertDark:R.style.InkAlert;
    android.util.TypedValue val=new android.util.TypedValue();
    a.getTheme().resolveAttribute(android.R.attr.alertDialogTheme,val,true);
    assertEquals(expected,val.resourceId);
    a.prompt("文档名称","微积分习题",s->{});
    Dialog d=current();
    View v=d.getWindow().getDecorView();int w=a.dp(355);
    v.measure(exact(w),View.MeasureSpec.makeMeasureSpec(a.dp(730),View.MeasureSpec.AT_MOST));
    v.layout(0,0,w,v.getMeasuredHeight());
    Bitmap b=Bitmap.createBitmap(w,v.getHeight(),Bitmap.Config.ARGB_8888);
    Canvas c=new Canvas(b);c.drawColor(a.bg);v.draw(c);
    try(FileOutputStream out=new FileOutputStream(name+".png")){b.compress(Bitmap.CompressFormat.PNG,100,out);}
    System.out.println(name+" background "+Integer.toHexString(b.getPixel(w/2,a.dp(26)))+" expected "+Integer.toHexString(a.tile));
    assertEquals(a.tile,b.getPixel(w/2,a.dp(26)));
    d.dismiss();
 }
 @Test public void panel() throws Exception{
    Main a=setup(2,false);
    a.pick(null);snap(a,"dark");
    checkTheme(a,"prompt-dark");
    a.theme=1;a.tools();a.pick(null);snap(a,"light");
    checkTheme(a,"prompt-light");
    a.theme=2;a.tools();a.current=Book.fresh(a);a.current.ids.add("local");a.at=0;
    a.recognizePage();
    assertEquals(Offline.available(a)?8:2,find(current().getWindow().getDecorView(),ListView.class).getCount());
    snap(a,"recognition");
    if(Deep.available()){
       a.recognizePage();tap(current(),1);
       assertEquals(2,find(current().getWindow().getDecorView(),ListView.class).getCount());
       snap(a,"formula");
    }
    a.settings();
    ChoiceSheet.show(a,"外观",ChoiceSheet.items(new String[]{"跟随系统","浅色","深色"},R.drawable.i_palette,R.drawable.i_sun,R.drawable.i_moon),2,i->{});
    snap(a,"theme");
 }
 @Test public void choiceState() throws Exception{
    Main a=setup(2,false);
    a.theme=1;a.screen(true);
    a.select("排序",new String[]{"按日期","按标题","按页数"},1,i->{});
    Dialog d=current();
    ListView list=find(d.getWindow().getDecorView(),ListView.class);
    View v=list.getAdapter().getView(1,null,list);
    assertTrue(v.isActivated());assertTrue(v.getContentDescription().toString().contains("已选中"));
    v=list.getAdapter().getView(0,v,list);assertFalse(v.isActivated());
    assertEquals("按日期",v.getContentDescription());
    assertTrue(d.getWindow().getAttributes().dimAmount>.5f);
    d.dismiss();
    a.screen(false);a.choose("列表",new String[]{"文档"},i->{});
    d=current();assertTrue(d.getWindow().getAttributes().dimAmount<.5f);
    d.dismiss();
 }
 @Test public void touch() throws Exception {
    Main a=setup(2,false);
    a.pick(null);Dialog d=current();
    ShadowLooper.idleMainLooper();
    ListView list=find(d.getWindow().getDecorView(),ListView.class);
    assertEquals(3,list.getChildCount());
    View target=list.getChildAt(2);
    float x=list.getWidth()/2f,y=target.getTop()+target.getHeight()/2f;
    long start=android.os.SystemClock.uptimeMillis();
    list.dispatchTouchEvent(MotionEvent.obtain(start,start,MotionEvent.ACTION_DOWN,x,y,0));
    list.dispatchTouchEvent(MotionEvent.obtain(start,start+50,MotionEvent.ACTION_UP,x,y,0));
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(500,java.util.concurrent.TimeUnit.MILLISECONDS);
    assertFalse(d.isShowing());
    assertEquals(3,Shadows.shadowOf(a).getNextStartedActivityForResult().requestCode);
 }
 @Test public void routes() throws Exception {
    Main a=setup(2,false);
    for(int i=0;i<3;i++)selectImport(a,i);
    int[] count={0};
    a.choose("测试",new String[]{"A","A"},i->count[0]++);
    Dialog d=current();
    d.onBackPressed();
    assertFalse(d.isShowing());assertEquals(0,count[0]);
    a.choose("测试",new String[]{"A","A"},i->count[0]++);
    d=current();
    assertTrue(find(d.getWindow().getDecorView(),ImageView.class).performClick());
    assertFalse(d.isShowing());assertEquals(0,count[0]);
    a.choose("测试",new String[]{"A","A"},i->{assertEquals(1,i);count[0]++;});
    tap(current(),1);assertEquals(1,count[0]);
 }
 @Test @Config(qualifiers="en-rUS-w320dp-h568dp-port-xhdpi") public void small() throws Exception{
    android.provider.Settings.Global.putFloat(RuntimeEnvironment.getApplication().getContentResolver(),
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,0);
    RuntimeEnvironment.setFontScale(2f);
    Main a=setup(1,true);a.pick(null);snap(a,"large-type");
    String[] names=new String[120];java.util.Arrays.fill(names,"Midterm Mathematics • Calculus 2");
    int[] result={-1};a.choose("Select a document",names,i->result[0]=i);
    Dialog d=current();image(a,d,"long-list");
    ListView list=find(d.getWindow().getDecorView(),ListView.class);
    assertTrue(list.canScrollVertically(1));list.setSelection(119);list.layout(0,0,list.getWidth(),list.getHeight());tap(d,119);
    assertEquals(119,result[0]);
 }
 @Test @Config(qualifiers="zh-rCN-w812dp-h375dp-land-xhdpi") public void landscape()throws Exception{
    Main a=setup(2,false);a.pick(null);snap(a,"landscape");
 }
 @Test @Config(qualifiers="en-rUS-w768dp-h1024dp-port-mdpi") public void tablet()throws Exception{
    Main a=setup(2,true);a.pick(null);snap(a,"tablet");
 }
 static String labels(View v){
    StringBuilder out=new StringBuilder();
    if(v instanceof TextView)out.append(((TextView)v).getText()).append(' ');
    if(v.getContentDescription()!=null)out.append(v.getContentDescription()).append(' ');
    if(v instanceof ViewGroup){
       ViewGroup g=(ViewGroup)v;
       for(int i=0;i<g.getChildCount();i++)out.append(labels(g.getChildAt(i)));
    }
    return out.toString();
 }
 @Test public void offlineMenus(){
    Main a=setup(2,false);
    String edition=System.getProperty("ink.edition","Formula");
    boolean ocr=!edition.equals("Lite");
    assertEquals(ocr,Offline.available(a));
    assertEquals(edition.equals("Formula"),Deep.available());
    String tools=labels(a.root);
    for(LocalTool item:LocalTool.values())assertEquals(item.name(),ocr||!item.requiresOcr,tools.contains(item.label()));
    a.settings();
    String settings=labels(a.root);
    assertEquals(ocr,settings.contains("本机识别语言"));
    a.home();
    String home=labels(a.root);
    assertTrue(home.contains(ocr?"提取文字":"识别公式"));
    for(String forbidden:new String[]{"云端","翻译","密钥","服务商","API Key","云识别"})
        assertFalse(forbidden,(tools+settings+home).contains(forbidden));
 }
 @Test public void localExport()throws Exception{
    Main a=setup(2,false);
    int task=Offline.available(a)?3:1;
    Transcription.editor(a,task,"x + 2",Offline.method(task),null);
    Dialog editor=current();
    if(task==1){
        press(editor,"2");AlertDialog form=(AlertDialog)current();
        find(window(form),EditText.class).setText("3");form.getButton(-1).performClick();
        press(editor,"复制文本");assertEquals("x+3",clipboard(a));
        press(editor,"另存为");
    }else{
        EditText text=find(window(editor),EditText.class);
        assertEquals("x + 2",text.getText().toString());
        text.setText("x + 3");
        ((AlertDialog)editor).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    }
    Dialog types=current();
    assertEquals(task==1?3:2,find(window(types),ListView.class).getCount());
    tap(types,1);
    ShadowActivity.IntentForResult dest=Shadows.shadowOf(a).getNextStartedActivityForResult();
    assertEquals(Intent.ACTION_CREATE_DOCUMENT,dest.intent.getAction());
    assertEquals("text/plain",dest.intent.getType());
    assertEquals(510,dest.requestCode);
    verifyExport(a,dest.requestCode,task==1?"x+3":"x + 3");
    editor.dismiss();
 }

 static void verifyExport(Main a,int request,String expected)throws Exception{
    android.net.Uri uri=android.net.Uri.parse("content://qa/export/"+request);
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    Shadows.shadowOf(a.getContentResolver()).registerOutputStreamSupplier(uri,()->bytes);
    assertTrue(Transcription.result(a,request,Activity.RESULT_OK,new Intent().setData(uri)));
    for(int i=0;i<100&&bytes.size()==0;i++)Thread.sleep(10);
    assertEquals(expected,bytes.toString("UTF-8"));
 }
 static View label(View v,String name){
    if(name.contentEquals(String.valueOf(v.getContentDescription()))||
            v instanceof TextView&&name.contentEquals(((TextView)v).getText()))return v;
    if(v instanceof ViewGroup){
        ViewGroup group=(ViewGroup)v;
        for(int i=0;i<group.getChildCount();i++){
            View match=label(group.getChildAt(i),name);if(match!=null)return match;
        }
    }
    return null;
 }
 static View window(Dialog d){return d.getWindow().getDecorView();}
 static void press(Dialog d,String text){
    View v=label(window(d),text);assertNotNull(text,v);
    while(!v.isClickable()&&v.getParent() instanceof View)v=(View)v.getParent();
    assertTrue(text,v.performClick());
 }
 static String clipboard(Main a){
    return a.getSystemService(ClipboardManager.class).getPrimaryClip().getItemAt(0).getText().toString();
 }
 static void draw(Main a,Dialog d,String name)throws Exception{
    View v=d.findViewById(android.R.id.content);
    int w=a.dp(a.getResources().getConfiguration().screenWidthDp);
    int h=a.dp(a.getResources().getConfiguration().screenHeightDp)-a.dp(46);
    v.measure(exact(w),exact(h));v.layout(0,0,w,h);
    Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(b));
    try(FileOutputStream out=new FileOutputStream(name+".png")){b.compress(Bitmap.CompressFormat.PNG,100,out);}
 }
 static Dialog sample(Main a){
    String s="S = \\int \\limits _ { 1 } ^ { 3 } ( x - \\frac { 1 } { x } ) d x";
    Bitmap crop=BitmapFactory.decodeFile(System.getProperty("ink.crop","missing"));
    if(crop==null)crop=Bitmap.createBitmap(560,90,Bitmap.Config.ARGB_8888);
    Transcription.editor(a,1,s,"",null,crop,new String[]{s,"S=\\int_1^2 x dx"});
    return current();
 }
 @Test public void correction()throws Exception{
    Main a=setup(2,false);Dialog d=sample(a);
    assertNotNull("Visual editor",label(window(d),"校对公式"));
    draw(a,d,"correct");
    assertTrue("whole formula",label(window(d),")").getWidth()>0);
    ViewGroup cell=(ViewGroup)label(window(d),"积分上限").getParent();
    TextView number=(TextView)cell.getChildAt(2);
    assertTrue("visible value",number.getLayout().getLineLeft(0)<number.getWidth());
    assertTrue(number.getWidth()>0);
    press(d,"积分上限");
    AlertDialog edit=(AlertDialog)current();
    EditText value=find(window(edit),EditText.class);
    assertEquals("3",value.getText().toString());
    View card=window(edit);
    card.measure(exact(a.dp(350)),View.MeasureSpec.makeMeasureSpec(a.dp(650),View.MeasureSpec.AT_MOST));
    card.layout(0,0,card.getMeasuredWidth(),card.getMeasuredHeight());
    Bitmap bitmap=Bitmap.createBitmap(card.getWidth(),card.getHeight(),Bitmap.Config.ARGB_8888);
    Canvas canvas=new Canvas(bitmap);canvas.drawColor(a.bg);card.draw(canvas);
    try(FileOutputStream os=new FileOutputStream("edit-limit.png")){bitmap.compress(Bitmap.CompressFormat.PNG,100,os);}
    value.setText("2");edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    press(d,"复制 LaTeX");
    String latex="S = \\int \\limits _ { 1 } ^ { 2 } ( x - \\frac { 1 } { x } ) d x";
    assertEquals(latex,clipboard(a));
    draw(a,d,"corrected");
    press(d,"复制文本");assertEquals("S=∫₁²(x-1/x)dx",clipboard(a));
    press(d,"分母");edit=(AlertDialog)current();
    find(window(edit),EditText.class).setText("y");
    edit.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    press(d,"复制 LaTeX");assertEquals(latex.replace("{ x }","{ y }"),clipboard(a));
    press(d,"撤销");press(d,"复制 LaTeX");assertEquals(latex,clipboard(a));
    press(d,"其他结果");tap(current(),1);press(d,"复制 LaTeX");assertEquals("S=\\int_1^2 x dx",clipboard(a));
    press(d,"撤销");press(d,"复制 LaTeX");assertEquals(latex,clipboard(a));
    press(d,"另存为");tap(current(),0);
    ShadowActivity.IntentForResult res=Shadows.shadowOf(a).getNextStartedActivityForResult();
    assertEquals(Intent.ACTION_CREATE_DOCUMENT,res.intent.getAction());
    assertEquals("text/plain",res.intent.getType());
    verifyExport(a,res.requestCode,latex);
    d.dismiss();
 }
 @Test @Config(qualifiers="en-rUS-w320dp-h568dp-port-xhdpi") public void reviewSmall()throws Exception{
    RuntimeEnvironment.setFontScale(1.55f);
    Main a=setup(1,true);Dialog d=sample(a);
    draw(a,d,"correct-small");
    TextView title=(TextView)label(window(d),"Review formula");
    assertTrue("title not clipped",title.getHeight()>=title.getLayout().getHeight());
    press(d,"Copy LaTeX");assertTrue(clipboard(a).contains("\\int"));
    press(d,"Copy text");assertTrue(clipboard(a).contains("∫"));
    d.dismiss();
 }

 @Test public void protectDraft()throws Exception{
    Main a=setup(1,false);Dialog d=sample(a);
    press(d,"积分上限");AlertDialog edit=(AlertDialog)current();
    find(window(edit),EditText.class).setText("5");
    edit.getButton(-1).performClick();
    press(d,"其他结果");tap(current(),0);
    press(d,"关闭");assertTrue("own draft is still recoverable",d.isShowing());
    ((AlertDialog)current()).getButton(-2).performClick();
    press(d,"其他结果");tap(current(),2);
    press(d,"复制 LaTeX");assertTrue(clipboard(a).contains("^ { 5 }"));
    d.dismiss();
 }
 @Test public void pageCorrection()throws Exception{
    Main a=setup(1,false);
    Transcription.editor(a,1,"x^2=3\nx=5",null,null);
    Dialog d=current();press(d,"上标");
    AlertDialog edit=(AlertDialog)current();
    find(window(edit),EditText.class).setText("12");edit.getButton(-1).performClick();
    press(d,"复制 LaTeX");assertEquals("x^{12}=3\nx=5",clipboard(a));
    press(d,"撤销");press(d,"复制 LaTeX");assertEquals("x^2=3\nx=5",clipboard(a));
    d.dismiss();
    Transcription.editor(a,1,"\\int x dx",null,null);
    d=current();press(d,"积分下限");edit=(AlertDialog)current();
    find(window(edit),EditText.class).setText("−3");edit.getButton(-1).performClick();
    press(d,"复制文本");assertEquals("∫₋₃xdx",clipboard(a));d.dismiss();
 }

 @Test public void offlineLinks()throws Exception{
    Main a=setup(2,false);a.settings();a.about();Dialog d=current();
    assertNotNull(label(window(d),"检查更新"));
    assertNotNull(label(window(d),Updates.PROFILE));
    assertNotNull(label(window(d),Updates.LATEST));
    press(d,"复制主页地址");assertEquals(Updates.PROFILE,clipboard(a));
    press(d,"复制下载地址");assertEquals(Updates.LATEST,clipboard(a));
    assertFalse(a.busy);
    assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    View v=d.findViewById(android.R.id.content);
    v.measure(exact(a.dp(336)),View.MeasureSpec.makeMeasureSpec(a.dp(694),View.MeasureSpec.AT_MOST));
    v.layout(0,0,v.getMeasuredWidth(),v.getMeasuredHeight());
    Bitmap b=Bitmap.createBitmap(v.getWidth(),v.getHeight(),Bitmap.Config.ARGB_8888);
    Canvas c=new Canvas(b);c.drawColor(a.tile);v.draw(c);
    try(FileOutputStream os=new FileOutputStream("about.png")){b.compress(Bitmap.CompressFormat.PNG,100,os);}
    press(d,Updates.LATEST);
    assertEquals(Updates.LATEST,Shadows.shadowOf(a).getNextStartedActivity().getDataString());
    d.dismiss();
 }
 static void waitForWork(Main a)throws Exception{
    for(int i=0;i<500&&a.busy;i++){Thread.sleep(20);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
    assertFalse(a.busy);
 }
 static void boxStroke(View v){
    for(int i=0;i<3;i++){
        MotionEvent e=MotionEvent.obtain(0,i*10,i==0?0:i==1?2:1,(i==0?.25f:.75f)*v.getWidth(),(i==0?.35f:.65f)*v.getHeight(),0);
        v.dispatchTouchEvent(e);e.recycle();
    }
 }
 @Test public void inkCopy()throws Exception{
    Main a=setup(2,false);
    Book book=Book.fresh(a);
    Bitmap input=Bitmap.createBitmap(640,960,Bitmap.Config.ARGB_8888);
    Canvas canvas=new Canvas(input);canvas.drawColor(Color.WHITE);Paint black=new Paint();black.setStrokeWidth(5);
    canvas.drawLine(275,455,365,505,black);
    book.add(input,null,0,null);input.recycle();a.current=book;
    File file=book.pages().get(0);byte[] old=java.nio.file.Files.readAllBytes(file.toPath());
    Offline.choose(a,file,8);waitForWork(a);
    Dialog d=current();draw(a,d,"ink-test");
    PageZoom view=find(window(d),PageZoom.class);
    press(d,"手动");press(d,"擦除");boxStroke(view);
    assertTrue(Color.green(view.image.getPixel(320,480))>200);
    press(d,"查看原图");assertTrue(Color.green(view.image.getPixel(320,480))<60);
    press(d,"查看效果");press(d,"保留");boxStroke(view);
    assertTrue(Color.green(view.image.getPixel(320,480))<60);
    press(d,"撤销");assertTrue(Color.green(view.image.getPixel(320,480))>200);
    press(d,"保存副本");waitForWork(a);
    assertNotSame(book,a.current);assertArrayEquals(old,java.nio.file.Files.readAllBytes(file.toPath()));
    Bitmap saved=Imaging.readScan(a.current.pages().get(0));
    assertTrue(Color.green(saved.getPixel(320,480))>200);saved.recycle();
 }
 @Test public void inkPreview()throws Exception{
    String name=System.getProperty("ink.photo");
    if(name==null)return;
    Main a=setup(2,false);a.current=Book.fresh(a);
    Offline.choose(a,new File(name),8);waitForWork(a);Dialog d=current();
    draw(a,d,"ink-preview");press(d,"查看原图");draw(a,d,"ink-original");
    press(d,"查看效果");press(d,"保守");press(d,"加强");d.dismiss();
 }

 @Test public void manualCameraOnly(){
    Lang.configure(false,false);
    Context app=RuntimeEnvironment.getApplication();
    File dir=new File(app.getCacheDir(),"camera-ui");
    dir.mkdirs();
    Intent intent=new Intent(app,Capture.class).putExtra("dir",dir.getAbsolutePath());
    org.robolectric.android.controller.ActivityController<Capture> ctrl=
        Robolectric.buildActivity(Capture.class,intent).create().start();
    try{
        Capture capture=ctrl.get();
        View root=capture.getWindow().getDecorView();
        assertTrue(labels(root),label(root,"拍摄")!=null||label(root,"Capture")!=null);
        assertFalse(labels(root).contains("自动抓拍")||labels(root).contains("Auto capture"));
        assertTrue(capture.multi);
        View single=label(root,"单页");
        if(single==null)single=label(root,"Single");
        assertTrue(single.performClick());
        assertFalse(capture.multi);
        View many=label(root,"多页");
        if(many==null)many=label(root,"Multi");
        assertTrue(many.performClick());
        assertTrue(capture.multi);
        assertEquals(0,capture.book.ids.size());
    }finally{ctrl.stop().destroy();}
 }
}
