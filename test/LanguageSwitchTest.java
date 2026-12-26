package ink.scan;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class LanguageSwitchTest {
    private static final Pattern HAN=Pattern.compile("[一-鿿]");
    public static void main(String[] args)throws Exception{
        if(Capture.actionNames().length!=Capture.ACTIONS.length)throw new AssertionError("tool labels");
        java.util.Set<Integer> actions=new java.util.HashSet<>();
        for(int id:Capture.ACTIONS)if(!actions.add(id))throw new AssertionError("duplicate camera action");
        if(!actions.containsAll(java.util.Arrays.asList(-1,23,3,5,8)))throw new AssertionError("missing camera tool");
        for(boolean english:new boolean[]{false,true,false,true}){
            Lang.configure(english,false);
            for(String[] group:new String[][]{Capture.names(),Capture.actionNames(),Main.ai(),Main.layout(),Extras.names(),Cloud.titles(),Cloud.tasks()}){
                for(String value:group){
                    if(value.isEmpty()||HAN.matcher(value).find()==english) throw new AssertionError(value);
                }
            }
            if(english && !Cloud.tasks()[2].contains("into English"))throw new AssertionError();
        }
        try(Stream<Path> files=Files.list(new java.io.File("src").toPath())){
            for(Path p:(Iterable<Path>)files.filter(f->f.toString().endsWith(".java"))::iterator){
                String code=new String(Files.readAllBytes(p),java.nio.charset.StandardCharsets.UTF_8);
                String rest=code.replaceAll("t\\(\"(?:[^\"\\\\]|\\\\.)*\"\\s*,", "");
                if(HAN.matcher(rest).find())throw new AssertionError("Unlocalized label in "+p);
            }
        }
        System.out.println("LanguageSwitchTest OK");
    }
}
