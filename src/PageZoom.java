package ink.scan;

import android.graphics.*;
import android.view.*;

final class PageZoom extends View {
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
        float m=Math.min((float)getWidth()/image.getWidth(),(float)getHeight()/image.getHeight())*scale;
        float w=image.getWidth()*m/2,h=image.getHeight()*m/2,l=Math.max(0,w-getWidth()/2f),t=Math.max(0,h-getHeight()/2f);
        dx=Math.max(-l,Math.min(l,dx));dy=Math.max(-t,Math.min(t,dy));c.translate(getWidth()/2f+dx,getHeight()/2f+dy);
        c.drawBitmap(image,null,new RectF(-w,-h,w,h),new Paint(3));
    }
    public boolean onTouchEvent(MotionEvent e){
        gestures.onTouchEvent(e);det.onTouchEvent(e);
        if(e.getActionMasked()==2&&e.getPointerCount()==1){dx+=e.getX()-x;dy+=e.getY()-y;invalidate();}
        int p=e.getActionMasked()==6&&e.getActionIndex()==0?1:0;x=e.getX(p);y=e.getY(p);return true;
    }
}
