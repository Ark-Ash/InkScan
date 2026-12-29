package ink.scan;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import static ink.scan.Lang.t;
import static ink.scan.UI.*;
import ink.scan.FormulaText.*;

/** The draft belongs to this review only. It never overwrites the scanned page. */
final class FormulaEditor {
    private final UI a;
    private final File scan;
    private final Bitmap crop;
    private final String original;
    private final List<String> candidates;
    private final ArrayDeque<String> history=new ArrayDeque<>();
    private final Dialog dialog;
    private FormulaText draft;
    private String custom;
    private LinearLayout result;
    private View undo;
    private final boolean compact;

    FormulaEditor(UI a,String initial,File page,Bitmap crop,String[] readings){
        this.a=a;this.scan=page;this.crop=crop;this.original=initial;
        candidates=readings==null?Collections.singletonList(initial):Arrays.asList(readings);
        draft=new FormulaText(initial);
        android.content.res.Configuration config=a.getResources().getConfiguration();
        compact=config.screenWidthDp/config.fontScale<(Lang.english()?385:325);
        dialog=new Dialog(a,a.bg==NIGHT?R.style.InkDark:R.style.Ink){
            @Override public void onBackPressed(){close();}
        };
        dialog.setOwnerActivity(a);dialog.setCanceledOnTouchOutside(false);
    }
    void open(){
        LinearLayout root=a.box(false);root.setBackgroundColor(a.bg);
        LinearLayout top=a.box(true);a.pad(top,6,4);root.addView(top,W,H);
        top.addView(a.icon(R.drawable.i_x,a.ink,t("关闭","Close"),this::close));
        TextView title=a.txt(t("校对公式","Review formula"),19,a.ink,true);
        top.addView(title,new LinearLayout.LayoutParams(0,H,1));title.setMinHeight(a.dp(48));title.setMaxLines(2);
        undo=a.icon(R.drawable.i_undo_2,a.accent,t("撤销","Undo"),()->change(history.pop(),false));
        top.addView(undo);
        top.addView(a.icon(R.drawable.i_download,a.ink,t("另存为","Save as"),this::save));
        ScrollView scroll=a.fill(root,new ScrollView(a));
        LinearLayout page=a.box(false);scroll.addView(page,W,H);
        a.pad(page,16,0);
        if(crop!=null||scan!=null){
            LinearLayout source=heading(page,t("原图","Original"));
            if(crop!=null){
                source.addView(a.icon(R.drawable.i_zoom_in,a.accent,t("放大原图","Zoom in"),()->Transcription.zoom(a,crop,false)));
                ImageView image=new ImageView(a);
                image.setContentDescription(t("放大原图","Zoom in"));
                image.setImageBitmap(crop);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setAdjustViewBounds(true);image.setMaxHeight(a.dp(158));image.setMinimumHeight(a.dp(84));
                image.setBackground(a.round(WHITE,14));image.setClipToOutline(true);a.pad(image,12,8);
                image.setOnClickListener(v->Transcription.zoom(a,crop,false));page.addView(image,W,H);
                a.gap(page,12);
            }
            if(scan!=null){
                TextView full=a.action(t("查看整页","Full page"),a.accent,()->{});
                full.setOnClickListener(v->Transcription.zoomPage(a,scan,v));source.addView(full);
            }
        }
        LinearLayout answer=heading(page,t("识别结果","Result"));
        if(candidates.size()>1)answer.addView(a.action(t("其他结果","Alternatives"),a.accent,this::choose));
        result=a.box(false);page.addView(result,W,H);
        a.gap(page,8);
        TextView advanced=a.action(t("编辑 LaTeX 源码","Edit LaTeX source"),a.sub,()->raw(false));
        page.addView(advanced,W,H);a.gap(page,12);
        LinearLayout actions=a.box(!compact);a.pad(actions,16,12);root.addView(actions,W,H);
        TextView primary=a.action(t("复制 LaTeX","Copy LaTeX"),a.bg==NIGHT?NIGHT:WHITE,()->copy(true));
        TextView plain=a.action(t("复制文本","Copy text"),a.accent,()->copy(false));
        a.surface(primary,a.accent,14);a.surface(plain,a.tint,14);
        a.pad(primary,8,6);a.pad(plain,8,6);
        if(compact){actions.addView(primary,W,H);a.gap(actions,6);actions.addView(plain,W,H);}
        else{
            actions.addView(plain,new LinearLayout.LayoutParams(0,H,1));
            a.gap(actions,10);
            actions.addView(primary,new LinearLayout.LayoutParams(0,H,1.3f));
        }
        render();
        dialog.setContentView(root);dialog.show();Window win=dialog.getWindow();
        win.setLayout(W,W);win.setStatusBarColor(a.bg);win.setNavigationBarColor(a.bg);
        if(a.bg!=NIGHT)win.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    private LinearLayout heading(LinearLayout page,String name){
        LinearLayout row=a.box(true);row.setMinimumHeight(a.dp(48));page.addView(row,W,H);
        TextView label=a.txt(name,16,a.ink,true);
        row.addView(label,new LinearLayout.LayoutParams(0,H,1));return row;
    }
    private void render(){
        result.removeAllViews();
        undo.setEnabled(!history.isEmpty());undo.setAlpha(history.isEmpty()?.38f:1f);
        LinearLayout math=a.box(false);math.setBackground(a.round(a.tile,16));
        result.addView(math,W,H);
        if(!draft.simple){
            TextView source=a.txt(draft.source,16,a.ink,false);a.pad(source,14,16);math.addView(source,W,H);
            hint(t("有些结构无法排版，已保留原文。可以换个结果或重新输入。",
                    "This expression could not be laid out. The original is intact. Choose another reading or retype it."));
            result.addView(a.action(t("重新输入","Retype formula"),a.accent,()->raw(true)),W,H);
            return;
        }
        FormulaView view=new FormulaView(a,this::edit);
        for(Node line:draft.lines)math.addView(view.line(line),W,H);
        String advice=t("点公式里的数字或符号即可修改","Tap a number or symbol to edit it.");
        if(!FormulaPass.balanced(draft.source))advice=t("请检查括号和等号，点公式即可修改。","Check brackets and equal signs. Tap to edit.");
        else for(String[] bounds:FormulaPass.bounds(draft.source)){
            if(!bounds[0].equals("?")&&bounds[0].equals(bounds[1])){
                advice=t("积分上下限相同，请对照原图检查。","The limits match. Check the original.");break;
            }
        }
        hint(advice);
        List<Field> quick=new ArrayList<>();
        for(Field f:draft.fields)if(f.flat)quick.add(f);
        if(!quick.isEmpty()){
            a.gap(result,6);heading(result,t("快捷修改","Quick edits"));
            LinearLayout table=a.box(false);table.setBackground(a.round(a.tile,16));
            result.addView(table,W,H);
            EnumMap<Role,Integer> total=new EnumMap<>(Role.class),seen=new EnumMap<>(Role.class);
            for(Field field:quick)total.put(field.role,total.getOrDefault(field.role,0)+1);
            int columns=compact?1:2;
            LinearLayout row=null;int i=0;
            for(Field field:quick){
                if(i++%columns==0){
                    if(row!=null){
                        View line=new View(a);line.setBackgroundColor(a.line);
                        table.addView(line,W,Math.max(1,a.dp(1)));
                    }
                    row=a.box(true);table.addView(row,W,H);
                }
                int index=seen.getOrDefault(field.role,0)+1;seen.put(field.role,index);
                String label=FormulaView.name(field.role)+(total.get(field.role)>1?" "+index:"");
                LinearLayout cell=a.box(true);a.pad(cell,12,6);cell.setMinimumHeight(a.dp(56));
                String val=field.value.isEmpty()?t("补上","Add"):field.value;
                cell.setContentDescription(label+" "+val);a.press(cell,0,12,()->edit(field));
                TextView key=a.txt(label,14,a.ink,false);cell.addView(key);
                a.gap(cell,6);
                TextView value=a.txt(val,17,a.accent,true);value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
                value.setMaxLines(1);value.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(value,new LinearLayout.LayoutParams(0,H,1));
                cell.addView(a.pic(R.drawable.i_chevron_right,a.sub,16),a.dp(16),a.dp(16));
                row.addView(cell,new LinearLayout.LayoutParams(0,H,1));
            }
        }
    }
    private void hint(String message){
        TextView hint=a.txt(message,14,a.sub,false);a.pad(hint,2,9);result.addView(hint,W,H);
    }
    private void change(String next,boolean record){
        if(next.equals(draft.source))return;
        if(record){
            if(history.size()==40)history.removeLast();
            history.push(draft.source);
        }
        if(!candidates.contains(draft.source))custom=draft.source;
        draft=new FormulaText(next);render();
    }
    private void choose(){
        List<String> readings=new ArrayList<>(candidates);
        if(custom!=null&&!readings.contains(custom))readings.add(custom);
        if(!readings.contains(draft.source))readings.add(draft.source);
        String[] labels=new String[readings.size()];
        for(int i=0;i<labels.length;i++){
            String prefix=i<candidates.size()?t("结果 ","Reading ")+(i+1):t("我的修改","My edits");
            labels[i]=prefix+"\n"+new FormulaText(readings.get(i)).plain();
        }
        a.select(t("其他结果","Alternatives"),labels,readings.indexOf(draft.source),i->change(readings.get(i),true));
    }
    private String latex(){
        return crop==null?FormulaText.input(draft.source):draft.source;
    }
    private void copy(boolean latex){
        try{
            a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(
                    latex?"LaTeX":t("公式","Formula"),latex?latex():draft.plain()));
            a.toast(latex?t("已复制 LaTeX","LaTeX copied"):t("已复制文本","Text copied"));
        }catch(RuntimeException e){a.toast(t("复制失败，请尝试另存为","Could not copy. Try Save as."));}
    }
    private void save(){
        String[] formats={"LaTeX (.txt)",t("普通文本 (.txt)","Plain text (.txt)"),"Word (.docx)"};
        a.choose(t("另存为","Save as"),formats,new int[]{R.drawable.i_sigma,R.drawable.i_list,R.drawable.i_file_text},
                which->Transcription.save(a,1,which==2?1:0,which==0?latex():draft.plain()));
    }
    private void close(){
        if(draft.source.equals(original)&&custom==null){dialog.dismiss();return;}
        new AlertDialog.Builder(a).setTitle(t("结束校对？","Close review?"))
                .setMessage(t("关闭后不会保留这次修改。请先复制或另存为。","Changes are temporary. Copy or save your formula before closing."))
                .setNegativeButton(t("继续校对","Keep editing"),null)
                .setPositiveButton(t("关闭","Close"),(d,i)->dialog.dismiss()).show();
    }


    private EditText input(LinearLayout box,String name,String value,boolean multi){
        TextView label=a.txt(name,14,a.sub,true);a.pad(label,0,5);box.addView(label,W,H);
        EditText e=new EditText(a);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
                (multi?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        e.setSingleLine(!multi);e.setMaxLines(multi?7:1);e.setTextSize(20);
        e.setTextColor(a.ink);e.setBackground(a.round(a.bg,12));
        e.setMinHeight(a.dp(52));a.pad(e,14,10);
        e.setContentDescription(name);e.setText(value);e.setSelectAllOnFocus(true);
        box.addView(e,W,H);
        return e;
    }
    private void symbols(LinearLayout box,EditText... fields){
        HorizontalScrollView strip=new HorizontalScrollView(a);
        LinearLayout buttons=a.box(true);strip.addView(buttons,H,H);box.addView(strip,W,H);
        for(String glyph:new String[]{"−","π","∞","θ","∫","²","×","÷","±","α","β","Δ","≤","≥","≠","→","λ","μ","σ","φ","ρ"}){
            TextView key=a.action(glyph,a.accent,()->{
                EditText target=fields[0];
                for(EditText e:fields)if(e.hasFocus())target=e;
                int p=Math.max(0,target.getSelectionStart()),q=Math.max(0,target.getSelectionEnd());
                target.requestFocus();target.getText().replace(Math.min(p,q),Math.max(p,q),glyph);
            });
            key.setTextSize(19);a.pad(key,4,0);buttons.addView(key);
        }
    }
    private AlertDialog form(String title,LinearLayout box,EditText focus){
        a.pad(box,20,6);ScrollView scroll=new ScrollView(a);scroll.addView(box,W,H);
        AlertDialog edit=new AlertDialog.Builder(a).setTitle(title).setView(scroll)
                .setPositiveButton(t("确定","Apply"),null).setNegativeButton(t("取消","Cancel"),null).create();
        edit.setCanceledOnTouchOutside(false);
        edit.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        edit.show();focus.requestFocus();focus.selectAll();
        return edit;
    }
    private void edit(Field field){
        LinearLayout box=a.box(false);
        EditText e=input(box,FormulaView.name(field.role),field.value,false);
        symbols(box,e);
        TextView type=a.action(t("改成分数、积分或上下标","Fraction, integral or scripts"),a.accent,()->{});
        a.pad(type,0,6);box.addView(type,W,H);
        AlertDialog edit=form(t("修改公式","Edit formula"),box,e);
        type.setOnClickListener(v->a.choose(t("选择写法","Choose a form"),
                new String[]{t("分数","Fraction"),t("积分","Integral"),t("上下标","Scripts"),t("根号","Square root")},
                which->structure(field,e.getText().toString(),which,edit)));
        edit.getButton(-1).setOnClickListener(v->{
            String value=e.getText().toString().trim();
            if(value.isEmpty()&&field.role!=Role.VALUE&&field.marker<0&&!field.missing){
                e.setError(t("这里需要填写内容","Enter a value"));return;
            }
            apply(edit,e,field.edit(value));
        });
    }
    private void apply(Dialog edit,EditText e,String next){
        if(next.trim().isEmpty()){e.setError(t("公式不能为空","Enter a formula"));return;}
        if(!new FormulaText(next).simple){
            e.setError(t("请检查写法，或使用源码编辑","Check the entry or edit the source"));return;
        }
        change(next,true);edit.dismiss();
    }
    private void structure(Field field,String value,int kind,AlertDialog parent){
        String[][] names={{t("分子","Numerator"),t("分母","Denominator")},
            {t("积分下限","Lower limit"),t("积分上限","Upper limit")},
            {t("数字或字母","Base"),t("上标（可选）","Superscript (optional)"),t("下标（可选）","Subscript (optional)")},
            {t("根号内","Under the root")}};
        String[] titles={t("分数","Fraction"),t("积分","Integral"),t("上下标","Scripts"),t("根号","Square root")};
        LinearLayout box=a.box(false);EditText[] fields=new EditText[names[kind].length];
        for(int i=0;i<fields.length;i++)
            fields[i]=input(box,names[kind][i],i==0&&kind!=1?value:"",false);
        symbols(box,fields);
        int first=kind==1||kind==3||value.isEmpty()?0:1;
        AlertDialog edit=form(titles[kind],box,fields[first]);
        edit.getButton(-1).setOnClickListener(v->{
            String[] values=new String[fields.length];
            for(int i=0;i<fields.length;i++){
                values[i]=FormulaText.input(fields[i].getText().toString().trim());
                if(values[i].isEmpty()&&(kind==0||kind!=1&&i==0)){
                    fields[i].setError(t("请填写这一项","Enter a value"));fields[i].requestFocus();return;
                }
            }
            String next;
            if(kind==0)next="\\frac{"+values[0]+"}{"+values[1]+"}";
            else if(kind==3)next="\\sqrt{"+values[0]+"}";
            else{
                String lo=kind==1?values[0]:values[2],hi=values[1];
                next=(kind==1?"\\int":"{"+values[0]+"}")+
                        (lo.isEmpty()?"":"_{"+lo+"}")+(hi.isEmpty()?"":"^{"+hi+"}");
            }
            apply(edit,fields[first],field.replace(next));
            if(!edit.isShowing())parent.dismiss();
        });
    }
    private void raw(boolean retype){
        LinearLayout box=a.box(false);
        EditText e=input(box,retype?t("输入正确的内容","Type the correct formula"):"LaTeX",retype?"":draft.source,true);
        if(retype)symbols(box,e);else e.setTypeface(Typeface.MONOSPACE);
        AlertDialog edit=form(retype?t("重新输入","Retype formula"):t("编辑源码","Edit source"),box,e);
        edit.getButton(-1).setOnClickListener(v->{
            String s=e.getText().toString();
            if(s.trim().isEmpty()){e.setError(t("公式不能为空","Enter a formula"));return;}
            change(retype?FormulaText.input(s):s,true);edit.dismiss();
        });
    }
}
