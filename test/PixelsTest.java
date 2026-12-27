package ink.scan;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import javax.imageio.ImageIO;

public final class PixelsTest {
    private static final int W = 320, H = 220;

    private static void check(boolean ok, String symptom) {
        if (!ok) throw new AssertionError(symptom);
    }

    private static int gray(int g) { return 0xff000000 | 0x010101 * g; }

    // A shadow falls across one margin, with a warm cast to the whole page.
    private static int[] notes() {
        int[] p = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int paper = 150 + x * 90 / W;
            p[y*W+x] = gray(paper) - 0x00060c;
            if (y % 28 == 14) p[y*W+x] = gray(paper - 30) - 0x100900;
        }
        for (int y = 10; y < 60; y++) {
            p[y*W+23] = gray(30);
            p[y*W+80] = 0xff183579;
            p[y*W+185] = 0xffa22924;
        }
        Arrays.fill(p, W*72+175, W*72+207, gray(65)); // fraction bar
        p[63*W+190] = gray(157); // faint exponent dot
        return p;
    }

    private static int[] filtered(int mode) {
        int[] p = notes();
        Pixels.apply(p, W, H, mode, 0, 0);
        return p;
    }

    private static void testNotes() {
        int[] edge=new int[121];
        Arrays.fill(edge,gray(200));edge[60]=gray(120);
        Pixels.apply(edge,11,11,6,0,0);
        check((edge[60]&255)<120 && edge[0]==gray(200),"enhance edge, keep flat colors");
        check(Arrays.equals(notes(), filtered(0)), "original altered");
        int[] clean = filtered(1);
        check((clean[W*90+10]&255)>239 && (clean[W*90+300]&255)>239, "shadow remains");
        check((clean[W*63+190]&255)<202, "faint exponent lost");
        check((clean[W*20+80]&255) - (clean[W*20+80]>>16&255)>80, "blue ink lost");
        check((clean[W*20+185]>>16&255) - (clean[W*20+185]&255)>80, "red ink lost");
        int[] mono = filtered(2);
        for (int c : mono) check(c == gray(c&255), "monochrome has a tint");
        check((mono[W*20+23]&255)<50 && (mono[10]&255)>240, "monochrome contrast");
        int[] ruled = filtered(3);
        check((ruled[W*42+155]&255)>245, "ruling remains");
        check((ruled[W*42+23]&255)<70, "black stroke broken");
        check((ruled[W*42+80]>>16&255)<90, "blue stroke broken");
        check((ruled[W*72+185]&255)<100, "fraction bar lost");
        int enhanced = filtered(4)[W*20+80];
        check((enhanced&255)-(enhanced>>16&255)>97, "color enhancement ineffective");
        int[] exam = filtered(5);
        check((exam[W*20+80]>>16&255)>245 && (exam[W*20+185]&255)>245, "color ink remains");
        check((exam[W*20+23]&255)<60, "printed text lost");
        int[] levels = {gray(50), gray(200)};
        Pixels.apply(levels, 2, 1, 0, 0, 50);
        check((levels[0]&255)<50 && (levels[1]&255)>200, "contrast direction");
        Pixels.apply(levels, 2, 1, 0, 60, 0);
        check((levels[0]&255)>50, "brightness direction");
        for (int m = 0; m <= 5; m++) Pixels.apply(new int[]{gray(150)}, 1, 1, m, -100, 100);
    }

    private static void testPdf(File folder) throws IOException {
        File a = new File(folder, "a.jpg"), b = new File(folder, "b.jpg");
        ImageIO.write(new BufferedImage(37, 61, BufferedImage.TYPE_INT_RGB), "jpeg", a);
        ImageIO.write(new BufferedImage(71, 27, BufferedImage.TYPE_INT_RGB), "jpeg", b);
        int[] size=Imaging.jpegSize(a);
        check(size[0]==37&&size[1]==61&&Imaging.SCAN_JPEG>=95,"export quality or dimensions");
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        Imaging.pdf(Arrays.asList(a, b), buffer);
        Files.write(new File(folder, "pages.pdf").toPath(), buffer.toByteArray());
        String pdf = buffer.toString("ISO-8859-1");
        int first = pdf.indexOf(new String(Files.readAllBytes(a.toPath()), StandardCharsets.ISO_8859_1));
        int second = pdf.indexOf(new String(Files.readAllBytes(b.toPath()), StandardCharsets.ISO_8859_1));
        check(first > 0 && second > first, "JPEG order or contents changed");
        check(pdf.contains("/Count 2") && pdf.contains("/Width 37 /Height 61")
                && pdf.contains("/Width 71 /Height 27"), "page size or count");
        int xref = Integer.parseInt(pdf.substring(pdf.lastIndexOf("startxref")+9, pdf.lastIndexOf("%%EOF")).trim());
        String[] table = pdf.substring(xref).split("\n");
        check(table[0].equals("xref"), "bad startxref");
        int objects = Integer.parseInt(table[1].split(" ")[1]);
        for (int i = 1; i < objects; i++)
            check(pdf.startsWith(i + " 0 obj", Integer.parseInt(table[2+i].substring(0,10))), "bad offset " + i);
        File invalid = new File(folder, "bad.jpg");
        Files.write(invalid.toPath(), new byte[]{1, 2, 3});
        try {
            Imaging.pdf(Arrays.asList(invalid), buffer);
            throw new AssertionError("invalid JPEG accepted");
        } catch (IOException expected) { }
    }

    public static void main(String[] args) throws IOException {
        testNotes();
        testPdf(args.length == 0 ? Files.createTempDirectory("scan-test").toFile() : new File(args[0]));
        System.out.println("PASS: filters, levels, PDF order, dimensions, offsets, invalid JPEG");
    }
}
