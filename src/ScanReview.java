package ink.scan;

import static ink.scan.Lang.t;
import static ink.scan.UI.*;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.File;

/** Manual captures stay private drafts until Continue or Done. Automatic batches
 * commit immediately and can reopen the last page without appending a copy. */
final class ScanReview {
    private static final int VIEW=0,EDGES=1,CROP=2,FILTER=3;
    private final Capture host;
    private final LinearLayout panel,buttons,tools,options;
    private final PageZoom image;
    private final FrameAdjuster editor;
    private final TextView status,compare,more,apply,cancel;
    private final ImageView thumb;
    private final ProgressBar progress;
    private final HorizontalScrollView filters;
    private final LinearLayout rail;
    private Bitmap scan,original,thumbnail;
    private ScanPlan current,baseline,lastPlan;
    private File input;
    private boolean rawView,pending,rendering;
    private volatile int generation;
    private int tool,position,target,selected;
    private String lastId;

    ScanReview(Capture a){
        host=a;
        thumb=new ImageView(a);
        thumb.setContentDescription(t("预览上一页","Preview last scan"));
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        a.press(thumb,a.tile,10,this::openLast);a.pad(thumb,4,4);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(a.dp(58),a.dp(76),Gravity.START|Gravity.BOTTOM);
        lp.setMargins(a.dp(12),0,0,a.dp(12));thumb.setVisibility(View.GONE);
        a.area.addView(thumb,lp);

        panel=a.box(false);panel.setBackgroundColor(NIGHT);panel.setClickable(true);
        LinearLayout bar=a.row(panel,56);a.pad(bar,8,0);
        cancel=a.action(t("取消","Cancel"),WHITE,this::cancelTool);bar.addView(cancel);
        status=a.fill(bar,a.txt("",16,WHITE,true));
        status.setMaxLines(1);status.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        compare=a.action("",MINT,()->display(!rawView));bar.addView(compare);
        apply=a.action(t("应用","Apply"),MINT,this::applyTool);bar.addView(apply);
        FrameLayout stage=a.fill(panel,new FrameLayout(a));
        image=new PageZoom(a);image.setBackgroundColor(0xff050909);
        image.setContentDescription(t("双击或双指缩放预览","Double tap or pinch to zoom"));
        stage.addView(image,W,W);
        editor=new FrameAdjuster(a);editor.clear();stage.addView(editor,W,W);
        progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(MINT));
        panel.addView(progress,W,a.dp(4));
        tools=a.row(panel,68);a.pad(tools,10,0);
        a.fill(tools,a.tool(R.drawable.i_frame,t("调边框","Edges"),WHITE,()->edit(EDGES)));
        a.fill(tools,a.tool(R.drawable.i_crop,t("裁剪","Crop"),WHITE,()->edit(CROP)));
        a.fill(tools,a.tool(R.drawable.i_filter,t("滤镜","Filters"),WHITE,()->edit(FILTER)));
        options=a.row(panel,60);a.pad(options,10,0);
        filters=new HorizontalScrollView(a);filters.setHorizontalScrollBarEnabled(false);
        rail=a.box(true);filters.addView(rail,H,W);panel.addView(filters,W,a.dp(112));

        buttons=a.row(panel,70);a.pad(buttons,10,0);
        button(t("重拍","Retake"),this::retake);
        more=button(t("继续扫描","Continue"),()->save(false));
        a.gap(buttons,6);
        TextView finish=button(t("完成","Done"),()->save(true));
        finish.setTextColor(NIGHT);a.press(finish,MINT,24,()->save(true));
        panel.setVisibility(View.GONE);
        a.addContentView(panel,new ViewGroup.LayoutParams(W,W));
    }
    private TextView button(String text,Runnable click){
        TextView v=host.action(text,WHITE,click);host.pad(v,3,0);
        v.setMaxLines(1);v.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        buttons.addView(v,new LinearLayout.LayoutParams(0,host.dp(50),1));
        return v;
    }
    boolean visible(){return panel.getVisibility()==View.VISIBLE;}
    private void loading(boolean value){
        rendering=value;progress.setVisibility(value?View.VISIBLE:View.INVISIBLE);
        apply.setEnabled(!value);apply.setAlpha(value?.4f:1f);
    }
    private void controls(int next){
        tool=next;
        boolean viewing=next==VIEW;
        status.setGravity(viewing?Gravity.CENTER_VERTICAL:Gravity.CENTER);
        cancel.setVisibility(viewing?View.GONE:View.VISIBLE);
        apply.setVisibility(viewing?View.GONE:View.VISIBLE);
        compare.setVisibility(viewing?View.VISIBLE:View.GONE);
        tools.setVisibility(viewing?View.VISIBLE:View.GONE);
        buttons.setVisibility(viewing?View.VISIBLE:View.GONE);
        filters.setVisibility(next==FILTER?View.VISIBLE:View.GONE);
        options.setVisibility(next==EDGES||next==CROP?View.VISIBLE:View.GONE);
        more.setVisibility(host.multi?View.VISIBLE:View.GONE);
    }
    void begin(int index){
        generation++;position=index;
        host.root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        panel.setVisibility(View.VISIBLE);controls(VIEW);
        compare.setVisibility(View.GONE);buttons.setVisibility(View.INVISIBLE);tools.setVisibility(View.INVISIBLE);
        status.setText(t("正在生成预览…","Preparing preview…"));
        image.show(null);loading(true);
    }
    void quick(Bitmap bmp){
        if(!visible()||host.isDestroyed())return;
        image.show(bmp);status.setText(t("正在识别纸张…","Finding edges…"));
    }
    void present(File source,int replace,ScanPlan plan,Bitmap photo,Bitmap result,boolean draft){
        input=source;target=replace;pending=draft;current=baseline=plan;
        scan=result;original=photo;
        loading(false);controls(VIEW);display(false);
        if(draft&&host.getIntent().getBooleanExtra("startCrop",false))edit(CROP);
    }
    void hide(){
        generation++;panel.setVisibility(View.GONE);editor.clear();rail.removeAllViews();
        host.root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        scan=original=null;image.show(null);current=baseline=null;input=null;pending=false;
    }
    void saved(int index,Bitmap bmp,ScanPlan plan){
        lastId=host.book.ids.get(index);lastPlan=plan;thumbnail=bmp;
        thumb.setImageBitmap(bmp);thumb.setVisibility(bmp==null?View.GONE:View.VISIBLE);
    }
    private void openLast(){
        if(host.busy||host.shooting||host.focusing||lastId==null||lastPlan==null)return;
        int index=host.book.ids.indexOf(lastId);
        if(index<host.first)return;
        host.rearm();host.gate.restart();begin(index);image.show(thumbnail);
        load(host.book.original(lastId),index,lastPlan,false);
    }
    private void load(File source,int replace,ScanPlan plan,boolean draft){
        int token=++generation;
        host.io.execute(()->{
            Bitmap photo=decode(source,1920);
            Bitmap result=photo==null?null:render(photo,plan);
            host.runOnUiThread(()->{
                if(!active(token))return;
                if(result==null){
                    hide();host.toast(t("预览读取失败，请重新拍摄","Cannot load preview. Try again."));return;
                }
                present(source,replace,plan,photo,result,draft);
            });
        });
    }
    private boolean active(int token){
        return !host.isDestroyed()&&!host.isFinishing()&&token==generation&&visible();
    }
    static Bitmap decode(File file,int limit){
        try{return Imaging.read(file,limit);}catch(Exception|OutOfMemoryError ignored){return null;}
    }
    private static Bitmap render(Bitmap source,ScanPlan plan){
        try{return Imaging.renderScan(source,plan);}catch(RuntimeException|OutOfMemoryError ignored){return null;}
    }
    private void display(boolean raw){
        rawView=raw;image.show(raw?original:scan);
        status.setText((raw?t("原图","Original"):Capture.names()[current.mode])+"  ·  "+(position+1));
        compare.setText(raw?t("看成片","View scan"):t("看原图","Original"));
    }

    private void edit(int next){
        if(host.busy||rendering||current==null)return;
        controls(next);options.removeAllViews();rawView=false;
        if(next==FILTER){
            status.setText(t("选择滤镜","Filters"));image.show(scan);makeFilters();return;
        }
        if(next==EDGES){
            status.setText(t("调整纸张边框","Page edges"));editor.show(original,current.frame,false);
            host.fill(options,host.action(t("自动识别","Auto edges"),MINT,()->editor.reset(current.detected)));
            host.fill(options,host.action(t("使用整图","Full image"),WHITE,()->editor.reset(ScanPlan.full())));
        }else{
            status.setText(t("裁剪页面","Crop page"));
            host.fill(options,host.action(t("重置裁剪","Reset crop"),MINT,()->editor.reset(ScanPlan.full())));
            ScanPlan uncut=current.withTrim(ScanPlan.full());
            if(current.sameAs(uncut))editor.show(scan,current.trim,true);
            else{
                options.setVisibility(View.INVISIBLE);
                preview(uncut,b->{editor.show(b,current.trim,true);options.setVisibility(View.VISIBLE);});
            }
        }
    }
    private void preview(ScanPlan plan,java.util.function.Consumer<Bitmap> use){
        int token=++generation;
        Bitmap source=original;loading(true);
        host.io.execute(()->{
            if(token!=generation)return;
            Bitmap result=render(source,plan);
            host.runOnUiThread(()->{
                if(!active(token))return;
                loading(false);
                if(result!=null)use.accept(result);
                else{cancelTool();host.toast(t("无法预览调整，请缩小调整范围","Cannot preview that change."));}
            });
        });
    }
    private void makeFilters(){
        rail.removeAllViews();selected=current.mode;
        String[] names=Capture.names();
        ImageView[] icons=new ImageView[names.length];
        for(int i=0;i<names.length;i++){
            final int k=i;
            LinearLayout card=host.box(false);card.setGravity(Gravity.CENTER);
            icons[i]=new ImageView(host);icons[i].setScaleType(ImageView.ScaleType.FIT_CENTER);
            card.addView(icons[i],W,host.dp(58));host.gap(card,4);
            TextView name=host.txt(names[i],13,WHITE,false);name.setGravity(Gravity.CENTER);
            name.setSingleLine();name.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            card.addView(name,W,host.dp(23));
            rail.addView(card,host.dp(88),host.dp(100));
            host.press(card,0,12,()->{
                if(k==selected)return;
                selected=k;highlight();
                preview(current.withMode(k),image::show);
            });
        }
        highlight();
        Bitmap source=original;ScanPlan plan=current;
        host.io.execute(()->{
            try{
                float factor=Math.min(1,270f/Math.max(source.getWidth(),source.getHeight()));
                Bitmap small=Bitmap.createScaledBitmap(source,Math.max(1,Math.round(factor*source.getWidth())),Math.max(1,Math.round(factor*source.getHeight())),true);
                for(int k=0;k<icons.length;k++){
                    Bitmap b=render(small,plan.withMode(k));ImageView icon=icons[k];
                    host.runOnUiThread(()->{if(tool==FILTER&&icon.isAttachedToWindow())icon.setImageBitmap(b);});
                }
                if(small!=source)small.recycle();
            }catch(RuntimeException|OutOfMemoryError ignored){/* Labels still work without thumbnails. */}
        });
    }
    private void highlight(){
        for(int i=0;i<rail.getChildCount();i++){
            LinearLayout card=(LinearLayout)rail.getChildAt(i);
            boolean active=i==selected;card.setSelected(active);
            card.setBackground(host.round(active?host.tint:0,12));
            ((TextView)card.getChildAt(2)).setTextColor(active?MINT:WHITE);
        }
        View active=rail.getChildAt(selected);
        filters.post(()->{if(tool==FILTER)filters.smoothScrollTo(active.getLeft()+(active.getWidth()-filters.getWidth())/2,0);});
    }
    private void applyTool(){
        if(rendering)return;
        if(tool==FILTER){
            current=current.withMode(selected);scan=image.image;cancelTool();return;
        }
        ScanPlan next=tool==EDGES?current.withFrame(editor.selection()):current.withTrim(editor.selection());
        if(current.sameAs(next)){cancelTool();return;}
        editor.setEnabled(false);options.setVisibility(View.INVISIBLE);
        preview(next,b->{current=next;scan=b;cancelTool();});
    }
    private void cancelTool(){
        generation++;loading(false);editor.setEnabled(true);editor.clear();rail.removeAllViews();
        controls(VIEW);display(false);
    }
    boolean back(){
        if(!visible())return false;
        if(host.busy||current==null)return true;
        if(tool!=VIEW)cancelTool();
        else save(!host.multi);
        return true;
    }
    private void retake(){
        if(host.busy||current==null)return;
        if(pending)input.delete();
        host.resumeScan(target,true);
    }
    private void save(boolean done){
        if(host.busy||rendering||current==null)return;
        if(!pending&&current.sameAs(baseline)){finish(done);return;}
        ScanPlan plan=current;File source=input;
        int replace=target,index=position;
        boolean discard=pending;
        Bitmap[] small=new Bitmap[1];
        host.work(t("正在保存高清成片…","Saving full scan…"),()->{
            Bitmap full=Imaging.readScan(source);
            try{host.book.addScan(full,plan,source,replace);}
            finally{full.recycle();}
            if(discard)source.delete();
            small[0]=decode(host.book.page(host.book.ids.get(index)),200);
        },()->{
            pending=false;
            saved(index,small[0],plan);
            host.replaced=host.replace>=0;host.updateDone();
            finish(done);
        });
    }
    private void finish(boolean done){
        if(done){hide();host.leave();}
        else host.resumeScan(-1,false);
    }
    void saveState(Bundle state){
        if(!visible()||current==null||!pending)return;
        state.putString("draft",input.getName());state.putInt("draftTarget",target);
        state.putInt("draftMode",current.mode);state.putFloatArray("draftFound",current.detected);
        state.putFloatArray("draftFrame",current.frame);state.putFloatArray("draftTrim",current.trim);
    }
    void restore(Bundle state){
        if(state==null||!state.containsKey("draft"))return;
        File file=new File(host.getCacheDir(),new File(state.getString("draft")).getName());
        if(!file.isFile())return;
        int replace=state.getInt("draftTarget",-1);
        ScanPlan plan=new ScanPlan(state.getFloatArray("draftFound"),state.getInt("draftMode",1))
            .withFrame(state.getFloatArray("draftFrame")).withTrim(state.getFloatArray("draftTrim"));
        begin(replace<0?host.book.ids.size():replace);
        load(file,replace,plan,true);
    }
}
