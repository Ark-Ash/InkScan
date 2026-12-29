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
        apply(p,w,h,mode,brightness,contrast,true);
    }

    static void apply(int[] p,int w,int h,int mode,int brightness,int contrast,boolean cleanEdge){
        if (mode == 0 && brightness == 0 && contrast == 0) return;
        // White balance only paper. A bright window on a dark monitor would
        // otherwise turn the panel and the bezel into blocks of colored noise.
        boolean notes = mode == 1 || mode == 2 || mode == 3 || mode == 7 || mode == 8;
        int scene = mode==1 || mode==4 || mode==6 ? scene(p,w,h) : 0;
        if(mode==1 && (scene<0||illustrated(p,w,h))){
            mode=6;notes=false;scene=0;
        }
        if (notes || mode == 5 || scene>0)
            whiten(p,w,h);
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
        if (mode == 3) removeRules(p, w, h);
        if (notes) {
            if(mode==1||mode==2){
                detailNotes(p,w,h,mode==2);
                if(cleanEdge)cleanMargins(p,w,h);
                if(mode==1)finishNotes(p,w,h);
            }
            else enhanceInk(p, w, h, mode);
            if (brightness == 0 && contrast == 0) return;
        }
        int[] levels = new int[256];
        float scale = contrast < 0 ? 1 + contrast / 100f : 1 + contrast / 50f;
        for (int n = 0; n < 256; n++)
            levels[n] = clip(Math.round((n - 128) * scale + 128 + brightness * 1.5f));

        for (int i = 0; i < p.length; i++) {
            int c = p[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            if (mode == 4) {
                int y = light(c);
                r = clip(r + (r-y)/3 + (r-128)/8);
                g = clip(g + (g-y)/3 + (g-128)/8);
                b = clip(b + (b-y)/3 + (b-128)/8);
            } else if (mode == 5) {
                int span = Math.max(r, Math.max(g,b)) - Math.min(r, Math.min(g,b));
                if (span > 32) r = g = b = 255;
                else {
                    int y=clip((light(c)*344+128)/256-78);
                    r=g=b=y;
                }
            }
            p[i] = 0xff000000 | levels[r] << 16 | levels[g] << 8 | levels[b];
        }
    }

    // -1: bright content surrounded by a dark panel. +1: light, mostly
    // neutral stock with a substantial illumination gradient. Keep ordinary
    // photos and small selections on the original color/sharpen path.
    static boolean display(int[] p,int w,int h){return scene(p,w,h)<0;}
    // Sample interior tiles. Look for a photo with varied dark colours or
    // a substantial two-colour print band. Ignore warm casts and isolated ink.
    static boolean illustrated(int[] p,int w,int h){
        if(Math.min(w,h)<240)return false;
        int photos=0,panels=0,rows=0;
        for(int row=1;row<19;row++)for(int col=1;col<15;col++){
            int dark=0,cool=0,sum=0,squares=0;
            for(int j=0;j<10;j++)for(int i=0;i<10;i++){
                int c=p[((row*20+2*j+1)*h/400)*w+(col*20+2*i+1)*w/320];
                int r=c>>16&255,g=c>>8&255,b=c&255;
                if(light(c)<118)dark++;
                if(b-r>34&&g-r>28)cool++;
                int tone=r-b;sum+=tone;squares+=tone*tone;
            }
            if(dark>=35&&100*squares-sum*sum>10000*13*13){photos++;rows|=1<<row;}
            if(cool>=45)panels++;
        }
        return (photos>=6&&Integer.bitCount(rows)>=3)||panels>=3;
    }

    private static int scene(int[] p,int w,int h){
        if(Math.min(w,h)<64)return 0;
        int dark=0,light=0,mid=0,neutral=0,shade=0,rim=0,outer=0,center=0;
        for(int j=0;j<40;j++)for(int i=0;i<40;i++){
            int c=p[((2*j+1)*h/80)*w+(2*i+1)*w/80];
            int r=c>>16&255,g=c>>8&255,b=c&255,v=light(c);
            if(v<123)dark++;
            if(v>=208)light++;
            if(v>=140&&v<205)mid++;
            if(i<6||i>=34||j<6||j>=34){outer++;if(v<136)rim++;}
            else if(v>=208)center++;
            if(Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<28){
                neutral++;
                if(v>50&&v<157)shade++;
            }
        }
        if(rim*2>outer&&dark>380&&center>80&&mid<600)return -1;
        return neutral>1300&&light>110&&dark<540&&shade>75 ? 1 : 0;
    }

    // Estimate each paper channel from bright samples in overlapping tiles.
    // Interpolate between samples to avoid seams under uneven lighting.
    private static void whiten(int[] p, int w, int h) {
        int step = Math.max(6,Math.min(w,h)/90);
        int cols = (w-1)/step + 2, rows = (h-1)/step + 2;
        int[] grid = new int[cols*rows*3], hist = new int[768];
        for (int j = 0; j < rows; j++) for (int i = 0; i < cols; i++) {
            Arrays.fill(hist, 0);
            int count = 0, cx = Math.min(i*step, w-1), cy = Math.min(j*step, h-1);
            boolean margin=cols>=36&&(i<cols/10||i>=cols-cols/10);
            int reach=margin&&(cx==0||cx==w-1)?Math.max(3,step/4):step;
            for (int y = Math.max(cy-step,0); y < Math.min(h,cy+step); y += 2)
                for (int x = Math.max(cx-reach,0); x < Math.min(w,cx+reach); x += 2) {
                    int c = p[y*w+x];
                    hist[c>>16&255]++;
                    hist[256+(c>>8&255)]++;
                    hist[512+(c&255)]++;
                    count++;
                }
            for (int k = 0; k < 3; k++) {
                int v = 255, need = count / 3;
                while (v > (margin?18:36) && (need -= hist[k*256+v]) >= 0) v--;
                grid[(j*cols+i)*3+k] = (255 * 256 + v/2) / v;
            }
        }
        int[] local=grid.clone();
        protectColor(grid);
        // In a binding shadow the paper can be several stops darker. A
        // yellow cast there is amplified by the highlighter safeguard.
        // Restore the local per-channel white point only on shaded margins.
        for(int i=0;i<cols;i++)if(i<cols/11||i>=cols-cols/11){
            for(int j=0;j<rows;j++){
                int k=(j*cols+i)*3;
                int r=local[k],g=local[k+1],b=local[k+2];
                if(r<370||g<370||b<370||b>g*2||r>g*1.3||g>r*1.3)continue;
                int weight=Math.min(64,Math.min(r,g)-370);
                for(int c=0;c<3;c++)grid[k+c]+=(local[k+c]-grid[k+c])*weight/64;
            }
        }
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
                    rgb |= clip((((c >> shift & 255)*factor+128) >> 8)) << shift;
                }
                p[idx] = rgb;
            }
        }
    }


    // Estimate the prevailing paper tint from the whole grid. Local gains still
    // follow shadows, but a solid highlighter band must not set its own white point.
    private static void protectColor(int[] grid){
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
            int shade=Math.max(0,Math.min(55,(low/256-380)/4));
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
    private static void detailNotes(int[] p,int w,int h,boolean mono){
        int step=Math.max(16,Math.min(w,h)/26),cols=(w-1)/step+2;
        int[] grid=localTones(p,w,h,step,cols),curve=new int[2*cols];
        int[] prev=new int[w],older=new int[w],row=new int[w],red=new int[w];
        // Require a dark foreground population. On a page of only faint
        // pencil there is no reliable basis for separating two ink layers.
        int deep=0,sampled=0;
        for(int i=w*(h/16);i<p.length-w*(h/16);i+=17){
            if(light(p[i])<136)deep++;
            sampled++;
        }
        boolean mixed=deep*160>sampled&&Math.min(w,h)>=256;
        int ruleDepth=Math.max(2,Math.min(w,h)/240);
        for(int y=0;y<h;y++){
            int start=y*w;
            int base=(y/step)*curve.length,dy=y%step;
            for(int i=0;i<curve.length;i++)
                curve[i]=(grid[base+i]*(step-dy)+grid[base+i+curve.length]*dy)/step;
            for(int x=0;x<w;x++){
                int c=p[start+x];
                row[x]=light(c);
                if(!mono)red[x]=(c>>16&255)-Math.max(c>>8&255,c&255);
            }
            for(int x=0;x<w;x++){
                int i=start+x,c=p[i],lum=row[x],d=255-lum;
                int r=c>>16&255,g=c>>8&255,b=c&255;
                int span=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                if(d<=4&&span<10){p[i]=0xffffffff;continue;}
                int edge=0,peak=0,shoulder=0;
                if(x>0&&x+1<w&&y>0&&y+1<h){
                    int below=light(p[i+w]);
                    int near=(prev[x]+row[x-1]+row[x+1]+below+2)/4-lum;
                    int darkest=Math.min(Math.min(row[x-1],row[x+1]),Math.min(prev[x],below));
                    shoulder=Math.max(0,Math.min(32,(lum-darkest-7)/2));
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
                // Reversed writing is usually low contrast with soft edges.
                // Keep chromatic marks, narrow peaks and shoulders of dark ink.
                if(mixed&&span<16&&d<78&&peak<24&&peak*3<d*2&&shoulder<10){
                    int fade=Math.min(32,Math.min(78-d,(24-Math.max(0,peak))*2));
                    dark-=Math.max(0,dark)*fade/32;
                }
                // Increase contrast across an existing edge, keeping the
                // light side of a soft stroke from swelling into the paper.
                int tone=clip(Math.max(lum/14,255-dark));
                if(span<32&&density>16){
                    if(shoulder>0)tone+=Math.min(255-tone,shoulder)*Math.min(110,tone)/110;
                    else if(peak>12)tone=Math.max(lum/14,tone-Math.min(10,(peak-12)/2));
                }
                // Apply the monochrome contrast curve after local correction.
                // Thresholding the raw page drops thin strokes in bright areas.
                if(mono){
                    p[i]=0xff000000|clip((tone*5-128)/4)*0x010101;
                    continue;
                }
                // Subsampled red rulings often have less chroma than the
                // camera noise floor. Require adjacent red samples and a
                // luminance ridge, never interpolate across a black stroke.
                // A high-resolution rule can be wider than the edge kernel.
                // Check for a return to paper underneath it. Reject the large
                // blue deficit of yellow highlighters and warm paper.
                if(red[x]>=4&&red[x]<50&&span<=2*red[x]+6&&d>=9&&d<155
                        &&(peak>=3||(y+ruleDepth<h&&light(p[i+ruleDepth*w])>=lum+12))){
                    // Sample beyond the width of a glyph. JPEG fringe on
                    // either side of a black pen can span several pixels.
                    int support=0,stepX=Math.max(1,w/520);
                    for(int t=-8;t<=8;t++){
                        int j=x+t*stepX;
                        if(j>=0&&j<w&&red[j]>=3&&row[j]<250)support++;
                    }
                    if(support>=10){
                        int color=Math.min(116,Math.min(5*red[x]+d,3*d));
                        int green=Math.min(255-color,Math.max(0,tone-color/3));
                        int blue=clip(green+Math.max(-color/3,Math.min(color/3,b-g)));
                        p[i]=0xff000000|(green+color)<<16|green<<8|blue;
                        continue;
                    }
                }
                if(span<13||red[x]>0&&span<45&&span*4<d){p[i]=0xff000000|tone*0x010101;continue;}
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
                if(red[x]>=40&&d>=60)gain=Math.max(gain,Math.min(530,red[x]*7));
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

    // Final black-point curve and low-gain unsharp mask on neutral ink.
    // Roll the luminance rows so the blur never sees already sharpened ink.
    static void finishNotes(int[] p,int w,int h){
        int[] prev=new int[w],row=new int[w],next=new int[w];
        for(int x=0;x<w;x++)row[x]=prev[x]=light(p[x]);
        for(int y=0;y<h;y++){
            int i=y*w,below=Math.min(h-1,y+1)*w;
            for(int x=0;x<w;x++)next[x]=light(p[below+x]);
            for(int x=0;x<w;x++,i++){
                int v=row[x],c=p[i];
                if(v>=248||v<4)continue;
                int r=c>>16&255,g=c>>8&255,b=c&255;
                int chroma=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                if(chroma>=12)continue;
                int u=Math.max(0,x-1),z=Math.min(w-1,x+1);
                int blur=(prev[u]+2*prev[x]+prev[z]+2*(row[u]+2*v+row[z])
                        +next[u]+2*next[x]+next[z]+8)>>4;
                int edge=v-blur;
                int usm=Math.abs(edge)<5?0:Math.max(-9,Math.min(6,edge/5));
                int deepen=Math.min(12,Math.min(v/5,(255-v)/6));
                int delta=Math.max(-v/3,usm-deepen)*(12-chroma)/12;
                p[i]=0xff000000|clip(r+delta)<<16|clip(g+delta)<<8|clip(b+delta);
            }
            int[] tmp=prev;prev=row;row=next;next=tmp;
        }
    }

    // A narrow sliver of the table may remain outside a curved sheet.
    // Only clean long runs touching the outermost pixel with a white gap
    // behind them. An isolated dot or a stroke extending inward stops a run.
    private static void cleanMargins(int[] p,int w,int h){
        if(Math.min(w,h)<256)return;
        int depth=Math.min(24,Math.min(w,h)/150);
        cleanSide(p,0,1,w,w,depth);
        cleanSide(p,p.length-w,1,-w,w,depth);
        cleanSide(p,0,w,1,h,depth);
        cleanSide(p,w-1,w,-1,h,depth);
    }

    private static void cleanSide(int[] p,int start,int along,int inward,int size,int depth){
        int run=0;
        for(int t=0;t<=size;t++){
            int i=start+t*along,k=0;
            if(t<size){
                while(k<depth&&light(p[i+k*inward])<241){
                    int c=p[i+k*inward];
                    int r=c>>16&255,g=c>>8&255,b=c&255;
                    if(Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>36)break;
                    k++;
                }
                if(k>0&&light(p[i+k*inward])>=241&&light(p[i+(k+1)*inward])>=241){
                    run++;
                    continue;
                }
            }
            if(run>=size/14){
                for(int j=i-run*along;j<i;j+=along)
                    for(int u=0;u<depth&&light(p[j+u*inward])<241;u++)p[j+u*inward]=0xffffffff;
            }
            run=0;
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
                    // A narrow stroke has brighter paper on opposing sides.
                    // Preserve these peaks and colored ink in the stronger
                    // bleed filter, while damping broad, diffuse gray detail.
                    int r=c>>16&255,g=c>>8&255,b=c&255;
                    int chroma=Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b));
                    int ridge=0;
                    if(x>0&&x+1<w&&y>0&&y+1<h){
                        int across=Math.min(light(row[x-1]),light(row[x+1]));
                        int down=Math.min(light(prev[x]),light(p[start+w+x]));
                        ridge=Math.max(0,Math.max(across,down)-lum);
                    }
                    // A two- or three-pixel pencil stroke can have a flat
                    // centre. Preserve it only with contrast on both sides.
                    if(x>=2&&x+2<w&&darkness>=25){
                        int across=Math.min(light(row[x-2]),light(row[x+2]))-lum;
                        if(across>=30)ridge=Math.max(ridge,across);
                    }
                    int support=Math.max(Math.min(32,Math.max(0,chroma-12)*2),Math.min(32,ridge));
                    int floor=37+Math.min(20,Math.max(0,100-darkness)/2);
                    floor-=(floor-6)*support/32;
                    response=clip((darkness-floor)*8/5);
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

    private static int redness(int c){
        return (c>>16&255)-Math.max(c>>8&255,c&255);
    }

    // Red stationery is often substantially darker than blue/gray guides.
    // Track long ridges across the page, then require a family of parallel
    // lines. A single underline or red fraction must survive.
    private static void removeRedRules(int[] p,int w,int h,int gap){
        if(w<240||h<200)return;
        int step=Math.max(12,w/44),cols=(w+step-1)/step;
        int drift=Math.max(2,step/12),jump=gap*w;
        int[] left=new int[cols*h],next=new int[h],right=new int[h],after=new int[h];
        int[] rows=new int[h];
        for(int k=0;k<cols;k++){
            int x0=k*step,end=Math.min(w,x0+step);
            for(int y=gap;y<h-gap;y++){
                int hits=0;
                for(int i=y*w+x0;i<y*w+end;i++)
                    if(redness(p[i])>=15&&light(p[i])<244&&
                       (redness(p[i-jump])<12||redness(p[i+jump])<12))hits++;
                if(hits*6<step)continue;
                int n=k>0?nearby(left,(k-1)*h,y,h,drift):0;
                if(k>1)n=Math.max(n,nearby(left,(k-2)*h,y,h,drift*2));
                left[k*h+y]=n+1;
            }
        }
        for(int k=cols-1;k>=0;k--){
            Arrays.fill(next,0);
            for(int y=gap;y<h-gap;y++){
                int l=left[k*h+y];
                if(l==0)continue;
                int r=Math.max(nearby(right,0,y,h,drift),nearby(after,0,y,h,drift*2));
                next[y]=r+1;
                if((l+r)*5>=cols*3){
                    left[k*h+y]=-1;
                    if(k==cols/2)rows[y]=1;
                }
            }
            int[] tmp=after;after=right;right=next;next=tmp;
        }
        int lines=0,prev=-h;
        for(int y=0;y<h;y++)if(rows[y]!=0&&y-prev>gap*2){lines++;prev=y;}
        if(lines<4)return;
        for(int k=0;k<cols;k++){
            int x0=k*step,end=Math.min(w,x0+step);
            for(int y=gap;y<h-gap;y++){
                if(left[k*h+y]!=-1)continue;
                for(int x=x0;x<end;x++){
                    int i=y*w+x;
                    // Do not bleach a red check crossing a ruling.
                    if(redness(p[i-jump])>12||redness(p[i+jump])>12)continue;
                    int radius=Math.max(1,gap/2);
                    for(int j=i-radius*w;j<=i+radius*w;j+=w){
                        int c=p[j],red=redness(c);
                        if(red>=8&&((c>>16)&255)>100&&light(c)>55)p[j]=0xffffffff;
                    }
                }
            }
        }
    }

    private static void removeRules(int[] p, int w, int h) {
        if (w < 48) return;
        int gap=Math.max(2,Math.min(w,h)/240), jump=gap*w;
        removeRedRules(p,w,h,gap);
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
