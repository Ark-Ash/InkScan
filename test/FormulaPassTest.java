package ink.scan;
import java.util.Arrays;
public class FormulaPassTest {
    static void require(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        byte[] im=new byte[200*80];Arrays.fill(im,(byte)255);
        for(int x=0;x<200;x++)im[73*200+x]=0;
        for(int x=8;x<191;x++)im[41*200+x]=0;
        for(int y=6;y<77;y++)for(int x=90;x<95;x++)im[200*y+x]=0;
        for(int y=2;y<8;y++)for(int x=82;x<86;x++)im[200*y+x]=0;
        byte[] copy=im.clone();
        FormulaPass.Image v=FormulaPass.clean(im,200,80);
        require(Arrays.equals(copy,im)&&v!=null);
        require(v.width>=183&&v.height>=75);
        require(v.at(12,41)<64&&v.at(12,73)>200&&v.at(92,73)<64&&v.at(83,3)<64);
        require(!FormulaPass.balanced("x)+z"));
        require(FormulaPass.balanced("\\frac{2x^{3}}{y_{n}}"));
        require(!FormulaPass.balanced("\\frac{a}"));
        require(FormulaPass.rank("S=1^{2}xdx","S=\\int_{1}^{2}xdx","S=(xdx")[0].contains("\\int"));
        require(FormulaPass.rank("x^{2}","x ^ { 2 }","x^{3}").length==2);
        require(FormulaPass.rank("a=1","a=2","a=1")[0].equals("a=1"));
        require(FormulaPass.rank("x_{1}","x^{1}","x^{1}")[0].equals("x^{1}"));
        java.util.List<String[]> bounds=FormulaPass.bounds("\\int_0^{2 \\pi a} dx + \\int \\limits ^{x_{2}}_{\\frac{a}{b}} dt");
        require(bounds.size()==2&&bounds.get(0)[0].equals("0")&&bounds.get(0)[1].equals("2 \\pi a"));
        require(bounds.get(1)[0].equals("\\frac{a}{b}")&&bounds.get(1)[1].equals("x_{2}"));
        require(FormulaPass.bounds("\\int^{-1").get(0)[1].equals("?"));
        require(FormulaPass.bounds("\\infty \\integer").isEmpty());
        require(FormulaPass.bounds("\\int_{0}^{\\infty}").get(0)[1].equals("\\infty"));
        require(FormulaPass.shortRank("z=B","z=b","z=b")[0].equals("z=B"));
        require(FormulaPass.shortRank("\\alpha=2x","a=2x","a=2x")[0].equals("\\alpha=2x"));
        require(FormulaPass.shortRank("x^{3}","x^{2}","x^{2}")[0].equals("x^{2}"));
        require(FormulaPass.shortRank("u=v","u=\\nu","u=\\nu")[0].equals("u=\\nu"));
        require(FormulaPass.shortRank(null,"y=x",null)[0].equals("y=x"));
        require(FormulaPass.needsRescue(new String[]{"\\lg x","\\int y dy"}));
        require(!FormulaPass.needsRescue(new String[]{"\\int_{0}^{2} t dt"}));
        require(FormulaPass.needsRescue(new String[]{"\\int x dx"}));
        require(FormulaPass.focus(null,5,6)==null);
        require(FormulaPass.focus(im,200,80)!=null && Arrays.equals(copy,im));
        byte[] tilted=new byte[300*100];Arrays.fill(tilted,(byte)255);
        for(int i=0;i<300;i++){
            int y=80-i/15;
            tilted[300*y+i]=0;
            if(i%60<5)for(int j=y-46;j<=y+3;j++)tilted[j*300+i]=0;
        }
        FormulaPass.Image straight=FormulaPass.focus(tilted,300,100);
        require(straight!=null&&straight.height<55&&straight.height>=48);
        System.out.println("FormulaPassTest OK");
    }
}
