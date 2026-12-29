package ink.scan;
import java.util.*;
public final class HandMathTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        int w=920,h=1200;
        byte[] a=new byte[w*h];Arrays.fill(a,(byte)255);
        check(new HandMath(a,w,h).read().isEmpty());
        check(ExamLayout.sections(a,w,h).length==0);
        for(int y=25;y<h-1;y+=40)Arrays.fill(a,y*w+20,y*w+w-20,(byte)0);
        byte[] saved=a.clone();
        check(new HandMath(a,w,h).read().isEmpty());
        check(ExamLayout.sections(a,w,h).length==0);
        check(Arrays.equals(a,saved));
        for(int y=600;y<604;y++)Arrays.fill(a,y*w+200,y*w+220,(byte)0);
        for(int y=611;y<615;y++)Arrays.fill(a,y*w+200,y*w+220,(byte)0);
        HandMath page=new HandMath(a,w,h);
        check(page.anchors.size()==1&&page.read().isEmpty()&&page.boxes.isEmpty());
        check(ExamLayout.sections(a,0,h).length==0);
        int[] bounds=ExamLayout.boundaries(new int[]{50,225,490},600,800);
        check(Arrays.equals(bounds,new int[]{40,215,480,800}));
        check(Arrays.equals(ExamLayout.group(bounds,Arrays.asList("title","A","B","C","D"),
                Arrays.asList(13,50,214,215,479)),new String[]{"A\nB","C\nD",""}));
        check(InkModels.math.a.length==(InkFeatures.N+1)*InkModels.math.size);
        for(InkModels.Net n:new InkModels.Net[]{InkModels.math,InkModels.titles})
            check(n.b.length==(n.size+1)*n.labels.length());
        System.out.println("HandMathTest OK");
    }
}
