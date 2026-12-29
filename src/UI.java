package ink.scan;
import static ink.scan.Lang.t;
import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;

abstract class UI extends Activity {
    static final int W=-1,H=-2, MINT=Design.MINT, PINE=Design.PINE, NIGHT=Design.NIGHT,WHITE=-1;
    int bg,ink,sub,tile,line,accent,tint;
    LinearLayout root;
    final ExecutorService io=Executors.newSingleThreadExecutor();
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    LinearLayout box(boolean row){
        LinearLayout b=new LinearLayout(this);b.setOrientation(row?0:1);b.setGravity(row?Gravity.CENTER_VERTICAL:Gravity.CENTER_HORIZONTAL);return b;
    }
    void screen(boolean dark){
        setTheme(dark?R.style.InkDark:R.style.Ink);
        Design d=new Design(dark);
        bg=d.bg;ink=d.ink;sub=d.sub;tile=d.tile;line=d.line;accent=d.accent;tint=d.tint;
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=box(false);root.setBackgroundColor(bg);setContentView(root);
    }
    GradientDrawable round(int c,int r){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(r));return g;}
    void surface(View v,int c,int r){
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x3555cbb0),round(c,r),round(WHITE,r)));
    }
    void press(View v,int c,int r,Runnable f){
        surface(v,c,r);
        v.setOnClickListener(a->f.run());v.setFocusable(true);
    }
    <T extends View> T fill(LinearLayout b,T v){
        b.addView(v,new LinearLayout.LayoutParams(b.getOrientation()==0?0:W,b.getOrientation()==0?W:0,1));return v;
    }
    void gap(LinearLayout b,int n){b.addView(new Space(this),dp(n),dp(n));}
    TextView txt(String s,int z,int c,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(c);t.setTextSize(z);t.setGravity(Gravity.CENTER_VERTICAL);
        if(bold)t.setTypeface(Typeface.create("sans-serif-medium",0));
        return t;
    }
    TextView action(String s,int c,Runnable f){
        TextView t=txt(s,15,c,true);pad(t,Lang.english()?8:14,0);t.setGravity(17);t.setMinWidth(dp(Design.TOUCH));t.setMinHeight(dp(Design.TOUCH));press(t,0,16,f);return t;
    }
    ImageView pic(int id,int c,int size){
        ImageView v=new ImageView(this);v.setImageResource(id);if(c!=0)v.setColorFilter(c);v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setMinimumWidth(dp(size));v.setMinimumHeight(dp(size));return v;
    }
    ImageView icon(int id,int c,String label,Runnable f){
        ImageView v=pic(id,c,48);pad(v,12,12);v.setContentDescription(label);press(v,0,24,f);return v;
    }
    LinearLayout tool(int id,String s,int c,Runnable f){
        LinearLayout b=box(false);b.setGravity(17);b.addView(pic(id,c,23),dp(23),dp(23));gap(b,5);
        TextView t=txt(s,13,c,false);b.setMinimumHeight(dp(Design.TOUCH));b.setContentDescription(s);t.setGravity(17);t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);b.addView(t);press(b,0,14,f);return b;
    }
    LinearLayout row(LinearLayout parent,int height){
        LinearLayout b=box(true);parent.addView(b,W,dp(height));return b;
    }
    LinearLayout bar(String label,Runnable back){
        LinearLayout b=row(root,64);pad(b,6,0);b.addView(icon(R.drawable.i_arrow_left,ink,t("返回","Back"),back));TextView t=fill(b,txt(label,19,ink,true));t.setSingleLine();t.setEllipsize(android.text.TextUtils.TruncateAt.END);return b;
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    void choose(String title,String[] items,java.util.function.IntConsumer f){
        ChoiceSheet.show(this,title,ChoiceSheet.items(items),-1,f);
    }
    void choose(String title,String[] items,int[] icons,java.util.function.IntConsumer f){
        ChoiceSheet.show(this,title,ChoiceSheet.items(items,icons),-1,f);
    }
    void select(String title,String[] items,int current,java.util.function.IntConsumer f){
        ChoiceSheet.show(this,title,ChoiceSheet.items(items),current,f);
    }
    void prompt(String title,String initial,java.util.function.Consumer<String> f){
        EditText e=new EditText(this);e.setSingleLine();e.setText(initial);e.selectAll();
        e.setTextSize(16);e.setTextColor(ink);e.setMinHeight(dp(Design.TOUCH));e.setContentDescription(title);
        GradientDrawable active=round(bg,14);active.setStroke(dp(2),accent);
        StateListDrawable edge=new StateListDrawable();
        edge.addState(new int[]{android.R.attr.state_focused},active);
        edge.addState(new int[]{},round(bg,14));
        e.setBackground(edge);pad(e,14,12);
        LinearLayout wrap=box(false);pad(wrap,24,10);wrap.addView(e,W,H);
        new AlertDialog.Builder(this).setTitle(title).setView(wrap).setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("确定","OK"),(d,k)->f.accept(e.getText().toString().trim())).show();
    }
    interface Task {void run() throws Exception;}
    boolean busy;
    void work(String message,Task task,Runnable after){
        if(busy)return;busy=true;
        ProgressDialog d=ProgressDialog.show(this,null,message,true,false);
        io.execute(()->{String err=null;try{task.run();}catch(Exception|OutOfMemoryError ex){err=ex instanceof OutOfMemoryError?t("内存不足，请尝试较小的图片","Low memory. Try a smaller image."):ex.getMessage()==null?t("处理失败","Processing failed"):ex.getMessage();android.util.Log.e("Ink",message,ex);}
            String error=err;runOnUiThread(()->{busy=false;if(isDestroyed()||isFinishing())return;d.dismiss();if(error==null)after.run();else toast(error);});});
    }
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}
