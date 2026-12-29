package ink.scan;
import static ink.scan.Lang.t;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Local recognition review, copy and export. */
final class Transcription {
    private static LinearLayout panel(Activity a) {
        int pad = Math.round(22 * a.getResources().getDisplayMetrics().density);
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(pad, pad / 2, pad, pad / 2);
        return panel;
    }

    private static void note(LinearLayout parent, String text, boolean heading) {
        TextView label = new TextView(parent.getContext());
        label.setText(text);
        label.setTextSize(14);
        if (heading) {
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setPadding(0, label.getLineHeight(), 0, 0);
        } else label.setAlpha(.8f);
        parent.addView(label);
    }

    private static void toast(Activity a, String message) {
        Toast.makeText(a.getApplicationContext(), message, Toast.LENGTH_LONG).show();
    }

    private static final int SAVE = 510;
    private static final String[] MIME = {"text/plain",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"};
    private static final String[] SUFFIX = {".txt", ".docx", ".xlsx"};
    private static String pending;

    static void editor(UI a, int task, String value,String method,File scan) {
        editor(a,task,value,method,scan,null,null);
    }
    static void editor(UI a,int task,String value,String method,File scan,android.graphics.Bitmap crop,String[] candidates){
        if(task==1){
            new FormulaEditor(a,value,scan,crop,candidates).open();
            return;
        }
        LinearLayout box = panel(a);
        if(method!=null)note(box,method,false);
        if(task==6&&scan!=null){
            Button inspect=new Button(a);
            inspect.setText(t("放大核对试卷","Check exam scan"));
            inspect.setOnClickListener(v->zoomPage(a,scan,inspect));
            box.addView(inspect);
        }
        if(task==4){
            value=Recognition.tableText(value);
            if(value.indexOf('\t')<0)note(box,t("未检测到多列，可在文字中点选分列位置。","One column detected. Tap in the text to add column breaks."),true);
        }
        note(box, task == 4 ? t("制表符分列，换行分行。请核对后保存。","Tabs separate columns. Line breaks separate rows. Review before saving.") : t("可直接编辑，请对照原图核对识别结果。","Edit the text and check it against the original."), false);
        EditText text = new EditText(a);
        text.setGravity(Gravity.TOP | Gravity.START);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        text.setTextSize(16);
        if(task==6){
            UI ui=a;text.setBackground(ui.round(ui.tint,14));ui.pad(text,14,12);text.setTextColor(ui.ink);
            text.setLineSpacing(ui.dp(5),1);
        }
        text.setMinLines(4);
        text.setMaxLines(14);
        text.setVerticalScrollBarEnabled(true);
        if(task==4){
            text.setHorizontallyScrolling(true);
            text.setTypeface(Typeface.MONOSPACE);
        }
        text.setText(value);
        box.addView(text,new LinearLayout.LayoutParams(-1,-2,1));
        if(task==4){
            Button column=new Button(a);
            column.setText(t("在光标处插入分列符","Insert column break"));
            column.setOnClickListener(v->{
                int start=text.getSelectionStart(),end=text.getSelectionEnd();
                if(start>=0&&end>=0)text.getText().replace(Math.min(start,end),Math.max(start,end),"\t");
                text.requestFocus();
            });
            box.addView(column);
        }
        if((task==3||task==4)&&!value.equals(Recognition.cleanFrames(value))){
            Button clean=new Button(a);
            String label=t("清理线框符号","Clean line fragments");
            clean.setText(label);
            clean.setOnClickListener(new View.OnClickListener(){
                String before,after;
                public void onClick(View view){
                    String now=text.getText().toString();
                    if(now.equals(after)){
                        text.setText(before);before=after=null;clean.setText(label);return;
                    }
                    String next=Recognition.cleanFrames(now);
                    if(now.equals(next)){
                        toast(a,t("内容已修改，未找到线框符号","Text changed. No line fragments found."));
                        clean.setText(label);return;
                    }
                    before=now;after=next;text.setText(next);
                    clean.setText(t("撤销清理","Undo cleanup"));
                }
            });
            box.addView(clean);
        }
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(LocalTool.find(task).label()).setView(box)
                .setNegativeButton(t("关闭","Close"), null).setNeutralButton(t("复制","Copy"), null).setPositiveButton(t("另存为","Save as"), null).show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            try {
                clipboard.setPrimaryClip(ClipData.newPlainText(LocalTool.find(task).label(), text.getText().toString()));
                toast(a, t("已复制","Copied"));
            } catch (RuntimeException e) { toast(a, t("复制失败，请尝试保存为文件","Could not copy. Try saving to a file.")); }
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if(text.getText().toString().trim().isEmpty()){text.setError(t("内容为空","Nothing to save"));return;}
            String[] choices = task == 4 ? new String[]{"Excel (.xlsx)", t("纯文本 (.txt)","Plain text (.txt)")}
                    : new String[]{"Word (.docx)", t("纯文本 (.txt)","Plain text (.txt)")};
            a.choose(t("选择文件格式","Save as"),choices,
                    new int[]{task==4?R.drawable.i_file_spreadsheet:R.drawable.i_file_text,R.drawable.i_list},which -> {
                int format = which == 1 ? 0 : (task == 4 ? 2 : 1);
                save(a,task,format,text.getText().toString());
            });
        });
    }

    static void zoomPage(UI a,File scan,View trigger){
        trigger.setEnabled(false);
        new Thread(()->{
            try{
                android.graphics.Bitmap image=Imaging.read(scan,2200);
                a.runOnUiThread(()->{
                    if(a.isFinishing()||a.isDestroyed()||!trigger.isAttachedToWindow()){
                        image.recycle();return;
                    }
                    trigger.setEnabled(true);
                    zoom(a,image,true);
                });
            }catch(IOException|RuntimeException|OutOfMemoryError error){
                a.runOnUiThread(()->{
                    if(!trigger.isAttachedToWindow())return;
                    trigger.setEnabled(true);
                    toast(a,t("无法打开扫描页","Cannot open scan"));
                });
            }
        },"ink-math-preview").start();
    }

    static void zoom(UI a,android.graphics.Bitmap image,boolean release){
        PageZoom zoom=new PageZoom(a);zoom.setBackgroundColor(UI.NIGHT);zoom.show(image);
        AlertDialog view=new AlertDialog.Builder(a).setView(zoom)
                .setPositiveButton(t("返回编辑","Back to editor"),null).create();
        view.setOnDismissListener(d->{zoom.show(null);if(release)image.recycle();});
        view.show();
        if(view.getWindow()!=null)view.getWindow().setLayout(-1,-1);
    }

    static void save(UI a,int task,int format,String body){
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(MIME[format]).putExtra(Intent.EXTRA_TITLE, LocalTool.find(task).label() + SUFFIX[format]);
        pending=body;
        try { a.startActivityForResult(intent, SAVE + format); }
        catch (RuntimeException e) { pending = null; toast(a, t("无法打开系统文件选择器","Could not open the system file picker")); }
    }

    static boolean result(Activity a, int request, int result, Intent data) {
        int format = request - SAVE;
        if (format < 0 || format >= MIME.length) return false;
        String body = pending;
        pending = null;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri uri = data.getData();
        if (body == null || !"content".equals(uri.getScheme())) {
            toast(a, t("保存未完成，请重新选择文件","Save incomplete. Choose the file again."));
            return true;
        }
        new Thread(() -> {
            try (OutputStream out = a.getContentResolver().openOutputStream(uri, "wt")) {
                if (format == 1) Office.word(out, body);
                else if (format == 2) Office.excel(out, body);
                else out.write(body.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                a.runOnUiThread(() -> toast(a, t("保存失败，请检查文档内容和保存位置","Could not save. Check the document and destination.")));
                return;
            }
            a.runOnUiThread(() -> toast(a, t("已保存 ","Saved ") + SUFFIX[format] + t(" 文件"," file")));
        }, "ink-export").start();
        return true;
    }
}
