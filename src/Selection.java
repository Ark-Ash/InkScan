package ink.scan;

import java.util.*;

/** A selection is scoped to exactly one filtered home list. */
final class Selection {
    final ArrayList<Book> rows=new ArrayList<>();
    private final HashSet<String> selected=new HashSet<>();

    Selection(List<Book> library,int tab,String query){
        String match=query.toLowerCase(Locale.ROOT);
        for(Book b:library){
            if((tab==2)!=b.yes("trash")||tab==1&&!b.yes("star"))continue;
            String text=b.get("name")+" "+b.get("tag");
            if(text.toLowerCase(Locale.ROOT).contains(match))rows.add(b);
        }
    }

    int size(){return selected.size();}
    boolean all(){return size()>0&&size()==rows.size();}
    boolean contains(Book b){return selected.contains(b.dir.getName());}
    void clear(){selected.clear();}
    void toggle(Book b){
        String id=b.dir.getName();
        if(!selected.remove(id)&&rows.contains(b))selected.add(id);
    }
    void toggleAll(){
        if(all())clear();
        else for(Book b:rows)selected.add(b.dir.getName());
    }
    ArrayList<Book> chosen(){
        ArrayList<Book> out=new ArrayList<>();
        for(Book b:rows)if(contains(b))out.add(b);
        return out;
    }
    boolean allStarred(){
        if(size()==0)return false;
        for(Book b:rows)if(contains(b)&&!b.yes("star"))return false;
        return true;
    }
    ArrayList<java.io.File> pages(){
        ArrayList<java.io.File> out=new ArrayList<>();
        for(Book b:rows)if(contains(b))out.addAll(b.pages());
        return out;
    }
    ArrayList<String> ids(){
        ArrayList<String> out=new ArrayList<>();
        for(Book b:rows)if(contains(b))out.add(b.dir.getName());
        return out;
    }
    void restore(List<String> ids){
        Set<String> saved=new HashSet<>(ids);
        clear();
        for(Book b:rows)if(saved.contains(b.dir.getName()))selected.add(b.dir.getName());
    }
}
