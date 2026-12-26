package ink.scan;

import java.util.Arrays;

/** In-place processing of opaque ARGB scan pixels. */
final class Pixels {
    private Pixels() {}

    private static int clip(int c) { return c < 0 ? 0 : Math.min(c, 255); }

    private static int light(int c) {
        return ((c >> 16 & 255) * 77 + (c >> 8 & 255) * 150 + (c & 255) * 29) >> 8;
    }

    static void apply(int[] p, int w, int h, int mode, int brightness, int contrast) {
        if (mode == 0 && brightness == 0 && contrast == 0) return;
        if(mode==6){
            int[] prev=new int[w],row=new int[w];
            for(int y=0;y<h-1;y++){
                System.arraycopy(p,y*w,row,0,w);
                if(y>0)for(int x=1;x<w-1;x++){
                    int center=row[x];
                    int delta=light(center)-(light(prev[x])+light(row[x-1])+light(row[x+1])+light(p[(y+1)*w+x]))/4;
                    if(Math.abs(delta)<6)continue;
                    int add=Math.max(-32,Math.min(32,delta*3/5));
                    p[y*w+x]=0xff000000|clip((center>>16&255)+add)<<16|clip((center>>8&255)+add)<<8|clip((center&255)+add);
                }
                int[] temp=prev;prev=row;row=temp;
            }
        }
        boolean notes = mode == 1 || mode == 3 || mode == 7 || mode == 8;
        if (notes || mode == 2 || mode == 5) whiten(p, w, h, notes,mode==1);
        if (mode == 3) removeRules(p, w, h);
        if (notes) {
            if(mode==1)detailNotes(p,w,h);
            else enhanceInk(p, w, h, mode);
            if (brightness == 0 && contrast == 0) return;
        }
        int[] levels = new int[256];
        float scale = contrast < 0 ? 1 + contrast / 100f : 1 + contrast / 50f;
        for (int n = 0; n < 256; n++)
            levels[n] = clip(Math.round((n - 128) * scale + 128 + brightness * 1.5f));

        for (int i = 0; i < p.length; i++) {
            int c = p[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            if (mode == 2) {
                int y = light(c);
                r = g = b = clip(3 * y - 352);
            } else if (mode == 4) {
                int y = light(c);
                r = clip(r + (r-y)/3 + (r-128)/8);
                g = clip(g + (g-y)/3 + (g-128)/8);
                b = clip(b + (b-y)/3 + (b-128)/8);
            } else if (mode == 5) {
                int span = Math.max(r, Math.max(g,b)) - Math.min(r, Math.min(g,b));
                if (span > 32) r = g = b = 255;
            }
            p[i] = 0xff000000 | levels[r] << 16 | levels[g] << 8 | levels[b];
        }
    }

    // Estimate each paper channel from bright samples in overlapping tiles.
    // Interpolate between samples to avoid seams under uneven lighting.
    private static void whiten(int[] p, int w, int h, boolean notes,boolean fine) {
        int step = fine ? Math.max(6,Math.min(w,h)/90) : notes ? Math.max(9,Math.min(w,h)/48) : Math.max(16, Math.min(w,h)/24);
        int scale = notes ? 255 : 344, offset = notes ? 0 : 78;
        int cols = (w-1)/step + 2, rows = (h-1)/step + 2;
        int[] grid = new int[cols*rows*3], hist = new int[768];
        for (int j = 0; j < rows; j++) for (int i = 0; i < cols; i++) {
            Arrays.fill(hist, 0);
            int count = 0, cx = Math.min(i*step, w-1), cy = Math.min(j*step, h-1);
            for (int y = Math.max(cy-step,0); y < Math.min(h,cy+step); y += 2)
                for (int x = Math.max(cx-step,0); x < Math.min(w,cx+step); x += 2) {
                    int c = p[y*w+x];
                    hist[c>>16&255]++;
                    hist[256+(c>>8&255)]++;
                    hist[512+(c&255)]++;
                    count++;
                }
            for (int k = 0; k < 3; k++) {
                int v = 255, need = notes ? count / 3 : count / 5;
                while (v > (fine?36:86) && (need -= hist[k*256+v]) >= 0) v--;
                grid[(j*cols+i)*3+k] = (scale * 256 + v/2) / v;
            }
        }
        if(notes)protectColor(grid,fine);
        int[] gain = new int[cols*3];
        for (int y = 0; y < h; y++) {
            int row = y / step * gain.length, dy = y % step;
            for (int i = 0; i < gain.length; i++)
                gain[i] = (grid[row+i]*(step-dy) + grid[row+i+gain.length]*dy) / step;
            for (int x = 0; x < w; x++) {
                int idx = y*w+x, c = p[idx], dx = x % step, base = x/step*3;
                int rgb = 0xff000000;
                for (int k = 0; k < 3; k++) {
                    int factor = (gain[base+k]*(step-dx) + gain[base+k+3]*dx) / step;
                    int shift = 16 - k*8;
                    rgb |= clip((((c >> shift & 255)*factor+128) >> 8) - offset) << shift;
                }
                p[idx] = rgb;
            }
        }
    }


    // Estimate the prevailing paper tint from the whole grid. Local gains still
    // follow shadows, but a solid highlighter band must not set its own white point.
    private static void protectColor(int[] grid,boolean fine){
        int cells=grid.length/3;
        int[] values=new int[cells], paper=new int[3];
        for(int k=0;k<3;k++){
            for(int i=0;i<cells;i++){
                int pos=3*i;
                int low=Math.min(grid[pos],Math.min(grid[pos+1],grid[pos+2]));
                values[i]=255*low/grid[pos+k];
            }
            Arrays.sort(values);
            paper[k]=Math.max(175,values[cells/2]);
        }
        for(int pos=0;pos<grid.length;pos+=3){
            int low=Integer.MAX_VALUE,high=0;
            for(int k=0;k<3;k++){
                int value=grid[pos+k]*paper[k];
                low=Math.min(low,value);high=Math.max(high,value);
            }
            int spread=(high-low)*255/low;
            if(spread<=10)continue;
            // In deep shade a small color cast is large in relative terms.
            // Allow a local white balance there, while keeping saturated ink.
            int shade=fine?Math.max(0,Math.min(55,(low/256-380)/4)):0;
            int weight=Math.min(32,Math.max(0,spread-10-shade));
            for(int k=0;k<3;k++){
                int safe=(low+paper[k]/2)/paper[k];
                grid[pos+k]+=((safe-grid[pos+k])*weight)/32;
            }
        }
    }

    // Measure the residual paper tone and the ink distribution on the
    // normalized page. Ignore isolated dust when estimating stroke strength.
    private static int[] localTones(int[] p,int w,int h,int step,int cols){
        int rows=(h-1)/step+2;
        int[] grid=new int[cols*rows*2],hist=new int[256];
        int stride=Math.max(1,step/18);
        for(int cy=0;cy<rows;cy++)for(int cx=0;cx<cols;cx++){
            Arrays.fill(hist,0);
            int n=0;
            int y0=Math.min(h-1,cy*step),x0=Math.min(w-1,cx*step);
            for(int y=Math.max(0,y0-step);y<Math.min(y0+step,h);y+=stride)
                for(int x=Math.max(0,x0-step);x<Math.min(x0+step,w);x+=stride){
                    hist[255-light(p[y*w+x])]++;n++;
                }
            int background=0,ink=0,weight=0;
            for(int i=0;i<256;i++){
                weight+=hist[i];
                if(weight*2<=n)background=i+1;
                if(weight*20>=n*19){ink=i;break;}
            }
            int k=(cy*cols+cx)*2;
            grid[k]=Math.min(20,background);
            int contrast=ink-background;
            grid[k+1]=Math.max(0,Math.min(160,Math.min((contrast-22)*5,(175-contrast)*2)));
        }
        return grid;
    }

    // A narrow and a wider neighbourhood separate fine pen edges from flat
    // paper. Keep just two previous luminance rows even at full camera size.
    private static void detailNotes(int[] p,int w,int h){
        int step=Math.max(16,Math.min(w,h)/26),cols=(w-1)/step+2;
        int[] grid=localTones(p,w,h,step,cols),curve=new int[2*cols];
        int[] prev=new int[w],older=new int[w],row=new int[w];
        for(int y=0;y<h;y++){
            int start=y*w;
            int base=(y/step)*curve.length,dy=y%step;
            for(int i=0;i<curve.length;i++)
                curve[i]=(grid[base+i]*(step-dy)+grid[base+i+curve.length]*dy)/step;
            for(int x=0;x<w;x++)row[x]=light(p[start+x]);
            for(int x=0;x<w;x++){
                int i=start+x,c=p[i],lum=row[x],d=255-lum;
                int r=c>>16&255,g=c>>8&255,b=c&255;
                int span=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                if(d<=4&&span<10){p[i]=0xffffffff;continue;}
                int edge=0,peak=0;
                if(x>0&&x+1<w&&y>0&&y+1<h){
                    int near=(prev[x]+row[x-1]+row[x+1]+light(p[i+w])+2)/4-lum;
                    int far=near;
                    if(x>1&&x+2<w&&y>1&&y+2<h)
                        far=(older[x]+row[x-2]+row[x+2]+light(p[i+2*w])+2)/4-lum;
                    peak=Math.max(near,far);
                    edge=Math.max(-16,Math.min(26,(near*2+far*2)/4));
                    if(d<22)edge=edge*d/22;
                }
                int k=x/step*2,dx=x%step;
                int haze=(curve[k]*(step-dx)+curve[k+2]*dx)/step;
                int boost=(curve[k+1]*(step-dx)+curve[k+3]*dx)/step;
                int density=Math.max(0,d-haze);
                int dark=density+Math.min(58,density*2/3)-9+edge;
                int detail=Math.max(0,Math.min(88,Math.min(density-21,188-density)));
                dark+=detail*boost/180;
                // Faint reversed print is usually soft and nearly neutral.
                // Isolated decimal points and hairlines have a steep local peak.
                if(d<52&&span<22&&peak<11){
                    int fade=Math.min(16,52-d);
                    dark-=fade*(11-Math.max(0,peak))/11;
                }
                int tone=clip(Math.max(lum/8,255-dark));
                if(span<13){p[i]=0xff000000|tone*0x010101;continue;}
                // Scale distance from gray, then slide all channels together to
                // fit the display gamut without changing the direction of the hue.
                int gain=Math.min(430,(span-12)*13);
                if(span<40){
                    int strength=Math.min(28,Math.max(0,d-68));
                    gain-=gain*(40-span)*strength/(28*28);
                }
                // Restore thin colored pen marks even when camera sampling has
                // blended them with white. Limit saturation on bright markers.
                int pen=Math.max(r-Math.max(g,b),b-Math.max(r,g));
                if(pen>10)gain=Math.max(gain,Math.min(387,(pen-10)*25));
                if(d<60)gain=Math.min(280,Math.max(gain,(span-12)*22));
                gain=Math.min(gain,255*256/span);
                r=(r-lum)*gain/256;g=(g-lum)*gain/256;b=(b-lum)*gain/256;
                int low=-Math.min(r,Math.min(g,b)), high=255-Math.max(r,Math.max(g,b));
                tone=Math.max(low,Math.min(high,tone));
                p[i]=0xff000000|(tone+r)<<16|(tone+g)<<8|(tone+b);
            }
            int[] tmp=older;older=prev;prev=row;row=tmp;
        }
    }

    // Normalize first, then strengthen local dark details without bright halos.
    // Two rows retain the unmodified neighbourhood as the result is written.
    private static void enhanceInk(int[] p,int w,int h,int mode) {
        int[] prev=new int[w], row=new int[w];
        for (int y=0;y<h;y++) {
            int start=y*w;
            System.arraycopy(p,start,row,0,w);
            for (int x=0;x<w;x++) {
                int c=row[x], lum=light(c), darkness=255-lum;
                int response;
                if (mode==8) {
                    // Thin paper and soft graphite can look alike. Reserve this for dark ink.
                    response=clip((darkness-37)*8/5);
                } else {
                    int edge=0;
                    if (x>0 && x<w-1 && y>0 && y<h-1) {
                        int mean=(light(prev[x])+light(row[x-1])+light(row[x+1])+light(p[start+w+x]))>>2;
                        edge=Math.max(0,Math.min(28,mean-lum-2));
                    }
                    if (mode==7) {
                        response=darkness+Math.min(32,darkness*3/4)+edge-3;
                    } else {
                        response=darkness+Math.min(42,darkness/2)+edge*2/3-7;
                    }
                    response=clip(response);
                }
                if (response==0) { p[start+x]=0xffffffff; continue; }
                int r=c>>16&255,g=c>>8&255,b=c&255;
                int span=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                int shift=darkness-response;
                if (span>=16) {
                    // Keep the dominant channel above clipping even for navy and dark red ink.
                    shift=Math.max(shift,-Math.min(r,Math.min(g,b)));
                    r+= (r-lum)/3;
                    g+= (g-lum)/3;
                    b+= (b-lum)/3;
                }
                p[start+x]=0xff000000|clip(r+shift)<<16|clip(g+shift)<<8|clip(b+shift);
            }
            int[] swap=prev;prev=row;row=swap;
        }
    }

    private static boolean rule(int[] p, int i, int jump) {
        int c=p[i], v=light(c);
        if (v<153 || v>245 || light(p[i-jump])<v+9 || light(p[i+jump])<v+9) return false;
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return r-b<18 && b-r<64 && Math.abs(g-((r+b)>>1))<22;
    }

    // A dark dotted guide can resemble a diagram axis. Require mixed tones
    // on the same ridge and two more ridges at a matching pitch.
    private static void removeDotted(int[] p,int w,int h,int gap) {
        if (w<160 || h<96) return;
        int jump=gap*w;
        int[] votes=new int[h], centers=new int[h];
        int count=0;
        for (int y=gap;y<h-gap;y++) {
            int dark=0, pale=0;
            for (int i=y*w;i<(y+1)*w;i++) {
                int v=light(p[i]);
                if (v>239 || light(p[i-jump])<239 || light(p[i+jump])<239) continue;
                if (v<148) dark++; else pale++;
            }
            if (dark<w/14 || pale<w/11 || dark+pale<w/4) continue;
            votes[y]=dark+pale;
            if (count>0 && y-centers[count-1]<=gap) {
                if (votes[y]>votes[centers[count-1]]) centers[count-1]=y;
            } else centers[count++]=y;
        }
        boolean[] repeated=new boolean[count];
        for(int i=1;i<count-1;i++) {
            int a=centers[i]-centers[i-1], b=centers[i+1]-centers[i];
            if (a>=Math.max(12,3*gap) && Math.abs(a-b)<=Math.max(3,a/9))
                repeated[i-1]=repeated[i]=repeated[i+1]=true;
        }
        for (int k=0;k<count;k++) if (repeated[k]) {
            int radius=Math.max(1,gap/2);
            for (int y=centers[k]-radius;y<=centers[k]+radius;y++) {
                if (y<gap || y>=h-gap || votes[y]==0 && votes[y-1]+votes[y+1]==0) continue;
                for (int i=y*w+1;i<(y+1)*w-1;i++) {
                    int c=p[i], r=c>>16&255, g=c>>8&255, b=c&255;
                    if (light(c)>248 || Math.abs(r-b)>58 || Math.abs(r-g)>49) continue;
                    // Solid ink can sit directly on the dotted guide.
                    if (light(c)<120 && (light(p[i-1])<120 || light(p[i+1])<120)) continue;
                    if (light(p[i-jump])<231 || light(p[i+jump])<231) continue;
                    if (light(p[i-jump-1])<170 || light(p[i+jump-1])<170 ||
                        light(p[i-jump+1])<170 || light(p[i+jump+1])<170) continue;
                    p[i]=0xffffffff;
                }
            }
        }
    }

    // Follow ridges across short vertical strips. An isolated horizontal stroke
    // (e.g. a fraction bar) lacks support across the rest of the page.
    private static void removeRules(int[] p, int w, int h) {
        if (w < 48) return;
        int gap=Math.max(2,Math.min(w,h)/240), jump=gap*w;
        removeDotted(p,w,h,gap);
        int step=Math.max(12,w/40), cols=(w+step-1)/step, drift=1+step/28;
        int[] strength=new int[h], left=new int[cols*h], right=new int[h], next=new int[h];
        for (int s=0;s<cols;s++) {
            int x0=s*step, x1=Math.min(x0+step,w);
            for (int y=gap; y<h-gap; y++) {
                int hits=0;
                for (int i=y*w+x0; i<y*w+x1; i++) if (rule(p,i,jump)) hits++;
                strength[y]=hits;
            }
            for (int y=gap;y<h-gap;y++) {
                int hits=strength[y];
                if (hits==0) continue;
                for(int dy=1;dy<=drift;dy++) {
                    if (y>=dy) hits+=strength[y-dy];
                    if (y+dy<h) hits+=strength[y+dy];
                }
                if (hits*5 < (x1-x0)*2) continue;
                int best=s==0 ? 0 : nearby(left,(s-1)*h,y,h,drift);
                if (s>1) best=Math.max(best,nearby(left,(s-2)*h,y,h,2*drift));
                left[s*h+y]=best+1;
            }
        }
        int[] afterGap=new int[h];
        for(int s=cols-1;s>=0;s--) {
            Arrays.fill(next,0);
            for (int y=gap;y<h-gap;y++) {
                int support=left[s*h+y];
                if (support==0) continue;
                int following=Math.max(nearby(right,0,y,h,drift),nearby(afterGap,0,y,h,2*drift));
                next[y]=1+following;
                if ((support+following)*2<cols) continue;
                int end=y*w+Math.min(w,(s+1)*step);
                for (int i=y*w+s*step;i<end;i++)
                    if (rule(p,i,jump) && light(p[i-jump])>=236 && light(p[i+jump])>=236)
                        p[i]=0xffffffff;
            }
            int[] swap=afterGap; afterGap=right;right=next;next=swap;
        }
    }

    private static int nearby(int[] lengths,int base,int y,int h,int d) {
        int best=0;
        for(int i=Math.max(0,y-d);i<=Math.min(h-1,y+d);i++) best=Math.max(best,lengths[base+i]);
        return best;
    }
}


