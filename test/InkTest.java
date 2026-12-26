package ink.scan;

import java.util.Arrays;

public final class InkTest {
    static final int W = 600, H = 360;
    private static int gray(int x) { return 0xff000000 | x*0x010101; }
    private static int light(int c) {
        return ((c>>16&255)*77 + (c>>8&255)*150 + (c&255)*29)>>8;
    }
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static int[] paper() {
        int[] pix = new int[W*H];
        for (int y=0; y<H; y++) for (int x=0; x<W; x++) {
            int value = 231 - (int)(108 * Math.exp(-Math.pow((x-118)/61.0,2)));
            pix[y*W+x] = gray(value);
        }
        return pix;
    }

    private static void littleMarks() {
        int[] pix = paper();
        pix[20*W+118] = gray(111); // 12 levels below shaded paper
        pix[30*W+416] = gray(218); // decimal point
        for (int y=51; y<=54; y++) pix[y*W+300] = gray(211);
        pix[40*W+420] = 0xff202447; // navy
        pix[42*W+420] = 0xffc5999b; // faded red
        pix[45*W+430] = gray(142);
        int[] pencil = pix.clone();
        Pixels.apply(pix,W,H,1,0,0);
        Pixels.apply(pencil,W,H,7,0,0);
        int lowest=255;
        for (int x=0; x<W; x++) lowest=Math.min(lowest,light(pix[100*W+x]));
        int dot = 255-light(pix[30*W+416]), exponent = 255-light(pix[52*W+300]);
        int blue = (pix[40*W+420]&255)-(pix[40*W+420]>>16&255);
        int red = (pix[42*W+420]>>16&255)-(pix[42*W+420]&255);
        System.out.println("paper min="+lowest+" decimal contrast="+dot+" exponent="+exponent
                +" navy span="+blue+" red span="+red+" pencil="+(255-light(pencil[30*W+416])));
        check(lowest>=242, "shadow remains");
        check(dot>=18 && exponent>=25, "faint decimal or exponent lost");
        check(255-light(pix[20*W+118])>=24,"shaded dot lost");
        check(blue>=35 && red>=52,"colored strokes clipped");
        check(light(pix[45*W+430])<120,"weak ink not strengthened");
        check(255-light(pencil[30*W+416])>dot && light(pencil[100*W+115])>235,
                "pencil mode needs extra low-contrast separation");
    }

    private static void rules() {
        int[] pix = new int[W*H];
        Arrays.fill(pix,gray(225));
        for (int x=18; x<W-18; x++) {
            pix[(40+x/35)*W+x]=0xffaec1cc;
            pix[(138-x/42)*W+x]=gray(185);
        }
        for(int y=22;y<175;y++) {
            pix[y*W+108]=gray(35);
            pix[y*W+231]=0xff314391;
            pix[y*W+311]=0xffc64a48;
        }
        Arrays.fill(pix,192*W+119,192*W+223,gray(185)); // light fraction
        Arrays.fill(pix,224*W+28,224*W+551,gray(78)); // diagram axis
        Pixels.apply(pix,W,H,3,0,0);
        int count=0;
        for (int x=18; x<W-18; x++) {
            if (light(pix[(40+x/35)*W+x])>=246) count++;
            if (light(pix[(138-x/42)*W+x])>=246) count++;
        }
        System.out.println("ruled pixels cleared="+count+"/"+(2*(W-36)));
        check(count>1070,"slanted lines left on page");
        check(light(pix[43*W+108])<50 && light(pix[46*W+231])<120
                && light(pix[48*W+311])<150,"crossing ink lost");
        check(light(pix[192*W+150])<222 && light(pix[224*W+200])<100,"fraction or axis lost");
    }

    private static void dotted() {
        int[] p=new int[W*H];
        Arrays.fill(p,gray(235));
        for (int y=35;y<=300;y+=42) {
            for (int x=20;x<W-20;x++) p[y*W+x]=gray(x%3==0 ? 60 : 177);
        }
        Arrays.fill(p,108*W+25,108*W+571,gray(79)); // independent axis
        for (int y=20;y<320;y++) p[y*W+126]=gray(55);
        p[119*W+240]=0xffa6292a;
        Arrays.fill(p,161*W+164,161*W+201,gray(21)); // overlapping fraction bar
        Pixels.apply(p,W,H,3,0,0);
        check(light(p[119*W+306])>=245,"dotted rule remains");
        check(light(p[161*W+176])<60,"fraction over dotted line lost");
        check(light(p[108*W+320])<100 && light(p[119*W+126])<80 &&
            light(p[119*W+240])<130,"diagram, vertical ink or colored crossing lost");
    }

    private static void ghost() {
        int[] p=new int[W*H];
        Arrays.fill(p,gray(230));
        for(int y=30;y<63;y++) {
            Arrays.fill(p,y*W+200,y*W+205,gray(201));
            p[y*W+240]=gray(67);
        }
        Pixels.apply(p,W,H,8,0,0);
        check(light(p[52*W+201])>248 && light(p[53*W+240])<80,"ghost suppression");
    }

    public static void main(String[] args) {
        littleMarks();
        rules();
        dotted();
        ghost();
        for(int mode:new int[]{1,3,7,8}) Pixels.apply(new int[]{gray(120)},1,1,mode,0,0);
        System.out.println("InkTest OK");
    }
}


