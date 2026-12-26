package ink.scan;
import static ink.scan.Lang.t;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@SuppressWarnings("deprecation")
public class Capture extends UI implements TextureView.SurfaceTextureListener {
    Book book;
    TextureView preview; FrameLayout area; Outline outline; TextView hint,done,filter,one,many;
    Switch auto;
    boolean savingPreview,selecting;
    int afterAction=-1;
    ImageView flash;
    Camera camera; int angle,mode=1,first;
    boolean multi=true,active,shooting,torch;
    volatile boolean smart=true;
    final ExecutorService visionThread=Executors.newSingleThreadExecutor();
    final AtomicBoolean processing=new AtomicBoolean();
    volatile Vision gate=new Vision();
    float[] last;
    long lastTime, hintUntil;
    boolean finishPending,replaced;
    int replace=-1,retake=-1;
    ScanReview review;
    private boolean confirmed,retrying;
    private long lastConfirmed;
    // Freeze the destination before the asynchronous camera callback. A retake
    // replaces the reviewed slot only after the new page has been encoded.
    static final class Shot {
        final int target,index;
        final boolean review;
        Shot(boolean multi,boolean automatic,int retake,int replace,int count){
            target=retake>=0?retake:replace;
            index=target>=0?target:count;
            review=!multi||!automatic||target>=0;
        }
    }
    volatile int hold=600;
    volatile boolean focusing;
    int[] lastPrint;
    float progress;
    private final FocusTarget focus=new FocusTarget();
    private String normalMode;
    private boolean canFocus,focusAreas,meteringAreas,manualPending;
    private float touchX=.5f,touchY=.5f;
    private long ringUntil,blurSince,blockAutoUntil;
    private int ringColor;
    private Camera.Area region(float u,float v,int radius){
        int[] r=FocusTarget.rect(u,v,angle,radius);
        return new Camera.Area(new Rect(r[0],r[1],r[2],r[3]),900);
    }
    private void resetLens(Camera c){
        try{c.cancelAutoFocus();}catch(RuntimeException ignored){}
        try{
            Camera.Parameters p=c.getParameters();
            if(normalMode!=null)p.setFocusMode(normalMode);
            if(focusAreas)p.setFocusAreas(null);
            if(meteringAreas)p.setMeteringAreas(null);
            c.setParameters(p);
        }catch(RuntimeException ignored){}
    }
    private void requestFocus(float u,float v,boolean user){
        Camera c=camera;
        if(c==null||shooting||busy||!active||review.visible())return;
        if(!canFocus){if(user)toast(t("此镜头不支持单次对焦","Single focus unavailable"));return;}
        long now=SystemClock.elapsedRealtime();
        if(!user&&!focus.canRetry(now))return;
        int token=focus.begin(now);
        focusing=true;frameId++;gate.interrupt();progress=0;blurSince=0;
        touchX=u;touchY=v;ringColor=WHITE;ringUntil=now+1700;
        hint.setText(t("正在对焦…","Focusing…"));outline.invalidate();
        try{c.cancelAutoFocus();}catch(RuntimeException ignored){}
        try{
            Camera.Parameters p=c.getParameters();
            if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_AUTO))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            if(focusAreas)p.setFocusAreas(Collections.singletonList(region(u,v,155)));
            if(meteringAreas)p.setMeteringAreas(Collections.singletonList(region(u,v,260)));
            c.setParameters(p);
        }catch(RuntimeException rejected){
            // Some drivers advertise metering rectangles but reject them with still autofocus.
            try{
                Camera.Parameters p=c.getParameters();
                if(focusAreas)p.setFocusAreas(Collections.singletonList(region(u,v,180)));
                if(meteringAreas)p.setMeteringAreas(null);
                c.setParameters(p);
            }catch(RuntimeException unsupported){resetLens(c);}
        }
        preview.postDelayed(()->focusDone(c,token,false),1600);
        try{c.autoFocus((ok,source)->focusDone(source,token,ok));}
        catch(RuntimeException e){focusDone(c,token,false);}
    }
    private void focusDone(Camera c,int token,boolean ok){
        long now=SystemClock.elapsedRealtime();
        if(camera!=c||!focusing||!focus.finish(token,ok,now,hold))return;
        focusing=false;gate.interrupt();frameId++;
        ringColor=ok?MINT:0xffffbd75;ringUntil=now+850;
        hint.setText(ok?t("已合焦 · 保持稳定","In focus · Hold still"):t("未能合焦，请点按字迹","Focus failed. Tap the text."));
        hintUntil=now+(ok?500:1050);
        blockAutoUntil=now+(ok?100:850);
        outline.invalidate();outline.postInvalidateDelayed(875);
        if(ok){
            preview.postDelayed(()->{
                if(c==camera&&!shooting&&focus.active(token))resetLens(c);
            },Math.max(1900,hold+900));
        }else resetLens(c);
        if(manualPending){manualPending=false;if(hasWindowFocus())snap();}
    }

    int frameId;
    final int[] delays={400,600,1000,1500};
    private void chooseDelay(){
        if(shooting)return;
        gate.interrupt();
        choose(t("画面稳定后拍摄","Hold time before capture"),new String[]{t("0.4 秒 · 快速","0.4 s · Fast"),t("0.6 秒 · 标准","0.6 s · Standard"),t("1 秒 · 稳妥","1 s · Steady"),t("1.5 秒 · 慢速","1.5 s · Slow")},i->{
            hold=delays[i];getPreferences(0).edit().putInt("delay",hold).apply();
            gate.interrupt();autoTitle();
        });
    }
    void rearm(){
        if(!shooting)frameId++;
        gate.interrupt();progress=0;hintUntil=0;outline.invalidate();
    }
    private void autoTitle(){
        auto.setChecked(smart);
        auto.setEnabled(!retrying);
        auto.setText(retrying?t("重拍 · 手动快门","Retake · Manual"):smart?t("自动抓拍 · ","Auto · ")+(hold/1000f)+t(" 秒"," s"):t("自动抓拍 · 关","Auto · Off"));
        auto.setTextColor(smart?MINT:WHITE);
        auto.setThumbTintList(android.content.res.ColorStateList.valueOf(smart?MINT:0xffd4dcdb));
        auto.setTrackTintList(android.content.res.ColorStateList.valueOf(smart?PINE:0xff566362));
    }
    private String status(Vision.State state){
        switch(state){
            case TRACKING:return t("正在确认纸张边缘","Checking edges");
            case EDGE:return t("页面贴近边缘，请稍微拉远","Move back to fit the whole page");
            case DARK:return t("光线偏暗，可开启补光","Low light. Try the torch.");
            case FOCUS:return t("请轻触对焦，或手动拍摄","Tap to focus or capture manually");
            case SAVED:return smart?t("此页已拍 · 翻页后继续","Page saved. Turn the page."):t("手动拍摄 · 轻触快门","Manual · Tap the shutter");
            case STEADY:case READY:return smart?t("已找到页面 · 保持稳定","Page detected. Hold still."):t("已识别页面","Page detected");
            default:return t("请将纸张放入取景框","Fit the page inside the frame");
        }
    }
    static String[] names(){return new String[]{t("原色","Original"),t("笔记","Notes"),t("黑白","B&W"),t("去横线","Unlined"),t("增彩","Vivid"),t("去彩笔","Drop color"),t("锐化","Sharpen"),t("铅笔增强","Pencil"),t("淡化透字","Less bleed")};}
    // Action IDs are shared with Main.act. Labels are rebuilt after a language change.
    static final int[] ACTIONS={10,11,23,-1,3,5,8,0,4,1,16};
    static String[] actionNames(){
        return new String[]{t("扫描证件","ID card"),t("扫描书籍","Book"),t("电子签名","Signature"),
            t("扫描","Scan"),t("拍图转 Word","To Word"),t("发票识别","Invoice"),t("扫描试卷","Blank test"),
            t("提取文字","Read text"),t("转 Excel","To Excel"),t("识别公式","Formulas"),t("二维码","QR code")};
    }
    private class ModeStrip extends HorizontalScrollView {
        final LinearLayout rail=box(true);
        final ArrayList<Integer> actions=new ArrayList<>();
        int selected;
        boolean touching,dragging;
        final Runnable settle=()->{
            if(!touching&&dragging)select(nearest(),true);
        };
        ModeStrip(){
            super(Capture.this);
            setHorizontalScrollBarEnabled(false);setOverScrollMode(OVER_SCROLL_NEVER);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
            setContentDescription(t("左右滑动切换功能","Swipe to switch tools"));
            addView(rail,new FrameLayout.LayoutParams(H,W));
            String[] labels=actionNames();
            for(int i=0;i<ACTIONS.length;i++)addMode(ACTIONS[i],labels[i]);
            if(!actions.contains(afterAction)){
                String label=t("所选工具","Selected tool");
                if(afterAction>=0&&afterAction<9)label=Main.ai()[afterAction];
                else if(afterAction>=10&&afterAction<=15)label=Main.layout()[afterAction-10];
                else if(afterAction==17||afterAction==18)label=Main.layout()[afterAction-11];
                addMode(afterAction,label);
            }
            selected=actions.indexOf(afterAction);highlight(selected);
            FrameLayout frame=new FrameLayout(Capture.this);
            root.addView(frame,W,dp(50));
            frame.addView(this,W,W);
            View mark=new View(Capture.this);mark.setBackground(round(MINT,2));
            frame.addView(mark,new FrameLayout.LayoutParams(dp(24),dp(3),Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        }
        void addMode(int id,String label){
            int index=actions.size();actions.add(id);
            TextView item=action(label,WHITE,()->select(index,true));
            item.setSingleLine();pad(item,15,0);
            rail.addView(item,H,W);
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int half=MeasureSpec.getSize(widthSpec)/2;
            rail.setPadding(half,0,half,0);
            super.onMeasure(widthSpec,heightSpec);
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            super.onLayout(changed,l,t,r,b);
            if(changed&&!dragging)scrollTo(center(selected),0);
        }
        int center(int index){
            View child=rail.getChildAt(index);
            return (child.getLeft()+child.getRight()-getWidth())/2;
        }
        int nearest(){
            int best=0;
            for(int i=1;i<actions.size();i++)
                if(Math.abs(center(i)-getScrollX())<Math.abs(center(best)-getScrollX()))best=i;
            return best;
        }
        void highlight(int index){
            for(int i=0;i<actions.size();i++){
                TextView item=(TextView)rail.getChildAt(i);
                item.setSelected(i==index);item.setTextColor(i==index?MINT:ink);
                item.setScaleX(i==index?1.1f:1);item.setScaleY(item.getScaleX());
            }
        }
        void select(int index,boolean animate){
            removeCallbacks(settle);dragging=selecting=false;
            if(!shooting&&!busy&&selected!=index){
                selected=index;afterAction=actions.get(index);
                if(afterAction==10||afterAction==16){mode=0;filter.setText(names()[mode]+" ▾");}
                if(afterAction==10){multi=true;tabs();}
                rearm();performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                hint.setText(afterAction==10?t("依次拍摄证件正反面","Scan the front and back"):
                    afterAction<0?t("请将纸张放入取景框","Fit the page inside the frame"):
                    t("完成后打开 · ","On finish · ")+((TextView)rail.getChildAt(index)).getText());
                hintUntil=SystemClock.elapsedRealtime()+1400;
            }
            highlight(selected);
            if(animate)smoothScrollTo(center(selected),0);else scrollTo(center(selected),0);
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e){
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){
                if(shooting||busy)return false;
                removeCallbacks(settle);touching=dragging=selecting=true;rearm();
            }
            boolean handled=super.dispatchTouchEvent(e);
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                touching=false;
                if(a==MotionEvent.ACTION_CANCEL)select(selected,false);
                else if(dragging){removeCallbacks(settle);postDelayed(settle,95);}
            }
            return handled;
        }
        @Override protected void onScrollChanged(int x,int y,int oldX,int oldY){
            super.onScrollChanged(x,y,oldX,oldY);
            if(!dragging)return;
            highlight(nearest());
            if(!touching){removeCallbacks(settle);postDelayed(settle,95);}
        }
    }
    class Outline extends View {
        final Paint paint=new Paint(3);
        Outline(){super(Capture.this);}
        @Override protected void onDraw(Canvas c){
            int w=getWidth(),h=getHeight();paint.setStrokeJoin(Paint.Join.ROUND);
            if(SystemClock.elapsedRealtime()<ringUntil){
                paint.setStrokeWidth(dp(2));paint.setStyle(Paint.Style.STROKE);paint.setColor(ringColor);
                float r=Math.min(dp(28),Math.min(w,h)/4f);
                float x=Math.max(r+3,Math.min(w-r-3,w*touchX)),y=Math.max(r+3,Math.min(h-r-3,h*touchY));
                c.drawRoundRect(x-r,y-r,x+r,y+r,dp(9),dp(9),paint);
            }
            if(smart&&progress>0){
                paint.setStrokeWidth(dp(4));paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(0x77314543);c.drawLine(w*.23f,h-dp(12),w*.77f,h-dp(12),paint);
                paint.setColor(MINT);c.drawLine(w*.23f,h-dp(12),w*(.23f+.54f*progress),h-dp(12),paint);
            }
            if(last==null){
                paint.setColor(0xaaeef8f6);paint.setStrokeWidth(dp(2));
                for(int i=0;i<4;i++){int a=i%2==0?1:-1,b=i<2?1:-1;float x=a==1?w*.08f:w*.92f,y=b==1?h*.08f:h*.92f;
                    c.drawLine(x,y,x+a*dp(22),y,paint);c.drawLine(x,y,x,y+b*dp(22),paint);}
                return;
            }
            Path p=new Path();p.moveTo(last[0]*w,last[1]*h);
            for(int i=2;i<8;i+=2)p.lineTo(last[i]*w,last[i+1]*h);p.close();
            boolean locked=confirmed||SystemClock.elapsedRealtime()-lastConfirmed<140;
            paint.setColor(locked?0x164fe9bc:0x08ffbd75);paint.setStyle(Paint.Style.FILL);c.drawPath(p,paint);
            paint.setColor(locked?MINT:0xffffbd75);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));c.drawPath(p,paint);
            paint.setStyle(Paint.Style.FILL);for(int i=0;i<8;i+=2)c.drawCircle(last[i]*w,last[i+1]*h,dp(4),paint);
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);screen(true);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        book=new Book(new File(getIntent().getStringExtra("dir")));first=book.ids.size();
        if(first==0&&getIntent().hasExtra("name"))book.meta.setProperty("name",getIntent().getStringExtra("name"));
        replace=getIntent().getIntExtra("replace",-1);
        multi=replace<0&&getIntent().getBooleanExtra("multi",true);mode=getIntent().getIntExtra("mode",1);
        LinearLayout b=row(root,58);pad(b,8,0);b.addView(icon(R.drawable.i_x,ink,t("退出","Close"),this::leave));
        hold=getPreferences(0).getInt("delay",600);
        smart=getPreferences(0).getBoolean("autoCapture",true);
        auto=fill(b,new Switch(this));
        auto.setMaxLines(1);auto.setSwitchPadding(dp(5));pad(auto,2,0);
        auto.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        autoTitle();
        auto.setOnCheckedChangeListener((button,on)->{
            if(on==smart)return;
            smart=on;rearm();autoTitle();
            getPreferences(0).edit().putBoolean("autoCapture",on).apply();
            hint.setText(on?t("已开启自动抓拍","Auto capture on"):t("手动拍摄 · 轻触快门","Manual · Tap the shutter"));
            hintUntil=SystemClock.elapsedRealtime()+950;
        });
        b.addView(icon(R.drawable.i_timer,ink,t("抓拍等待时间","Auto-capture delay"),this::chooseDelay));
        flash=icon(R.drawable.i_zap_off,ink,t("补光灯","Torch"),this::light);b.addView(flash);
        area=fill(root,new FrameLayout(this));area.setBackgroundColor(0xff050909);
        preview=new TextureView(this);preview.setSurfaceTextureListener(this);area.addView(preview);
        outline=new Outline();area.addView(outline);
        hint=txt(t("请将纸张放入取景框","Fit the page inside the frame"),14,WHITE,false);hint.setBackground(round(0xbd101919,20));pad(hint,16,9);
        FrameLayout.LayoutParams hp=new FrameLayout.LayoutParams(H,H,Gravity.CENTER_HORIZONTAL|Gravity.TOP);hp.topMargin=dp(16);area.addView(hint,hp);
        preview.setContentDescription(t("点按字迹对焦","Tap text to focus"));
        preview.setOnClickListener(v->requestFocus(.5f,.5f,true));
        preview.setOnTouchListener((v,e)->{
            if(e.getActionMasked()==MotionEvent.ACTION_UP&&v.getWidth()>0&&v.getHeight()>0)
                requestFocus(e.getX()/v.getWidth(),e.getY()/v.getHeight(),true);
            return true;
        });
        LinearLayout tabs=row(root,58);pad(tabs,Lang.english()?8:16,4);
        one=fill(tabs,action(t("单页","Single"),ink,()->{if(!shooting){multi=false;rearm();tabs();}}));
        many=fill(tabs,action(t("多页","Multi"),ink,()->{if(!shooting){multi=true;rearm();tabs();}}));
        gap(tabs,12);filter=action(names()[mode]+" ▾",MINT,()->{
            if(shooting)return;gate.interrupt();
            choose(t("拍摄效果","Scan filter"),names(),i->{
                mode=i;filter.setText(names()[i]+" ▾");
                if(i==8)toast(t("适合深色笔迹，可能淡化铅笔和浅色批注","Best for dark ink. Pencil and light marks may fade."));
                if(i==5)toast(t("彩色印刷内容也会被去除","This also removes printed colors."));
            });
        });
        if(Lang.english()){
            pad(one,2,0);pad(many,2,0);pad(filter,6,0);
            for(TextView t:new TextView[]{one,many,filter}){
                t.setMaxLines(1);
                t.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            }
            tabs.addView(filter,new LinearLayout.LayoutParams(0,W,1.55f));
        }else tabs.addView(filter);
        tabs();
        if(replace>=0){many.setVisibility(View.GONE);one.setText(t("重拍第 ","Retake page ")+(replace+1)+t(" 页",""));}
        afterAction=getIntent().getIntExtra("action",-1);
        if(state!=null){
            first=state.getInt("first",first);afterAction=state.getInt("action",afterAction);
            multi=state.getBoolean("multi",multi);mode=state.getInt("effect",mode);
            tabs();filter.setText(names()[mode]+" ▾");
        }
        if(replace<0)new ModeStrip();
        LinearLayout controls=row(root,94);pad(controls,12,0);
        fill(controls,tool(R.drawable.i_images,t("导入","Import"),ink,()->{if(!shooting&&!busy){if(replace>=0){toast(t("本次重拍请使用相机","Use the camera to retake this page"));return;}setResult(2,resultAction());finish();}}));
        FrameLayout shutter=new FrameLayout(this);GradientDrawable ring=round(0,44);ring.setStroke(dp(3),MINT);shutter.setBackground(ring);
        View inner=new View(this);press(inner,WHITE,40,this::snap);inner.setContentDescription(t("拍摄","Capture"));shutter.addView(inner,new FrameLayout.LayoutParams(dp(64),dp(64),17));
        controls.addView(shutter,dp(80),dp(80));
        done=fill(controls,action(t("完成","Done"),MINT,this::leave));updateDone();gap(root,12);
        review=new ScanReview(this);review.restore(state);
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},5);
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        review.saveState(state);
        state.putInt("first",first);state.putInt("action",afterAction);
        state.putBoolean("multi",multi);state.putInt("effect",mode);
    }
    void tabs(){one.setTextColor(!multi?NIGHT:sub);many.setTextColor(multi?NIGHT:sub);one.setBackground(round(!multi?MINT:tile,25));many.setBackground(round(multi?MINT:tile,25));}
    Intent resultAction(){return new Intent().putExtra("action",afterAction);}
    void updateDone(){done.setText(t("完成 ","Done ")+book.ids.size());}
    void leave(){if(shooting||busy){finishPending=true;return;}if(replaced)setResult(RESULT_OK,new Intent().putExtra("position",replace));else setResult(book.ids.size()>first?RESULT_OK:RESULT_CANCELED,resultAction());finish();}
    private String retryHint(){
        int next=retake<0?book.ids.size()+1:retake+1;
        return t("重拍第 ","Retake page ")+next+t(" 页 · 请按快门"," · Tap shutter");
    }
    void resumeScan(int retry,boolean repeating){
        if(shooting||busy)return;
        review.hide();retake=retry;retrying=repeating;autoTitle();
        last=null;lastPrint=null;lastTime=lastConfirmed=0;confirmed=false;
        rearm();gate.restart();
        hint.setText(retrying?retryHint():t("请将纸张放入取景框","Fit the page inside the frame"));
        if(retrying)hintUntil=SystemClock.elapsedRealtime()+2000;
    }
    @Override public void onBackPressed(){
        if(review.back())return;
        if(!busy&&!shooting&&multi&&retrying)resumeScan(-1,false);
        else leave();
    }
    public void onRequestPermissionsResult(int q,String[] p,int[] r){if(r.length>0&&r[0]==0)start();else hint.setText(t("未获相机权限，可从相册导入","Camera access denied. You can import photos."));}
    protected void onResume(){super.onResume();active=true;start();}
    protected void onPause(){active=false;stop();super.onPause();}
    protected void onDestroy(){visionThread.shutdownNow();super.onDestroy();}
    public void onSurfaceTextureAvailable(SurfaceTexture t,int w,int h){start();}
    public void onSurfaceTextureUpdated(SurfaceTexture t){}
    public void onSurfaceTextureSizeChanged(SurfaceTexture t,int w,int h){}
    public boolean onSurfaceTextureDestroyed(SurfaceTexture t){stop();return true;}
    void stop(){
        Camera c=camera;camera=null;last=null;lastPrint=null;focusing=false;frameId++;gate.restart();
        focus.reset();manualPending=false;blurSince=ringUntil=blockAutoUntil=0;progress=0;
        if(c!=null)try{c.setPreviewCallbackWithBuffer(null);c.stopPreview();}catch(Exception ignored){}finally{c.release();}
        if(!busy)shooting=false;
    }
    void light(){
        if(camera==null||shooting)return;
        try{Camera.Parameters p=camera.getParameters();String m=torch?"off":"torch";
            if(p.getSupportedFlashModes()==null||!p.getSupportedFlashModes().contains(m)){toast(t("此相机不支持常亮补光","This camera has no continuous light"));return;}
            p.setFlashMode(m);camera.setParameters(p);torch=!torch;flash.setImageResource(torch?R.drawable.i_zap:R.drawable.i_zap_off);
        }catch(Exception e){toast(t("无法切换补光灯","Could not switch the torch"));}
    }
    Camera.Size select(List<Camera.Size> list,float ratio,int width){
        Camera.Size best=null;double lowest=Double.MAX_VALUE;
        for(Camera.Size s:list){double score=Math.abs((float)s.width/s.height-ratio)*8+Math.abs(1.0*s.width/width-1);
            if(score<lowest){lowest=score;best=s;}}return best;
    }
    void start(){
        if(!active||!preview.isAvailable()||camera!=null||checkSelfPermission(Manifest.permission.CAMERA)!=0)return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();int id=0;for(int i=0;i<Camera.getNumberOfCameras();i++){Camera.getCameraInfo(i,info);if(info.facing==0){id=i;break;}}
            Camera.getCameraInfo(id,info);Camera c=camera=Camera.open(id);angle=(info.orientation-getWindowManager().getDefaultDisplay().getRotation()*90+360)%360;c.setDisplayOrientation(angle);
            Camera.Parameters p=c.getParameters();Camera.Size img=select(p.getSupportedPictureSizes(),4f/3,Math.max(3600,Imaging.scanLimit()));
            Camera.Size sz=select(p.getSupportedPreviewSizes(),(float)img.width/img.height,1100);
            p.setPictureSize(img.width,img.height);p.setPreviewSize(sz.width,sz.height);p.setPreviewFormat(ImageFormat.NV21);p.setJpegQuality(Imaging.SCAN_JPEG);p.setRotation(angle);
            List<String> modes=p.getSupportedFocusModes();
            if(modes!=null&&modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            else if(modes!=null&&modes.contains(Camera.Parameters.FOCUS_MODE_AUTO))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
            normalMode=p.getFocusMode();
            canFocus=modes!=null&&(modes.contains(Camera.Parameters.FOCUS_MODE_AUTO)||modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE));
            focusAreas=p.getMaxNumFocusAreas()>0;meteringAreas=p.getMaxNumMeteringAreas()>0;
            c.setParameters(p);torch=false;flash.setImageResource(R.drawable.i_zap_off);
            float ratio=angle%180==0?(float)sz.width/sz.height:(float)sz.height/sz.width;
            int w=Math.min(area.getWidth(),Math.round(area.getHeight()*ratio)),h=Math.round(w/ratio);
            for(View v:new View[]{preview,outline})v.setLayoutParams(new FrameLayout.LayoutParams(w,h,17));
            c.setPreviewTexture(preview.getSurfaceTexture());
            for(int i=0;i<3;i++)c.addCallbackBuffer(new byte[sz.width*sz.height*3/2]);
            c.setPreviewCallbackWithBuffer((data,cam)->frame(data,cam,sz.width,sz.height));c.startPreview();
            if(Camera.Parameters.FOCUS_MODE_AUTO.equals(normalMode)){
                preview.postDelayed(()->{
                    if(c==camera&&hasWindowFocus()&&!shooting&&!focusing)requestFocus(.5f,.5f,false);
                },340);
            }
            c.setErrorCallback((code,cam)->{if(cam==camera){stop();hint.setText(t("相机中断，请返回后重试","Camera interrupted. Go back and try again."));}});
        }catch(Exception e){stop();hint.setText(t("相机不可用，可从相册导入","Camera unavailable. Try importing a photo."));android.util.Log.e("Ink","camera",e);}
    }
    static float[] rotate(float[] q,int deg){
        if(q==null)return null;float[] p=new float[8];for(int i=0;i<8;i+=2){
            float x=q[i],y=q[i+1];for(int t=0;t<deg;t+=90){float tmp=x;x=1-y;y=tmp;}
            int j=(i+deg/45)%8;p[j]=x;p[j+1]=y;
        }return p;
    }
    @Override public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(!focus){if(!shooting)frameId++;gate.interrupt();progress=0;manualPending=false;}
    }
    void frame(byte[] data,Camera c,int w,int h){
        if(camera!=c||data==null)return;
        if(review.visible()||(shooting&&!savingPreview)||selecting||focusing||!hasWindowFocus()||!processing.compareAndSet(false,true)){c.addCallbackBuffer(data);return;}
        Vision current=gate;int id=frameId;long now=SystemClock.elapsedRealtime();
        visionThread.execute(()->{
            try{
                float[] raw=current.detectPreview(data,w,h,now);
                boolean fire=current.analyze(raw,data,w,h,now,hold);
                Vision.State state=current.state();
                int[] fingerprint=current.snapshot();
                float ratio=current.progress();
                boolean fresh=current.fresh();
                float[] box=current.outline();
                float[] aim=state==Vision.State.FOCUS&&box!=null?FocusTarget.ink(data,w,h,box,angle):null;
                float[] q=rotate(box,angle);
                runOnUiThread(()->{
                    if(camera!=c||review.visible()||(shooting&&!savingPreview)||selecting||focusing||current!=gate||!hasWindowFocus()||id!=frameId)return;
                    progress=smart&&!shooting&&!retrying?ratio:0;
                    last=q;
                    confirmed=fresh&&state!=Vision.State.TRACKING&&state!=Vision.State.EDGE;
                    if(confirmed){lastPrint=fingerprint;lastTime=lastConfirmed=now;}
                    else{lastPrint=null;lastTime=0;}
                    outline.invalidate();
                    if(shooting||busy||finishPending)return;
                    if(state==Vision.State.FOCUS){
                        if(blurSince==0)blurSince=now;
                        if(aim!=null&&canFocus&&now-blurSince>=380&&focus.canRetry(now)){
                            requestFocus(aim[0],aim[1],false);
                            return;
                        }
                    }else blurSince=0;
                    String status=retrying?retryHint():status(state);
                    if(now>hintUntil&&!status.contentEquals(hint.getText())){hint.setText(status);hintUntil=now+350;}
                    if(fire&&smart&&!retrying&&now>=blockAutoUntil&&SystemClock.elapsedRealtime()-now<250)snap(true);
                });
            }finally{runOnUiThread(()->{processing.set(false);if(camera==c)c.addCallbackBuffer(data);});}
        });
    }
    private void quickPreview(File raw,int rotation,float[] q,int effect){
        Bitmap small=ScanReview.decode(raw,840);
        if(small==null)return;
        try{
            if(rotation%180!=0&&small.getWidth()>small.getHeight()){
                Bitmap upright=Imaging.render(small,null,rotation,0,0,0);
                small.recycle();small=upright;
            }
            Bitmap sample=Imaging.render(small,q!=null?q:Book.find(small),0,effect,0,0);
            runOnUiThread(()->review.quick(sample));
        }catch(RuntimeException|OutOfMemoryError ignored){
            // The high-resolution save has priority over a transient preview.
        }finally{small.recycle();}
    }
    private Bitmap readPhoto(File file,int rotation,boolean draft)throws IOException{
        Bitmap photo=draft?Imaging.read(file,1920):Imaging.readScan(file);
        if(rotation%180==0||photo.getWidth()<=photo.getHeight())return photo;
        // A driver may ignore JPEG rotation. Normalize its original at full
        // resolution, never write a preview-sized bitmap to the source file.
        if(draft){photo.recycle();photo=Imaging.readScan(file);}
        Bitmap upright=Imaging.render(photo,null,rotation,0,0,0);photo.recycle();
        Book.jpeg(upright,file);
        if(!draft)return upright;
        upright.recycle();return Imaging.read(file,1920);
    }
    void snap(){snap(false);}
    private void snap(boolean automatic){
        if(camera==null||shooting||busy||selecting||review.visible())return;
        if(focusing){manualPending=true;return;}
        shooting=true;progress=0;hint.setText(t("正在拍摄…","Capturing…"));
        float[] q=confirmed&&SystemClock.elapsedRealtime()-lastTime<250?last:null;
        Shot shot=new Shot(multi,automatic,retake,replace,book.ids.size());
        final int[] fingerprint=q==null?null:lastPrint;
        final int token=++frameId;
        focusing=false;
        preview.postDelayed(()->{
            if(token==frameId&&shooting&&!busy&&active){
                finishPending=false;
                stop();start();smart=false;autoTitle();toast(t("相机未返回照片，请重新拍摄","No photo received. Try again."));
            }
        },5500);
        try{camera.takePicture(null,null,(bytes,c)->{
            if(c!=camera)return;
            focus.reset();ringUntil=0;resetLens(c);
            try{c.startPreview();}catch(RuntimeException ex){stop();start();shooting=true;}
            int effect=mode,rotation=angle;
            boolean draft=shot.review&&!finishPending;
            if(draft)review.begin(shot.index);
            else hint.setText(t("正在保存第 ","Saving page ")+(shot.index+1)+t(" 页…","…"));
            busy=true;savingPreview=!draft;
            Vision fired=gate;
            int[] previous=fired.reserve(fingerprint);
            io.execute(()->{
                File raw=null;
                Bitmap photo=null;
                boolean retained=false;
                try{
                    raw=File.createTempFile("scan-draft-",".jpg",getCacheDir());
                    try(FileOutputStream o=new FileOutputStream(raw)){o.write(bytes);}
                    if(draft)quickPreview(raw,rotation,q,effect);
                    photo=readPhoto(raw,rotation,draft);
                    ScanPlan plan=new ScanPlan(Book.find(photo,q),effect);
                    if(draft){
                        Bitmap scan=Imaging.renderScan(photo,plan);
                        File source=raw;
                        Bitmap original=photo;
                        retained=true;
                        runOnUiThread(()->{
                            finishShot();
                            if(isDestroyed()||isFinishing()){source.delete();return;}
                            review.present(source,shot.target,plan,original,scan,true);
                        });
                    }else{
                        book.addScan(photo,plan,raw,shot.target);
                        Bitmap thumb=ScanReview.decode(book.page(book.ids.get(shot.index)),200);
                        runOnUiThread(()->{
                            finishShot();
                            if(isDestroyed()||isFinishing())return;
                            replaced=replace>=0;updateDone();
                            if(finishPending){leave();return;}
                            review.saved(shot.index,thumb,plan);
                            hint.setText(t("已保存 ","Saved ")+Lang.pages(book.ids.size()));done.performHapticFeedback(1);
                            hintUntil=SystemClock.elapsedRealtime()+350;
                        });
                    }
                }catch(Exception|OutOfMemoryError error){
                    android.util.Log.e("Ink","capture",error);
                    runOnUiThread(()->{
                        savingPreview=false;busy=false;shooting=false;frameId++;fired.saved(previous);
                        if(isDestroyed()||isFinishing())return;
                        review.hide();finishPending=false;smart=false;autoTitle();
                        hint.setText(t("照片处理失败，请检查剩余空间","Cannot process photo. Check free space."));
                        hintUntil=SystemClock.elapsedRealtime()+2600;
                    });
                }finally{
                    if(!retained){
                        if(photo!=null)photo.recycle();
                        if(raw!=null)raw.delete();
                    }
                }
            });
        });}catch(RuntimeException e){shooting=false;smart=false;autoTitle();toast(t("拍摄失败，请重试","Capture failed. Try again."));stop();start();}
    }
    private void finishShot(){
        savingPreview=false;busy=shooting=false;frameId++;
        retrying=false;retake=-1;autoTitle();
    }
}
