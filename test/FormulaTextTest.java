package ink.scan;
import static ink.scan.FormulaText.Role.*;
public class FormulaTextTest {
    static void eq(String expected,String got){
        if(!expected.equals(got))throw new AssertionError("expected "+expected+", got "+got);
    }
    public static void main(String[] args){
        String src="S = \\int \\limits _ { 0 } ^ { 2 } x dx + \\int^2_0 y dy";
        FormulaText f=new FormulaText(src);
        eq("S = \\int \\limits _ { 0 } ^ { 2 } x dx + \\int^{2\\pi a}_0 y dy",
                f.field(UPPER,1).edit("2πa"));
        eq(src,f.field(UPPER,0).edit("2"));
        eq("S = \\int \\limits _ { -3 } ^ { 2 } x dx + \\int^2_0 y dy",
                f.field(LOWER,0).edit("−3"));
        String sample="\\frac{1+x_{1}}{y^{2}}";
        f=new FormulaText(sample);
        eq("\\frac{1+x_{1}}{y^{3}}",f.field(POWER,0).edit("3"));
        eq("\\frac{1+x_{12}}{y^{2}}",f.field(SUB,0).edit("12"));
        try{f.field(DENOMINATOR,0).edit("2");throw new AssertionError("nested value lost");}catch(IllegalArgumentException expected){}
        eq("(1+x₁)/y²",f.plain());
        eq("\\int_{-3}^{1}xdx",new FormulaText("\\int_{-3}xdx").field(UPPER,0).edit("1"));
        eq("\\int^{1}xdx",new FormulaText("\\int_{-3}^{1}xdx").field(LOWER,0).edit(""));
        eq("∫₋₃¹x²dx",new FormulaText("\\int_{-3}^1 x^2\\,dx").plain());
        eq("√(x₀)+θ×π\n1/2",new FormulaText("\\sqrt{x_0}+\\theta\\times\\pi\n\\frac12").plain());
        eq("\\frac{2}{\\theta}",new FormulaText("\\frac{2}{y}").field(DENOMINATOR,0).edit("θ"));
        eq("A = \\int _ {0} ^ {2\\pi a} y dx",new FormulaText("A = \\int _ {0} ^ {2 \\pi 0} y dx").field(UPPER,0).edit("2πa"));
        eq("∫₀^(2πa)y",new FormulaText("\\int_0^{2\\pi a}y").plain());
        eq("x²+π",new FormulaText("x^{2}\\,+\\pi\\,").plain());
        eq("y=4x-3\nx=0",new FormulaText("y=4x-3\nx=0").plain());
        eq("x^2y=1",new FormulaText("x^2y=1").field(POWER,0).edit("2"));
        eq("\\int x",new FormulaText("fx").lines.get(0).child(0).field.edit("∫"));
        for(String broken:new String[]{"\\frac{a}{","\\int^^1","x_","{".repeat(80)+"x"+"}".repeat(80),"x".repeat(5000)}){
            f=new FormulaText(broken);
            eq(broken,f.plain());if(f.simple)throw new AssertionError("unsafe "+broken);
        }
        eq("(3/2)²",new FormulaText("\\frac{3}{2}^{2}").plain());
        eq("(x+1)²",new FormulaText("{x+1}^{2}").plain());
        f=new FormulaText("\\frac{x^{n+1}+1}{\\sqrt{2}}");
        if(f.field(NUMERATOR,0).flat||f.field(DENOMINATOR,0).flat)throw new AssertionError("compound");
        eq("\\frac{x^{n+2}+1}{\\sqrt{2}}",f.field(POWER,0).edit("n+2"));
        eq("\\frac{y}{z}",new FormulaText("\\frac{y}{x}").field(DENOMINATOR,0).edit("z"));
        eq("\\int",new FormulaText("\\int_0").field(LOWER,0).edit(""));
        eq("S=∫₀¹(x+1)dx",new FormulaText("S=\\int_0^1(x+1)\\,dx").plain());
        System.out.println("FormulaTextTest OK");
    }
}
