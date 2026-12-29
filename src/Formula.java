package ink.scan;

import java.util.*;

/** Conservative repairs for separated print glyphs and stacked integrands. */
final class Formula {
    private final byte[] image;
    private final int width,height;
    Formula(byte[] gray,int w,int h){image=gray;width=w;height=h;}
    private boolean ink(int x,int y){return (image[y*width+x]&255)<146;}

    // Use the word shapes only when the projection and OCR agree on layout.
    // For example, do not convert ordinary P(x), T(x) or a trailing digit.
    String repair(String text,int left,int top,int right,int bottom){
        String raw=text.replaceAll("\\s+","");
        if(raw.length()<4||raw.length()>96||!raw.contains("=")||left<0||top<0
                ||right>width||bottom>height||bottom-top<14||bottom-top>height/10)return text;
        List<int[]> glyphs=new ArrayList<>();
        int[] box=null;
        int tallest=0;
        for(int x=left;x<right;x++){
            int first=bottom,last=top-1;
            for(int y=top;y<bottom;y++)if(ink(x,y)){first=Math.min(first,y);last=y;}
            if(last<first){box=null;continue;}
            if(box==null){box=new int[]{x,first,x,last};glyphs.add(box);}
            box[1]=Math.min(box[1],first);box[2]=x;box[3]=Math.max(box[3],last);
            tallest=Math.max(tallest,box[3]-box[1]+1);
        }
        if(tallest<14||Math.abs(glyphs.size()-raw.length())>1)return text;
        char[] mark=new char[glyphs.size()];
        for(int j=0;j<mark.length;j++){
            int[] g=glyphs.get(j);
            int w=g[2]-g[0]+1,h=g[3]-g[1]+1;
            if(h*3<tallest*2||w>h)continue;
            int bar=0,stem=0,extra=0,breaks=0;
            for(int y=0;y<h;y++){
                int count=0;
                for(int x=0;x<w;x++)if(ink(g[0]+x,g[1]+y)){
                    count++;
                    if(y*5>h&&y*5<h*4){
                        if(x*5<w*2)stem++;else extra++;
                    }
                }
                if(y<h/5)bar=Math.max(bar,count);
                if(count==0&&y*2>h&&y*10<h*9)breaks++;
            }
            if(w*2>=h&&bar*4>=3*w&&stem>=h/2&&extra*9<stem)mark[j]='Γ';
            if(w*3<h&&breaks>=Math.max(1,h/14))mark[j]='!';
        }
        // A dot joined to the next symbol by OCR can produce a phantom 1.
        if(raw.length()==mark.length+1){
            for(int j=2;j<mark.length;j++)if(mark[j]=='Γ'&&raw.startsWith("-1",j-1)
                    &&centerDot(glyphs.get(j-1),glyphs.get(j))){
                raw=raw.substring(0,j)+raw.substring(j+1);break;
            }
        }
        if(raw.length()!=mark.length)return text;
        char[] result=raw.toCharArray();
        boolean changed=false;
        for(int j=0;j<mark.length;j++){
            if(mark[j]=='Γ'&&j+1<mark.length&&"ΓPrTFI\u5de5".indexOf(result[j])>=0){
                if(result[j+1]!='('&&result[j+1]!='（'){
                    int[] g=glyphs.get(j+1);
                    int span=g[2]-g[0]+1,h=g[3]-g[1]+1;
                    // Check both tips and the middle of the opening arc.
                    if(span*2>h||span*6<h||!ink(g[0]+1,g[1]+h/2)
                            ||ink(g[2]-1,g[1]+h/2)||!ink(g[2]-1,g[1]+1)
                            ||!ink(g[2]-1,g[3]-1))continue;
                    result[j+1]='(';
                }
                result[j]='Γ';changed=true;
                if(j>0&&"-.•".indexOf(result[j-1])>=0&&centerDot(glyphs.get(j-1),glyphs.get(j)))result[j-1]='·';
            }
            if(mark[j]=='!'&&j>0&&"1Il|".indexOf(result[j])>=0
                    &&Character.isLetterOrDigit(result[j-1])&&(j+1==mark.length||",，.;)+-=".indexOf(result[j+1])>=0)){
                result[j]='!';changed=true;
            }
        }
        return changed?new String(result):text;
    }
    private boolean centerDot(int[] dot,int[] next){
        int h=next[3]-next[1]+1,w=dot[2]-dot[0]+1,d=dot[3]-dot[1]+1;
        return Math.max(w,d)*3<=h&&Math.min(w,d)*2>=Math.max(w,d)
            &&Math.abs(dot[1]+dot[3]-next[1]-next[3])*3<h;
    }

    interface Reader {String read(byte[] patch,int w,int h);}
    // Scan short runs, following a gently sloped fraction bar. A separate
    // tall integral must be visible directly to the left of the bar.
    List<String> integrals(Reader reader){
        List<String> result=new ArrayList<>();
        if(width<480||height<400)return result;
        int unit=Math.max(10,width/50),tries=0;
        int[] seen=new int[width];
        for(int y=2*unit;y<height-2*unit;y++)for(int x=unit;x<width-unit;x++){
            if(!ink(x,y)||ink(x-1,y)||seen[x]>y)continue;
            int end=x;
            while(end<width-unit&&ink(end,y))end++;
            if(end-x<unit){x=end;continue;}
            int a=x,b=end-1,ya=y,yb=y;
            while(a>unit&&Math.abs(ya-y)<unit/3){
                int z=follow(a-1,ya);if(z<0)break;
                a--;ya=z;
            }
            while(b<width-unit-1&&Math.abs(yb-y)<unit/3){
                int z=follow(b+1,yb);if(z<0)break;
                b++;yb=z;
            }
            x=b;
            if(b-a<unit*2||b-a>unit*12||a<unit*2||seen[a]>y)continue;
            Arrays.fill(seen,a,b+1,y+unit/3);
            int start=a-1,mid=ya;
            // Require white space and a thin stem spanning both levels.
            int high=mid,low=mid,first=a,last=0,upper=0,lower=0;
            for(int k=start;k>=a-unit;k--){
                boolean any=false;
                for(int t=mid-unit*3/2;t<=mid+unit*3/2;t++)if(ink(k,t)){
                    any=true;
                    if(t<high){high=t;upper=k;}
                    if(t>low){low=t;lower=k;}
                }
                if(any){first=k;last=Math.max(last,k);}
                else if(last!=0)break;
            }
            if(last==0||last-first<unit/5||last-first>unit*4/5||upper<=lower
                    ||mid-high<unit*2/3||low-mid<unit*2/3||high==mid-unit*3/2||low==mid+unit*3/2)continue;
            int size=low-high;
            String num=part(reader,a,b,ya,yb,size,true);
            if(++tries>14)return result;
            if(!num.matches("d[a-zA-Z]"))continue;
            String den=part(reader,a,b,ya,yb,size,false);
            if(!den.matches("[a-zA-Z0-9()+\\-*/.π]{2,48}")||!den.contains(num.substring(1))
                    ||den.startsWith("+")||den.endsWith("-")||den.contains(".."))continue;
            int level=0;
            for(int k=0;k<den.length()&&level>=0;k++){
                if(den.charAt(k)=='(')level++;
                if(den.charAt(k)==')')level--;
            }
            String value="∫ "+num+"/("+den+")";
            if(level==0&&!result.contains(value))result.add(value);
        }
        return result;
    }
    private int follow(int x,int y){
        if(ink(x,y))return y;
        if(ink(x,y-1))return y-1;
        return ink(x,y+1)?y+1:-1;
    }
    private String part(Reader reader,int a,int b,int ya,int yb,int size,boolean above){
        int gap=Math.max(3,size/14),depth=size*3/5,pad=size/6;
        int w=b-a+1+2*(pad+size/7),h=depth-gap+2*pad;
        byte[] patch=new byte[w*h];Arrays.fill(patch,(byte)255);
        for(int x=a;x<=b;x++){
            int center=ya+(yb-ya)*(x-a)/(b-a);
            int start=center+(above?-depth:gap);
            if(start<0||start+depth-gap>height)return "";
            for(int y=0;y<depth-gap;y++)patch[(y+pad)*w+pad+size/7+x-a]=image[(start+y)*width+x];
        }
        int count=0;
        boolean last=false;
        for(int x=0;x<w;x++){
            boolean hit=false;
            for(int y=0;y<h&&!hit;y++)hit=(patch[y*w+x]&255)<146;
            if(hit&&!last)count++;
            last=hit;
        }
        if(above?count!=2:count<2||count>48)return "";
        String text=reader.read(patch,w,h);
        if(text==null)return "";
        text=text.replaceAll("\\s+","").replace('−','-').replace('＋','+');
        return text.length()==count?text:"";
    }
}
