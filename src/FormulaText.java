package ink.scan;

import java.util.*;
import static ink.scan.FormulaText.Role.*;
import static ink.scan.FormulaText.Kind.*;

/** A view of the original string. Each edit replaces a single source span. */
final class FormulaText {
    enum Role { VALUE, LOWER, UPPER, NUMERATOR, DENOMINATOR, POWER, SUB, RADICAND }
    enum Kind { ROW, ATOM, FRACTION, ROOT, INDEXED }
    private static final Map<String,String> symbols=new HashMap<>(), commands=new HashMap<>();
    static {
        for(String pair:("int∫ infty∞ piπ varpiϖ alphaα betaβ gammaγ deltaδ epsilonϵ varepsilonε zetaζ etaη thetaθ varthetaϑ iotaι kappaκ lambdaλ muμ nuν xiξ rhoρ varrhoϱ sigmaσ tauτ phiϕ varphiφ chiχ psiψ omegaω GammaΓ DeltaΔ ThetaΘ LambdaΛ XiΞ PiΠ SigmaΣ PhiΦ PsiΨ OmegaΩ sum∑ prod∏ partial∂ nabla∇ pm± mp∓ times× cdot· div÷ leq≤ geq≥ neq≠ approx≈ equiv≡ to→ leftarrow← Rightarrow⇒ in∈ notin∉ cup∪ cap∩ prime′ circ∘ angle∠ perp⊥ ldots…").split(" ")){
            String command="\\"+pair.substring(0,pair.length()-1),glyph=pair.substring(pair.length()-1);
            symbols.put(command,glyph);commands.put(glyph,command);
        }
        for(String word:"sin cos tan cot sec csc arcsin arccos arctan ln log lg exp lim max min det".split(" "))
            symbols.put("\\"+word,word);
        symbols.put("\\le","≤");symbols.put("\\ge","≥");symbols.put("\\ne","≠");
        symbols.put("\\rightarrow","→");symbols.put("\\{","{");symbols.put("\\}","}");
        commands.put("−","-");commands.put("²","^{2}");commands.put("³","^{3}");
    }
    static String input(String value){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<value.length();i++){
            String glyph=value.substring(i,i+1);
            String cmd=commands.get(glyph);
            if(cmd==null)out.append(glyph);
            else{
                out.append(cmd);
                if(cmd.startsWith("\\")&&i+1<value.length()&&letter(value.charAt(i+1)))out.append(' ');
            }
        }
        return out.toString();
    }
    static boolean letter(char c){return c>='a'&&c<='z'||c>='A'&&c<='Z';}
    final class Field {
        final Role role;
        final int start,end,marker;
        final boolean grouped,missing;
        final String value;
        boolean flat=true;
        Field(Role r,int start,int end,int marker,boolean grouped,boolean missing,String value){
            this.role=r;this.start=start;this.end=end;this.marker=marker;
            this.grouped=grouped;this.missing=missing;this.value=value;
        }
        String edit(String text){
            if(!flat)throw new IllegalArgumentException("Edit nested values individually");
            text=text.trim();
            return value.equals(text)?source:replace(input(text));
        }
        String replace(String latex){
            String change=latex.trim();
            int from=start,to=end;
            if(missing){
                if(change.isEmpty())return source;
                change=(role==LOWER?"_":"^")+"{"+change+"}";
            }else if(marker>=0&&change.isEmpty()){
                from=marker;if(grouped)to++;
            }else if(grouped){
                while(from<to&&space(source.charAt(from)))from++;
                while(to>from&&space(source.charAt(to-1)))to--;
            }else if(role!=VALUE)change="{"+change+"}";
            String before=source.substring(0,from),after=source.substring(to);
            if(sticks(before,change.isEmpty()?after:change))before+=" ";
            if(sticks(change,after))change+=" ";
            return before+change+after;
        }
    }
    private static boolean sticks(String left,String right){
        if(right.isEmpty()||!letter(right.charAt(0)))return false;
        int j=left.length();
        while(j>0&&letter(left.charAt(j-1)))j--;
        return j>0&&j<left.length()&&left.charAt(j-1)=='\\';
    }
    static final class Node {
        final Kind kind;
        final List<Node> children=new ArrayList<>();
        String text="";
        Field field;
        Node(Kind kind,Node... children){this.kind=kind;Collections.addAll(this.children,children);}
        Node child(int i){return children.get(i);}
        String plain(){
            switch(kind){
                case ATOM:return text;
                case ROOT:return "√("+child(0).plain()+")";
                case FRACTION:return operand(child(0))+"/"+operand(child(1));
                case INDEXED:{
                    Node base=child(0);
                    String text=base.plain();
                    if(base.kind==FRACTION||base.kind==ROW&&base.children.size()>1)text="("+text+")";
                    return text+script(child(1),false)+script(child(2),true);
                }
                default:
                    StringBuilder out=new StringBuilder();
                    for(Node node:children)out.append(node.plain());
                    return out.toString();
            }
        }
        static String operand(Node n){
            String s=n.plain();
            return s.matches("[\\p{L}\\p{N}∞.]+")?s:"("+s+")";
        }
        static String script(Node n,boolean up){
            if(n==null)return "";
            String s=n.plain(),digits=up?"⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻":"₀₁₂₃₄₅₆₇₈₉₊₋";
            StringBuilder out=new StringBuilder();
            for(int i=0;i<s.length();i++){
                int d="0123456789+-".indexOf(s.charAt(i));
                if(d<0)return (up?"^":"_")+(s.length()==1?s:"("+s+")");
                out.append(digits.charAt(d));
            }
            return out.toString();
        }
    }

    final String source;
    final List<Node> lines=new ArrayList<>();
    final List<Field> fields=new ArrayList<>();
    boolean simple=true;
    private int pos,count;
    FormulaText(String source){
        this.source=source;
        try{
            if(source.length()>4096)throw new IllegalArgumentException();
            do{
                lines.add(row(0));
                if(pos==source.length())break;
                if(source.charAt(pos)!='\n')throw new IllegalArgumentException();
                pos++;
            }while(true);
        }catch(IllegalArgumentException malformed){
            simple=false;fields.clear();lines.clear();
        }
    }
    String plain(){
        if(!simple)return source;
        List<String> result=new ArrayList<>();
        for(Node line:lines)result.add(line.plain());
        return String.join("\n",result);
    }
    Field field(Role role,int index){
        for(Field f:fields)if(f.role==role&&index--==0)return f;
        throw new IllegalArgumentException();
    }
    private boolean at(char ch){return pos<source.length()&&source.charAt(pos)==ch;}
    private static boolean space(char c){return c!='\n'&&Character.isWhitespace(c);}
    private void spaces(){while(pos<source.length()&&space(source.charAt(pos)))pos++;}
    private boolean word(String cmd){
        return source.startsWith(cmd,pos)&&(pos+cmd.length()==source.length()||!letter(source.charAt(pos+cmd.length())));
    }
    private Node row(int depth){
        Node row=new Node(ROW);
        spaces();
        while(pos<source.length()&&!at('}')&&!at('\n')){
            if(at('\\')&&pos+1<source.length()&&",;! ".indexOf(source.charAt(pos+1))>=0){
                pos+=2;spaces();continue;
            }
            Node base=unit(depth);
            spaces();
            boolean integral="∫".equals(base.text);
            if(integral||at('^')||at('_')){
                if(integral){
                    if(word("\\limits"))pos+=7;
                    else if(word("\\nolimits"))pos+=9;
                    spaces();
                }
                Node lower=null,upper=null;
                while(at('^')||at('_')){
                    int marker=pos++;
                    if(source.charAt(marker)=='_'){
                        if(lower!=null)throw new IllegalArgumentException();
                        lower=argument(integral?LOWER:SUB,marker,depth+1);
                    }else{
                        if(upper!=null)throw new IllegalArgumentException();
                        upper=argument(integral?UPPER:POWER,marker,depth+1);
                    }
                    spaces();
                }
                if(integral){
                    if(lower==null)fields.add(new Field(LOWER,pos,pos,-1,false,true,""));
                    if(upper==null)fields.add(new Field(UPPER,pos,pos,-1,false,true,""));
                }
                base=new Node(INDEXED,base,lower,upper);
            }
            row.children.add(base);
        }
        return row;
    }
    private Node argument(Role role,int marker,int depth){
        spaces();
        int start=pos;boolean group=at('{');
        Node part=unit(depth);
        Field f=new Field(role,group?start+1:start,group?pos-1:pos,marker,group,false,part.plain());
        f.flat=part.kind==ATOM||part.kind==ROW;
        for(Node child:part.children)if(child==null||child.kind!=ATOM)f.flat=false;
        fields.add(f);part.field=f;
        return part;
    }
    private Node unit(int depth){
        if(depth>14||++count>300||pos>=source.length()||at('}')||at('\n')||at('_')||at('^'))
            throw new IllegalArgumentException();
        int start=pos;
        if(at('{')){
            pos++;Node result=row(depth+1);
            if(!at('}'))throw new IllegalArgumentException();
            pos++;return result;
        }
        if(at('\\')){
            pos++;
            if(pos==source.length()||at('\n'))throw new IllegalArgumentException();
            if(letter(source.charAt(pos)))while(pos<source.length()&&letter(source.charAt(pos)))pos++;
            else pos++;
        }else pos+=Character.charCount(source.codePointAt(pos));
        String token=source.substring(start,pos);
        switch(token){
            case "\\frac":case "\\dfrac":case "\\tfrac":
                return new Node(FRACTION,argument(NUMERATOR,-1,depth+1),argument(DENOMINATOR,-1,depth+1));
            case "\\sqrt":
                spaces();
                if(at('['))throw new IllegalArgumentException();
                return new Node(ROOT,argument(RADICAND,-1,depth+1));
            case "\\left":case "\\right":case "\\,":case "\\;":case "\\!":case "\\ ":
            case "\\quad":case "\\qquad":case "\\displaystyle":
                spaces();return unit(depth+1);
        }
        Node atom=new Node(ATOM);
        atom.text=symbols.getOrDefault(token,token);
        atom.field=new Field(VALUE,start,pos,-1,false,false,atom.text);
        return atom;
    }
}
