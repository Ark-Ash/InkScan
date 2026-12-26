package ink.scan;

import static ink.scan.Lang.t;
import android.app.*;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Keeps signature pixels separate from document content until placement. */
final class SignatureSheet extends Dialog {
    private static final int PICK=71, EXPORT=72, BG=0xff101b1b, PANEL=0xff20312e, MINT=0xff68ebc6;
    private final Activity host;
    private final Consumer<Bitmap> insert;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Pad pad;
    private final Switch transparent;
    private final TextView status,undo,clear,save,apply;
    private final LinearLayout tuning;
    private final SeekBar strength;
    private Bitmap original,clean;
    private boolean working,emptyMatte;
    private int generation;
    private int dp(int x){return Math.round(x*host.getResources().getDisplayMetrics().density);}
    private LinearLayout row(){
        LinearLayout r=new LinearLayout(host);
        r.setGravity(Gravity.CENTER_VERTICAL);return r;
    }
    private TextView text(String title,int size,int color){
        TextView b=new TextView(host);
        b.setText(title);b.setTextSize(size);b.setTextColor(color);b.setGravity(Gravity.CENTER);
        return b;
    }
    private TextView button(LinearLayout row,String title,boolean primary,Runnable action){
        TextView b=text(title,14,primary?BG:Color.WHITE);
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(16));bg.setColor(primary?MINT:PANEL);
        b.setBackground(bg);b.setOnClickListener(v->action.run());b.setMaxLines(2);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(48),1);
        lp.setMargins(dp(3),0,dp(3),0);row.addView(b,lp);return b;
    }
    private void message(String s){Toast.makeText(host,s,Toast.LENGTH_SHORT).show();}
    SignatureSheet(Activity a,Bitmap seed,Consumer<Bitmap> onInsert){
        super(a,android.R.style.Theme_Material_NoActionBar);
        host=a;insert=onInsert;
        Window window=getWindow();
        window.setStatusBarColor(BG);window.setNavigationBarColor(BG);
        LinearLayout root=row();root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(13),0,dp(13),dp(12));root.setBackgroundColor(BG);
        LinearLayout head=row();root.addView(head,-1,dp(58));
        ImageView close=new ImageView(a);close.setImageResource(R.drawable.i_x);close.setColorFilter(Color.WHITE);
        close.setContentDescription(t("关闭","Close"));close.setPadding(dp(12),dp(12),dp(12),dp(12));
        close.setOnClickListener(v->dismiss());head.addView(close,dp(48),dp(48));
        head.addView(text(t("电子签名","Signature"),18,Color.WHITE),new LinearLayout.LayoutParams(0,-1,1));
        head.addView(new Space(a),dp(48),1);
        pad=new Pad();
        LinearLayout actions=row();root.addView(actions,-1,dp(54));
        button(actions,t("导入图片","Import image"),false,this::pick);
        undo=button(actions,t("撤销","Undo"),false,()->{
            if(!working&&!pad.strokes.isEmpty()){pad.strokes.remove(pad.strokes.size()-1);sync();}
        });
        clear=button(actions,t("重写","Start over"),false,()->{
            if(working)return;
            pad.strokes.clear();original=clean=null;sync();
        });
        root.addView(pad,new LinearLayout.LayoutParams(-1,0,1));
        status=text("",13,0xffbbd2cc);root.addView(status,-1,dp(44));
        transparent=new Switch(a);
        transparent.setText(t("去白底","Remove white background"));transparent.setTextSize(16);
        transparent.setTextColor(Color.WHITE);transparent.setChecked(true);
        transparent.setPadding(dp(8),0,dp(8),0);
        transparent.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{MINT,0xffa3b5b0}));
        transparent.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff287960,0xff425552}));
        root.addView(transparent,-1,dp(52));
        tuning=row();root.addView(tuning,-1,dp(46));
        tuning.addView(text(t("去底强度","Strength"),14,Color.WHITE),dp(84),-1);
        strength=new SeekBar(a);strength.setMax(60);strength.setProgress(16);
        strength.setProgressTintList(ColorStateList.valueOf(MINT));strength.setThumbTintList(ColorStateList.valueOf(MINT));
        tuning.addView(strength,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout buttons=row();root.addView(buttons,-1,dp(60));
        save=button(buttons,t("保存 PNG","Save PNG"),insert==null,this::saveAs);
        apply=insert==null?null:button(buttons,t("放入文档","Place on page"),true,()->render(null));
        strength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int v,boolean user){}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){if(original!=null)prepare(original);}
        });
        transparent.setOnCheckedChangeListener((v,on)->sync());
        setContentView(root);
        if(seed!=null)root.post(()->{if(isShowing())prepare(seed);});else sync();
    }
    @Override public void dismiss(){
        generation++;
        worker.shutdown();
        super.dismiss();
    }
    private boolean alive(int id){return id==generation&&!host.isFinishing()&&!host.isDestroyed()&&isShowing();}
    private void enabled(TextView v,boolean on){if(v!=null){v.setEnabled(on);v.setAlpha(on?1f:.43f);}}
    private void sync(){
        boolean hasInk=original!=null||!pad.strokes.isEmpty();
        boolean alpha=transparent.isChecked();
        boolean blank=alpha&&original!=null&&emptyMatte;
        status.setText(working?t("正在处理…","Processing…"):blank?
            t("未检测到笔迹，请降低强度","No ink detected. Reduce strength."):!hasInk?t("在画布上签名，或导入签名图片","Sign on the canvas or import a signature"):
            alpha?t("棋盘格表示透明，导出时不会显示","The grid shows transparency and will not be saved"):
                  t("保留白色背景","White background included"));
        enabled(save,hasInk&&!blank&&!working);enabled(apply,hasInk&&!blank&&!working);
        enabled(undo,!working&&!pad.strokes.isEmpty());enabled(clear,hasInk&&!working);
        transparent.setEnabled(!working);strength.setEnabled(!working);
        tuning.setVisibility(original!=null&&alpha?View.VISIBLE:View.GONE);
        pad.invalidate();
    }
    private void pick(){
        if(working)return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        launch(intent,PICK);
    }
    private void saveAs(){
        if(working)return;
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/png").putExtra(Intent.EXTRA_TITLE,t("签名.png","Signature.png"));
        launch(intent,EXPORT);
    }
    private void launch(Intent intent,int code){
        try{host.startActivityForResult(intent,code);}
        catch(RuntimeException e){message(t("无法打开文件选择器","Could not open the file picker"));}
    }
    boolean result(int code,int result,Intent data){
        if(code!=PICK&&code!=EXPORT)return false;
        if(result==Activity.RESULT_OK&&data!=null&&data.getData()!=null&&isShowing()){
            if(code==PICK)load(data.getData());else render(data.getData());
        }
        return true;
    }
    private void fail(int id,String msg){
        host.runOnUiThread(()->{if(alive(id)){working=false;sync();message(msg);}});
    }
    private void load(Uri uri){
        working=true;sync();int id=++generation;
        worker.execute(()->{
            File tmp=null;
            try{
                tmp=File.createTempFile("ink-import-", ".img",host.getCacheDir());
                try(InputStream in=host.getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException();
                    Files.copy(in,tmp.toPath(),StandardCopyOption.REPLACE_EXISTING);
                }
                Bitmap image=Imaging.read(tmp,2048);
                host.runOnUiThread(()->{if(alive(id))prepare(image);});
            }catch(Exception|OutOfMemoryError e){fail(id,t("无法读取签名图片","Could not read the signature image"));}
            finally{if(tmp!=null)tmp.delete();}
        });
    }
    private void prepare(Bitmap image){
        working=true;sync();int id=++generation,tolerance=strength.getProgress();
        worker.execute(()->{
            try{
                int w=image.getWidth(),h=image.getHeight();
                int[] pixels=new int[w*h];image.getPixels(pixels,0,w,0,0,w,h);
                for(int i=0;i<pixels.length;i++)pixels[i]=SignatureInk.clear(pixels[i],tolerance);
                boolean empty=SignatureInk.bounds(pixels,w,h)==null;
                Bitmap matte=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
                host.runOnUiThread(()->{
                    if(!alive(id))return;
                    if(original!=image)pad.strokes.clear();
                    original=image;clean=matte;emptyMatte=empty;working=false;sync();
                });
            }catch(Exception|OutOfMemoryError e){fail(id,t("无法处理这张图片","Could not process this image"));}
        });
    }
    private void render(Uri destination){
        if(working)return;
        final boolean alpha=transparent.isChecked();
        final Bitmap image=alpha?clean:original;
        final ArrayList<Path> paths=new ArrayList<>(pad.strokes);
        working=true;sync();int id=++generation;
        worker.execute(()->{
            try{
                int w=image==null?1800:image.getWidth(),h=image==null?900:image.getHeight();
                Bitmap raw=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                Canvas c=new Canvas(raw);
                if(image!=null)c.drawBitmap(image,null,new Rect(0,0,w,h),null);
                else drawStrokes(c,paths);
                int[] pixels=new int[w*h];raw.getPixels(pixels,0,w,0,0,w,h);
                int[] b=SignatureInk.bounds(pixels,w,h);
                if(b==null){fail(id,t("没有可见笔迹，请降低去底强度或重新签名","No visible ink. Reduce strength or sign again."));return;}
                if(!alpha){
                    c.drawColor(Color.WHITE,PorterDuff.Mode.DST_OVER);
                }
                Bitmap result=Bitmap.createBitmap(raw,b[0],b[1],b[2]-b[0],b[3]-b[1]);
                if(raw!=result)raw.recycle();
                if(destination!=null){
                    try(OutputStream out=host.getContentResolver().openOutputStream(destination,"wt")){
                        if(out==null||!result.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();
                    }
                    result.recycle();
                }
                host.runOnUiThread(()->{
                    if(!alive(id))return;
                    working=false;sync();
                    if(destination==null){insert.accept(result);dismiss();}
                    else message(alpha?t("透明 PNG 已保存","Transparent PNG saved"):t("白底 PNG 已保存","White PNG saved"));
                });
            }catch(Exception|OutOfMemoryError e){fail(id,t("签名处理失败，请检查保存位置和可用空间","Could not save. Check the destination and free space."));}
        });
    }
    private static void drawStrokes(Canvas c,ArrayList<Path> paths){
        Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        pen.setColor(0xff10171c);pen.setStrokeWidth(8);pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
        for(Path stroke:paths)c.drawPath(stroke,pen);
    }
    private final class Pad extends View{
        final ArrayList<Path> strokes=new ArrayList<>();
        final RectF area=new RectF();
        final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG);
        Path drawing;
        Pad(){super(host);setContentDescription(t("签名画布","Signature canvas"));}
        @Override protected void onDraw(Canvas c){
            boolean alpha=transparent.isChecked();
            Bitmap image=alpha?clean:original;
            int w=image==null?1800:image.getWidth(),h=image==null?900:image.getHeight();
            float scale=Math.min((getWidth()-dp(6))/(float)w,(getHeight()-dp(12))/(float)h);
            if(scale<=0)return;
            float x=(getWidth()-scale*w)/2,y=(getHeight()-scale*h)/2;
            area.set(x,y,x+scale*w,y+scale*h);
            c.save();c.clipRect(area);c.drawColor(Color.WHITE);
            if(alpha){
                int step=dp(12);
                paint.setColor(0xffe3ebe9);
                for(int j=0;j<area.height();j+=step)
                    for(int i=(j/step%2)*step;i<area.width();i+=step*2)
                        c.drawRect(x+i,y+j,x+i+step,y+j+step,paint);
            }
            if(image!=null)c.drawBitmap(image,null,area,paint);
            else{c.translate(x,y);c.scale(scale,scale);drawStrokes(c,strokes);}
            c.restore();
        }
        private float u(float x){return Math.max(0,Math.min(1800,(x-area.left)*1800/area.width()));}
        private float v(float y){return Math.max(0,Math.min(900,(y-area.top)*900/area.height()));}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(working||original!=null||area.isEmpty())return false;
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                if(!area.contains(e.getX(),e.getY()))return false;
                drawing=new Path();drawing.moveTo(u(e.getX()),v(e.getY()));drawing.rLineTo(.1f,0);
                strokes.add(drawing);
            }else if(drawing==null)return false;
            if(action==MotionEvent.ACTION_CANCEL){strokes.remove(drawing);drawing=null;sync();}
            else{
                for(int j=0;j<e.getHistorySize();j++)drawing.lineTo(u(e.getHistoricalX(j)),v(e.getHistoricalY(j)));
                drawing.lineTo(u(e.getX()),v(e.getY()));
                if(action==MotionEvent.ACTION_UP){drawing=null;sync();}
            }
            invalidate();return true;
        }
    }
}
