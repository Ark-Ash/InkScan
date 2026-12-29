package ink.scan;

import java.util.*;

/** Experimental short handwritten expressions on upright processed pages. */
final class HandMath {
    static final class Mark {
        int x,y,r,b;
        char c;
        float confidence;
        boolean fraction;
        Mark(int x,int y,int r,int b,char c){this.x=x;this.y=y;this.r=r;this.b=b;this.c=c;}
        int w(){return r-x;}
        int h(){return b-y;}
        int cy(){return (y+b)/2;}
        int cx(){return (x+r)/2;}
    }
    final ArrayList<Mark> marks=new ArrayList<>(),anchors=new ArrayList<>();
    final int unit;
    HandMath(byte[] gray,int w,int h){
        unit=Math.max(12,w/46);
        if(w<300||h<120||gray.length!=(long)w*h||gray.length>10500000)return;
        byte[] mask=new byte[w*h];
        for(int i=0;i<mask.length;i++)if((gray[i]&255)<120){
            // Drop thin horizontal ruling which can bridge unrelated glyphs.
            if(unit>34&&i>=w&&i+w<mask.length&&(gray[i-w]&255)>145&&(gray[i+w]&255)>145)continue;
            mask[i]=1;
        }
        int[] q=new int[Math.min(mask.length,262144)];
        InkModels.Net net=InkModels.math;
        float[] hidden=new float[net.size],prob=new float[net.labels.length()];
        for(int i=0;i<mask.length;i++)if(mask[i]==1){
            int x=i%w,y=i/w,r=x,b=y;
            q[0]=i;mask[i]=0;int n=1;
            for(int j=0;j<n;j++){
                int a=q[j]%w,t=q[j]/w;
                x=Math.min(x,a);r=Math.max(r,a);y=Math.min(y,t);b=Math.max(b,t);
                for(int v=Math.max(0,t-1);v<=Math.min(h-1,t+1);v++)
                    for(int u=Math.max(0,a-1);u<=Math.min(w-1,a+1);u++){
                        int k=v*w+u;
                        if(mask[k]==1){
                            if(n==q.length)return;
                            mask[k]=0;q[n++]=k;
                        }
                    }
            }
            int dx=r+1-x,dy=b+1-y;
            if(n<unit*(unit<34?.54:1.0)||dy<(unit<34?2:3)||n<dx*1.6||dx>unit*3||dy>unit*3||Math.max(dx,dy)<unit*.21)continue;
            Mark m=new Mark(x,y,r+1,b+1,'-');
            if(dx>unit*.9&&dy>unit*.52&&dx>dy*1.3){
                // Split a long bar joined to the following character at one point.
                int split=0;
                for(int z=x+dx/3;z<x+dx*2/3;z++){
                    int count=0;
                    for(int v=y;v<=b;v++)if((gray[v*w+z]&255)<120)count++;
                    if(count<=2)split=z;
                }
                if(split!=0){
                    int top=b,bot=y;
                    for(int j=0;j<n;j++)if(q[j]%w<split){
                        top=Math.min(top,q[j]/w);bot=Math.max(bot,q[j]/w);
                    }
                    if(bot-top<(split-x)*.62&&bot>top){
                        Mark bar=new Mark(x,top,split,bot+1,'-');bar.confidence=1;marks.add(bar);
                        x=split;dx=r+1-x;m.x=x;
                    }
                }
            }
            if(dy>dx*.59){
                if(dy<unit*.23||dx<2)continue;
                byte[] local=new byte[dx*dy];
                for(int j=0;j<n;j++)if(q[j]%w>=x)local[(q[j]/w-y)*dx+q[j]%w-x]=1;
                int a=net.apply(InkFeatures.describe(local,dx,dy),hidden,prob);
                m.c=net.labels.charAt(a);m.confidence=prob[a];
                if(m.c=='?'&&dy>unit*.4&&dy<unit*1.13&&dx>dy*.49&&dx<dy*1.2){
                    // A handwritten 2 often ends in a long rising foot.
                    int lower=0,upper=0,middle=0;
                    for(int u=0;u<dx;u++){
                        boolean bottom=false,top=false,mid=false;
                        for(int v=0;v<dy;v++)if(local[v*dx+u]!=0){
                            if(v>dy*.74)bottom=true;
                            if(v<dy*.26)top=true;
                            if(v>dy*.42&&v<dy*.58)mid=true;
                        }
                        if(bottom)lower++;if(top)upper++;if(mid)middle++;
                    }
                    if(lower>dx*.66&&upper<dx*.62&&middle<dx*.4){
                        m.c='2';m.confidence=.63f;
                    }
                }
                if(m.c=='?'&&dx>dy*.5&&dx<dy*1.25&&dy>unit*.62&&cross(local,dx,dy)){
                    m.c='x';m.confidence=.71f;
                }
                if(m.c=='1'&&dx>dy*.36&&dy>unit*.72&&prob[net.labels.indexOf('y')]>.05)m.c='y';
            }else m.confidence=1;
            marks.add(m);
            if(marks.size()>2200)return;
        }
        for(Mark a:marks)if(a.c=='-'&&a.w()<unit*1.55){
            Mark pair=null;
            for(Mark b:marks){
                if(b.c!='-'||b.y<=a.y||Math.abs(a.cx()-b.cx())>.38*Math.max(a.w(),b.w()))continue;
                double ratio=(double)b.w()/a.w(),gap=(double)(b.cy()-a.cy())/Math.max(a.w(),b.w());
                if(ratio>.43&&ratio<2.3&&gap>.19&&gap<1.12&&(pair==null||b.y<pair.y))pair=b;
            }
            if(pair!=null){
                a.c='=';a.x=Math.min(a.x,pair.x);a.r=Math.max(a.r,pair.r);a.b=pair.b;
                pair.c=0;anchors.add(a);
            }
        }
        fractions(gray,w);
        marks.removeIf(m->m.c==0);
        marks.sort(Comparator.comparingInt(Mark::cx));
    }
    private static boolean cross(byte[] mask,int w,int h){
        int[] span=new int[3];
        int[] mid=new int[3];
        for(int j=0;j<3;j++){
            int y=h*(j==0?13:j==1?30:68)/100,l=w,r=-1;
            for(int x=0;x<w;x++)if(mask[y*w+x]!=0){
                l=Math.min(x,l);r=x;
            }
            if(r<0)return false;
            span[j]=r-l;mid[j]=(l+r)/2;
        }
        return span[0]>.35*w&&span[2]>.52*w&&span[1]<.33*w
                &&Math.abs(mid[0]-mid[2])<w*.28&&Math.abs(mid[1]-w/2)<w*.23;
    }
    // Compact one-symbol fractions, including a numerator touching the bar.
    private void fractions(byte[] gray,int w){
        for(Mark bar:marks){
            if(bar.w()<unit*.55||bar.w()>unit*1.7||(bar.c!='-'&&bar.c!='?'))continue;
            boolean joined=bar.c=='?';
            if(joined){
                if(bar.h()>unit*1.2||bar.h()<unit*.4)continue;
                int base=0,stem=0;
                for(int x=bar.x;x<bar.r;x++){
                    boolean lo=false,hi=false;
                    for(int y=bar.y;y<bar.b;y++)if((gray[y*w+x]&255)<120){
                        if(y>=bar.b-bar.h()/4)lo=true;
                        else if(y<bar.cy())hi=true;
                    }
                    if(lo)base++;if(hi)stem++;
                }
                if(base<bar.w()*.8||stem>bar.w()*.34||stem<1)continue;
            }
            Mark top=null,bottom=null;
            for(Mark m:marks){
                if(m==bar||m.c==0||Math.abs(m.cx()-bar.cx())>bar.w()*.38||m.w()>bar.w()*1.2)continue;
                if(m.b<=bar.y+3&&bar.y-m.b<unit*.35&&m.c=='1')top=m;
                if(m.y>=bar.b-4&&m.y-bar.b<unit*.43&&m.h()<=unit*1.3)bottom=m;
            }
            if(bottom==null||(!joined&&top==null))continue;
            char d=bottom.c;
            if(d=='?'&&bottom.w()>.52*bottom.h()){
                int center=0;
                for(int y=bottom.y;y<bottom.cy();y++)
                    if((gray[y*w+bottom.cx()]&255)<120)center++;
                if(center==0)d='u';
            }
            if("uxyt02345".indexOf(d)<0)continue;
            if(!joined)top.c=0;
            bottom.c=0;bar.c=d;bar.fraction=true;bar.confidence=.75f;
            bar.y=bar.b-Math.max(3,unit/6);
        }
    }
    List<Mark> nearby(Mark a){
        List<Mark> row=new ArrayList<>();
        int em=Math.max(unit*9/10,Math.min(unit*3/2,(int)(a.w()*1.6)));
        for(Mark m:marks){
            double offset=(double)(m.cy()-a.cy())/em;
            if(offset<-1.24||offset>.63||m.h()>2.2*em||m.w()>2*em)continue;
            if(offset<-.88&&!Character.isDigit(m.c))continue;
            if(offset<-.55&&(m.h()>em*1.15||m.c=='-'||m.c=='='))continue;
            if(m.c=='-'&&(m.w()>em*1.25||m.cy()-a.cy()>em*.38))continue;
            row.add(m);
        }
        int l=row.indexOf(a),r=l;
        if(l<0)return Collections.emptyList();
        while(l>0&&r-l<14&&row.get(l).x-row.get(l-1).r<em*1.25)l--;
        while(r+1<row.size()&&r-l<23&&row.get(r+1).x-row.get(r).r<em*1.25)r++;
        return row.subList(l,r+1);
    }
    final List<int[]> boxes=new ArrayList<>();
    List<String> read(){
        boxes.clear();
        Set<String> out=new LinkedHashSet<>();
        for(Mark a:anchors){
            List<Mark> row=nearby(a);
            int k=row.indexOf(a);
            if(k<=0||k+1>=row.size())continue;
            String lhs=side(row,k,-1),rhs=side(row,k,1);
            if(lhs.isEmpty()||rhs.isEmpty())continue;
            String eq=lhs+"="+rhs;
            if(lhs.equals(rhs)||eq.length()>27||!lhs.matches(".*[xyuatfCe].*"))continue;
            // The vocabulary covers short assignments and low-degree polynomials.
            // Reject isolated digits from limits and unattached operators.
            if(eq.matches(".*(?:[a-zA-Z]\\d|\\d{2}|[+\\-]{2}|[+\\-]\\)|ln[+\\-]|√[+\\-]|\\^1|ln$|\\)\\().*"))continue;
            if(!lhs.matches("(?:ln)?[xyutaC]|[xyut]\\(.+\\)|d[xyut]|√[xyut]|[ef]\\^?[xyut]|[fF]\\([xyut]\\)")
                    &&!lhs.matches(".*[+\\-].*"))continue;
            if(rhs.matches(".*(?:[0-9]e$|^n|^0\\D|^1[a-z]|^-[0]|^e$|^t[a-z]$).*")&&!lhs.startsWith("e^"))continue;
            if(lhs.startsWith("-")||(lhs.length()>2&&lhs.endsWith("dx"))||rhs.contains("lnn"))continue;
            if(out.add(eq)){
                int x=a.x,y=a.y,r=a.r,b=a.b;
                for(Mark m:row){
                    x=Math.min(x,m.x);r=Math.max(r,m.r);y=Math.min(y,m.y);b=Math.max(b,m.b);
                }
                boxes.add(new int[]{x-unit/2,y-unit/2,r+unit/2,b+unit/2});
            }
            if(out.size()>=20)break;
        }
        return new ArrayList<>(out);
    }
    private String side(List<Mark> row,int k,int dir){
        Mark a=row.get(k);
        int em=Math.max(unit*9/10,Math.min(unit*3/2,(int)(a.w()*1.6)));
        List<Mark> part=new ArrayList<>();
        for(int i=k+dir;i>=0&&i<row.size();i+=dir){
            Mark m=row.get(i);
            if(m.c=='='||m.c=='?'||m.confidence<.46)break;
            if(m.c=='1'&&m.h()<.42*em&&dir<0&&Math.abs(m.cy()-a.cy())<.51*em)break;
            if(m.h()<em*.34&&m.c=='1'&&Math.abs(m.cy()-a.cy())<em*.35)break;
            if(m.c=='∫'||m.c=='B'||m.c=='b'||(m.c=='√'&&m.w()>em*1.6))return "";
            part.add(m);
        }
        if(dir<0)Collections.reverse(part);
        StringBuilder value=new StringBuilder();
        int depth=0;
        for(int i=0;i<part.size();i++){
            Mark m=part.get(i),prev=i==0?null:part.get(i-1),next=i+1==part.size()?null:part.get(i+1);
            char c=m.c;
            if(m.fraction){value.append("1/").append(c);continue;}
            boolean up=prev!=null&&m.cy()<prev.cy()-Math.max(9,prev.h()*.38)
                    &&m.cy()<a.cy()-em*.24&&m.h()<=prev.h()*1.05
                    &&(Character.isDigit(c)||"xytua".indexOf(c)>=0);
            if(c=='t'&&next!=null&&next.c=='('&&m.h()>m.w()*1.65)c='f';
            if(c=='t'&&prev!=null&&next!=null&&m.w()>.57*m.h()&&"(-+".indexOf(prev.c)<0
                    &&")-+".indexOf(next.c)<0&&!up&&next.cy()>=m.cy()-em*.32)c='+';
            if(m.c=='t'&&prev!=null&&next!=null&&prev.c=='t'&&next.c=='('&&m.w()>.7*m.h())c='4';
            if(c=='('){
                boolean closes=false;
                for(int j=i+1;j<part.size();j++)if(part.get(j).c==')')closes=true;
                if(!closes&&m.w()>.49*m.h())c='C';
                else depth++;
            }
            if(c==')'){
                if(depth==0)c='3';else depth--;
            }
            if(c=='1'&&next!=null&&next.c=='n')c='l';
            if(c=='L'){value.append("ln");continue;}
            if(up)value.append('^');
            value.append(c);
        }
        String s=value.toString();
        if(depth!=0||s.isEmpty()||s.matches(".*[+\\-√^]$")||s.startsWith("+")||s.startsWith("^")
                ||s.contains("()")||s.matches(".*[a-z][0-9]{2,}.*"))return "";
        return s;
    }
}
