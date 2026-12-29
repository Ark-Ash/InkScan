package ink.scan;

import android.app.Dialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

import static ink.scan.Lang.t;
import static ink.scan.UI.*;

/** Edit an immutable page with a scored mask and a reversible stack of rectangular exceptions. */
final class InkRemoval {
    private static final int[] THRESHOLDS={80,60,42,101};
    private final Main a;
    private final File page;
    private final StrokeMask mask;
    private final Bitmap original,result;
    private final int[] rgb;
    private final byte[] overrides;
    private final List<Patch> edits=new ArrayList<>();
    private final Dialog dialog;
    private final Board board;
    private final TextView[] levels=new TextView[4],tools=new TextView[3];
    private TextView notice,compare,undo;
    private int level=1,tool;
    private boolean before;

    static void open(Main a,File page){
        Bitmap[] source={null},preview={null};
        StrokeMask[] model={null};
        int[][] pixels={null};
        a.work(t("正在定位手写笔迹…","Finding handwriting…"),()->{
            source[0]=Imaging.read(page,StrokeMask.SIDE);
            int w=source[0].getWidth(),h=source[0].getHeight();
            int[] rgb=pixels[0]=new int[w*h];
            source[0].getPixels(rgb,0,w,0,0,w,h);
            try(InputStream in=a.getResources().openRawResource(R.raw.hand_model)){
                model[0]=new StrokeMask(rgb,w,h,in);
            }
            preview[0]=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            preview[0].setPixels(model[0].clean(rgb,w,h,THRESHOLDS[1],null),0,w,0,0,w,h);
        },()->new InkRemoval(a,page,source[0],preview[0],pixels[0],model[0]).show());
    }
    private InkRemoval(Main a,File file,Bitmap src,Bitmap dst,int[] pixels,StrokeMask model){
        this.a=a;page=file;original=src;result=dst;rgb=pixels;mask=model;
        overrides=new byte[mask.w*mask.h];
        dialog=new Dialog(a,a.bg==NIGHT?R.style.InkDark:R.style.Ink);
        dialog.setOwnerActivity(a);dialog.setCanceledOnTouchOutside(false);
        board=new Board();
        dialog.setOnDismissListener(d->{board.image=null;original.recycle();result.recycle();});
    }
    private TextView button(LinearLayout parent,String name,Runnable run){
        TextView v=a.txt(name,15,a.ink,true);v.setGravity(Gravity.CENTER);
        v.setMinHeight(a.dp(48));a.pad(v,3,3);v.setOnClickListener(x->run.run());v.setFocusable(true);
        parent.addView(v,new LinearLayout.LayoutParams(0,H,1));return v;
    }
    private void show(){
        LinearLayout root=a.box(false);root.setBackgroundColor(a.bg);
        LinearLayout top=a.box(true);a.pad(top,6,4);root.addView(top,W,H);
        top.addView(a.icon(R.drawable.i_x,a.ink,t("关闭","Close"),dialog::dismiss));
        top.addView(a.txt(LocalTool.BLANK.label(),19,a.ink,true),new LinearLayout.LayoutParams(0,H,1));
        compare=a.action("",a.accent,()->{before=!before;refresh(false);});top.addView(compare);
        boolean landscape=a.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout main=a.fill(root,a.box(landscape));
        board.setContentDescription(t("去手写预览","Ink preview"));
        board.boundary=true;board.setBackgroundColor(0xff081213);a.fill(main,board);
        LinearLayout panel=a.box(false);a.pad(panel,12,8);panel.setBackgroundColor(a.tile);
        ScrollView scroll=new ScrollView(a);scroll.addView(panel);
        android.content.res.Configuration cfg=a.getResources().getConfiguration();
        boolean compact=!landscape&&(cfg.screenHeightDp<600||cfg.fontScale>1.25f);
        main.addView(scroll,landscape?a.dp(Math.min(330,cfg.screenWidthDp/2)):W,
            landscape?W:compact?a.dp(Math.min(300,cfg.screenHeightDp/2)):H);
        notice=a.txt("",13,a.sub,false);notice.setMinHeight(a.dp(38));a.pad(notice,5,2);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(notice,W,H);a.gap(panel,6);
        LinearLayout strength=a.box(true);strength.setBackground(a.round(a.bg,14));panel.addView(strength,W,H);
        String[] choices={t("保守","Gentle"),t("标准","Normal"),t("加强","Strong"),t("手动","Manual")};
        for(int i=0;i<choices.length;i++){
            int k=i;levels[i]=button(strength,choices[i],()->{
                boolean changed=level!=k;level=k;before=false;tool=k==3?2:0;refresh(changed);
            });
        }
        a.gap(panel,6);
        LinearLayout row=a.box(true);panel.addView(row,W,H);
        String[] labels={t("缩放","Zoom"),t("保留","Keep"),t("擦除","Erase")};
        for(int i=0;i<labels.length;i++){
            int k=i;tools[i]=button(row,labels[i],()->{tool=k;before=false;refresh(false);});
        }
        undo=button(row,t("撤销","Undo"),()->{
            if(!edits.isEmpty()){edits.remove(edits.size()-1);before=false;refresh(true);}
        });
        a.surface(undo,0,12);
        a.gap(panel,8);
        TextView save=a.action(t("保存副本","Save copy"),a.bg==NIGHT?NIGHT:WHITE,this::save);
        a.surface(save,a.accent,14);panel.addView(save,W,H);
        refresh(false);
        dialog.setContentView(root);dialog.show();Window win=dialog.getWindow();
        win.setLayout(W,W);win.setStatusBarColor(a.bg);win.setNavigationBarColor(a.tile);
        if(a.bg!=NIGHT)win.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    private void selected(TextView[] list,int index){
        for(int i=0;i<list.length;i++){
            boolean on=i==index;list[i].setSelected(on);
            list[i].setTextColor(on?a.accent:a.sub);a.surface(list[i],on?a.tint:0,12);
        }
    }
    private void refresh(boolean rerender){
        board.selection=null;
        if(rerender){
            Arrays.fill(overrides,(byte)0);
            for(Patch edit:edits){
                Rect r=edit.area;
                for(int j=r.top;j<r.bottom;j++)Arrays.fill(overrides,j*mask.w+r.left,j*mask.w+r.right,edit.action);
            }
            result.setPixels(mask.clean(rgb,mask.w,mask.h,THRESHOLDS[level],overrides),0,mask.w,0,0,mask.w,mask.h);
        }
        board.image=before?original:result;board.invalidate();
        selected(levels,level);selected(tools,before?0:tool);
        undo.setEnabled(!edits.isEmpty());undo.setAlpha(edits.isEmpty()?.4f:1f);
        compare.setText(before?t("查看效果","Show result"):t("查看原图","Show original"));
        String hint=before?t("原图对照中，保存时只会另存处理后的副本。","Original shown. Only the edited copy will be saved."):
            tool==1?t("拖动框选需要保留的题干或图表，恢复原图内容。","Drag to restore the original text or diagram."):
            tool==2?t("拖动框选要擦除的区域。框内印刷内容也会被擦除。","Drag to erase everything in a box, including print."):
            level==3?t("自动去手写已关闭。点「擦除」框选答案。","Automatic removal is off. Choose Erase and drag over answers."):
            mask.likely>mask.ink*.55?t("本页手写较多，题干也可能被擦掉。用「保留」框选题干，或切换到手动。","Mostly handwritten. Use Keep for questions or choose Manual."):
            mask.likely<mask.ink*.05+1?t("检测到的笔迹较少，可试试「加强」或手动擦除。","Little handwriting detected. Try Strong or erase manually."):
            t("双指放大核对题干。用「保留」恢复误擦内容，用「擦除」清理残留。","Pinch to zoom. Keep restores text. Erase clears remaining marks.");
        notice.setText(hint);
    }
    private void save(){
        if(level==3&&edits.stream().noneMatch(e->e.action>0)){
            a.toast(t("请先框选要擦除的区域","Select an area to erase first"));return;
        }
        Book out=Book.fresh(a);
        out.meta.setProperty("name",a.current.get("name")+t(" · 去手写"," · Clean"));
        int cutoff=THRESHOLDS[level];
        a.work(t("正在保存副本…","Saving copy…"),()->{
            Bitmap src=Imaging.readScan(page);
            File tmp=File.createTempFile("practice-",".jpg",a.getCacheDir());
            try{
                int w=src.getWidth(),h=src.getHeight();
                Bitmap dest=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                try{
                    int[] stripe=new int[w*64];
                    for(int row=0;row<h;row+=64){
                        int count=Math.min(64,h-row);
                        src.getPixels(stripe,0,w,0,row,w,count);
                        mask.apply(stripe,w,h,row,count,cutoff,overrides);
                        dest.setPixels(stripe,0,w,0,row,w,count);
                    }
                    Book.jpeg(dest,tmp);
                }finally{dest.recycle();}
                out.copyPage(tmp);
            }finally{src.recycle();tmp.delete();}
        },()->{dialog.dismiss();a.show(out);});
    }
    private static final class Patch{
        final Rect area;final byte action;
        Patch(Rect area,boolean erase){this.area=area;action=(byte)(erase?1:-1);}
    }
    private final class Board extends PageZoom {
        RectF selection;
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Board(){super(InkRemoval.this.a);}
        protected void onDraw(Canvas canvas){
            int start=canvas.save();super.onDraw(canvas);canvas.restoreToCount(start);
            if(selection!=null){
                RectF r=new RectF(selection);r.sort();
                int color=tool==1?0xff007f69:0xffbf3928;
                pen.setColor(color);pen.setAlpha(55);pen.setStyle(Paint.Style.FILL);canvas.drawRect(r,pen);
                pen.setColor(color);pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(a.dp(2));canvas.drawRect(r,pen);
            }
        }
        public boolean onTouchEvent(MotionEvent e){
            if(before||tool==0)return super.onTouchEvent(e);
            int event=e.getActionMasked();
            if(event==MotionEvent.ACTION_CANCEL||e.getPointerCount()>1){selection=null;invalidate();return true;}
            if(event==MotionEvent.ACTION_DOWN)selection=new RectF(e.getX(),e.getY(),e.getX(),e.getY());
            if(selection==null)return true;
            selection.right=e.getX();selection.bottom=e.getY();invalidate();
            if(event==MotionEvent.ACTION_UP){
                RectF r=selection;selection=null;r.sort();
                float pad=8*getResources().getDisplayMetrics().density;
                float m=Math.min((getWidth()-2*pad)/mask.w,(getHeight()-2*pad)/mask.h)*scale;
                if(m<=0||r.width()<a.dp(3)||r.height()<a.dp(3))return true;
                r.offset(mask.w*m/2-getWidth()/2f-dx,mask.h*m/2-getHeight()/2f-dy);
                Rect area=new Rect((int)(r.left/m),(int)(r.top/m),(int)Math.ceil(r.right/m),(int)Math.ceil(r.bottom/m));
                if(area.intersect(0,0,mask.w,mask.h)){
                    edits.add(new Patch(area,tool==2));refresh(true);
                }
            }
            return true;
        }
    }
}
