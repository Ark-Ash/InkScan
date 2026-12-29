package ink.scan;

import java.util.*;

/** Find repeated answer headings near the left margin, ignoring sub-item numbers. */
final class ExamLayout {
    static final class Hit {
        int x,y,size,votes;
        boolean choice;
        float score;
        Hit(int x,int y,int s,boolean choice,float score){
            this.x=x;this.y=y;size=s;this.choice=choice;this.score=score;
        }
    }
    static int sum(int[] sat,int pitch,int x,int y,int w,int h){
        int i=y*pitch+x,j=i+pitch*h;
        return sat[j+w]-sat[j]-sat[i+w]+sat[i];
    }
    static List<Hit> detect(byte[] gray,int w,int h){
        List<Hit> peaks=new ArrayList<>();
        if(w<500||h<w||gray.length!=(long)w*h||gray.length>10500000)return peaks;
        int pitch=w/3+1;
        int[] sat=new int[pitch*(h+1)];
        for(int y=0;y<h;y++){
            int n=0;
            for(int x=1;x<pitch;x++){
                if((gray[y*w+x-1]&255)<120)n++;
                sat[(y+1)*pitch+x]=sat[y*pitch+x]+n;
            }
        }
        InkModels.Net net=InkModels.titles;
        float[] features=new float[128],hidden=new float[net.size],out=new float[3];
        for(int s=Math.max(2,(w+230)/460);s<=Math.max(3,(w+120)/245);s++){
            int step=Math.max(2,s-1);
            for(int y=0;y+8*s<h;y+=step)for(int x=0;x+16*s<pitch&&x+8*s<w/4;x+=step){
                int n=sum(sat,pitch,x,y,16*s,8*s);
                if(n<17*s*s||n>58*s*s)continue;
                int idx=0;
                for(int j=0;j<8;j++)for(int i=0;i<16;i++)
                    features[idx++]=(float)sum(sat,pitch,x+i*s,y+j*s,s,s)/(s*s);
                int label=net.apply(features,hidden,out);
                if(label==0||out[label]<.97)continue;
                int cx=x+8*s,cy=y+4*s;
                Hit peak=null;
                for(Hit p:peaks)if(Math.abs(p.x-cx)<s*5&&Math.abs(p.y-cy)<s*4){peak=p;break;}
                if(peak==null){
                    if(peaks.size()>250)return Collections.emptyList();
                    peak=new Hit(cx,cy,s,label==2,out[label]);peaks.add(peak);
                }
                peak.votes++;
                if(out[label]>peak.score){
                    peak.x=cx;peak.y=cy;peak.size=s;peak.choice=label==2;peak.score=out[label];
                }
            }
        }
        peaks.sort(Comparator.comparingInt(p->p.y));
        return peaks;
    }
    static int[] sections(byte[] gray,int w,int h){
        List<Hit> hits=detect(gray,w,h);
        List<Integer> starts=new ArrayList<>();
        int count=0;
        Hit first=null;
        for(Hit p:hits){
            if(p.choice||p.votes<8||p.x>w*.185)continue;
            if(!starts.isEmpty()&&p.y-starts.get(starts.size()-1)<w/20)continue;
            // Check the whitespace following an isolated, short title.
            int ink=0;
            for(int y=p.y-2*p.size;y<p.y+2*p.size;y++)
                for(int x=p.x+12*p.size;x<p.x+28*p.size;x++)
                    if((gray[y*w+x]&255)<120)ink++;
            if(ink>4*p.size*p.size)continue;
            if(first==null)first=p;
            count++;
            starts.add(p.y);
        }
        if(count<3)return new int[0];
        // Prefer a leading choice heading aligned with the answer column.
        // A displaced heading may share the year line and needs stronger evidence.
        Hit choice=null;
        for(Hit p:hits){
            if(!p.choice||p.y>first.y-w/20||p.votes<5)continue;
            int distance=Math.abs(p.x-first.x);
            if(distance>w/14&&p.votes<15)continue;
            if(choice==null||p.votes>choice.votes)choice=p;
        }
        if(choice!=null)starts.add(0,choice.y);
        if(starts.size()>24)return new int[0];
        int[] values=new int[starts.size()];
        for(int i=0;i<values.length;i++)values[i]=starts.get(i);
        return values;
    }

    static int[] boundaries(int[] centers,int w,int h){
        int[] cuts=new int[centers.length+1];
        for(int i=0;i<centers.length;i++)cuts[i]=Math.max(0,centers[i]-w/60);
        cuts[centers.length]=h;
        return cuts;
    }
    static String[] group(int[] cuts,List<String> lines,List<Integer> centers){
        String[] result=new String[cuts.length-1];
        Arrays.fill(result,"");
        for(int i=0;i<lines.size();i++){
            int y=centers.get(i);
            for(int j=0;j<result.length;j++)if(y>=cuts[j]&&y<cuts[j+1]){
                result[j]+=(result[j].isEmpty()?"":"\n")+lines.get(i);break;
            }
        }
        return result;
    }
}
