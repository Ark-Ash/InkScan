package ink.scan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Conservative vertical dewarping for cropped, upright ruled paper. */
public final class Flatten {
    private static final int STRIPS=65, MID=STRIPS/2, DEGREE=4;
    private static final double MARGIN=.065;

    private Flatten() {}

    /** Leaves every pixel untouched when a consistent page model cannot be verified. */
    public static boolean apply(int[] pixels,int width,int height) {
        if(pixels==null || width<240 || height<240 || pixels.length/width<height) return false;
        double[][] peaks=new double[STRIPS][];
        for(int i=0;i<STRIPS;i++) peaks[i]=ridges(pixels,width,height,i);
        List<double[]> lines=new ArrayList<>();
        for(double seed:peaks[MID]) {
            double[] curve=track(seed,peaks,width);
            if(curve==null) continue;
            // Two peaks at a pen crossing can converge onto the very same rule.
            if(!lines.isEmpty() && Math.abs(lines.get(lines.size()-1)[0]-curve[0])<Math.max(2,width*.003))
                continue;
            lines.add(curve);
        }
        if(lines.size()<7||lines.size()>100)return false;
        if(!periodic(lines,height)){
            lines=consensus(lines,height);
            if(lines.size()<9||!periodic(lines,height))return false;
        }

        // At each x, nearby rulings should bend together. Fit a common shift and
        // scale versus row height, allowing curvature to reverse across a page.
        int n=lines.size();
        double[] levels=new double[n];
        double mean=0, spread=0;
        for(int i=0;i<n;i++) {
            for(int s=0;s<STRIPS;s++) levels[i]+=value(lines.get(i),unit(s))/STRIPS;
            mean+=levels[i]/n;
        }
        for(double v:levels) spread+=(v-mean)*(v-mean);
        if(spread<=0) return false;
        double top=levels[0], bottom=levels[n-1];
        if(top<=0 || bottom>=height-1 || bottom-top<.32*height) return false;

        double[] offset=new double[DEGREE+1], scale=new double[DEGREE+1];
        for(int i=0;i<n;i++) for(int k=0;k<=DEGREE;k++) {
            double d=lines.get(i)[k]-(k==0?levels[i]:0);
            offset[k]+=d/n;
            scale[k]+=d*(levels[i]-mean)/spread;
        }
        double noise=0, bend=0;
        for(int s=0;s<STRIPS;s++) {
            double t=unit(s), displacement=value(offset,t), stretch=value(scale,t);
            for(int i=0;i<n;i++) {
                double expected=displacement+stretch*(levels[i]-mean);
                double actual=value(lines.get(i),t)-levels[i];
                double residual=actual-expected;
                if(Math.abs(residual)>Math.max(3,width*.006)) return false;
                noise+=residual*residual;
                // Measure curvature only, excluding the straight chord.
                double[] c=lines.get(i);
                double curved=actual+levels[i]-(value(c,-1)*(1-t)+value(c,1)*(1+t))*.5;
                bend+=curved*curved;
            }
        }
        double rms=Math.sqrt(bend/(STRIPS*n));
        if(rms<Math.max(1.6,width*.003) || bend<noise*16) return false;

        double[] upper=new double[width], lower=new double[width];
        for(int x=0;x<width;x++) {
            double t=(2.0*x/(width-1)-1)/(1-2*MARGIN);
            double shift=value(offset,t), stretch=value(scale,t);
            upper[x]=shift+stretch*(top-mean);
            lower[x]=shift+stretch*(bottom-mean);
            // Pin the outermost pixels and bound local magnification everywhere.
            if(Math.abs(stretch)>.20 || Math.abs(upper[x])>.45*top
                    || Math.abs(lower[x])>.45*(height-1-bottom)) return false;
        }
        resample(pixels,width,height,top,bottom,upper,lower);
        return true;
    }

    private static int light(int c) {
        return ((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;
    }

    // Narrow, dark strokes with lighter paper on both sides. Cap each vote to
    // prevent sparse black handwriting from overpowering a pale continuous rule.
    private static double[] ridges(int[] p,int w,int h,int strip) {
        int x0=(int)(w*(MARGIN+(1-2*MARGIN)*(strip-.5)/(STRIPS-1)));
        int x1=(int)(w*(MARGIN+(1-2*MARGIN)*(strip+.5)/(STRIPS-1)));
        int gap=Math.max(2,w/200), r=Math.max(1,w/520);
        int[] mass=new int[h], smooth=new int[h];
        for(int y=gap;y<h-gap;y++) for(int x=x0;x<x1;x++) {
            int j=y*w+x;
            int d=Math.min(light(p[j-gap*w]),light(p[j+gap*w]))-light(p[j]);
            if(d>=9) mass[y]+=Math.min(34,d);
        }
        // Triangular smoothing via two running box sums.
        int up=0,down=0,total=0;
        for(int y=-r;y<h;y++) {
            if(y+r<h) up+=mass[y+r];
            if(y>0) up-=mass[y-1];
            if(y>0) down+=mass[y-1];
            if(y>r+1) down-=mass[y-r-2];
            total+=up-down;
            if(y>=0) smooth[y]=total;
        }
        int threshold=10*(x1-x0)*(r+1), n=0;
        double[] peaks=new double[h];
        for(int y=gap;y<h-gap;y++) {
            if(smooth[y]<threshold || smooth[y]<smooth[y-1] || smooth[y]<=smooth[y+1]) continue;
            long count=0, sum=0;
            for(int j=y-r-1;j<=y+r+1;j++) {
                count+=mass[j];
                sum+=(long)j*mass[j];
            }
            if(count>0) peaks[n++]=sum/(double)count;
        }
        return Arrays.copyOf(peaks,n);
    }

    private static double[] track(double seed,double[][] peaks,int w) {
        double[] points=new double[STRIPS];
        Arrays.fill(points,Double.NaN);
        points[MID]=seed;
        for(int dir=-1;dir<=1;dir+=2) {
            double y=seed, velocity=0;
            int last=MID;
            for(int i=MID+dir;i>=0 && i<STRIPS;i+=dir) {
                int steps=Math.abs(i-last);
                double expected=y+steps*velocity;
                double dist=Math.max(2.5,.005*w)*Math.min(2,Math.sqrt(steps));
                for(double p:peaks[i]) if(Math.abs(p-expected)<dist) {
                    points[i]=p;
                    dist=Math.abs(p-expected);
                }
                if(!Double.isNaN(points[i])) {
                    velocity=.4*velocity+.6*(points[i]-y)/steps;
                    y=points[i];
                    last=i;
                }
            }
        }
        double[] curve=fit(points);
        if(curve==null) return null;
        for(int i=0;i<STRIPS;i++) {
            if(Math.abs(value(curve,unit(i))-points[i])>Math.max(1.8,.003*w))
                points[i]=Double.NaN;
        }
        return fit(points);
    }

    private static double unit(int strip) { return (strip-MID)/(double)MID; }

    private static double value(double[] c,double x) {
        double y=0;
        for(int i=DEGREE;i>=0;i--) y=y*x+c[i];
        return y;
    }

    // Least-squares quartic over [-1, 1]. Require samples at both ends to
    // constrain the extrapolation into the unruled margins.
    private static double[] fit(double[] y) {
        int n=DEGREE+1, count=0, first=STRIPS, last=0;
        double[][] a=new double[n][n+1];
        for(int i=0;i<STRIPS;i++) if(!Double.isNaN(y[i])) {
            first=Math.min(first,i);
            last=i;
            count++;
            double x=unit(i), basis=1;
            for(int j=0;j<n;j++) {
                double v=basis;
                for(int k=0;k<n;k++) {
                    a[j][k]+=v;
                    v*=x;
                }
                a[j][n]+=basis*y[i];
                basis*=x;
            }
        }
        if(count<STRIPS*.78 || first>4 || last<STRIPS-5) return null;
        for(int k=0;k<n;k++) {
            double pivot=a[k][k];
            if(Math.abs(pivot)<1e-9) return null;
            for(int j=k;j<=n;j++) a[k][j]/=pivot;
            for(int i=0;i<n;i++) if(i!=k) {
                double f=a[i][k];
                for(int j=k;j<=n;j++) a[i][j]-=f*a[k][j];
            }
        }
        double[] result=new double[n];
        for(int j=0;j<n;j++) result[j]=a[j][n];
        return result;
    }

    // A header, footer or long fraction bar can interrupt a regular run.
    // Keep the longest run that agrees on pitch, allowing occasional gaps.
    private static List<double[]> consensus(List<double[]> lines,int h){
        List<double[]> best=new ArrayList<>();
        for(int k=1;k<lines.size();k++){
            double pitch=lines.get(k)[0]-lines.get(k-1)[0];
            if(pitch<h*.012||pitch>h*.10)continue;
            for(int start=0;start+8<lines.size();start++){
                List<double[]> run=new ArrayList<>();
                run.add(lines.get(start));
                for(int j=start+1;j<lines.size();j++){
                    double gap=lines.get(j)[0]-run.get(run.size()-1)[0];
                    int n=(int)Math.round(gap/pitch);
                    if(n>3)break;
                    if(n>=1&&Math.abs(gap-n*pitch)<pitch*.12)run.add(lines.get(j));
                }
                if(run.size()>best.size()&&run.size()*4>=lines.size()*3&&periodic(run,h))best=run;
            }
        }
        return best;
    }

    private static boolean periodic(List<double[]> lines,int h) {
        double[] gaps=new double[lines.size()-1];
        for(int i=0;i<gaps.length;i++) gaps[i]=lines.get(i+1)[0]-lines.get(i)[0];
        Arrays.sort(gaps);
        double pitch=gaps[gaps.length/2];
        if(pitch<Math.max(6,h/100.0) || pitch>h*.12) return false;
        int missed=0;
        for(double gap:gaps) {
            int steps=(int)Math.round(gap/pitch);
            if(steps<1 || steps>3 || Math.abs(gap-steps*pitch)>pitch*.15) return false;
            missed+=steps-1;
        }
        return missed<=gaps.length*.4;
    }

    // Sample one original column at a time, with linear interpolation in
    // each ARGB channel. Auxiliary image storage is a single column.
    private static void resample(int[] p,int w,int h,double top,double bottom,
                                 double[] upper,double[] lower) {
        int[] column=new int[h];
        for(int x=0;x<w;x++) {
            for(int y=0;y<h;y++) column[y]=p[y*w+x];
            for(int y=1;y<h-1;y++) {
                double d;
                if(y<top) d=upper[x]*y/top;
                else if(y>bottom) d=lower[x]*(h-1-y)/(h-1-bottom);
                else d=upper[x]+(lower[x]-upper[x])*(y-top)/(bottom-top);
                double src=y+d;
                int j=(int)src;
                int b=(int)((src-j)*256+.5), a=256-b;
                int c=column[j], e=column[j+1];
                int rb=(c&0xff00ff)*a+(e&0xff00ff)*b+0x800080;
                int ag=((c>>>8)&0xff00ff)*a+((e>>>8)&0xff00ff)*b+0x800080;
                p[y*w+x]=(rb>>>8&0xff00ff)|(ag&0xff00ff00);
            }
        }
    }
}
