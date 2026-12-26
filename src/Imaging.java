package ink.scan;
import static ink.scan.Lang.t;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

final class Imaging {
    private Imaging() {}

    static final int SCAN_JPEG=98;
    static int detailLimit(long heapBytes){
        if(heapBytes>=384L*1024*1024)return 4096;
        if(heapBytes>=256L*1024*1024)return 3600;
        return 3200;
    }
    static int scanLimit(){return detailLimit(Runtime.getRuntime().maxMemory());}
    static Bitmap readScan(File source)throws IOException{return read(source,scanLimit());}

    private static Bitmap decode(File file,BitmapFactory.Options opts)throws IOException{
        try(InputStream in=new BufferedInputStream(new FileInputStream(file),32768)){
            return BitmapFactory.decodeStream(in,null,opts);
        }
    }

    static Bitmap read(File f, int maxSide) throws IOException {
        if (maxSide <= 0) throw new IllegalArgumentException("maxSide");
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        decode(f,opts);
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw new IOException(t("图片格式无法读取","Unsupported image format"));
        int side = Math.max(opts.outWidth, opts.outHeight);
        opts.inJustDecodeBounds = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        opts.inSampleSize = 1;
        while (side / opts.inSampleSize >= 2L*maxSide) opts.inSampleSize *= 2;
        // Allow a 16 MP source to reach the resize step on larger devices
        // instead of decoding it at half width before perspective correction.
        long budget=Math.min(maxSide>=4096?18000000L:14500000L,Runtime.getRuntime().maxMemory()/18L);
        while ((long)(opts.outWidth/opts.inSampleSize)*(opts.outHeight/opts.inSampleSize)>budget) opts.inSampleSize*=2;
        int tag = 1;
        try (InputStream stream=new BufferedInputStream(new FileInputStream(f))) {
            tag = new ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
        } catch (IOException ignored) {
            // BitmapFactory can read some formats without EXIF support.
        }
        Bitmap raw;
        try{raw=decode(f,opts);}
        catch(OutOfMemoryError first){opts.inSampleSize*=2;raw=decode(f,opts);}
        if (raw == null) throw new IOException(t("图片数据损坏","Image data is damaged"));
        Matrix m = new Matrix();
        switch (tag) {
            case 2: m.setScale(-1, 1); break;
            case 3: m.setRotate(180); break;
            case 4: m.setScale(1, -1); break;
            case 5: m.setRotate(90); m.postScale(-1, 1); break;
            case 6: m.setRotate(90); break;
            case 7: m.setRotate(90); m.postScale(1, -1); break;
            case 8: m.setRotate(-90); break;
        }
        float s = Math.min(1f, (float) maxSide / Math.max(raw.getWidth(), raw.getHeight()));
        if (s < 1) m.postScale(s, s);
        if (m.isIdentity()) return raw;
        Bitmap upright = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
        if (upright != raw) raw.recycle();
        return upright;
    }

    private static float distance(float[] q, int a, int b) {
        return (float)Math.hypot(q[a] - q[b], q[a+1] - q[b+1]);
    }

    // Rectify the relative lengths of the two axes of a tilted sheet. Taking
    // both longest edges overestimates width when the lower edge is nearer.
    static double sheetRatio(float[] q,int width,int height,double fallback){
        double x=q[2]-q[4],y=q[3]-q[5],u=q[6]-q[4],v=q[7]-q[5];
        double det=x*v-y*u;
        if(Math.abs(det)<.12*width*height)return fallback;
        double sx=q[0]-q[2]+q[4]-q[6],sy=q[1]-q[3]+q[5]-q[7];
        double g=(sx*v-sy*u)/det,h=(x*sy-y*sx)/det;
        // Approximate focal length only for mild perspective. Require near
        // orthogonality and bound the correction if lens data are unavailable.
        if(Math.abs(g)+Math.abs(h)>.32)return fallback;
        double f=.9*Math.max(width,height);
        double ax=q[2]-q[0]+g*(q[2]-width*.5),ay=q[3]-q[1]+g*(q[3]-height*.5);
        double bx=q[6]-q[0]+h*(q[6]-width*.5),by=q[7]-q[1]+h*(q[7]-height*.5);
        double a=Math.sqrt(ax*ax+ay*ay+g*g*f*f),b=Math.sqrt(bx*bx+by*by+h*h*f*f);
        if(Math.abs(ax*bx+ay*by+g*h*f*f)>.10*a*b)return fallback;
        double ratio=a/b,change=ratio/fallback;
        return change>.86&&change<1.16&&Math.abs(change-1)>.012?ratio:fallback;
    }

    /** Map full pixel edges, including the right and lower boundaries. */
    static Bitmap render(Bitmap source, float[] quad, int rotate, int mode, int brightness, int contrast) {
        return render(source,quad,rotate,mode,brightness,contrast,null);
    }

    static Bitmap renderScan(Bitmap source,ScanPlan plan){
        return render(source,plan.frame,0,plan.mode,0,0,plan);
    }

    private static Bitmap render(Bitmap source,float[] quad,int rotate,int mode,int brightness,int contrast,ScanPlan plan){
        float[] src = quad == null ? new float[]{0,0,1,0,1,1,0,1} : quad.clone();
        if (src.length != 8 || rotate % 90 != 0) throw new IllegalArgumentException(t("裁剪或旋转参数无效","Invalid crop or rotation"));
        for (int i = 0; i < 8; i += 2) {
            src[i] *= source.getWidth();
            src[i+1] *= source.getHeight();
        }
        int w = Math.max(1, Math.round(Math.max(distance(src,0,2), distance(src,6,4))));
        int h = Math.max(1, Math.round(Math.max(distance(src,0,6), distance(src,2,4))));
        if(quad!=null){
            double ratio=sheetRatio(src,source.getWidth(),source.getHeight(),(double)w/h);
            // Preserve the sampled area, trading excess width for vertical detail.
            double area=(double)w*h;
            w=Math.max(1,(int)Math.round(Math.sqrt(area*ratio)));
            h=Math.max(1,(int)Math.round(Math.sqrt(area/ratio)));
        }
        if(plan!=null){
            // Keep the rectified page scale even when trimming a very small region.
            w=Math.max(1,Math.round(w*(plan.trim[2]-plan.trim[0])));
            h=Math.max(1,Math.round(h*(plan.trim[5]-plan.trim[1])));
            src=plan.output();
            for(int i=0;i<8;i+=2){src[i]*=source.getWidth();src[i+1]*=source.getHeight();}
        }
        int turns = (rotate/90 % 4 + 4) % 4;
        if (turns % 2 != 0) {
            int temp = w; w = h; h = temp;
        }
        float[] corners = {0,0,w,0,w,h,0,h}, dst = new float[8];
        for (int i = 0; i < 8; i++) dst[i] = corners[(i + turns*2) % 8];
        Matrix transform = new Matrix();
        if (!transform.setPolyToPoly(src, 0, dst, 0, 4))
            throw new IllegalArgumentException(t("请重新调整裁剪边界","Adjust the crop boundaries"));
        Bitmap page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(page);
        canvas.drawColor(0xffffffff);
        canvas.drawBitmap(source, transform, new Paint(Paint.FILTER_BITMAP_FLAG));
        if (mode != 0 || brightness != 0 || contrast != 0) {
            int[] data = new int[w*h];
            page.getPixels(data, 0, w, 0, 0, w, h);
            Pixels.apply(data, w, h, mode, brightness, contrast);
            page.setPixels(data, 0, w, 0, 0, w, h);
        }
        return page;
    }

    // Read the SOF header only. Exported pages are upright, RGB JPEGs.
    private static int[] jpegSize(File page) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(page)))) {
            if (in.readUnsignedShort() != 0xffd8) throw new IOException(t("页面不是 JPEG","Page is not a JPEG"));
            while (in.readUnsignedByte() == 0xff) {
                int marker;
                do { marker = in.readUnsignedByte(); } while (marker == 0xff);
                if (marker == 0xd9 || marker == 0xda) break;
                int size = in.readUnsignedShort() - 2;
                if (size < 0) break;
                if (marker >= 0xc0 && marker <= 0xc2) {
                    int bits = in.readUnsignedByte(), h = in.readUnsignedShort(), w = in.readUnsignedShort();
                    int channels = in.readUnsignedByte();
                    if (bits != 8 || w == 0 || h == 0 || (channels != 1 && channels != 3)) break;
                    return new int[]{w, h, channels};
                }
                if (in.skipBytes(size) != size) break;
            }
            throw new IOException(t("无法读取 JPEG 页面尺寸","Cannot read JPEG dimensions"));
        }
    }

    static void pdf(List<File> pages, OutputStream out) throws IOException {
        if (pages.isEmpty()) throw new IOException(t("未选择页面","No page selected"));
        PdfWriter writer = new PdfWriter(out, pages.size());
        writer.write("%PDF-1.4\n%âãÏÓ\n");
        writer.begin(1);
        writer.write("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        writer.begin(2);
        writer.write("<< /Type /Pages /Count " + pages.size() + " /Kids [");
        for (int i = 0; i < pages.size(); i++) writer.write((3+3*i) + " 0 R ");
        writer.write("] >>\nendobj\n");
        byte[] buffer = new byte[32768];
        int id = 3;
        for (File page : pages) {
            int[] size = jpegSize(page);
            int w = size[0], h = size[1];
            double scale = 842.0 / Math.max(w,h);
            int pw = Math.max(1, (int)Math.round(w*scale)), ph = Math.max(1, (int)Math.round(h*scale));
            writer.begin(id);
            writer.write("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + pw + " " + ph
                    + "] /Resources << /XObject << /Im " + (id+2) + " 0 R >> >> /Contents "
                    + (id+1) + " 0 R >>\nendobj\n");
            writer.begin(id+1);
            String content = "q\n" + pw + " 0 0 " + ph + " 0 0 cm\n/Im Do\nQ\n";
            writer.write("<< /Length " + content.length() + " >>\nstream\n" + content + "endstream\nendobj\n");
            writer.begin(id+2);
            long length = page.length();
            writer.write("<< /Type /XObject /Subtype /Image /Width " + w + " /Height " + h
                    + " /ColorSpace " + (size[2] == 1 ? "/DeviceGray" : "/DeviceRGB")
                    + " /BitsPerComponent 8 /Filter /DCTDecode /Length " + length + " >>\nstream\n");
            try (FileInputStream in = new FileInputStream(page)) {
                long start = writer.pos;
                for (int n; (n = in.read(buffer)) != -1;) {
                    out.write(buffer, 0, n);
                    writer.pos += n;
                }
                if (writer.pos-start != length) throw new IOException(t("导出时页面已更改","Page changed during export"));
            }
            writer.write("\nendstream\nendobj\n");
            id += 3;
        }
        writer.finish();
    }

    private static final class PdfWriter {
        final OutputStream out;
        final long[] offsets;
        long pos;

        PdfWriter(OutputStream out, int count) {
            this.out = out;
            offsets = new long[3+3*count];
        }

        void write(String text) throws IOException {
            byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
            out.write(bytes);
            pos += bytes.length;
        }

        void begin(int id) throws IOException {
            offsets[id] = pos;
            write(id + " 0 obj\n");
        }

        void finish() throws IOException {
            long xref = pos;
            write("xref\n0 " + offsets.length + "\n0000000000 65535 f \n");
            for (int i = 1; i < offsets.length; i++)
                write(String.format(Locale.US, "%010d 00000 n \n", offsets[i]));
            write("trailer\n<< /Size " + offsets.length + " /Root 1 0 R >>\nstartxref\n"
                    + xref + "\n%%EOF\n");
            out.flush();
        }
    }
}
