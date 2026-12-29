package ink.scan;

import java.util.*;
import java.util.regex.*;

/** Layout and extractive operations on OCR results. No generated or guessed values. */
final class Recognition {
    static final class Word {
        final String text;
        final int x,right,y,h;
        Word(String text,int x,int top,int right,int bottom){
            this.text=text;this.x=x;this.right=right;y=(top+bottom)/2;h=Math.max(1,bottom-top);
        }
    }
    // Reading order from OCR may be column-major. Rebuild rows by their
    // baselines, then align widely separated blocks to common column starts.
    static String table(List<Word> words){
        if(words.isEmpty())return "";
        words.sort(Comparator.comparingInt(w->w.y));
        int[] sizes=new int[words.size()];
        for(int i=0;i<sizes.length;i++)sizes[i]=words.get(i).h;
        Arrays.sort(sizes);
        int h=sizes[sizes.length/2];
        List<List<Word>> rows=new ArrayList<>();
        // A tall first glyph should not split the rest of a sloping row.
        List<Word> row=null;
        for(Word w:words){
            if(row==null || w.y-row.get(row.size()/2).y>h*.65 || w.y-row.get(0).y>h){
                row=new ArrayList<>();rows.add(row);
            }
            row.add(w);
        }
        TreeSet<Integer> columns=new TreeSet<>();
        for(List<Word> line:rows){
            line.sort(Comparator.comparingInt(w->w.x));
            int end=-100000;
            for(Word w:line){
                if(w.x-end>h*1.25){
                    Integer near=columns.ceiling(w.x-2*h);
                    if(near==null||near>w.x+2*h)columns.add(w.x);
                }
                end=w.right;
            }
        }
        List<Integer> starts=new ArrayList<>(columns);
        StringBuilder result=new StringBuilder();
        for(List<Word> line:rows){
            if(result.length()>0)result.append('\n');
            int col=0,end=-100000;
            for(Word w:line){
                if(w.x-end>h*1.25){
                    int next=col;
                    while(next+1<starts.size() && (long)starts.get(next)+starts.get(next+1)<2L*w.x)next++;
                    if(end>=0)next=Math.max(col+1,next);
                    while(col<next){result.append('\t');col++;}
                }else if(end>=0&&w.x-end>h*.08)result.append(' ');
                result.append(w.text);end=w.right;
            }
        }
        return result.toString();
    }

    // Standalone line fragments only. Keep an empty cell between two real
    // values, so cleanup never shifts a later cell into the wrong column.
    static String cleanFrames(String body){
        Pattern box=Pattern.compile("(?<!\\S)[|│][_=\\-─━]{1,32}[|│](?!\\S)");
        String[] lines=body.split("\\n",-1);
        for(int i=0;i<lines.length;i++){
            String[] cells=lines[i].split("\\t",-1);
            int keep=cells.length;
            for(int c=0;c<cells.length;c++){
                String cleaned=box.matcher(cells[c]).replaceAll("");
                if(cleaned.equals(cells[c]))continue;
                cells[c]=cleaned.trim();
                if(c==cells.length-1&&cells[c].isEmpty()&&c>0)keep--;
            }
            if(keep<cells.length)cells=Arrays.copyOf(cells,keep);
            lines[i]=String.join("\t",cells);
        }
        return String.join("\n",lines);
    }

    static String tableText(String s){
        s=s.replace("\r\n","\n").replace('\r','\n').replaceFirst("(?i)^\\s*```(?:tsv|text|csv|markdown)? *\\n","")
                .replaceFirst("\\n```\\s*$","");
        if(s.indexOf('\t')>=0)return s;
        if(s.contains("\\t"))return s.replace("\\t","\t");
        if(!s.matches("(?s).*\\n\\s*\\|?\\s*:?-{3,}:?\\s*\\|.*"))return s;
        List<String> rows=new ArrayList<>();
        for(String line:s.split("\n")){
            line=line.trim().replaceAll("^\\||\\|$","").trim();
            if(line.matches("[| :\\-]+"))continue;
            rows.add(line.replaceAll(" *\\| *","\t"));
        }
        return String.join("\n",rows);
    }
    private static String matching(String text,Pattern p){
        List<String> lines=new ArrayList<>();
        for(String line:text.split("\\r?\\n")){
            if(p.matcher(line.replaceAll("\\s+","")).find())lines.add(line.trim());
        }
        return String.join("\n",lines);
    }
    static String math(String s){
        return matching(s,Pattern.compile("[=＝≠≈≤≥∫∬∮√∑∏π∞±÷×∂∇→↦]|[ΓΔΦΨΩ]\\(|[a-zA-Z0-9)][·⋅−][a-zA-Z0-9(Γ]|[a-zA-Z0-9)]![=+\\-*/]|[a-zA-Z0-9][+^*/][a-zA-Z0-9(]|(?:sin|cos|tan|log|lim|ln|exp|sqrt)\\("));
    }
    static String invoice(String s){
        return matching(s,Pattern.compile("(?i)(?:\u53d1\u7968|\u4ee3\u7801|\u53f7\u7801|\u7a0e|\u5408\u8ba1|\u603b\u8ba1|\u91d1\u989d|\u65e5\u671f|\u8d2d\u4e70|\u9500\u552e|\u5355\u4ef7|\u540d\u79f0|invoice|receipt|vat|tax|amount|total|date|price|buyer|seller|[¥￥$]|\\d+\\.\\d{2}\\b|\\d{4}[-/]\\d{1,2}[-/]\\d{1,2})"));
    }
    static String[] questions(String text){
        // Prefer section headings over repeated sub-question numbering.
        Matcher headings=Pattern.compile("(?m)^[ \\t]*[\u4e00\u4e8c\u4e09\u56db\u4e94\u516d\u4e03\u516b\u4e5d\u5341]{1,3}[、．.](?![0-9])").matcher(text);
        boolean sections=headings.find()&&headings.find();
        Matcher m=sections?headings.reset():Pattern.compile("(?m)^[ \\t]*(?:[0-9]{1,3}[.、)）．](?![0-9])|[（(][0-9]{1,3}[）)]|Q\\d+\\b)").matcher(text);
        int start=-1;
        List<String> list=new ArrayList<>();
        while(m.find()){
            if(start>=0)list.add(text.substring(start,m.start()).trim());
            start=m.start();
        }
        if(start>=0)list.add(text.substring(start).trim());
        if(list.isEmpty())for(String line:text.split("\\n+"))if(!line.trim().isEmpty())list.add(line.trim());
        return list.toArray(new String[0]);
    }
    // Rank source sentences by shared keywords, retaining their original order.
    static String summary(String text){
        List<String> lines=new ArrayList<>();
        List<Set<String>> keys=new ArrayList<>();
        Map<String,Integer> counts=new HashMap<>();
        Pattern words=Pattern.compile("[a-z0-9]{3,}|(?=(\\p{IsHan}{2}))");
        for(String line:text.split("(?<=[。！？!?])\\s*|(?<=\\.)\\s+|\\n+")){
            if(line.trim().isEmpty())continue;
            lines.add(line.trim());
            Set<String> set=new HashSet<>();
            Matcher m=words.matcher(line.replaceAll("\\s+(?=\\p{IsHan})","").toLowerCase(Locale.ROOT));
            while(m.find())set.add(m.group(1)==null?m.group():m.group(1));
            for(String key:set)counts.put(key,counts.getOrDefault(key,0)+1);
            keys.add(set);
        }
        List<Integer> order=new ArrayList<>();
        double[] score=new double[lines.size()];
        for(int i=0;i<score.length;i++){
            order.add(i);
            for(String k:keys.get(i))score[i]+=counts.get(k);
            score[i]/=Math.sqrt(Math.max(1,keys.get(i).size()));
        }
        order.sort((i,j)->Double.compare(score[j],score[i]));
        order=order.subList(0,Math.min(5,(lines.size()+2)/3));
        Collections.sort(order);
        List<String> result=new ArrayList<>();
        for(int i:order)result.add(lines.get(i));
        return String.join("\n",result);
    }
}
