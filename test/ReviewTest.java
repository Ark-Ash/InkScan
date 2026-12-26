package ink.scan;

public final class ReviewTest {
    static void expect(boolean multi,boolean automatic,int retry,int replace,
                       boolean preview,int target,int index){
        Capture.Shot s=new Capture.Shot(multi,automatic,retry,replace,7);
        if(s.review!=preview||s.target!=target||s.index!=index)
            throw new AssertionError("incorrect preview or page number");
    }
    public static void main(String[] args){
        expect(false,false,-1,-1,true,-1,7);
        expect(false,true,-1,-1,true,-1,7);
        expect(true,false,-1,-1,true,-1,7);
        expect(true,true,-1,-1,false,-1,7);
        expect(true,false,6,-1,true,6,6);
        expect(false,false,-1,3,true,3,3);
        System.out.println("ReviewTest OK");
    }
}
