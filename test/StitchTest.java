package ink.scan;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Arrays;
import java.util.Random;
import javax.imageio.ImageIO;

public final class StitchTest {
    private static void check(boolean condition, String why) {
        if (!condition) throw new AssertionError(why);
    }

    // Synthetic handwriting-like blocks on lined paper, with reproducible varied strokes.
    private static BufferedImage notes(int w, int h, int seed) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(234, 231, 229));
        g.fillRect(0, 0, w, h);
        Random random = new Random(seed);
        for (int y = 16; y < h; y += 29) {
            g.setColor(new Color(167, 192, 201));
            g.drawLine(0, y, w-1, y);
            for (int x = 40; x < w-60; x += 19) {
                if (random.nextInt(5) == 0) continue;
                g.setColor(random.nextInt(6) == 0 ? new Color(150, 17, 29) : new Color(38, 55, 114));
                for (int j = 0; j < 8; j++) {
                    int sx = x + random.nextInt(13), sy = y - random.nextInt(15);
                    g.fillRect(sx, sy, random.nextInt(5)+1, random.nextInt(5)+1);
                }
            }
        }
        g.dispose();
        return image;
    }

    private static int[] scan(BufferedImage doc, int x, int y, int w, int h, int boost) {
        int[] result = doc.getRGB(x, y, w, h, null, 0, w);
        for (int i = 0; i < result.length; i++) result[i] += boost * 0x010101;
        return result;
    }

    private static int[] jpeg(int[] pixels, int width) throws IOException {
        int height = pixels.length / width;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0,0,width,height,pixels,0,width);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return ImageIO.read(new ByteArrayInputStream(out.toByteArray())).getRGB(0,0,width,height,null,0,width);
    }

    private static void reject(int w, String why, int[]... inputs) throws Exception {
        try {
            Stitch.merge(w, inputs);
            throw new AssertionError("accepted " + why);
        } catch (IOException expected) {
            check(!expected.getMessage().isEmpty(), "missing explanation for " + why);
        }
    }

    public static void main(String[] args) throws Exception {
        int w = 400, h = 560;
        BufferedImage doc = notes(470, 3000, 84);
        int[] first = scan(doc, 17, 0, w, h, 0);
        int[] second = scan(doc, 26, 356, w, h, 16);
        int[] third = scan(doc, 10, 757, w, h, 0);
        int[] copy = first.clone();
        Stitch result = Stitch.merge(w, first, second, third);
        check(result.width == 416 && result.height == 1317, "wrong offsets or duplicate overlap");
        check(Arrays.equals(copy, first), "modified input");
        check(result.pixels[7] == first[0] && result.pixels[0] == -1, "first page clipped or unfilled margins");
        check(result.pixels[1317*416-17] == third[third.length-1], "last page clipped");
        int midpoint = 458 * 416 + 100;
        int original = doc.getRGB(110, 458);
        int mixed = result.pixels[midpoint] & 255;
        check(mixed > (original & 255) && mixed < (original & 255) + 16, "hard exposure seam");
        check(result.pixels[700*416+400] == second[344*w+384], "lost right edge");

        int[][] pages = new int[8][];
        for (int i = 0; i < 8; i++)
            pages[i] = jpeg(scan(doc, 5 + 3*i, 331*i, w, h, 2*i), w);
        Stitch eight = Stitch.merge(w, pages);
        check(eight.width == 421 && eight.height == 2877, "accumulated JPEG drift");

        int[] blank = new int[w*h];
        Arrays.fill(blank, 0xffeeeeee);
        int[] repeated = first.clone();
        for (int row = 29; row < h; row++) System.arraycopy(repeated,0,repeated,row*w,w);
        reject(w, "blank paper", blank, blank);
        reject(w, "repeated template", repeated, repeated);
        reject(w, "duplicate page", first, first);
        reject(w, "reversed order", second, first);
        reject(w, "tiny overlap", first, scan(doc,17,540,w,h,0));
        reject(w, "disjoint notes", first, scan(doc,17,705,w,h,0));
        reject(w, "unrelated third page", first, second, scan(notes(420,600,2),0,0,w,h,0));
        reject(w, "one page", first);
        reject(w, "nine pages", new int[9][]);
        reject(w, "truncated raster", first, new int[401]);
        check(Stitch.commonWidth(new int[]{320,640},new int[]{480,960}) == 320, "upscaled a small page");
        int bound = Stitch.commonWidth(new int[]{3200,3200},new int[]{4800,4800});
        check(bound >= 1024 && 3*bound*bound <= 4200000, "unsafe two-page allocation");
        int tall = Stitch.commonWidth(new int[]{600,600,600,600,600,600,600,600},
                new int[]{2400,2400,2400,2400,2400,2400,2400,2400});
        check(tall >= 280 && 32*tall <= 12000, "unsafe tall document allocation");
        System.out.println("StitchTest OK");
    }
}
