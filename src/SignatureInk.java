package ink.scan;

/** Straight ARGB pixels. Estimate coverage against white, then unmix the paper. */
final class SignatureInk {
    static int clear(int color,int tolerance) {
        int alpha=color>>>24;
        if(alpha==0)return 0;
        int r=color>>16&255,g=color>>8&255,b=color&255;
        int min=Math.min(r,Math.min(g,b));
        if(min<=64)return color;
        int paper=255-tolerance;
        if(min>=paper)return 0;
        // Antialiased PNGs already encode coverage. Never apply the matte twice.
        if(alpha<255)return color;
        int coverage=255-min;
        if(min<144) coverage+=min*(144-min)/80;
        int loss=min*tolerance/paper;
        int a=coverage-loss*Math.min(80,min-64)/80;
        if(a<=0)return 0;
        return (a<<24)|(unmix(r,coverage)<<16)|(unmix(g,coverage)<<8)|unmix(b,coverage);
    }
    private static int unmix(int value,int coverage){
        return Math.max(0,255-((255-value)*255+coverage/2)/coverage);
    }
    // Exclusive right and bottom. Add breathing room without clipping fine strokes.
    static int[] bounds(int[] pixels,int w,int h){
        int left=w,right=0,top=h,bottom=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            if((pixels[y*w+x]>>>24)<3)continue;
            left=Math.min(x,left);right=Math.max(x+1,right);
            top=Math.min(y,top);bottom=Math.max(y+1,bottom);
        }
        if(right<=left)return null;
        int pad=Math.max(4,Math.max(right-left,bottom-top)/30);
        return new int[]{Math.max(0,left-pad),Math.max(0,top-pad),Math.min(w,right+pad),Math.min(h,bottom+pad)};
    }
}
