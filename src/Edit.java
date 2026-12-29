package ink.scan;
import static ink.scan.Lang.t;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Edit extends Activity {
    private static final int BG = Design.NIGHT, PANEL = Design.PANEL, MINT = Design.MINT;
    private static final int FILTER = 0, CROP = 1, LEVELS = 2, PEN = 3, ROTATE = 4, WATER = 5;
    private static final float[] FULL = {0,0,1,0,1,1,0,1};
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayList<Mark> marks = new ArrayList<>();
    private File page, original, input, cachedFile;
    private Bitmap source, preview;
    private Board board;
    private LinearLayout tools, options;
    private ProgressBar spinner;
    private TextView saveButton;
    private View shield;
    private float[] quad = FULL.clone(), auto;
    private int mode, turn, brightness, contrast, tool, brush;
    private String stamp = "";
    private boolean saving, ready;
    private volatile int revision;

    private int dp(float n) { return Math.round(getResources().getDisplayMetrics().density*n); }
    private LinearLayout row() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        return bar;
    }
    private TextView label(String name, int color, int size) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }
    private void fill(LinearLayout bar, View child) {
        bar.addView(child, new LinearLayout.LayoutParams(0,-1,1));
    }
    private ImageView icon(int id, int color, String description) {
        ImageView v = new ImageView(this);
        v.setImageResource(id);
        v.setColorFilter(color);
        v.setContentDescription(description);
        return v;
    }
    private void toast(String message) { Toast.makeText(this,message,Toast.LENGTH_SHORT).show(); }

    @Override protected void onCreate(Bundle state) {
        setTheme(R.style.InkDark);
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        page = new File(getIntent().getStringExtra("page"));
        String path = getIntent().getStringExtra("original");
        original = path == null ? page : new File(path);
        auto = getIntent().getFloatArrayExtra("quad");
        if (!valid(auto)) auto = null;
        input = page.isFile() && page.length()>0 ? page : original;
        mode = getIntent().getIntExtra("mode",0);
        int initialPanel = getIntent().getIntExtra("panel",0);
        if(initialPanel==6){initialPanel=PEN;brush=4;}
        tool = initialPanel==WATER?FILTER:initialPanel;
        if (input == original && auto != null) quad = auto.clone();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        LinearLayout body = row();
        body.setOrientation(LinearLayout.VERTICAL);
        root.addView(body,-1,-1);
        LinearLayout header = row();
        ImageView cancel = icon(R.drawable.i_x,Color.WHITE,t("取消","Cancel"));
        cancel.setOnClickListener(v -> finish());
        header.addView(cancel,dp(60),-1);
        fill(header,label(t("编辑页面","Edit page"),Color.WHITE,17));
        saveButton = label(t("保存","Save"),BG,16);
        GradientDrawable solid=new GradientDrawable();solid.setColor(MINT);solid.setCornerRadius(dp(16));
        saveButton.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x44006451),solid,null));
        saveButton.setOnClickListener(v -> save());
        header.addView(saveButton,dp(72),dp(48));header.setPadding(0,0,dp(12),0);
        body.addView(header,-1,dp(56));

        board = new Board();
        body.addView(board,new LinearLayout.LayoutParams(-1,0,1));
        options = row();
        options.setOrientation(LinearLayout.VERTICAL);
        body.addView(options,-1,dp(104));
        tools = row();
        tools.setBackgroundColor(PANEL);
        body.addView(tools,-1,dp(78));
        shield = new View(this);
        shield.setClickable(true);
        shield.setBackgroundColor(0x99000000);
        shield.setVisibility(View.GONE);
        root.addView(shield,-1,-1);
        spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(MINT));
        root.addView(spinner, new FrameLayout.LayoutParams(dp(40),dp(40),Gravity.CENTER));
        setContentView(root);
        controls();
        refresh();
        if(initialPanel==WATER)board.post(()->choose(WATER));
    }

    private SignatureSheet signature;
    private Mark placing;
    private void openSignature(boolean strokes){
        if(!ready||saving||signature!=null)return;
        Bitmap ink=null;
        if(strokes){
            int w=preview.getWidth(),h=preview.getHeight();
            float zoom=2048f/Math.max(w,h);
            w=Math.max(1,Math.round(w*zoom));h=Math.max(1,Math.round(h*zoom));
            try{
                ink=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(ink);
                RectF bounds=new RectF(0,0,w,h);
                Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                boolean found=false;
                for(Mark mark:marks)if(mark.pen<3){
                    mark.paint(canvas,bounds,paint,ink);found=true;
                }
                if(!found){ink.recycle();toast(t("请先在本页书写签名","Write a signature on the page first"));return;}
            }catch(OutOfMemoryError e){toast(t("内存不足","Low memory"));return;}
        }
        signature=new SignatureSheet(this,ink,strokes?null:this::placeSignature);
        signature.setOnDismissListener(d->signature=null);
        signature.show();
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(signature!=null)signature.result(request,result,data);
    }
    private void placeSignature(Bitmap image){
        placing=new Mark(5);placing.image=image;
        placing.resize(.34f,preview.getWidth()/(float)preview.getHeight());
        marks.add(placing);controls();board.invalidate();
    }
    private void placementControls(){
        options.addView(label(t("拖动签名定位，滑动调整大小","Drag to position. Slide to resize."),0xffb9cac6,13),-1,dp(38));
        LinearLayout line=row();
        chip(line,t("移除","Remove"),false,()->{marks.remove(placing);placing=null;controls();board.invalidate();});
        SeekBar size=new SeekBar(this);
        size.setMax(84);size.setProgress(Math.max(0,Math.round(placing.width*100)-6));
        size.setProgressTintList(ColorStateList.valueOf(MINT));size.setThumbTintList(ColorStateList.valueOf(MINT));
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){}
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(user&&placing!=null){
                    placing.resize((n+6)/100f,preview.getWidth()/(float)preview.getHeight());
                    board.invalidate();
                }
            }
        });
        fill(line,size);
        chip(line,t("完成","Done"),true,()->{placing=null;controls();board.invalidate();});
        options.addView(line,-1,dp(48));
    }

    private void controls() {
        tools.removeAllViews();
        int[] icons = {R.drawable.i_filter,R.drawable.i_crop,R.drawable.i_sliders_horizontal,
                R.drawable.i_signature,R.drawable.i_rotate_cw,R.drawable.i_stamp};
        String[] names = {t("滤镜","Filters"),t("裁剪","Crop"),t("调节","Adjust"),t("签批","Mark up"),t("旋转","Rotate"),t("水印","Stamp")};
        for (int i=0; i<names.length; i++) {
            final int index = i;
            int color = tool==i ? MINT : 0xffdae3e1;
            LinearLayout box = row();
            box.setOrientation(LinearLayout.VERTICAL);
            box.addView(icon(icons[i],color,names[i]),dp(23),dp(23));
            TextView item=label(names[i],color,12);
            item.setMaxLines(1);
            item.setAutoSizeTextTypeUniformWithConfiguration(10,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            box.addView(item,-1,dp(26));
            box.setSelected(tool==i);box.setContentDescription(names[i]);
            GradientDrawable bg=new GradientDrawable();
            bg.setColor(tool==i?0xff16443d:PANEL);bg.setCornerRadius(dp(14));
            box.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x4455cbb0),bg,null));
            box.setOnClickListener(v -> choose(index));
            fill(tools,box);
        }
        options.removeAllViews();
        if(tool==PEN&&placing!=null){placementControls();return;}
        LinearLayout choices = row();
        if (tool == LEVELS) {
            slider(t("亮度","Brightness"),brightness,true);
            slider(t("对比度","Contrast"),contrast,false);
        } else {
            if (tool == CROP) {
                options.addView(label(t("拖动四角框选页面 · 切换工具查看效果","Drag the corners, then switch tools to preview"),0xffb9cac6,13),-1,dp(38));
                chip(choices,t("全选","Full page"),false,() -> {quad = FULL.clone(); board.invalidate();});
                if (auto != null && original.isFile()) chip(choices,t("自动裁剪","Auto crop"),false,
                        () -> restore(auto));
                if (original.isFile()) chip(choices,t("恢复原图","Reset to original"),false,() -> restore(FULL));
                chip(choices,t("应用","Apply"),true,() -> choose(FILTER));
            } else if (tool == PEN) {
                String hint = brush == 4 ? t("框住杂点，用四周纸色填补","Box a spot to fill it with nearby paper color") : brush == 3 ? t("拖出黑框遮挡内容 · 本地原图仍会保留","Drag a black box. The original stays on the device.") : t("直接书写后点「签名去白底」可导出笔迹","Write here, then tap Signature PNG to export ink");
                options.addView(label(hint,0xffb9cac6,13),-1,dp(38));
                chip(choices,t("签名去白底","Signature PNG"),true,()->{
                    for(Mark m:marks)if(m.pen<3){openSignature(true);return;}
                    openSignature(false);
                });
                chip(choices,t("插入签名","Insert signature"),false,()->openSignature(false));
                String[] pens = {t("黑笔","Black"),t("红笔","Red"),t("蓝笔","Blue"),t("遮挡","Cover"),t("擦除","Erase")};
                for (int i=0; i<pens.length; i++) {
                    final int n = i;
                    chip(choices,pens[i],brush==i,() -> {brush=n; controls();});
                }
                chip(choices,t("撤销","Undo"),false,() -> {
                    if (!marks.isEmpty()) marks.remove(marks.size()-1);
                    board.invalidate();
                });
            } else {
                String[] filters = {t("原色","Original"),t("笔记净化","Clean notes"),t("黑白","B&W"),t("去横线","Remove lines"),t("增色","Vivid"),t("去彩笔","Remove color"),t("锐化","Sharpen"),t("铅笔增强","Pencil"),t("淡化透字","Less bleed")};
                options.addView(label(mode==5 ? t("会同时去除彩色图文，请核对后保存","Removes printed colors too. Check before saving.") :
                        mode==8?t("深色笔迹适用，浅色批注可能变淡","For dark ink. Light notes may fade."):mode==7?t("保留铅笔、细线和浅色批注","Keep pencil strokes, fine lines and light notes"):mode==3?t("请检查与横线重合的公式","Check formulas where they cross ruled lines"):t("选择滤镜查看效果","Select a filter to preview"),0xffb9cac6,13),-1,dp(38));
                for (int i=0; i<filters.length; i++) {
                    final int n = i;
                    chip(choices,filters[i],mode==i,() -> {mode=n; controls(); refresh();});
                }
            }
            HorizontalScrollView scroll = new HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setFillViewport(true);
            scroll.addView(choices,-2,-1);
            options.addView(scroll,-1,dp(48));
            if (tool==PEN && brush>=3) {
                scroll.post(()->scroll.fullScroll(View.FOCUS_RIGHT));
            } else if (tool==FILTER && mode>=2) {
                final int selected=mode;
                scroll.post(()->{
                    View chip=choices.getChildAt(selected);
                    if(chip!=null)scroll.scrollTo(chip.getLeft()-(scroll.getWidth()-chip.getWidth())/2,0);
                });
            }
        }
    }

    private void chip(LinearLayout bar, String text, boolean selected, Runnable action) {
        TextView t = label(text,selected ? BG : Color.WHITE,14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(20));
        bg.setColor(selected ? MINT : PANEL);
        t.setSelected(selected);t.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x4455cbb0),bg,null));
        t.setPadding(dp(13),0,dp(13),0);
        t.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2,dp(48));
        lp.setMargins(dp(3),0,dp(3),0);
        bar.addView(t,lp);
    }

    private void slider(String name, int value, boolean bright) {
        LinearLayout line = row();
        TextView title = label(name + "  " + value,Color.WHITE,13);
        line.addView(title,dp(Lang.english()?115:94),-1);
        SeekBar slider = new SeekBar(this);
        slider.setMax(200);
        slider.setProgress(100+value);
        slider.setProgressTintList(ColorStateList.valueOf(MINT));
        slider.setThumbTintList(ColorStateList.valueOf(MINT));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
            public void onProgressChanged(SeekBar s,int progress,boolean user) {
                if (!user) return;
                int n=progress-100;
                if (bright) brightness=n; else contrast=n;
                title.setText(name + "  " + n);
                refresh();
            }
        });
        fill(line,slider);
        line.setPadding(0,0,dp(12),0);
        options.addView(line,-1,dp(48));
    }

    private void restore(float[] crop) {
        new AlertDialog.Builder(this).setTitle(t("从原图重新编辑？","Start again from the original?"))
                .setMessage(t("将重置已应用的滤镜、旋转、签批和遮挡。保存后生效。","Filters, rotation, markup and covered areas will reset when you save."))
                .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("继续","Continue"),(d,w) -> {
                    input=original;
                    quad=crop.clone();
                    mode=turn=brightness=contrast=0;
                    stamp="";
                    marks.clear();
                    refresh();
                }).show();
    }

    private void choose(int next) {
        if(placing!=null){placing=null;board.invalidate();controls();}
        if (next==WATER) {
            EditText text = new EditText(this);
            text.setSingleLine();
            text.setHint(t("例如：仅供学习使用","For study only"));
            text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
            text.setText(stamp);
            new AlertDialog.Builder(this).setTitle(t("文字水印","Text watermark")).setView(text)
                    .setNegativeButton(t("取消","Cancel"),null)
                    .setNeutralButton(t("移除","Remove"),(d,w) -> {stamp="";board.invalidate();})
                    .setPositiveButton(t("应用","Apply"),(d,w) -> {
                        stamp=text.getText().toString().trim();
                        if (tool==CROP) choose(FILTER);
                        board.invalidate();
                    }).show();
            return;
        }
        if (next==CROP && !marks.isEmpty()) {
            new AlertDialog.Builder(this).setMessage(t("重新裁剪会清除本次签批和遮挡，是否继续？","Cropping again will discard new markup and covered areas. Continue?"))
                    .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("继续","Continue"),(d,w) -> {
                        marks.clear(); choose(CROP);
                    }).show();
            return;
        }
        boolean redraw = tool==CROP || next==CROP || next==ROTATE;
        if (next==ROTATE) {
            turn=(turn+90)%360;
            for (Mark mark : marks) mark.rotate();
            if (tool==CROP) tool=FILTER;
        } else tool=next;
        controls();
        if (redraw) refresh();
    }

    private void refresh() {
        int ticket = ++revision;
        boolean crop = tool==CROP;
        File file = input;
        int angle=turn, filter=mode, b=brightness, c=contrast;
        float[] q=quad.clone();
        ready=false;
        saveButton.setAlpha(.45f);
        spinner.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            if (ticket!=revision) return;
            try {
                if (!file.equals(cachedFile)) {
                    Bitmap fresh = Imaging.read(file,Math.min(2048,Imaging.previewLimit()));
                    if (source!=null) source.recycle();
                    source=fresh;
                    cachedFile=file;
                }
                Bitmap result = crop ? source.copy(Bitmap.Config.ARGB_8888,false)
                        : Imaging.render(source,q,angle,filter,b,c);
                runOnUiThread(() -> {
                    if (ticket!=revision || isFinishing()) { result.recycle(); return; }
                    preview=result;
                    board.invalidate();
                    spinner.setVisibility(View.GONE);
                    saveButton.setAlpha(1);
                    ready=true;
                });
            } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(() -> {
                    if (ticket!=revision) return;
                    spinner.setVisibility(View.GONE);
                    toast(t("无法预览这张图片，请选择其他页面","Cannot preview this image. Select another page."));
                });
            }
        });
    }

    private void save() {
        if (!ready || saving) return;
        saving=true;
        shield.setVisibility(View.VISIBLE);
        spinner.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            File tmp=null;
            Bitmap full=null, output=null;
            try {
                full = Imaging.readScan(input);
                output = Imaging.render(full,quad,turn,mode,brightness,contrast);
                full.recycle();
                paintMarks(new Canvas(output),new RectF(0,0,output.getWidth(),output.getHeight()),output);
                tmp=File.createTempFile("edit-", ".tmp",page.getParentFile());
                try (FileOutputStream stream=new FileOutputStream(tmp)) {
                    if (!output.compress(Bitmap.CompressFormat.JPEG,Imaging.SCAN_JPEG,stream)) throw new IOException();
                    stream.getFD().sync();
                }
                Files.move(tmp.toPath(),page.toPath(),StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                runOnUiThread(() -> {setResult(RESULT_OK);finish();});
            } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(() -> {
                    saving=false;
                    shield.setVisibility(View.GONE);
                    spinner.setVisibility(View.GONE);
                    toast(t("保存失败，原页面已保留","Could not save. Original page kept."));
                });
            } finally {
                if (tmp!=null) tmp.delete();
                if (full!=null && !full.isRecycled()) full.recycle();
                if (output!=null) output.recycle();
            }
        });
    }

    @Override public void onBackPressed() { if (!saving) super.onBackPressed(); }
    @Override protected void onDestroy() {
        if(signature!=null)signature.dismiss();
        revision++;
        worker.execute(() -> {if (source!=null) source.recycle();});
        worker.shutdown();
        super.onDestroy();
    }
    static boolean valid(float[] q){return ScanPlan.valid(q);}

    private static final class Mark {
        final int pen;
        final ArrayList<PointF> points = new ArrayList<>();
        Mark(int pen) { this.pen=pen; }
        Bitmap image;
        int rotation;
        float cx=.5f,cy=.65f,width,height;
        void move(float x,float y){
            cx=Math.max(width/2,Math.min(1-width/2,x));
            cy=Math.max(height/2,Math.min(1-height/2,y));
        }
        void resize(float size,float aspect){
            width=size;
            height=size*aspect*image.getHeight()/image.getWidth();
            if(height>.90f){width*=.90f/height;height=.90f;}
            move(cx,cy);
        }
        RectF rect(RectF area){
            float x=area.left+cx*area.width(),y=area.top+cy*area.height();
            float w=width*area.width()/2,h=height*area.height()/2;
            return new RectF(x-w,y-h,x+w,y+h);
        }
        void paintSignature(Canvas canvas,RectF area){
            RectF r=rect(area);
            canvas.save();canvas.translate(r.centerX(),r.centerY());canvas.rotate(rotation);
            float w=(rotation%180==0?r.width():r.height())/2;
            float h=(rotation%180==0?r.height():r.width())/2;
            canvas.drawBitmap(image,null,new RectF(-w,-h,w,h),new Paint(Paint.FILTER_BITMAP_FLAG|Paint.ANTI_ALIAS_FLAG));
            canvas.restore();
        }

        void rotate() {
            if(image!=null){
                rotation=(rotation+90)%360;
                float old=cx;cx=1-cy;cy=old;
                old=width;width=height;height=old;
                return;
            }
            for (PointF pt : points) pt.set(1-pt.y,pt.x);
        }
        void paint(Canvas canvas, RectF area, Paint p,Bitmap paper) {
            if(this.image!=null){paintSignature(canvas,area);return;}
            float w=area.width(), h=area.height();
            PointF first=points.get(0), last=points.get(points.size()-1);
            float x=area.left+w*first.x, y=area.top+h*first.y;
            p.setColor(pen==1 ? 0xffc52132 : pen==2 ? 0xff1644be : Color.BLACK);
            if (pen>=3) {
                float endX=area.left+w*last.x, endY=area.top+h*last.y;
                if(pen==4){
                    int[] colors=new int[4];
                    for(int i=0;i<4;i++){
                        float u=i%2==0?Math.min(first.x,last.x)-.004f:Math.max(first.x,last.x)+.004f;
                        float v=i<2?Math.min(first.y,last.y)-.004f:Math.max(first.y,last.y)+.004f;
                        int px=Math.round(Math.max(0,Math.min(1,u))*(paper.getWidth()-1));
                        int py=Math.round(Math.max(0,Math.min(1,v))*(paper.getHeight()-1));
                        colors[i]=paper.getPixel(px,py);
                    }
                    Bitmap patch=Bitmap.createBitmap(colors,2,2,Bitmap.Config.ARGB_8888);
                    canvas.drawBitmap(patch,null,new RectF(Math.min(x,endX),Math.min(y,endY),Math.max(x,endX),Math.max(y,endY)),new Paint(3));
                    return;
                }
                p.setStyle(Paint.Style.FILL);
                p.setAntiAlias(false);
                canvas.drawRect(Math.min(x,endX),Math.min(y,endY),Math.max(x,endX),
                        Math.max(y,endY),p);
            } else {
                p.setAntiAlias(true);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStrokeWidth(Math.max(1f,Math.min(w,h)*.0035f));
                if (points.size()==1) { canvas.drawPoint(x,y,p); return; }
                Path path = new Path();
                path.moveTo(x,y);
                for (PointF pt : points) path.lineTo(area.left+w*pt.x,area.top+h*pt.y);
                canvas.drawPath(path,p);
            }
        }
    }

    private void paintMarks(Canvas canvas, RectF area,Bitmap image) {
        canvas.save();
        canvas.clipRect(area);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (!stamp.isEmpty()) {
            p.setColor(0x503c5150);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(area.width(),area.height())*.075f);
            if (p.measureText(stamp)>area.width()*.82f)
                p.setTextSize(p.getTextSize()*area.width()*.82f/p.measureText(stamp));
            canvas.save();
            canvas.rotate(-24,area.centerX(),area.centerY());
            for (int i=-1;i<=1;i++) canvas.drawText(stamp,area.centerX(),
                    area.centerY()+area.height()*.27f*i+p.getTextSize()*.35f,p);
            canvas.restore();
        }
        for (Mark m : marks) m.paint(canvas,area,p,image);
        canvas.restore();
    }

    private final class Board extends View {
        final RectF area = new RectF();
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        int grip=-1;
        Mark drawing;
        float offsetX,offsetY;
        Board() { super(Edit.this); }

        @Override protected void onDraw(Canvas canvas) {
            if (preview==null) return;
            float w=preview.getWidth(), h=preview.getHeight();
            float scale=Math.min((getWidth()-dp(42))/w,(getHeight()-dp(42))/h);
            if (scale<=0) return;
            float left=(getWidth()-w*scale)/2, top=(getHeight()-h*scale)/2;
            area.set(left,top,left+w*scale,top+h*scale);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawBitmap(preview,null,area,paint);
            if (tool!=CROP) {
                paintMarks(canvas,area,preview);
                if(placing!=null){
                    paint.setColor(MINT);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(1.5f));
                    canvas.drawRect(placing.rect(area),paint);
                }
                return;
            }
            Path outline = new Path();
            outline.moveTo(x(0),y(0));
            for(int i=2;i<8;i+=2) outline.lineTo(x(i),y(i));
            outline.close();
            canvas.save();
            canvas.clipOutPath(outline);
            canvas.drawColor(0x8c101b1b);
            canvas.restore();
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(MINT);
            canvas.drawPath(outline,paint);
            paint.setStyle(Paint.Style.FILL);
            for (int i=0;i<8;i+=2) {
                paint.setColor(MINT);
                canvas.drawCircle(x(i),y(i),dp(grip==i?13:10),paint);
                paint.setColor(BG);
                canvas.drawCircle(x(i),y(i),dp(4),paint);
            }
        }

        float x(int i) { return area.left+quad[i]*area.width(); }
        float y(int i) { return area.top+quad[i+1]*area.height(); }
        float clamp(float v) { return Math.min(1,Math.max(0,v)); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!ready || saving || area.isEmpty()) return false;
            float x=event.getX(), y=event.getY();
            float u=clamp((x-area.left)/area.width()), v=clamp((y-area.top)/area.height());
            int action=event.getActionMasked();
            if (tool==CROP) {
                if (action==MotionEvent.ACTION_DOWN) {
                    grip=-1;
                    double closest=dp(48);
                    for (int i=0;i<8;i+=2) {
                        double dist=Math.hypot(x-x(i),y-y(i));
                        if (dist<closest) {closest=dist;grip=i;}
                    }
                } else if (action==MotionEvent.ACTION_MOVE && grip>=0) {
                    float[] next=quad.clone();
                    next[grip]=u;
                    next[grip+1]=v;
                    if (valid(next)) quad=next;
                } else if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) grip=-1;
            } else if(tool==PEN&&placing!=null){
                if(action==MotionEvent.ACTION_DOWN){
                    if(!area.contains(x,y))return false;
                    boolean inside=placing.rect(area).contains(x,y);
                    offsetX=inside?placing.cx-u:0;offsetY=inside?placing.cy-v:0;
                }
                if(action!=MotionEvent.ACTION_CANCEL)placing.move(u+offsetX,v+offsetY);
            } else if (tool==PEN) {
                if (action==MotionEvent.ACTION_DOWN) {
                    if (!area.contains(x,y)) return false;
                    drawing=new Mark(brush);
                    marks.add(drawing);
                }
                if (drawing==null) return false;
                if (drawing.pen>=3 && drawing.points.size()>1) drawing.points.remove(1);
                drawing.points.add(new PointF(u,v));
                if (action==MotionEvent.ACTION_CANCEL) marks.remove(drawing);
                if (action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) drawing=null;
            } else return false;
            invalidate();
            return true;
        }
    }
}
