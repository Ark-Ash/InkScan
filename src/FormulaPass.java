package ink.scan;

import java.util.*;

/** Independent views of one formula. Never synthesize a missing bound or replace a symbol. */
final class FormulaPass {
    static final class Image {
        final int left,top,width,height;
        final byte[] data;
        Image(byte[] src,int stride,int x,int y,int w,int h){
            left=x;top=y;width=w;height=h;
            data=new byte[w*h];
            for(int j=0;j<h;j++)System.arraycopy(src,(y+j)*stride+x,data,j*w,w);
        }
        // Preserve horizontal whitespace around the numerator and denominator.
        byte[] withMargins(int stride){
            byte[] pixels=new byte[stride*height];Arrays.fill(pixels,(byte)255);
            for(int y=0;y<height;y++)System.arraycopy(data,y*width,pixels,y*stride+left,width);
            return pixels;
        }
        int at(int x,int y){return data[(y-top)*width+x-left]&255;}
    }
    static Image clean(byte[] src,int w,int h){
        if(src==null||w<8||h<6||(long)w*h!=src.length||src.length>2000000)return null;
        byte[] a=src.clone();
        if(w>=h*1.4&&w>=96){removeRule(a,w,h,0,h/4);removeRule(a,w,h,h*3/4,h);}
        // Find the main ink envelope. Exclude isolated noise when estimating margins.
        byte[] seen=new byte[a.length];int[] queue=new int[a.length];
        int l=w,r=-1,t=h,b=-1;
        for(int i=0;i<a.length;i++){
            if((a[i]&255)>=150||seen[i]!=0)continue;
            int end=1,x0=w,x1=0,y0=h,y1=0;
            queue[0]=i;seen[i]=1;
            for(int j=0;j<end;j++){
                int pos=queue[j],x=pos%w,y=pos/w;
                x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);
                for(int py=Math.max(0,y-1);py<=Math.min(y+1,h-1);py++){
                    for(int px=Math.max(0,x-1);px<=Math.min(x+1,w-1);px++){
                        int k=py*w+px;
                        if(seen[k]==0&&(a[k]&255)<150){seen[k]=1;queue[end++]=k;}
                    }
                }
            }
            if(end<Math.max(5,h*(double)h*.0007)||(y1-y0+1<h*.14&&(y0==0||y1==h-1)&&(x1-x0>h*.14||end<h*.12))){
                for(int j=0;j<end;j++)a[queue[j]]=(byte)255;
                continue;
            }
            l=Math.min(l,x0);r=Math.max(r,x1);t=Math.min(t,y0);b=Math.max(b,y1);
        }
        if(r-l<8||b-t<6||r-l<w*.38||b-t<h*.30)return null;
        return new Image(a,w,l,t,r-l+1,b-t+1);
    }
    // Search only in the outer quarters. A fraction bar in the body must survive.
    private static void removeRule(byte[] a,int w,int h,int from,int to){
        int n=Math.min(192,w),best=(int)(n*.55),yy=-1,tilt=0;
        int max=Math.min(h/5,Math.min(64,w/8));
        for(int dy=-max;dy<=max;dy++){
            for(int mid=from+Math.abs(dy)/2;mid<to-Math.abs(dy)/2;mid++){
                int hit=0;
                for(int j=0;j<n;j++){
                    int x=j*w/n,y=mid+(x-w/2)*dy/w;
                    if(y>=0&&y<h&&(a[y*w+x]&255)<200)hit++;
                }
                if(hit>best){best=hit;yy=mid;tilt=dy;}
            }
        }
        if(yy<0)return;
        int radius=Math.max(2,h/60);
        for(int x=0;x<w;x++){
            int y=yy+(x-w/2)*tilt/w;
            int low=Math.max(0,y-radius),high=Math.min(h-1,y+radius);
            if((low>0&&(a[(low-1)*w+x]&255)<150)||(high+1<h&&(a[(high+1)*w+x]&255)<150))continue;
            for(int j=low;j<=high;j++)a[j*w+x]=(byte)255;
        }
    }
    // A single extra view only when the ranked transcription lost an integral
    // or its limits. Align the lower notebook rule without touching the original.
    static boolean needsRescue(String[] choices){
        if(choices.length==0)return true;
        String s=choices[0];
        List<String[]> limits=bounds(s);
        if(limits.isEmpty()||!balanced(s))return true;
        for(String[] pair:limits)if(pair[0].equals("?")||pair[1].equals("?"))return true;
        return false;
    }
    static Image focus(byte[] src,int w,int h){
        if(src==null||w<96||h<20||w>1200||h>500||w<2*h||src.length!=w*h)return null;
        int best=0,ty=0,tilt=0,n=Math.min(w,240),max=Math.min(w/9,h/3);
        for(int d=-max;d<=max;d++){
          for(int m=h/2;m<h;m++){
            int hit=0;
            for(int j=0;j<n;j++){
                int x=j*w/n,y=m+(x-w/2)*d/w;
                if(y>0&&y<h-1&&Math.min(src[(y-1)*w+x]&255,Math.min(src[(y+1)*w+x]&255,src[y*w+x]&255))<224)hit++;
            }
            if(hit>best){best=hit;ty=m;tilt=d;}
          }
        }
        if(best<n*.5)return null;
        int nh=h+Math.abs(tilt);
        byte[] a=new byte[nh*w];Arrays.fill(a,(byte)255);
        for(int x=0;x<w;x++)for(int y=0;y<h;y++){
           int y2=y+Math.abs(tilt)/2-(x-w/2)*tilt/w;
           if(y2<ty+Math.abs(tilt)/2+h/7)a[y2*w+x]=src[y*w+x];
        }
        return FormulaPass.clean(a,w,nh);
     }
    static String key(String s){
        return s.replace("\\limits","").replaceAll("\\s+","");
    }
    private static int afterGroup(String s,int pos){
        if(pos<0||pos>=s.length()||s.charAt(pos)!='{')return -1;
        int depth=0;
        for(int k=pos;k<s.length();k++){
            char c=s.charAt(k);
            if(c=='{')depth++;
            if(c=='}'&&--depth==0)return k==pos+1?-1:k+1;
        }
        return -1;
    }
    static boolean balanced(String latex){
        String s=key(latex);
        if(s.isEmpty()||s.endsWith("=")||s.endsWith("^")||s.endsWith("_"))return false;
        ArrayDeque<Character> stack=new ArrayDeque<>();
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            int a="({[".indexOf(c),b=")}]".indexOf(c);
            if(a>=0)stack.push(c);
            if(b>=0&&(stack.isEmpty()||stack.pop()!="({[".charAt(b)))return false;
            if(s.startsWith("\\frac",i)&&afterGroup(s,afterGroup(s,i+5))<0)return false;
        }
        return stack.isEmpty();
    }
    private static int count(String s,String what){
        int n=0;
        for(int i=s.indexOf(what);i>=0;i=s.indexOf(what,i+what.length()))n++;
        return n;
    }
    private static int skip(String s,int pos){
        while(pos<s.length()&&Character.isWhitespace(s.charAt(pos)))pos++;
        return pos;
    }
    // Read bounds for review only. Never infer missing limits from a preceding integral.
    static List<String[]> bounds(String s){
        List<String[]> out=new ArrayList<>();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("\\\\int(?![a-zA-Z])(?:\\s*\\\\(?:no)?limits)?").matcher(s);
        while(m.find()){
            int pos=skip(s,m.end());
            String[] pair={"?","?"};
            for(int j=0;j<2&&pos<s.length();j++){
                int side="_^".indexOf(s.charAt(pos));
                if(side<0)break;
                pos=skip(s,pos+1);if(pos>=s.length())break;
                char c=s.charAt(pos);int end=pos+1;
                if(c=='{'){
                    end=afterGroup(s,pos);if(end<0)break;
                    pair[side]=s.substring(pos+1,end-1).trim();
                }else if(c=='\\'){
                    while(end<s.length()&&Character.isLetter(s.charAt(end)))end++;
                    pair[side]=s.substring(pos,end);
                }else if(Character.isLetterOrDigit(c))pair[side]=s.substring(pos,end);
                pos=skip(s,end);
            }
            out.add(pair);
        }
        return out;
    }
    static boolean integralLike(String raw){
        if(raw==null)return false;
        String k=key(raw);
        return k.contains("\\int")||k.matches(".*d([a-zA-Z]|\\\\theta)[.,)]?$");
    }
    // Downsampling can erase the details that distinguish a Greek symbol
    // from a Latin letter, or a capital from its lowercase counterpart.
    static String[] shortRank(String raw,String trimmed,String reduced){
        String[] ordered=rank(raw,trimmed,reduced);
        if(raw==null||ordered.length<2||!balanced(raw))return ordered;
        String a=key(raw),b=key(ordered[0]);
        if(a.equals(b))return ordered;
        boolean preserve=a.equalsIgnoreCase(b);
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "\\\\(?:alpha|beta|gamma|delta|epsilon|zeta|eta|theta|iota|kappa|lambda|mu|nu|xi|pi|rho|sigma|tau|upsilon|phi|chi|psi|omega|varrho|varphi|varepsilon|vartheta)(?![a-zA-Z])",
            java.util.regex.Pattern.CASE_INSENSITIVE).matcher(a);
        while(m.find()){
            if(b.length()==a.length()-m.end()+m.start()+1&&b.startsWith(a.substring(0,m.start()))
                    &&b.endsWith(a.substring(m.end()))&&Character.isLetter(b.charAt(m.start())))preserve=true;
        }
        if(preserve)for(int i=1;i<ordered.length;i++){
            if(key(ordered[i]).equals(a)){
                System.arraycopy(ordered,0,ordered,1,i);ordered[0]=raw;break;
            }
        }
        return ordered;
    }
    static String[] rank(String... choices){
        Map<String,String> text=new LinkedHashMap<>();
        Map<String,Integer> votes=new HashMap<>();
        for(String s:choices){
            if(s==null||s.trim().isEmpty())continue;
            String k=key(s);
            text.putIfAbsent(k,s);votes.put(k,votes.getOrDefault(k,0)+1);
        }
        Map<String,Integer> scores=new HashMap<>();
        for(String k:text.keySet()){
            int score=votes.get(k)*4+(balanced(text.get(k))?18:0);
            int signs=count(k,"\\int");
            int differential=count(k,"dx")+count(k,"dy")+count(k,"dt")+count(k,"d\\theta");
            if(signs>0&&differential>0)score+=signs==differential?8:2;
            if(signs>0&&k.contains("\\int_{")&&k.contains("}^{"))score+=2;
            if(k.matches(".*[=+\\-]1_\\{.*")&&differential>0)score-=4;
            scores.put(k,score);
        }
        ArrayList<String> keys=new ArrayList<>(text.keySet());
        keys.sort((a,b)->Integer.compare(scores.get(b),scores.get(a)));
        String[] outputs=new String[keys.size()];
        for(int i=0;i<keys.size();i++)outputs[i]=text.get(keys.get(i));
        return outputs;
    }
}
