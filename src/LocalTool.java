package ink.scan;

import static ink.scan.Lang.t;

/** Shared capability list for the library, camera, tools and reader.
 * Keep persisted action IDs stable. ID 2 is retired. */
enum LocalTool {
    TEXT(0,R.drawable.i_scan_text,true),
    MATH(1,R.drawable.i_sigma,false),
    MISTAKES(6,R.drawable.i_notebook_pen,true),
    BLANK(8,R.drawable.i_eraser,false),
    WORD(3,R.drawable.i_file_text,true),
    EXCEL(4,R.drawable.i_file_spreadsheet,true),
    RECEIPT(5,R.drawable.i_receipt_text,true),
    SUMMARY(7,R.drawable.i_list,true);

    final int id,icon;
    final boolean requiresOcr;

    LocalTool(int id,int icon,boolean requiresOcr){
        this.id=id;this.icon=icon;this.requiresOcr=requiresOcr;
    }

    String label(){
        switch(this){
            case TEXT:return t("提取文字","Read text");
            case MATH:return t("识别公式","Formulas");
            case WORD:return t("转 Word","Word");
            case EXCEL:return t("转 Excel","Excel");
            case RECEIPT:return t("发票识别","Invoices");
            case MISTAKES:return t("整理错题","Mistakes");
            case SUMMARY:return t("内容摘要","Summary");
            case BLANK:return t("去手写","Remove ink");
            default:throw new AssertionError(this);
        }
    }

    static LocalTool[] menu(boolean ocr){
        return ocr?values():new LocalTool[]{MATH,BLANK};
    }
    static LocalTool find(int id){
        for(LocalTool tool:values())if(tool.id==id)return tool;
        return null;
    }
    static boolean supported(int action,boolean ocr){
        if(action<0||action>=9)return true; // Not a recognition action.
        LocalTool tool=find(action);
        return tool!=null&&(ocr||!tool.requiresOcr);
    }
    static int[] exports(boolean ocr,boolean single){
        if(ocr)return single?new int[]{0,2,4,5,6,7}:new int[]{0,1,2,3,4,5,6,7};
        return single?new int[]{0,2,4,7}:new int[]{0,1,2,3,4,7};
    }
}
