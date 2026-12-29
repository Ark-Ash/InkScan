package ink.scan;

import static ink.scan.Lang.t;
import static ink.scan.UI.H;
import static ink.scan.UI.W;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.function.IntConsumer;

/** One-tap choices. Keep the caller's order, including duplicate document names. */
final class ChoiceSheet {
    static final class Item {
        final String name, detail;
        final int icon;
        Item(int icon,String name){this(icon,name,null);}
        Item(int icon,String name,String detail){
            this.icon=icon;this.name=name;this.detail=detail;
        }
    }

    static Item[] items(String[] labels,int... icons){
        Item[] rows=new Item[labels.length];
        for(int i=0;i<rows.length;i++)rows[i]=new Item(i<icons.length?icons[i]:0,labels[i]);
        return rows;
    }

    static Item[] imports(){
        return new Item[]{
            new Item(R.drawable.i_image,t("完整导入","Keep full page"),
                t("保留整张图片或完整 PDF 页面","Keep full images and PDF pages.")),
            new Item(R.drawable.i_crop,t("自动裁剪","Auto crop"),
                t("识别纸张边缘，裁掉多余背景","Trim the background around the page.")),
            new Item(R.drawable.i_wand_sparkles,t("笔记净化","Clean up notes"),
                t("自动裁剪，淡化阴影，突出笔迹","Crop and make handwriting clearer."))
        };
    }

    static void show(UI a,String title,Item[] rows,int selected,IntConsumer pick){
        if(a.isFinishing()||a.isDestroyed()||rows.length==0)return;
        Dialog dialog=new Dialog(a,R.style.InkSheet);
        dialog.setOwnerActivity(a);
        dialog.setTitle(title);
        dialog.setCanceledOnTouchOutside(true);
        Window w=dialog.getWindow();
        w.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams params=w.getAttributes();
        params.y=a.dp(12);
        w.setAttributes(params);
        w.setDimAmount(a.bg==Design.NIGHT?.54f:.38f);
        LinearLayout panel=new LinearLayout(a){
            @Override protected void onMeasure(int width,int height){
                int max=a.dp(Design.sheetHeight(getResources().getConfiguration().screenHeightDp));
                if(MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED)max=Math.min(max,MeasureSpec.getSize(height));
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(max,MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable surface=a.round(a.tile,26);
        surface.setStroke(Math.max(1,a.dp(1)),a.line);
        panel.setBackground(surface);
        panel.setClipToOutline(true);
        panel.setPadding(a.dp(8),a.dp(10),a.dp(8),a.dp(12));
        LinearLayout top=a.box(true);
        top.setPadding(a.dp(14),0,a.dp(2),a.dp(6));
        TextView name=a.txt(title,20,a.ink,true);
        name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if(Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        top.addView(name,new LinearLayout.LayoutParams(0,H,1));
        ImageView close=a.icon(R.drawable.i_x,a.sub,t("关闭","Close"),dialog::cancel);
        a.pad(close,14,14);
        top.addView(close,a.dp(48),a.dp(48));
        panel.addView(top,W,H);

        ListView list=new ListView(a);
        list.setDivider(null);
        // In touch mode rows show a ripple. Arrow-key selection also needs a visible outline.
        GradientDrawable focus=a.round(Color.TRANSPARENT,16);
        focus.setStroke(a.dp(2),a.accent);
        android.graphics.drawable.StateListDrawable selector=new android.graphics.drawable.StateListDrawable();
        selector.addState(new int[]{android.R.attr.state_pressed},a.round(Color.TRANSPARENT,16));
        selector.addState(new int[]{},focus);
        list.setSelector(selector);list.setDrawSelectorOnTop(true);
        list.setScrollIndicators(View.SCROLL_INDICATOR_BOTTOM|View.SCROLL_INDICATOR_TOP);
        list.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setAdapter(new BaseAdapter(){
            public int getCount(){return rows.length;}
            public Item getItem(int i){return rows[i];}
            public long getItemId(int i){return i;}
            public View getView(int i,View recycled,ViewGroup parent){
                Row row=recycled==null?new Row(a):(Row)recycled;
                row.bind(rows[i],selected==i,selected>=0,i+1<rows.length&&i+1!=selected);
                return row;
            }
        });
        list.setOnItemClickListener((parent,v,i,id)->{
            if(!dialog.isShowing())return;
            dialog.dismiss();
            pick.accept(i);
        });
        panel.addView(list,W,H);
        dialog.setContentView(panel);
        int width=a.dp(Design.sheetWidth(a.getResources().getConfiguration().screenWidthDp));
        w.setLayout(width,H);
        dialog.show();
        if(selected>0&&selected<rows.length)list.setSelection(selected);
    }

    private static final class Row extends LinearLayout {
        final UI a;
        final ImageView glyph,arrow;
        final TextView title,detail;
        final View rule;
        final LinearLayout body;
        final boolean compact;
        Row(UI context){
            super(context);a=context;
            android.content.res.Configuration cfg=a.getResources().getConfiguration();
            compact=Design.compactChoices(cfg.screenWidthDp,cfg.fontScale);
            setOrientation(VERTICAL);
            body=a.box(true);
            body.setPadding(a.dp(14),a.dp(12),a.dp(12),a.dp(12));
            body.setMinimumHeight(a.dp(56));
            body.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            glyph=a.pic(R.drawable.i_image,a.accent,0);
            a.pad(glyph,10,10);
            LayoutParams lp=new LayoutParams(a.dp(42),a.dp(42));lp.setMarginEnd(a.dp(14));
            body.addView(glyph,lp);
            LinearLayout words=a.box(false);
            title=a.txt("",16,a.ink,true);
            detail=a.txt("",13,a.sub,false);
            detail.setPadding(0,a.dp(3),0,0);
            words.addView(title,W,H);words.addView(detail,W,H);
            body.addView(words,new LayoutParams(0,H,1));
            a.gap(body,8);
            arrow=a.pic(R.drawable.i_chevron_right,a.sub,0);
            body.addView(arrow,a.dp(20),a.dp(20));
            addView(body,W,H);
            rule=new View(a);rule.setBackgroundColor(a.line);
            rule.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(rule,W,Math.max(1,a.dp(1)));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
        void bind(Item item,boolean checked,boolean single,boolean divider){
            boolean hasIcon=item.icon!=0&&!compact,hasDetail=item.detail!=null;
            glyph.setVisibility(hasIcon?VISIBLE:GONE);
            if(hasIcon)glyph.setImageResource(item.icon);
            boolean destructive=item.icon==R.drawable.i_trash||item.icon==R.drawable.i_trash_2;
            int color=destructive?Design.danger(a.bg==Design.NIGHT):a.accent;
            if(hasIcon){
                glyph.setColorFilter(color);
                glyph.setBackground(a.round(destructive?a.bg:a.tint,13));
            }
            title.setText(item.name);
            title.setTextColor(checked||destructive?color:a.ink);
            detail.setText(item.detail);detail.setVisibility(hasDetail?VISIBLE:GONE);
            arrow.setImageResource(checked?R.drawable.i_check:R.drawable.i_chevron_right);
            arrow.setColorFilter(checked?a.accent:a.sub);
            arrow.setVisibility(compact&&!single?GONE:single&&!checked?INVISIBLE:VISIBLE);
            setContentDescription(item.name+(hasDetail?"\n"+item.detail:"")+(checked?t("，已选中",", selected"):""));
            setActivated(checked);
            a.surface(this,checked?a.tint:Color.TRANSPARENT,16);
            LayoutParams lp=(LayoutParams)rule.getLayoutParams();
            lp.setMarginStart(a.dp(hasIcon?70:14));lp.setMarginEnd(a.dp(14));
            rule.setLayoutParams(lp);rule.setVisibility(divider&&!checked?VISIBLE:GONE);
        }
    }
}
