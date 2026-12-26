package ink.scan;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import static ink.scan.Lang.t;

/** Four perspective corners on the photo, or a rectangular trim on the flat sheet. */
final class FrameAdjuster extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF area=new RectF();
    private final Path path=new Path();
    private final float dp;
    private Bitmap image;
    private boolean rectangle;
    private float[] q,down;
    private float startX,startY;
    private int grip=-1;

    FrameAdjuster(Context context){
        super(context);dp=getResources().getDisplayMetrics().density;
        setBackgroundColor(0xff050909);setFocusable(true);
    }
    void show(Bitmap bitmap,float[] box,boolean crop){
        image=bitmap;rectangle=crop;reset(box);
        setContentDescription(crop?t("拖动四角或边线裁剪，拖动框内移动","Drag corners or sides to crop. Drag inside to move."):
            t("拖动四角调整纸张边界","Drag the four corners to match the page"));
        setVisibility(VISIBLE);
    }
    void clear(){image=null;grip=-1;setVisibility(GONE);}
    void reset(float[] box){q=box.clone();grip=-1;invalidate();}
    float[] selection(){return q.clone();}
    private float x(int i){return area.left+area.width()*q[i*2];}
    private float y(int i){return area.top+area.height()*q[i*2+1];}
    private float px(int h){return h<4?x(h):(x(h-4)+x((h-3)%4))*.5f;}
    private float py(int h){return h<4?y(h):(y(h-4)+y((h-3)%4))*.5f;}

    @Override protected void onDraw(Canvas c){
        if(image==null)return;
        float s=Math.min((getWidth()-36*dp)/image.getWidth(),(getHeight()-36*dp)/image.getHeight());
        if(s<=0)return;
        float w=s*image.getWidth(),h=s*image.getHeight();
        float l=(getWidth()-w)/2,top=(getHeight()-h)/2;
        area.set(l,top,l+w,top+h);
        c.drawBitmap(image,null,area,paint);
        path.reset();path.moveTo(x(0),y(0));
        for(int i=1;i<4;i++)path.lineTo(x(i),y(i));
        path.close();
        c.save();c.clipOutPath(path);c.drawColor(0xa008100f);c.restore();
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp);
        paint.setColor(0x82ffffff);
        if(rectangle)for(int i=1;i<3;i++){
            float u=x(0)+(x(1)-x(0))*i/3f,v=y(0)+(y(3)-y(0))*i/3f;
            c.drawLine(u,y(0),u,y(3),paint);c.drawLine(x(0),v,x(1),v,paint);
        }
        paint.setStrokeWidth(3.5f*dp);paint.setColor(0x8c002c21);c.drawPath(path,paint);
        paint.setStrokeWidth(2*dp);paint.setColor(UI.MINT);c.drawPath(path,paint);
        paint.setStyle(Paint.Style.FILL);
        for(int i=0;i<8;i++){
            float r=(i==grip?11:i<4?8:5)*dp;
            paint.setColor(UI.PINE);c.drawCircle(px(i),py(i),r+1.5f*dp,paint);
            paint.setColor(i==grip?UI.MINT:UI.WHITE);c.drawCircle(px(i),py(i),r,paint);
        }
        if(grip>=0&&grip<4&&getHeight()>156*dp)magnify(c);
    }
    private void magnify(Canvas c){
        float r=46*dp,cx=px(grip)<getWidth()/2f?getWidth()-r-10*dp:r+10*dp,cy=r+10*dp;
        path.reset();path.addCircle(cx,cy,r,Path.Direction.CW);
        c.save();c.clipPath(path);c.drawColor(UI.NIGHT);
        c.translate(cx,cy);c.scale(2.4f,2.4f);c.translate(-px(grip),-py(grip));
        c.drawBitmap(image,null,area,paint);c.restore();
        paint.setStyle(Paint.Style.STROKE);paint.setColor(UI.MINT);paint.setStrokeWidth(2*dp);
        c.drawCircle(cx,cy,r,paint);c.drawLine(cx-11*dp,cy,cx+11*dp,cy,paint);
        c.drawLine(cx,cy-11*dp,cx,cy+11*dp,paint);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(image==null||area.isEmpty()||!isEnabled())return false;
        float x=e.getX(),y=e.getY();
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                float nearest=30*dp;grip=-1;
                for(int i=0;i<8;i++){
                    float d=(float)Math.hypot(x-px(i),y-py(i));
                    if(d<nearest){nearest=d;grip=i;}
                }
                if(grip<0&&rectangle&&x>x(0)&&x<x(1)&&y>y(0)&&y<y(3))grip=8;
                if(grip<0)return false;
                startX=x;startY=y;down=q.clone();break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                grip=-1;break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if(grip>=0){
                    float[] next=ScanPlan.move(down,grip,(x-startX)/area.width(),(y-startY)/area.height(),rectangle);
                    if(next!=down||x==startX&&y==startY)q=next;
                }
                if(e.getActionMasked()==MotionEvent.ACTION_UP)grip=-1;break;
        }
        invalidate();return true;
    }
}
