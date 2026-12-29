package ink.scan;

import static ink.scan.Lang.t;
import static com.googlecode.tesseract.android.TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
import com.googlecode.tesseract.android.TessBaseAPI;
import com.googlecode.tesseract.android.ResultIterator;
import android.app.AlertDialog;
import android.graphics.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Review local hypotheses against the actual pixels before sending text to the editor. */
final class LocalReview {
    private final List<String> items=new ArrayList<>();
    private final List<Bitmap> images=new ArrayList<>();
    private String raw="";
    private void preview(Bitmap page,int x,int y,int r,int b){
        Rect src=new Rect(Math.max(0,x),Math.max(0,y),Math.min(page.getWidth(),r),Math.min(page.getHeight(),b));
        double scale=Math.min(1.0,Math.min(1100.0/src.width(),640.0/src.height()));
        Bitmap sample=Bitmap.createBitmap(Math.max(1,(int)(scale*src.width())),
            Math.max(1,(int)(scale*src.height())),Bitmap.Config.RGB_565);
        new Canvas(sample).drawBitmap(page,src,new Rect(0,0,sample.getWidth(),sample.getHeight()),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        images.add(sample);
    }
    private void scan(Main a,File file,int task)throws IOException{
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(file.getPath(),opts);
        opts.inJustDecodeBounds=false;opts.inSampleSize=1;
        long cap=Math.min(10000000L,Runtime.getRuntime().maxMemory()/28);
        while((long)(opts.outWidth/opts.inSampleSize)*(opts.outHeight/opts.inSampleSize)>cap
                ||Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>3200)opts.inSampleSize*=2;
        Bitmap bmp=BitmapFactory.decodeFile(file.getPath(),opts);
        if(bmp==null)return;
        try{
            int w=bmp.getWidth(),h=bmp.getHeight();
            byte[] plane=new byte[w*h];int[] row=new int[w];
            for(int y=0;y<h;y++){
                bmp.getPixels(row,0,w,0,y,w,1);
                for(int x=0;x<w;x++){
                    int c=row[x];
                    plane[y*w+x]=(byte)(((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8);
                }
            }
            if(task==1){
                HandMath reader=new HandMath(plane,w,h);
                items.addAll(reader.read());
                for(int[] box:reader.boxes)preview(bmp,box[0],box[1],box[2],box[3]);
                return;
            }
            int[] starts=ExamLayout.sections(plane,w,h);
            if(starts.length==0)return;
            int[] cuts=ExamLayout.boundaries(starts,w,h);
            for(int j=0;j<starts.length;j++)preview(bmp,0,cuts[j],w,cuts[j+1]);
            List<Integer> centers=new ArrayList<>();
            List<String> lines=new ArrayList<>();
            TessBaseAPI api=Offline.init(a);
            try{
                api.setImage(file);raw=api.getUTF8Text();
                ResultIterator it=api.getResultIterator();
                if(it!=null)try{
                    it.begin();
                    do{
                        String text=it.getUTF8Text(RIL_TEXTLINE);
                        Rect bounds=it.getBoundingRect(RIL_TEXTLINE);
                        if(text!=null&&!text.trim().isEmpty()&&bounds!=null){
                            centers.add(bounds.centerY()/opts.inSampleSize);
                            lines.add(text.trim());
                        }
                    }while(it.next(RIL_TEXTLINE));
                }finally{it.delete();}
            }finally{api.recycle();}
            String[] text=ExamLayout.group(cuts,lines,centers);
            for(int j=0;j<text.length;j++)
                items.add(t("大题区块 ","Section ")+(j+1)+"\n"+text[j]);
        }finally{bmp.recycle();}
    }
    static void open(Main a,File file,int task){
        LocalReview r=new LocalReview();
        a.work(task==1?t("正在本机查找手写等式…","Finding handwritten equations…"):
                t("正在本机定位大题…","Locating question headings…"),()->{
            try{r.scan(a,file,task);}
            catch(RuntimeException|OutOfMemoryError failure){r.items.clear();r.images.clear();}
        },()->{
            if(!r.items.isEmpty())r.show(a,file,task);
            else if(Offline.available(a))Offline.read(a,file,task);
            else a.toast(t("没有找到清晰的手写短等式，请尝试裁剪或增强。","No short equations found. Try cropping or enhancing the scan."));
        });
    }
    private void show(Main a,File file,int task){
        boolean math=task==1;
        ScrollView scroll=new ScrollView(a);
        LinearLayout stack=new LinearLayout(a);stack.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(stack);
        CheckBox[] boxes=new CheckBox[items.size()];
        int pad=(int)(14*a.getResources().getDisplayMetrics().density);
        stack.setPadding(pad,pad,pad,pad);
        TextView hint=new TextView(a);
        hint.setText(math?t("试读可能漏字或误读。请对照下方原图，勾选后可编辑。","Check each result against its crop. Select to edit."):
                t("区块按页面顺序编号。请对照原图勾选，识别文字可编辑。","Sections are numbered in page order. Check the crops before editing."));
        stack.setBackgroundColor(a.bg);hint.setTextSize(14);hint.setTextColor(a.sub);hint.setLineSpacing(a.dp(3),1);
        stack.addView(hint);
        for(int i=0;i<items.size();i++){
            CheckBox c=boxes[i]=new CheckBox(a);
            c.setTextSize(17);c.setText(math?items.get(i):items.get(i).split("\n",2)[0]);
            c.setTextColor(a.ink);c.setMinHeight(a.dp(48));c.setButtonTintList(android.content.res.ColorStateList.valueOf(a.accent));
            if(math)c.setTypeface(Typeface.MONOSPACE);
            LinearLayout card=a.box(false);a.gap(stack,12);stack.addView(card,-1,-2);
            a.pad(card,12,10);card.setBackground(a.round(a.tile,16));
            ImageView strip=new ImageView(a);strip.setAdjustViewBounds(true);
            strip.setScaleType(ImageView.ScaleType.FIT_START);
            strip.setImageBitmap(images.get(i));strip.setMaxHeight(pad*(math?9:22));
            strip.setOnClickListener(v->c.toggle());
            strip.setContentDescription(t("原图片段 ","Source crop ")+(i+1));
            card.addView(strip,-1,-2);card.addView(c,-1,-2);
        }
        AlertDialog.Builder builder=new AlertDialog.Builder(a).setTitle(math?t("核对手写候选","Review equations"):
                t("按大题勾选错题","Select exam sections")).setView(scroll)
                .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("编辑","Edit"),null);
        if(math&&Offline.available(a))builder.setNeutralButton(t("印刷公式","Printed math"),(d,i)->Offline.read(a,file,1));
        if(!math&&raw!=null&&!raw.trim().isEmpty())builder.setNeutralButton(t("按文字分组","Group by text"),
                (d,i)->Offline.mistakes(a,Recognition.questions(raw),file));
        AlertDialog dialog=builder.show();
        Button edit=dialog.getButton(-1);edit.setEnabled(false);
        for(CheckBox c:boxes)c.setOnCheckedChangeListener((v,enabled)->{
            LinearLayout parent=(LinearLayout)v.getParent();parent.setSelected(enabled);
            parent.setBackground(a.round(enabled?a.tint:a.tile,16));
            int count=0;for(CheckBox item:boxes)if(item.isChecked())count++;
            edit.setEnabled(count>0);edit.setText(t("编辑","Edit")+(count>0?" ("+count+")":""));
        });
        dialog.getButton(-1).setOnClickListener(v->{
            List<String> selected=new ArrayList<>();
            for(int i=0;i<boxes.length;i++)if(boxes[i].isChecked())selected.add(items.get(i));
            if(selected.isEmpty()){a.toast(t("请至少勾选一项","Select at least one item"));return;}
            dialog.dismiss();
            Transcription.editor(a,task,String.join(math?"\n":"\n\n",selected),Offline.method(task),file);
        });
    }
}
