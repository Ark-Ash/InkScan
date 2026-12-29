package ink.scan;

import android.graphics.Typeface;
import android.graphics.Canvas;
import android.view.*;
import android.widget.*;
import java.util.function.Consumer;
import static ink.scan.UI.*;
import static ink.scan.Lang.t;
import ink.scan.FormulaText.*;

/** Layout uses native text controls so each symbol can also be reached by accessibility services. */
final class FormulaView {
    private final UI a;
    private final Consumer<Field> edit;

    FormulaView(UI a,Consumer<Field> edit){this.a=a;this.edit=edit;}

    static String name(Role role){
        switch(role){
            case UPPER:return t("积分上限","Upper limit");
            case LOWER:return t("积分下限","Lower limit");
            case NUMERATOR:return t("分子","Numerator");
            case DENOMINATOR:return t("分母","Denominator");
            case POWER:return t("上标","Superscript");
            case SUB:return t("下标","Subscript");
            case RADICAND:return t("根号内","Under the root");
            default:return t("数字或符号","Number or symbol");
        }
    }

    View line(Node n){
        HorizontalScrollView scroll=new HorizontalScrollView(a);
        scroll.setFillViewport(true);scroll.setHorizontalScrollBarEnabled(true);
        LinearLayout row=a.box(true);row.setGravity(Gravity.CENTER);
        row.setMinimumHeight(a.dp(94));a.pad(row,12,8);
        row.addView(draw(n,25,null),H,H);
        scroll.addView(row,H,H);
        return scroll;
    }
    private TextView symbol(String s,int size,Field field){
        TextView v=a.txt(s.equals("-")?"−":s,size,a.ink,false);
        v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER);
        v.setTypeface(Typeface.create("serif",s.matches("[a-zA-Z]")?Typeface.ITALIC:Typeface.NORMAL));
        a.pad(v,"+-=−".contains(s)?3:1,1);
        if(field!=null){
            v.setContentDescription(name(field.role)+" "+field.value);
            if(field.flat)a.press(v,0,8,()->edit.accept(field));
        }
        return v;
    }
    private LinearLayout overbar(int index){
        LinearLayout stack=new LinearLayout(a){
            @Override protected void dispatchDraw(Canvas canvas){
                super.dispatchDraw(canvas);
                int y=getChildAt(index).getTop();
                int save=canvas.save();
                canvas.clipRect(0,Math.max(0,y-a.dp(1)),getWidth(),y);
                canvas.drawColor(a.ink);canvas.restoreToCount(save);
            }
        };
        stack.setOrientation(LinearLayout.VERTICAL);stack.setGravity(Gravity.CENTER_HORIZONTAL);
        return stack;
    }
    private View draw(Node n,int size,Field target){
        int small=Math.max(16,Math.round(size*.69f));
        switch(n.kind){
            case ATOM:
                return symbol(n.text,size,target==null?n.field:target);
            case FRACTION:{
                LinearLayout parts=overbar(1);
                parts.addView(draw(n.child(0),Math.max(17,size-4),null),H,H);

                parts.addView(draw(n.child(1),Math.max(17,size-4),null),H,H);
                a.pad(parts,3,1);return parts;
            }
            case ROOT:{
                LinearLayout root=a.box(true),right=overbar(0);
                root.addView(symbol("√",size+4,n.child(0).field));
                a.pad(right,1,2);
                right.addView(draw(n.child(0),size,null),H,H);
                root.addView(right);return root;
            }
            case INDEXED:{
                Node base=n.child(0),lower=n.child(1),upper=n.child(2);
                boolean integral=base.text.equals("∫");
                LinearLayout term=a.box(true),indices=a.box(false);
                term.addView(draw(base,integral?size+16:size,null));
                if(upper!=null)indices.addView(draw(upper,small,null),H,H);
                else if(lower!=null)a.gap(indices,small);
                if(lower!=null)indices.addView(draw(lower,small,null),H,H);
                else if(upper!=null)a.gap(indices,small);
                term.addView(indices);return term;
            }
            default:{
                LinearLayout row=a.box(true);
                if(n.children.isEmpty()&&n.field!=null)return symbol("□",size,n.field);
                for(Node child:n.children)row.addView(draw(child,size,n.children.size()==1?n.field:null));
                return row;
            }
        }
    }
}
