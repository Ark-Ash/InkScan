package ink.scan;

final class Design {
    static final int TOUCH=48, PINE=0xff006451, MINT=0xff76efd0,
        NIGHT=0xff0e191a, PANEL=0xff19292b;
    final int bg,ink,sub,tile,line,accent,tint;
    Design(boolean dark){
        bg=dark?NIGHT:0xfff3f7f6;
        ink=dark?0xfff1fbf8:0xff102e2b;
        sub=dark?0xffb1c6c3:0xff496360;
        tile=dark?PANEL:0xffffffff;
        line=dark?0xff354849:0xffd9e5e2;
        accent=dark?MINT:PINE;
        tint=dark?0xff16443d:0xffdbf3eb;
    }
    static int sheetWidth(int width){
        int gutter=width>=600?32:width>=360?16:10;
        return Math.max(1,Math.min(520,width-2*gutter));
    }
    static boolean compactChoices(int width,float scale){
        return sheetWidth(width)<260||sheetWidth(width)<360&&scale>=1.45f;
    }
    static int sheetHeight(int height){
        return Math.max(1,Math.min(height-32,Math.round(height*.84f)));
    }
    static int danger(boolean dark){return dark?0xffffaaa5:0xffad2926;}
    static int columns(int width,float scale){
        return width<340&&scale>1.25f||scale>1.6f?2:width<360||scale>1.1f?3:4;
    }
}
