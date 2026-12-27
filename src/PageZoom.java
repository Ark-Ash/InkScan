package ink.scan;

import android.graphics.*;
import android.view.*;

final class PageZoom extends View {
    boolean boundary,grid;
    float fineRotation;
    private final Paint guide=new Paint(Paint.ANTI_ALIAS_FLAG);
    Bitmap image;float scale=1,dx,dy,x,y;
    ScaleGestureDetector det=new ScaleGestureDetector(getContext(),new ScaleGestureDetector.SimpleOnScaleGestureListener(){
        public boolean onScale(ScaleGestureDetector d){
            float old=scale;scale=Math.max(1,Math.min(8,old*d.getScaleFactor()));
            float fx=d.getFocusX()-getWidth()/2f,fy=d.getFocusY()-getHeight()/2f;dx=fx+(dx-fx)*scale/old;dy=fy+(dy-fy)*scale/old;invalidate();return true;
        }
    });
    GestureDetector gestures=new GestureDetector(getContext(),new GestureDetector.SimpleOnGestureListener(){
        public boolean onDown(MotionEvent e){return true;}
        public void onLongPress(MotionEvent e){if(!det.isInProgress())performLongClick();}
        public boolean onDoubleTap(MotionEvent e){scale=scale==1?2.5f:1;dx=(getWidth()/2f-e.getX())*(scale-1);dy=(getHeight()/2f-e.getY())*(scale-1);invalidate();return true;}
    });
    PageZoom(android.content.Context context){super(context);}
    void show(Bitmap bitmap){image=bitmap;scale=1;dx=dy=0;invalidate();}
    protected void onDraw(Canvas c){
        if(image==null)return;
        float dp=getResources().getDisplayMetrics().density;
        float pad=boundary?8*dp:0;
        float m=Math.min((getWidth()-2*pad)/image.getWidth(),(getHeight()-2*pad)/image.getHeight())*scale;
        if(m<=0)return;
        float w=image.getWidth()*m/2,h=image.getHeight()*m/2,l=Math.max(0,w-getWidth()/2f),t=Math.max(0,h-getHeight()/2f);
        dx=Math.max(-l,Math.min(l,dx));dy=Math.max(-t,Math.min(t,dy));c.translate(getWidth()/2f+dx,getHeight()/2f+dy);
        c.save();c.rotate(fineRotation);
        c.drawBitmap(image,null,new RectF(-w,-h,w,h),new Paint(3));
        c.restore();
        if(boundary&&scale==1){
            guide.setStyle(Paint.Style.STROKE);guide.setStrokeWidth(dp);
            guide.setColor(0x9066e6ca);c.drawRect(-w,-h,w,h,guide);
        }
        if(grid){
            guide.setStrokeWidth(dp);guide.setColor(0x80329080);
            for(int j=-4;j<=4;j++)c.drawLine(-w,j*h/5,w,j*h/5,guide);
            c.drawLine(0,-h,0,h,guide);
        }
    }
    public boolean onTouchEvent(MotionEvent e){
        gestures.onTouchEvent(e);det.onTouchEvent(e);
        if(e.getActionMasked()==2&&e.getPointerCount()==1){dx+=e.getX()-x;dy+=e.getY()-y;invalidate();}
        int p=e.getActionMasked()==6&&e.getActionIndex()==0?1:0;x=e.getX(p);y=e.getY(p);return true;
    }
}
