package ink.scan;
import static ink.scan.Lang.t;

import java.io.IOException;
import java.util.Arrays;

/** Translation-only registration for successive, equally scaled scans of a tall document. */
final class Stitch {
    final int width, height;
    final int[] pixels;

    private Stitch(int w, int h) {
        width = w;
        height = h;
        pixels = new int[w*h];
        Arrays.fill(pixels, 0xffffffff);
    }

    static int commonWidth(int[] widths, int[] heights) throws IOException {
        double sum = 0;
        int size = 1600;
        for (int i = 0; i < widths.length; i++) {
            if (widths[i] < 96 || heights[i] < 96) throw new IOException(t("图片损坏或尺寸太小","Damaged image or image too small"));
            size = Math.min(size,widths[i]);
            sum += (double) heights[i]/widths[i];
        }
        // Round each scaled height independently and leave one pixel per page for rounding.
        size = Math.min(size, (int)Math.min(Math.sqrt(4100000 / sum), (12000-widths.length)/sum));
        if (size < 96) throw new IOException(t("页面过长，请分批拼接","Page too long. Stitch in batches."));
        return size;
    }

    // Make an image pyramid one level at a time. Local contrast suppresses exposure shifts,
    // while block averages preserve the locations of small text even at the coarsest scale.
    private static final class Detail {
        final int w, h;
        final byte[] ink;

        Detail(int[] rgb, int stride, int step) {
            w = stride / step;
            h = rgb.length / stride / step;
            byte[] gray = new byte[w*h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int sum = 0;
                    for (int j = 0; j < step; j++) {
                        int pos = (y*step+j)*stride + x*step;
                        for (int k = 0; k < step; k++) {
                            int c = rgb[pos+k];
                            sum += 77*((c>>16)&255) + 150*((c>>8)&255) + 29*(c&255);
                        }
                    }
                    gray[y*w+x] = (byte)(sum / (step*step*256));
                }
            }
            ink = new byte[w*h];
            for (int y = 3; y < h-3; y++) {
                for (int x = 3; x < w-3; x++) {
                    int i = y*w+x;
                    int mean = ((gray[i-3]&255) + (gray[i+3]&255) + (gray[i-3*w]&255) + (gray[i+3*w]&255)
                            + (gray[i-1]&255) + (gray[i+1]&255) + (gray[i-w]&255) + (gray[i+w]&255)) / 8;
                    ink[i] = (byte)Math.max(-100, Math.min(100, mean - (gray[i]&255)));
                }
            }
        }
    }

    // Normalized correlation of local contrast. Skip boundary shadows and require ink on both pages.
    private static double score(Detail a, Detail b, int dx, int dy, int band, int count) {
        int overlap = a.h-dy;
        if (dy < 0 || overlap > b.h || overlap < 12) return -1;
        int border = Math.max(3, a.w/25);
        int left = border + Math.max(0,-dx), right = a.w - border - Math.max(0,dx);
        int edge = Math.max(3, overlap/14);
        int top = edge + band * (overlap - 2*edge) / count;
        int bottom = edge + (band+1) * (overlap - 2*edge) / count;
        int stride = Math.max(1, (int)Math.sqrt((right-left)*(bottom-top)/7500.0));
        long aa = 0, bb = 0, ab = 0;
        int n = 0;
        for (int y = top; y < bottom; y += stride) {
            int p = (y+dy)*a.w + dx, q = y*b.w;
            for (int x = left + y%stride; x < right; x += stride) {
                int va = a.ink[p+x], vb = b.ink[q+x];
                aa += va*va;
                bb += vb*vb;
                ab += va*vb;
                n++;
            }
        }
        if (n < 64 || Math.min(aa,bb) < 9L*n) return -1;
        return ab / Math.sqrt((double)aa*bb);
    }

    private static final class Offset {
        int x, y;
        double score = -1;
        void consider(int dx, int dy, double value) {
            if (value > score) {
                x = dx;
                y = dy;
                score = value;
            }
        }
    }

    private static Offset match(int[] upper, int[] lower, int width) {
        int ah = upper.length/width, bh = lower.length/width, shorter = Math.min(ah,bh);
        int step = 1;
        while ((width/step > 175 || shorter/step > 280) && width/step >= 96 && shorter/step >= 128)
            step *= 2;
        Detail a = new Detail(upper,width,step), b = new Detail(lower,width,step);
        int limit = Math.max(1,a.w/12);
        int minY = a.h - Math.min(a.h,b.h)*4/5;
        int maxY = a.h - Math.max(12,Math.min(a.h,b.h)/7);
        if (minY > maxY) return null;

        // Keep competing non-adjacent peaks. A repeated grid often has several near-perfect offsets.
        int cols = limit*2+1;
        double[] scores = new double[cols*(maxY-minY+1)];
        int pos = 0;
        for (int dy = minY; dy <= maxY; dy++)
            for (int dx = -limit; dx <= limit; dx++)
                scores[pos++] = score(a,b,dx,dy,0,1);
        Offset[] peaks = new Offset[4];
        for (int k = 0; k < peaks.length; k++) {
            Offset best = new Offset();
            for (int i = 0; i < scores.length; i++)
                best.consider(i%cols-limit, minY+i/cols, scores[i]);
            if (best.score < .24) break;
            peaks[k] = best;
            for (int i = 0; i < scores.length; i++)
                if (Math.abs(i%cols-limit-best.x) <= 2 && Math.abs(minY+i/cols-best.y) <= 2) scores[i] = -1;
        }
        if (peaks[0] == null) return null;
        while (step > 1) {
            step /= 2;
            a = new Detail(upper,width,step);
            b = new Detail(lower,width,step);
            for (Offset candidate : peaks) {
                if (candidate == null) break;
                int cx = candidate.x*2, cy = candidate.y*2;
                candidate.score = -1;
                for (int dy = cy-2; dy <= cy+2; dy++)
                    for (int dx = cx-2; dx <= cx+2; dx++)
                        candidate.consider(dx,dy,score(a,b,dx,dy,0,1));
            }
        }
        Offset best = peaks[0];
        for (Offset other : peaks)
            if (other != null && other.score > best.score) best = other;
        if (best.score < .69 || Math.abs(best.x) > width/12
                || ah-best.y < shorter/7 || ah-best.y > shorter*4/5) return null;
        for (Offset other : peaks) {
            if (other != null && other != best && other.score >= best.score-.055
                    && (Math.abs(other.x-best.x)>2 || Math.abs(other.y-best.y)>2)) return null;
        }
        int reliable = 0;
        for (int i = 0; i < 3; i++)
            if (score(a,b,best.x,best.y,i,3) >= .56) reliable++;
        return reliable >= 2 ? best : null;
    }

    private static int blend(int a, int b, int weight) {
        int red = (((a>>16)&255)*(256-weight) + ((b>>16)&255)*weight + 128) >> 8;
        int green = (((a>>8)&255)*(256-weight) + ((b>>8)&255)*weight + 128) >> 8;
        int blue = ((a&255)*(256-weight) + (b&255)*weight + 128) >> 8;
        return 0xff000000 | red<<16 | green<<8 | blue;
    }

    static Stitch merge(int width, int[]... pages) throws IOException {
        if (width < 96 || width > 1600 || pages == null || pages.length < 2 || pages.length > 8)
            throw new IOException(t("请选择 2 至 8 页清晰的连续扫描图","Choose 2 to 8 clear, consecutive scans"));
        int n = pages.length;
        int[] x = new int[n], y = new int[n], h = new int[n];
        int total = 0;
        for (int i = 0; i < n; i++) {
            if (pages[i] == null || pages[i].length % width != 0 || pages[i].length/width < 96
                    || pages[i].length/width > 12000 - total)
                throw new IOException(t("图片尺寸不适合拼接，请分批处理","Unsuitable image size. Stitch in batches."));
            h[i] = pages[i].length/width;
            total += h[i];
        }
        if (width*total > 4200000) throw new IOException(t("图片过大，请分批处理","Image too large. Process in batches."));
        int left = 0, right = 0;
        for (int i = 1; i < n; i++) {
            Offset shift = match(pages[i-1],pages[i],width);
            if (shift == null)
                throw new IOException(t("第 ","Pages ") + i + t("、"," and ") + (i+1) + t(" 页无法可靠对齐，请检查顺序、拍摄角度和重叠内容"," could not be aligned. Check order, angle and overlap."));
            x[i] = x[i-1] + shift.x;
            y[i] = y[i-1] + shift.y;
            left = Math.min(left,x[i]);
            right = Math.max(right,x[i]);
        }
        // Use the union of the page footprints so lateral camera movement never clips a side.
        Stitch image = new Stitch(width+right-left, y[n-1]+h[n-1]);
        for (int i = 0; i < n; i++) {
            int overlap = i == 0 ? 0 : y[i-1]+h[i-1]-y[i];
            int half = Math.max(1,Math.min(32,overlap/4));
            for (int row = 0; row < h[i]; row++) {
                int src = row*width, dst = (row+y[i])*image.width + x[i]-left;
                if (i == 0 || row >= overlap/2 + half) {
                    System.arraycopy(pages[i],src,image.pixels,dst,width);
                    continue;
                }
                int weight = Math.max(0, (row-overlap/2+half)*128/half);
                for (int col = 0; col < width; col++) {
                    int previousX = col+x[i]-x[i-1];
                    if (previousX < 0 || previousX >= width) image.pixels[dst+col] = pages[i][src+col];
                    else if (weight > 0)
                        image.pixels[dst+col] = blend(image.pixels[dst+col],pages[i][src+col],weight);
                }
            }
        }
        return image;
    }
}
