package ink.scan;

import static ink.scan.Lang.t;
import static ink.scan.UI.*;
import android.app.Dialog;
import android.graphics.*;
import android.widget.*;
import android.view.*;
import java.io.*;
import java.nio.file.*;

final class Deep {
    static boolean available(){return true;}
    static void open(Main a,File page){
        Bitmap[] preview={null};
        a.work(t("正在打开扫描页…","Opening scan…"),()->preview[0]=Imaging.read(page,3200),
                ()->show(a,page,preview[0]));
    }
    private static synchronized String model(Main a,String name,long bytes)throws IOException{
        File target=new File(a.getCacheDir(),"tiny-v1-"+name);
        if(target.length()!=bytes){
            File temp=File.createTempFile("model",".part",a.getCacheDir());
            try(InputStream stream=a.getAssets().open(name)){
                Files.copy(stream,temp.toPath(),StandardCopyOption.REPLACE_EXISTING);
                if(temp.length()!=bytes||!temp.renameTo(target))throw new IOException("Cannot cache model");
            }finally{temp.delete();}
        }
        return target.getPath();
    }
    private static void show(Main a,File page,Bitmap image){
        Dialog dialog=new Dialog(a,R.style.InkDark);
        LinearLayout body=a.box(false);body.setBackgroundColor(NIGHT);
        LinearLayout top=a.row(body,60);
        top.addView(a.icon(R.drawable.i_x,WHITE,t("关闭","Close"),dialog::dismiss));
        a.fill(top,a.txt(t("框选单条公式","Select one formula"),18,WHITE,true));
        Crop crop=new Crop(a,image);
        TextView reset=a.action(t("重置","Reset"),MINT,crop::reset);top.addView(reset);
        a.fill(body,crop);
        TextView help=a.txt(t("拖动画框，拉动角点微调。保留上下标，避开相邻文字。","Drag to select. Adjust corners to include indices and exclude nearby text."),14,0xffb1c6c3,false);
        a.pad(help,16,12);body.addView(help,W,H);
        LinearLayout bar=a.row(body,68);a.pad(bar,12,8);
        TextView zoom=a.action(t("放大","Zoom"),MINT,()->{});
        zoom.setOnClickListener(v->{crop.zoom();zoom.setSelected(crop.close);
            zoom.setText(crop.close?t("全页","Fit"):t("放大","Zoom"));});
        reset.setOnClickListener(v->{crop.reset();zoom.setText(t("放大","Zoom"));zoom.setSelected(false);});
        bar.addView(zoom);
        TextView read=a.action(t("本机识别","Recognize"),NIGHT,()->{
            Rect bounds=crop.bounds();
            if(bounds.width()<16||bounds.height()<10){a.toast(t("请框选完整公式","Select the entire formula"));return;}
            String[][] result={null};Bitmap[] sample={null};
            a.work(t("正在本机比对不同缩放下的公式…","Comparing formula scales offline…"),()->{
                int w=bounds.width(),h=bounds.height();
                byte[] gray=new byte[w*h];int[] row=new int[w];
                for(int j=0;j<h;j++){
                    image.getPixels(row,0,w,bounds.left,j+bounds.top,w,1);
                    for(int i=0;i<w;i++){
                        int c=row[i];gray[j*w+i]=(byte)(((c>>16&255)*77+(c>>8&255)*150+(c&255)*29+128)>>8);
                    }
                }
                if(UniMER.prepare(gray,w,h)==null)throw new IOException(t("框内笔迹不清，请重新框选。","Too little contrast. Adjust the selection."));
                try(InputStream vocab=a.getAssets().open("tokens.bin");
                    UniMER.Reader reader=new UniMER.Reader(model(a,"encoder.onnx",29081861L),model(a,"decoder.onnx",82108192L),vocab)){
                    result[0]=reader.read(gray,w,h);
                }catch(Exception|LinkageError e){
                    throw new IOException(t("识别未完成。请缩小选区，或返回选择整页试读。首次使用需要约 110 MB 缓存空间。","Try a tighter crop or use full-page recognition. First use needs about 110 MB of cache."),e);
                }
                double ratio=Math.min(1,Math.min(1100./w,480./h));
                Bitmap strip=Bitmap.createBitmap(Math.max(1,(int)(w*ratio)),Math.max(1,(int)(h*ratio)),Bitmap.Config.ARGB_8888);
                new Canvas(strip).drawBitmap(image,bounds,new Rect(0,0,strip.getWidth(),strip.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
                sample[0]=strip;
            },()->{
                dialog.dismiss();
                Transcription.editor(a,1,result[0][0],null,page,sample[0],result[0]);
            });
        });
        a.surface(read,MINT,16);a.fill(bar,read);
        dialog.setContentView(body);dialog.show();dialog.getWindow().setLayout(W,W);
    }
    /** Image coordinates are kept independent of the fit and detail viewports. */
    private static final class Crop extends View {
        final Bitmap image;
        final Main a;
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final RectF frame=new RectF(),start=new RectF(),dest=new RectF();
        boolean close;float scale=1,x0,y0;int side;
        Crop(Main host,Bitmap b){super(host);a=host;image=b;
            setContentDescription(t("公式选区，拖动画框或移动角点","Formula selection. Drag to draw or move a corner."));
            setFocusable(true);reset();
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            String[] names={t("左移","Left"),t("右移","Right"),t("上移","Up"),t("下移","Down"),
                    t("加宽","Wider"),t("收窄","Narrower"),t("增高","Taller"),t("降低","Shorter")};
            for(int i=0;i<names.length;i++)
                info.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(0x01020080+i,names[i]));
        }
        @Override public boolean performAccessibilityAction(int action,android.os.Bundle args){
            int i=action-0x01020080;
            if(i<0||i>7)return super.performAccessibilityAction(action,args);
            float step=Math.max(1,a.dp(6)/scale),w=image.getWidth(),h=image.getHeight();
            float dx=i==0?-step:i==1?step:0,dy=i==2?-step:i==3?step:0;
            float width=Math.max(16,Math.min(w,frame.width()+(i==4?step:i==5?-step:0)));
            float height=Math.max(10,Math.min(h,frame.height()+(i==6?step:i==7?-step:0)));
            float l=clamp(frame.centerX()+dx-width/2,w-width),t=clamp(frame.centerY()+dy-height/2,h-height);
            frame.set(l,t,l+width,t+height);fit();return true;
        }
        void reset(){
            frame.set(image.getWidth()*.15f,image.getHeight()*.44f,image.getWidth()*.85f,image.getHeight()*.56f);
            close=false;fit();
        }
        protected void onSizeChanged(int w,int h,int oldW,int oldH){fit();}
        void zoom(){close=!close;fit();}
        void fit(){
            if(getWidth()==0||getHeight()==0)return;
            int w=image.getWidth(),h=image.getHeight();
            scale=Math.min((getWidth()-a.dp(16))/(float)w,(getHeight()-a.dp(16))/(float)h);
            if(close)scale=Math.min(6*scale,Math.min(getWidth()/(frame.width()+10),getHeight()/(frame.height()+10))*.94f);
            float l=getWidth()/2f-scale*(close?frame.centerX():w/2f);
            float t=getHeight()/2f-scale*(close?frame.centerY():h/2f);
            dest.set(l,t,l+w*scale,t+h*scale);invalidate();
        }
        protected void onDraw(Canvas c){
            c.drawBitmap(image,null,dest,p);
            float l=dest.left+frame.left*scale,r=dest.left+frame.right*scale;
            float u=dest.top+frame.top*scale,b=dest.top+frame.bottom*scale;
            p.setColor(0x99000c0c);p.setStyle(Paint.Style.FILL);
            c.drawRect(0,0,getWidth(),u,p);c.drawRect(0,b,getWidth(),getHeight(),p);
            c.drawRect(0,u,l,b,p);c.drawRect(r,u,getWidth(),b,p);
            p.setColor(MINT);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(a.dp(2));c.drawRect(l,u,r,b,p);
            p.setStyle(Paint.Style.FILL);
            for(float x:new float[]{l,r})for(float y:new float[]{u,b})c.drawCircle(x,y,a.dp(5),p);
        }
        Rect bounds(){return new Rect((int)frame.left,(int)frame.top,(int)Math.ceil(frame.right),(int)Math.ceil(frame.bottom));}
        float clamp(float x,float max){return Math.min(Math.max(0,x),max);}
        public boolean onTouchEvent(MotionEvent e){
            float w=image.getWidth(),h=image.getHeight();
            float x=clamp((e.getX()-dest.left)/scale,w),y=clamp((e.getY()-dest.top)/scale,h);
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    start.set(frame);x0=x;y0=y;
                    float d=a.dp(24)/scale;
                    boolean left=x<frame.centerX(),top=y<frame.centerY();
                    if(Math.abs(x-(left?frame.left:frame.right))<d&&Math.abs(y-(top?frame.top:frame.bottom))<d){
                        x0=left?frame.right:frame.left;y0=top?frame.bottom:frame.top;side=1;
                    }else side=frame.contains(x,y)?2:0;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if(side==2)frame.offsetTo(clamp(start.left+x-x0,w-start.width()),clamp(start.top+y-y0,h-start.height()));
                    else frame.set(Math.min(x0,x),Math.min(y0,y),Math.max(x0,x),Math.max(y0,y));
                    invalidate();break;
                case MotionEvent.ACTION_CANCEL:frame.set(start);invalidate();break;
                case MotionEvent.ACTION_UP:
                    if(frame.width()<8||frame.height()<6){frame.set(start);invalidate();}break;
            }
            return true;
        }
    }
}
