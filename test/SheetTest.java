package ink.scan;

public final class SheetTest {
    static void check(float[] q,double before,double expected){
        double r=Imaging.sheetRatio(q,594,792,before);
        if(Math.abs(r-expected)>.009)throw new AssertionError("ratio "+r);
    }
    public static void main(String[] args){
        check(new float[]{48,66,501,67,543,709,18,722},.80,.739);
        check(new float[]{30,36,570,36,570,756,30,756},.75,.75);
        check(new float[]{30,36,570,36,480,756,150,756},.75,.75);
        check(new float[8],1,1);
        System.out.println("SheetTest OK");
    }
}
