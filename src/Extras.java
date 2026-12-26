package ink.scan;
import static ink.scan.Lang.t;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.*;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

final class Extras {
    static String[] names(){return new String[]{t("证件排版","ID layout"), t("双页拆分","Split spread"), t("拼接长图","Stack pages"), t("证件照","ID photo"), t("压缩副本","Compress"), t("重叠拼接","Stitch")};}
    private static final int SIDE = 1024;

    static int[] encode(String text) throws IOException {
        EnumMap<EncodeHintType, Object> options = new EnumMap<>(EncodeHintType.class);
        options.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        options.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        BitMatrix matrix;
        try {
            matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, SIDE, SIDE, options);
        } catch (WriterException | IllegalArgumentException ex) {
            throw new IOException(t("无法生成二维码，请缩短文字后重试","Could not create a QR code. Try shorter text."));
        }
        int[] data = new int[SIDE * SIDE];
        for (int y = 0; y < SIDE; y++)
            for (int x = 0; x < SIDE; x++) data[y*SIDE+x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
        return data;
    }

    static String decodePixels(int[] pixels, int width, int height) throws IOException {
        LuminanceSource src = new RGBLuminanceSource(width, height, pixels);
        EnumMap<DecodeHintType, Object> options = new EnumMap<>(DecodeHintType.class);
        options.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.QR_CODE));
        options.put(DecodeHintType.TRY_HARDER, true);
        options.put(DecodeHintType.ALSO_INVERTED, true);
        try {
            return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(src)), options).getText();
        } catch (NotFoundException e) {
            throw new IOException(t("未找到二维码，请裁剪到二维码附近并保留四周白边","No QR code found. Crop closer and leave a white margin."));
        }
    }

    static void qr(Main a) {
        EditText input = new EditText(a);
        input.setHint(t("输入文字或粘贴网址","Enter text or paste a URL"));
        input.setMinLines(3);
        input.setMaxLines(7);
        input.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        a.pad(input, 22, 14);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(t("生成二维码","Create QR code")).setView(input)
                .setPositiveButton(t("生成","Create"), null).setNegativeButton(t("取消","Cancel"), null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = input.getText().toString();
            if (text.trim().isEmpty()) { input.setError(t("请先输入内容","Enter text first")); return; }
            if (text.length() > 3000) { input.setError(t("内容过长，请缩短文字","Text too long. Shorten it and retry.")); return; }
            Book book = Book.fresh(a);
            book.meta.setProperty("name", t("二维码","QR code"));
            a.work(t("正在生成二维码…","Creating QR code…"), () -> {
                Bitmap bitmap = Bitmap.createBitmap(encode(text), SIDE, SIDE, Bitmap.Config.ARGB_8888);
                add(book, bitmap);
            }, () -> { dialog.dismiss(); a.show(book); });
        });
    }

    static void decode(Main a, File jpeg) {
        String[] text = new String[1];
        a.work(t("正在识别二维码…","Reading QR code…"), () -> {
            Bitmap page = Imaging.read(jpeg, 2400);
            try {
                int w = page.getWidth(), h = page.getHeight();
                int[] pixels = new int[w*h];
                page.getPixels(pixels, 0, w, 0, 0, w, h);
                text[0] = decodePixels(pixels, w, h);
            } finally { page.recycle(); }
        }, () -> {
            TextView content = new TextView(a);
            content.setTextSize(17);
            content.setTextIsSelectable(true);
            content.setText(text[0]);
            a.pad(content, 24, 16);
            ScrollView scroll = new ScrollView(a);
            scroll.addView(content);
            new AlertDialog.Builder(a).setTitle(t("二维码内容","QR code content")).setView(scroll).setNegativeButton(t("关闭","Close"), null)
                    .setPositiveButton(t("复制","Copy"), (d, w) -> {
                        ClipboardManager clipboard = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                        clipboard.setPrimaryClip(ClipData.newPlainText(t("二维码","QR code"), text[0]));
                        a.toast(t("已复制","Copied"));
                    }).show();
        });
    }

    static void layout(Main a, Book b, int mode) {
        if (b == null || b.ids.isEmpty()) { a.toast(t("请先选择文档","Choose a document first")); return; }
        if (mode == 0 && b.ids.size() < 2) { a.toast(t("请将证件正反面扫描为同一文档的前两页","Scan both sides of the ID as the first two pages of one document")); return; }
        if (mode == 2 && b.ids.size() < 2) { a.toast(t("请选择包含至少两页的文档","Choose a document with at least two pages")); return; }
        if (mode == 5) {
            if (b.ids.size() < 2 || b.ids.size() > 8) { a.toast(t("请选取含 2 至 8 页的连续扫描文档","Choose 2 to 8 consecutive scans")); return; }
            new AlertDialog.Builder(a).setTitle(names()[mode])
                    .setMessage(t("请从上到下排列同一份资料的扫描图。保持拍摄距离和角度一致，相邻两张保留约三分之一相同的文字。\n\n自动对齐并融合重叠区域，结果另存为新文档。没有重叠内容时请使用「拼接长图」。","Arrange scans from top to bottom. Use the same angle and distance and overlap about one third of each page.\n\nMatching areas will be aligned and blended into a new document. Use Stack pages for images without overlap."))
                    .setNegativeButton(t("取消","Cancel"), null).setPositiveButton(t("开始拼接","Stitch pages"), (d,w) -> create(a,b,mode,0)).show();
        } else if (mode == 3) {
            a.choose(t("居中裁剪首页 · 约 300 dpi","Center crop of first page · about 300 dpi"), new String[]{t("一寸　25 × 35 mm","25 × 35 mm"), t("二寸　35 × 49 mm","35 × 49 mm"),
                    t("小二寸　33 × 48 mm","33 × 48 mm"), t("护照照片　35 × 45 mm","Passport photo · 35 × 45 mm")},
                    option -> create(a, b, mode, option));
        } else if (mode == 4) {
            a.choose(t("生成压缩副本，再导出 PDF","Create a smaller copy before exporting to PDF"), new String[]{t("高清　目标长边 1920 像素","High quality · 1920 px long edge"), t("均衡　目标长边 1440 像素","Balanced · 1440 px long edge"),
                    t("小文件　目标长边 960 像素","Small file · 960 px long edge")}, option -> create(a, b, mode, option));
        } else if (mode >= 0 && mode <= 2) {
            String[] messages = {t("将前两页作为证件正反面，按原比例上下排在 A4 纸上。请先裁掉多余背景并将证件横放。","Place the first two pages on one A4 sheet as the front and back of an ID, preserving proportions. Crop excess background and orient the ID horizontally first."),
                    t("把每一页沿中线垂直拆成两页，先左后右。","Split each page down the center, left side first."),
                    t("按文档顺序将所有页面等宽拼接，页数较多时会自动降低分辨率。","Stack all pages in order at the same width. Resolution decreases for longer documents.")};
            new AlertDialog.Builder(a).setTitle(names()[mode]).setMessage(messages[mode] + t("\n\n结果另存为新文档。","\n\nSaved as a new document."))
                    .setNegativeButton(t("取消","Cancel"), null).setPositiveButton(t("生成","Create"), (d,w) -> create(a,b,mode,0)).show();
        }
    }

    private static void create(Main a, Book b, int mode, int option) {
        List<File> files = b.pages();
        Book book = Book.fresh(a);
        book.meta.setProperty("name", names()[mode] + " · " + b.get("name"));
        a.work(t("正在生成","Creating ") + names()[mode] + "…", () -> {
            switch (mode) {
                case 0: cards(book, files); break;
                case 1: for (File file : files) split(book, file); break;
                case 2: join(book, files); break;
                case 3: portrait(book, files.get(0), option); break;
                case 5: stitch(book, files); break;
                case 4:
                    int[] sides = {1920, 1440, 960};
                    for (File file : files) compress(book, file, sides[option], option);
                    break;
            }
        }, () -> a.show(book));
    }

    private static void add(Book book, Bitmap output) throws IOException {
        try { book.add(output, null, 0, null); }
        finally { output.recycle(); }
    }

    private static void cards(Book book, List<File> files) throws IOException {
        // Ten pixels per millimetre, within an 85.6 × 54 mm box on each half.
        Bitmap paper = Bitmap.createBitmap(2100, 2970, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(paper);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
        canvas.drawColor(Color.WHITE);
        for (int i = 0; i < 2; i++) {
            Bitmap image = Imaging.read(files.get(i), 1200);
            float scale = Math.min(856f / image.getWidth(), 540f / image.getHeight());
            float dx = image.getWidth() * scale / 2, dy = image.getHeight() * scale / 2;
            float y = i == 0 ? 920 : 2050;
            canvas.drawBitmap(image, null, new RectF(1050-dx, y-dy, 1050+dx, y+dy), filter);
            image.recycle();
        }
        add(book, paper);
    }

    private static void split(Book book, File file) throws IOException {
        Bitmap page = Imaging.read(file, 3200);
        try {
            int w = page.getWidth(), h = page.getHeight(), mid = w / 2;
            if (mid < 1) throw new IOException(t("页面过窄，无法拆分","Page too narrow to split"));
            add(book, Bitmap.createBitmap(page, 0, 0, mid, h));
            add(book, Bitmap.createBitmap(page, mid, 0, w-mid, h));
        } finally { page.recycle(); }
    }

    // First element is the shared width. Following elements are the lower edge of each page.
    static int[] stack(double[] ratios) throws IOException {
        double sum = 0;
        for (double ratio : ratios) sum += ratio;
        int width = (int) Math.min(1600, Math.min(12000 / sum, Math.sqrt(6000000 / sum)));
        if (width < 280) throw new IOException(t("长图过长，请分批拼接","Image too long. Stitch in batches."));
        int[] limits = new int[ratios.length + 1];
        limits[0] = width;
        double bottom = 0;
        for (int i = 0; i < ratios.length; i++) {
            bottom += ratios[i] * width;
            limits[i + 1] = (int) Math.round(bottom);
            if (limits[i+1] <= (i == 0 ? 0 : limits[i])) throw new IOException(t("页面比例异常，无法拼接","Invalid page proportions. Cannot stitch."));
        }
        return limits;
    }

    private static void join(Book book, List<File> files) throws IOException {
        double[] ratios = new double[files.size()];
        BitmapFactory.Options info = new BitmapFactory.Options();
        info.inJustDecodeBounds = true;
        for (int i = 0; i < files.size(); i++) {
            BitmapFactory.decodeFile(files.get(i).getPath(), info);
            if (info.outWidth <= 0 || info.outHeight <= 0) throw new IOException(t("图片读取失败","Could not read image"));
            ratios[i] = (double) info.outHeight / info.outWidth;
        }
        int[] edges = stack(ratios);
        Bitmap output = Bitmap.createBitmap(edges[0], edges[files.size()], Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint filter = new Paint(Paint.FILTER_BITMAP_FLAG);
        int top = 0;
        for (int i = 0; i < files.size(); i++) {
            int bottom = edges[i + 1];
            Bitmap page = Imaging.read(files.get(i), Math.min(3200, Math.max(edges[0], bottom-top)));
            canvas.drawBitmap(page, null, new Rect(0, top, edges[0], bottom), filter);
            page.recycle();
            top = bottom;
        }
        add(book, output);
    }

    private static void stitch(Book book, List<File> files) throws IOException {
        int n = files.size();
        int[] widths = new int[n], heights = new int[n];
        BitmapFactory.Options info = new BitmapFactory.Options();
        info.inJustDecodeBounds = true;
        for (int i = 0; i < n; i++) {
            BitmapFactory.decodeFile(files.get(i).getPath(),info);
            widths[i] = info.outWidth;
            heights[i] = info.outHeight;
        }
        int w = Stitch.commonWidth(widths, heights);
        int[][] pages = new int[n][];
        for (int i = 0; i < n; i++) {
            int h = (int)Math.round((double)heights[i]*w/widths[i]);
            if (h < 96) throw new IOException(t("图片过窄，请检查扫描方向","Image too narrow. Check scan orientation."));
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 1;
            while (widths[i] / options.inSampleSize > 1.6*w) options.inSampleSize *= 2;
            Bitmap raw = BitmapFactory.decodeFile(files.get(i).getPath(),options);
            if (raw == null) throw new IOException(t("无法读取第 ","Cannot read page ") + (i+1) + t(" 页",""));
            Bitmap page = Bitmap.createScaledBitmap(raw,w,h,true);
            if (page != raw) raw.recycle();
            try {
                pages[i] = new int[w*h];
                page.getPixels(pages[i],0,w,0,0,w,h);
            } finally { page.recycle(); }
        }
        Stitch result = Stitch.merge(w,pages);
        add(book, Bitmap.createBitmap(result.pixels,result.width,result.height,Bitmap.Config.ARGB_8888));
    }

    static int[] crop(int w, int h, int targetW, int targetH) {
        double scale = Math.min((double) w / targetW, (double) h / targetH);
        int width = Math.max(1, (int) Math.round(targetW * scale));
        int height = Math.max(1, (int) Math.round(targetH * scale));
        int x = (w-width)/2, y = (h-height)/2;
        return new int[]{x, y, x+width, y+height};
    }

    private static void portrait(Book book, File file, int option) throws IOException {
        int[] widths = {295, 413, 390, 413}, heights = {413, 579, 567, 531};
        int w = widths[option], h = heights[option];
        Bitmap page = Imaging.read(file, 2000);
        int[] c = crop(page.getWidth(), page.getHeight(), w, h);
        Bitmap output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        new Canvas(output).drawBitmap(page, new Rect(c[0], c[1], c[2], c[3]), new Rect(0, 0, w, h),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        page.recycle();
        add(book, output);
    }

    private static void compress(Book book, File file, int limit, int option) throws IOException {
        Bitmap page = Imaging.read(file, limit);
        try {
            book.add(page, null, 0, null);
            File target = book.page(book.ids.get(book.ids.size()-1));
            File temp = new File(book.dir, "smaller.tmp");
            try (OutputStream out = new BufferedOutputStream(new FileOutputStream(temp))) {
                if (!page.compress(Bitmap.CompressFormat.JPEG, 84 - 10 * option, out))
                    throw new IOException(t("压缩图片失败","Image compression failed"));
            }
            keepSmallest(file, temp, target);
        } finally { page.recycle(); }
    }

    // Re-encoding an already compressed JPEG can make it larger.
    static void keepSmallest(File source, File candidate, File output) throws IOException {
        if (source.length() <= candidate.length() && source.length() <= output.length()) {
            Files.copy(source.toPath(), candidate.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        if (candidate.length() <= output.length())
            Files.move(candidate.toPath(), output.toPath(), StandardCopyOption.REPLACE_EXISTING);
        else Files.delete(candidate.toPath());
    }
}
