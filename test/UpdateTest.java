package ink.scan;
public class UpdateTest {
    static void check(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        String prefix="https://github.com/Ark-Ash/InkScan/releases/tag/";
        check(Updates.PROFILE.equals("https://github.com/Ark-Ash"));
        check(Updates.LATEST.equals(Updates.PROFILE+"/InkScan/releases/latest"));
        check(Updates.release(302,prefix+"v1.2").equals("1.2"));
        check(Updates.newer("1.10.0","1.9.9"));
        check(!Updates.newer("1.1","1.1.8-test"));
        check(Updates.newer("1.1.8","1.1.8-test"));
        check(!Updates.newer("1.1","1.1.0"));
        for(String s:new String[]{null,"https://example.org/releases/tag/v2.2",prefix+"v2.2-x",prefix+"v1.a",prefix+"1.1/other",prefix+"v999999999999.1"}){
            try{Updates.release(302,s);throw new AssertionError(s);}catch(java.io.IOException expected){}
        }
        try{Updates.release(429,prefix+"v2.0");throw new AssertionError();}catch(java.io.IOException expected){}
        System.out.println("UpdateTest OK");
    }
}
