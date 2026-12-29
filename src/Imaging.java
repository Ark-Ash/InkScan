package ink.scan;
import static ink.scan.Lang.t;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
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
    // Keep filter previews above display resolution on larger heaps. The
    // full-size export still starts from the camera original.
    static int previewLimit(long heapBytes){
        if(heapBytes>=384L*1024*1024)return 2688;
        if(heapBytes>=256L*1024*1024)return 2400;
        return 1920;
    }
    static int previewLimit(){return previewLimit(Runtime.getRuntime().maxMemory());}
    static int scanLimit(){return detailLimit(Runtime.getRuntime().maxMemory());}
    static Bitmap readScan(File source)throws IOException{return read(source,scanLimit());}

    private static Bitmap decode(File file,BitmapFactory.Options opts)throws IOException{
        try(InputStream in=new BufferedInputStream(new FileInputStream(file),32768)){
            return BitmapFactory.decodeStream(in,null,opts);
        }
    }

    private static int prepare(File f,BitmapFactory.Options opts,int maxSide){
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
        return tag;
    }

    // Use the same sample size, EXIF orientation and heap cap as readScan.
    static int[] scanSize(File f){
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(f.getAbsolutePath(),opts);
        if(opts.outWidth<=0||opts.outHeight<=0)return null;
        int tag=prepare(f,opts,scanLimit());
        int w=(opts.outWidth+opts.inSampleSize-1)/opts.inSampleSize;
        int h=(opts.outHeight+opts.inSampleSize-1)/opts.inSampleSize;
        float scale=Math.min(1f,scanLimit()/(float)Math.max(w,h));
        w=Math.max(1,Math.round(w*scale));h=Math.max(1,Math.round(h*scale));
        return tag>=5&&tag<=8?new int[]{h,w}:new int[]{w,h};
    }

    static Bitmap read(File f, int maxSide) throws IOException {
        if (maxSide <= 0) throw new IllegalArgumentException("maxSide");
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        decode(f,opts);
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw new IOException(t("图片格式无法读取","Unsupported image format"));
        int tag=prepare(f,opts,maxSide);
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

    // Estimate residual tilt once per frame edit. Neither thumbnails nor
    // exports run an independent detector that could change the final crop.
    static ScanPlan align(Bitmap source,ScanPlan plan){
        int sw=source.getWidth(),sh=source.getHeight();
        float[] src=pixels(plan.frame,sw,sh);
        int[] size=sheetSize(src,sw,sh);
        float scale=Math.min(1f,1080f/Math.max(size[0],size[1]));
        int w=Math.max(1,Math.round(size[0]*scale)),h=Math.max(1,Math.round(size[1]*scale));
        if(Math.min(w,h)<160)return plan;
        Matrix matrix=new Matrix();
        if(!matrix.setPolyToPoly(src,0,new float[]{0,0,w,0,w,h,0,h},0,4))return plan;
        Bitmap sample=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        int[] rgb=new int[w*h];
        try{
            new Canvas(sample).drawBitmap(source,matrix,new Paint(Paint.FILTER_BITMAP_FLAG));
            sample.getPixels(rgb,0,w,0,0,w,h);
        }finally{sample.recycle();}
        return plan.withFit(PageFit.analyze(rgb,w,h));
    }

    static Bitmap renderScan(Bitmap source,ScanPlan plan){
        return render(source,plan.frame,0,plan.mode,0,0,plan);
    }

    private static float[] pixels(float[] q,int width,int height){
        float[] src=q==null?ScanPlan.full():q.clone();
        if(src.length!=8)throw new IllegalArgumentException("frame");
        for(int i=0;i<8;i+=2){src[i]*=width;src[i+1]*=height;}
        return src;
    }

    private static int[] sheetSize(float[] src,int width,int height){
        int w=Math.max(1,Math.round(Math.max(distance(src,0,2),distance(src,6,4))));
        int h=Math.max(1,Math.round(Math.max(distance(src,0,6),distance(src,2,4))));
        double ratio=sheetRatio(src,width,height,(double)w/h),area=(double)w*h;
        return new int[]{Math.max(1,(int)Math.round(Math.sqrt(area*ratio))),
            Math.max(1,(int)Math.round(Math.sqrt(area/ratio)))};
    }

    static PageFit.Map mapping(ScanPlan plan,int width,int height){
        int[] size=sheetSize(pixels(plan.frame,width,height),width,height);
        return plan.mapping(size[0],size[1]);
    }

    private static Bitmap render(Bitmap source,float[] quad,int rotate,int mode,int brightness,int contrast,ScanPlan plan){
        if(rotate%90!=0)throw new IllegalArgumentException(t("裁剪或旋转参数无效","Invalid crop or rotation"));
        int sw=source.getWidth(),sh=source.getHeight();
        float[] src=pixels(quad,sw,sh);
        int[] size=sheetSize(src,sw,sh);
        int w=size[0],h=size[1];
        float[] dst,outline=null;
        PageFit.Map fit=null;
        if(plan!=null){
            fit=plan.mapping(w,h);
            w=fit.width;h=fit.height;dst=fit.dst;outline=fit.outline;
        }else{
            int turns=(rotate/90%4+4)%4;
            if(turns%2!=0){int temp=w;w=h;h=temp;}
            float[] corners={0,0,w,0,w,h,0,h};dst=new float[8];
            for(int i=0;i<8;i++)dst[i]=corners[(i+turns*2)%8];
        }
        Matrix transform = new Matrix();
        if (!transform.setPolyToPoly(src, 0, dst, 0, 4))
            throw new IllegalArgumentException(t("请重新调整裁剪边界","Adjust the crop boundaries"));
        Bitmap page = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(page);
        canvas.drawColor(0xffffffff);
        boolean finish=plan!=null&&plan.smart&&plan.fit.hasCompletion();
        Path outside=null;
        if(outline!=null){
            Path paper=new Path();paper.moveTo(outline[0],outline[1]);
            for(int i=2;i<outline.length;i+=2)paper.lineTo(outline[i],outline[i+1]);
            paper.close();
            // A white mask applied before local contrast enhancement casts
            // dark halos into the page, especially on a shaded desk.
            if(finish){paper.setFillType(Path.FillType.INVERSE_WINDING);outside=paper;}
            else canvas.clipPath(paper);
        }
        // Source perspective, tilt correction and final crop share a single
        // resampling step. Enhancement operates only on the rectified output.
        canvas.drawBitmap(source, transform, new Paint(Paint.FILTER_BITMAP_FLAG));
        if (mode != 0 || brightness != 0 || contrast != 0) {
            int[] data = new int[w*h];
            page.getPixels(data, 0, w, 0, 0, w, h);
            Pixels.apply(data,w,h,mode,brightness,contrast,plan==null||plan.smart);
            page.setPixels(data, 0, w, 0, 0, w, h);
        }
        if(outside!=null){
            Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(0xffffffff);
            canvas.drawPath(outside,fill);
            if(mode==1&&plan.fit.lines!=null){
                canvas.save();
                canvas.clipPath(outside);
                fill.setColor(0xffb74e49);
                fill.setStrokeWidth(Math.max(1,w*.0022f));
                for(float[] l:plan.fit.lines){
                    float[] a=fit.point(l[0],l[1]),b=fit.point(l[2],l[3]);
                    canvas.drawLine(a[0],a[1],b[0],b[1],fill);
                }
                canvas.restore();
            }
        }
        return page;
    }

    // Read the SOF header only. Exported pages are upright, RGB JPEGs.
    static int[] jpegSize(File page) throws IOException {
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
