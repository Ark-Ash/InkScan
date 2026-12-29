package ink.scan;
import static ink.scan.Lang.t;
import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public class Main extends UI {
    final ArrayList<Book> library=new ArrayList<>();
    final ExecutorService thumbs=Executors.newFixedThreadPool(2);
    final android.util.LruCache<String,Bitmap> cache=new android.util.LruCache<String,Bitmap>(20*1024*1024){
        protected int sizeOf(String s,Bitmap b){return b.getByteCount();}
    };
    Book current,pending;
    private SignatureSheet signature;
    private void signatureMenu(){
        String[] choices={t("制作签名 · 去白底并保存 PNG","Create signature · Save as PNG"),
                t("给文档签名","Sign a document"),
                t("当前页去白底 · 保留全部图文","Remove paper · Keep all page content")};
        choose(t("电子签名","Signature"),current==null?Arrays.copyOf(choices,2):choices,new int[]{R.drawable.i_signature,R.drawable.i_pen_line,R.drawable.i_image},i->{
            if(i==1){route(23);return;}
            if(i==0){openSignature(null);return;}
            File source=page();
            Bitmap[] input=new Bitmap[1];
            work(t("正在读取当前页…","Reading page…"),()->input[0]=Imaging.read(source,2048),()->openSignature(input[0]));
        });
    }
    private void openSignature(Bitmap input){
        signature=new SignatureSheet(this,input,null);
        signature.setOnDismissListener(d->signature=null);signature.show();
    }
    int tab,at,screen,afterAction=-1,theme;
    boolean crop;
    String query="";
    ListView list;
    TextView pageNum;
    static String[] layout(){return new String[]{t("证件拼版","ID layout"),t("书籍分栏","Split book"),t("拼长图","Stack pages"),t("证件照","ID photo"),t("压缩文档","Compress"),t("重叠拼接","Stitch"),t("曲面展平","Flatten"),t("笔记重扫","Rescan")};}
    final int[] layoutIcons={R.drawable.i_credit_card,R.drawable.i_book_open,R.drawable.i_combine,R.drawable.i_scan_face,R.drawable.i_file_output,R.drawable.i_layers,R.drawable.i_book_open_text,R.drawable.i_notebook_pen};
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);theme=getPreferences(0).getInt("theme",0);
        File[] files=getCacheDir().listFiles();
        if(files!=null)for(File f:files){
            String name=f.getName();
            boolean draft=name.startsWith("scan-draft-")&&name.endsWith(".jpg");
            boolean png=name.startsWith("export-")&&name.endsWith(".png");
            if((name.endsWith(".pdf")||draft||png)&&System.currentTimeMillis()-f.lastModified()>86400000L)f.delete();
        }
        if(state!=null){
            tab=state.getInt("tab",0);query=state.getString("query","");
            exportId=state.getString("exportId");photoId=state.getString("photoId");saveOriginal=state.getBoolean("saveOriginal");
            afterAction=state.getInt("action",-1);at=state.getInt("index");crop=state.getBoolean("crop");
            if(state.containsKey("pending"))pending=new Book(new File(state.getString("pending")));
            if(state.containsKey("book")){Book b=new Book(new File(state.getString("book")));if(!b.ids.isEmpty()){show(b,at);return;}}
        }
        Book awaiting=pending;
        int action=afterAction;
        home();
        if(state!=null&&state.getBoolean("settings")){settings();return;}
        if(state!=null&&state.containsKey("chosen")){
            selection.restore(state.getStringArrayList("chosen"));
            setSelecting(true);
        }
        if(awaiting!=null){pending=awaiting;afterAction=action;}
    }
    protected void onDestroy(){if(signature!=null)signature.dismiss();thumbs.shutdownNow();super.onDestroy();}
    protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);b.putInt("action",afterAction);b.putInt("index",at);b.putBoolean("crop",crop);
        b.putBoolean("settings",screen==5);
        b.putInt("tab",tab);b.putString("query",query);
        if(screen==0&&selecting)b.putStringArrayList("chosen",selection.ids());
        b.putString("exportId",exportId);b.putString("photoId",photoId);b.putBoolean("saveOriginal",saveOriginal);
        if(current!=null)b.putString("book",current.dir.getPath());if(pending!=null)b.putString("pending",pending.dir.getPath());
    }
    boolean dark(){return theme==2||theme==0&&(getResources().getConfiguration().uiMode&48)==32;}
    void load(){
        library.clear();File[] files=getFilesDir().listFiles(f->f.isDirectory()&&new File(f,"meta").isFile());
        if(files==null)return;
        for(File f:files){Book b=new Book(f);if(!b.ids.isEmpty())library.add(b);}
        library.sort((a,b)->Long.compare(new File(b.dir,"meta").lastModified(),new File(a.dir,"meta").lastModified()));
    }
    void single(TextView t){t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);}
    void thumb(ImageView v,File file,int size){
        String key=file.getPath()+":"+file.lastModified()+":"+size;v.setTag(key);Bitmap hit=cache.get(key);v.setImageBitmap(hit);if(hit!=null)return;
        thumbs.execute(()->{if(!key.equals(v.getTag()))return;try{
            Bitmap b=Imaging.read(file,size);cache.put(key,b);runOnUiThread(()->{if(key.equals(v.getTag()))v.setImageBitmap(b);});
        }catch(Exception|OutOfMemoryError ignored){}});
    }
    TextView section(LinearLayout parent,String s){
        TextView v=txt(s,16,ink,true);pad(v,6,12);parent.addView(v,W,H);return v;
    }
    @Override void screen(boolean dark){
        // Release the previous document list and its cover thumbnails.
        selectButton=allButton=selectionCount=null;
        batchBar=quickBar=null;docAdapter=null;
        selection=null;selecting=false;
        super.screen(dark);
    }
    private static final int BATCH_PDF=18,FOLDER=19,BATCH_PHOTOS=112;
    private Selection selection;
    private boolean selecting;
    private TextView selectButton,allButton,selectionCount;
    private LinearLayout batchBar,quickBar;
    private Rows docAdapter;

    private void selectionBar(){
        LinearLayout bar=row(root,52);pad(bar,16,2);
        selectionCount=fill(bar,txt("",15,ink,true));
        selectionCount.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        selectButton=action("",accent,()->setSelecting(!selecting));
        allButton=txt("",15,accent,true);
        allButton.setGravity(Gravity.CENTER);
        for(TextView button:new TextView[]{selectButton,allButton}){
            pad(button,6,0);
            bar.addView(button,dp(Lang.english()?100:84),dp(48));
        }
        press(allButton,tint,16,()->{selection.toggleAll();setSelecting(true);});
        for(TextView v:new TextView[]{selectButton,allButton,selectionCount}){
            v.setMaxLines(1);
            v.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        boolean enabled=!selection.rows.isEmpty();
        bar.setVisibility(enabled?View.VISIBLE:View.GONE);
        for(TextView v:new TextView[]{selectButton,allButton}){
            v.setEnabled(enabled);v.setAlpha(enabled?1:.42f);
        }
    }
    private void setSelecting(boolean active){
        selecting=active&&!selection.rows.isEmpty();
        if(!selecting)selection.clear();
        int count=selection.size(),total=selection.rows.size();
        selectionCount.setText(selecting?t("已选 ","Selected ")+count+" / "+total:
                (getResources().getConfiguration().screenWidthDp>=360&&tab==0&&query.isEmpty()&&getPreferences(0).getInt("sort",0)==0?t("最近修改 · ","Recent · "):"")+total+t(" 份",total==1?" file":" files"));
        selectButton.setText(selecting?t("取消","Cancel"):t("选择文件","Select files"));
        allButton.setText(selection.all()?t("取消全选","Deselect all"):t("全选","Select all"));
        allButton.setSelected(selection.all());
        quickBar.setVisibility(selecting?View.GONE:View.VISIBLE);
        batchBar.setVisibility(selecting?View.VISIBLE:View.GONE);
        if(selecting){
            boolean removeStars=selection.allStarred();
            batchBar.removeAllViews();
            if(tab==2){
                fill(batchBar,tool(R.drawable.i_archive_restore,t("还原","Restore"),accent,()->changeSelected("trash",false)));
                fill(batchBar,tool(R.drawable.i_trash_2,t("永久删除","Delete forever"),dark()?0xffff9994:0xffb22222,()->confirmErase(selection.chosen())));
            }else{
                fill(batchBar,tool(R.drawable.i_images,t("存相册","Photos"),accent,this::batchPhotos));
                fill(batchBar,tool(R.drawable.i_file_output,t("导出 PDF","Export PDF"),accent,()->{
                    if(selection.size()==1){saveSelectedPdf();return;}
                    choose(t("导出 PDF","Export PDF"),new String[]{
                        t("分别导出 · 每份文档一个 PDF","Separate PDFs · One per document"),
                        t("合并为一个 PDF","Combine into one PDF")},new int[]{R.drawable.i_files,R.drawable.i_combine},k->{
                        if(k==1)saveSelectedPdf();
                        else startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),FOLDER);
                    });
                }));
                fill(batchBar,tool(R.drawable.i_star,removeStars?t("取消收藏","Unstar"):t("收藏","Star"),ink,()->changeSelected("star",!removeStars)));
                fill(batchBar,tool(R.drawable.i_trash_2,t("移到回收站","Move to trash"),ink,()->changeSelected("trash",true)));
            }
            for(int i=0;i<batchBar.getChildCount();i++)batchBar.getChildAt(i).setEnabled(count>0);
            batchBar.setAlpha(count>0?1:.42f);
        }
        if(docAdapter!=null)docAdapter.notifyDataSetChanged();
    }
    private void toggleDocument(Book book){
        selection.toggle(book);setSelecting(true);
    }
    private void changeSelected(String key,boolean value){
        ArrayList<Book> books=selection.chosen();
        if(books.isEmpty())return;
        Runnable apply=()->{
            int[] failed={0};
            work(t("正在更新文档…","Updating documents…"),()->{
                for(Book b:books){
                    try{
                        Book fresh=new Book(b.dir);
                        if(fresh.ids.isEmpty()||fresh.yes("trash")!=b.yes("trash")){failed[0]++;continue;}
                        fresh.meta.setProperty(key,value?"1":"");fresh.save();
                    }catch(IOException|SecurityException ex){failed[0]++;}
                }
            },()->{
                home();
                if(failed[0]>0)toast(t("未能更新的文档数为 ","Files not updated · ")+failed[0]);
            });
        };
        if(key.equals("trash")&&value){
            new AlertDialog.Builder(this).setTitle(t("移到回收站？","Move to trash?"))
                    .setMessage(t("已选 ","Selected ")+books.size()+t(" 份文档，之后可在回收站还原。"," files. You can restore them from Trash."))
                    .setNegativeButton(t("取消","Cancel"),null)
                    .setPositiveButton(t("移到回收站","Move to trash"),(d,k)->apply.run()).show();
        }else apply.run();
    }
    private void saveSelectedPdf(){
        if(selection.size()==0)return;
        String title=selection.size()==1?Gallery.title(selection.chosen().get(0).get("name")):t("合并扫描","Combined scans");
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf").putExtra(Intent.EXTRA_TITLE,title+".pdf"),BATCH_PDF);
    }
    private void writeSelectedPdf(Uri uri){
        if(!selecting||selection==null||selection.size()==0||tab==2){
            toast(t("请重新选择文档","Select the documents again"));return;
        }
        ArrayList<File> pages=selection.pages();
        work(t("正在生成 PDF…","Creating PDF…"),()->{
            try(OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new IOException(t("无法写入此位置","Cannot write to this location"));
                Imaging.pdf(pages,out);
            }
        },()->{setSelecting(false);toast(t("PDF 已保存","PDF saved"));});
    }
    private void sortHome(int order){
        ArrayList<String> selected=selecting?selection.ids():null;
        getPreferences(0).edit().putInt("sort",order).apply();
        home();
        if(selected!=null){selection.restore(selected);setSelecting(true);}
    }
    void home(){
        screen=0;current=null;pending=null;afterAction=-1;screen(dark());load();
        LinearLayout top=row(root,70);pad(top,getResources().getConfiguration().screenWidthDp<360?8:16,0);
        top.addView(pic(R.drawable.brand,0,35),dp(35),dp(35));gap(top,10);TextView brand=fill(top,txt(t("墨页","InkScan"),24,ink,true));
        brand.setMaxLines(1);
        brand.setAutoSizeTextTypeUniformWithConfiguration(16,24,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        TextView lang=action(t("EN","ZH"),accent,()->languageSettings(false));
        lang.setContentDescription(t("切换界面语言 · English","Change language"));
        lang.setMinWidth(dp(48));pad(lang,0,0);surface(lang,tile,16);top.addView(lang,H,dp(48));gap(top,4);
        top.addView(icon(R.drawable.i_search,ink,t("搜索","Search"),()->prompt(t("按标题或标签查找","Search titles or tags"),query,s->{query=s;home();})));
        boolean shortPage=getResources().getConfiguration().screenHeightDp<600;
        LinearLayout actions=row(root,shortPage?72:112);pad(actions,16,4);
        primary(actions,R.drawable.i_camera,t("拍摄扫描","Scan"),PINE,WHITE,()->capture(null));
        gap(actions,10);primary(actions,R.drawable.i_image_plus,t("导入文件","Import"),tint,accent,()->pick(null));
        gap(root,8);LinearLayout tabs=row(root,48);pad(tabs,16,0);
        String[] categories={t("全部","All"),t("收藏","Starred"),t("回收站","Trash")};
        for(int i=0;i<3;i++){int k=i;TextView t=action(categories[i],tab==i?accent:sub,()->{if(tab!=k){tab=k;home();}});
            pad(t,4,0);t.setMaxLines(1);t.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            if(tab==i){surface(t,tint,16);t.setSelected(true);}fill(tabs,t);}
        gap(tabs,8);
        tabs.addView(icon(R.drawable.i_list,ink,t("排序","Sort"),()->select(t("文档排序","Sort documents"),new String[]{t("最近修改","Recently edited"),t("按标题","Title"),t("页数从多到少","Most pages")},getPreferences(0).getInt("sort",0),this::sortHome)));
        if(!query.isEmpty()){TextView found=action(t("搜索  ","Search  ")+query+"   ×",accent,()->{query="";home();});single(found);root.addView(found,W,H);}
        selection=new Selection(library,tab,query);
        ArrayList<Book> rows=selection.rows;
        selectionBar();
        int order=getPreferences(0).getInt("sort",0);
        if(order==1){
            java.text.Collator collator=java.text.Collator.getInstance(Lang.locale());
            rows.sort((a,b)->collator.compare(a.get("name"),b.get("name")));
        }
        else if(order==2)rows.sort((a,b)->Integer.compare(b.ids.size(),a.ids.size()));
        if(rows.isEmpty()){
            LinearLayout empty=fill(root,box(false));empty.setGravity(17);if(!shortPage){empty.addView(new Paper(this),dp(158),dp(130));gap(empty,16);}
            empty.addView(txt(!query.isEmpty()?t("没有找到相关文档","No matches"):tab==2?t("回收站为空","Trash is empty"):tab==1?t("还没有收藏","No starred scans"):t("从第一页开始","Scan your first page"),21,ink,true));
            gap(empty,9);empty.addView(txt(!query.isEmpty()?t("点击上方搜索词清除筛选","Tap the search above to clear it"):tab==2?t("移到这里的文档可以随时还原","You can restore documents from here."):tab==1?t("轻点文档旁的星标，方便下次查找","Tap the star beside a document to find it here."):t("对准纸张后轻触快门，也可导入图片或 PDF","Tap the shutter to scan a page or import photos or a PDF."),14,sub,false));
            for(int j=0;j<empty.getChildCount();j++)if(empty.getChildAt(j) instanceof TextView){
                TextView t=(TextView)empty.getChildAt(j);t.setGravity(17);pad(t,14,0);
            }
            gap(empty,8);
        }else{
            ListView docs=fill(root,new ListView(this));docs.setDivider(null);docs.setPadding(dp(16),dp(5),dp(16),dp(14));docs.setClipToPadding(false);
            docAdapter=new Rows(rows.size()){
                public View getView(int i,View reuse,ViewGroup p){
                    Book b=rows.get(i);LinearLayout outer=box(false);LinearLayout row=row(outer,getResources().getConfiguration().fontScale>1.2?136:112);pad(row,12,10);
                    boolean checked=selecting&&selection.contains(b);
                    press(row,checked?tint:tile,18,()->{
                        if(selecting)toggleDocument(b);else if(tab==2)recycle(b);else show(b);
                    });
                    row.setSelected(checked);
                    row.setOnLongClickListener(v->{if(selecting)toggleDocument(b);else manage(b);return true;});
                    ImageView cover=new ImageView(Main.this);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    cover.setBackground(round(line,6));cover.setClipToOutline(true);row.addView(cover,dp(60),dp(80));thumb(cover,b.page(b.ids.get(0)),220);
                    gap(row,14);LinearLayout labels=fill(row,box(false));labels.setGravity(Gravity.CENTER_VERTICAL);
                    TextView name=txt(b.get("name"),16,ink,true);name.setMaxLines(2);name.setEllipsize(android.text.TextUtils.TruncateAt.END);labels.addView(name,W,H);
                    gap(labels,6);String tag=b.get("tag");TextView desc=txt(Lang.pages(b.ids.size())+"   ·   "+new SimpleDateFormat("MM/dd  HH:mm",Lang.locale()).format(new Date(new File(b.dir,"meta").lastModified()))+(tag.isEmpty()?"":"   ·   "+tag),13,sub,false);
                    single(desc);labels.addView(desc,W,H);
                    if(selecting){
                        CheckBox check=new CheckBox(Main.this);
                        check.setButtonTintList(android.content.res.ColorStateList.valueOf(checked?accent:sub));
                        check.setContentDescription(b.get("name"));check.setChecked(checked);
                        check.setOnClickListener(v->toggleDocument(b));
                        row.addView(check,dp(48),dp(48));
                    }else row.addView(icon(tab==2?R.drawable.i_archive_restore:R.drawable.i_star,b.yes("star")?(dark()?0xffffcf6b:0xff965b00):sub,tab==2?t("还原","Restore"):(b.yes("star")?t("取消收藏","Unstar"):t("收藏","Star"))+" "+b.get("name"),()->{if(tab==2)recycle(b);else change(b,"star",b.yes("star")?"":"1");}));
                    gap(outer,10);return outer;
                }
            };
            docs.setAdapter(docAdapter);
        }
        batchBar=row(root,78);batchBar.setBackgroundColor(tile);pad(batchBar,6,0);
        LinearLayout quick=quickBar=row(root,78);quick.setBackgroundColor(tile);pad(quick,6,0);
        LocalTool quickTool=Offline.available(this)?LocalTool.TEXT:LocalTool.MATH;
        fill(quick,tool(quickTool.icon,quickTool.label(),accent,()->route(quickTool.id)));
        fill(quick,tool(R.drawable.i_layout_grid,t("全部工具","All tools"),ink,this::tools));
        fill(quick,tool(R.drawable.i_settings_2,t("设置","Settings"),ink,this::settings));
        setSelecting(false);
    }
    void primary(LinearLayout row,int id,String s,int color,int fg,Runnable f){
        boolean scan=id==R.drawable.i_camera;
        android.content.res.Configuration cfg=getResources().getConfiguration();
        boolean compact=cfg.screenHeightDp<600;
        LinearLayout card=box(true);row.addView(card,new LinearLayout.LayoutParams(0,W,scan?1.52f:1f));
        card.setGravity(17);press(card,color,20,f);card.setContentDescription(s);
        boolean art=scan&&!compact&&cfg.screenWidthDp>=360&&cfg.fontScale<=1.15f;
        LinearLayout label=box(compact);label.setGravity(art?Gravity.START|Gravity.CENTER_VERTICAL:17);
        if(art)pad(label,16,0);
        fill(card,label);int iconSize=compact?22:28;
        label.addView(pic(id,fg,iconSize),dp(iconSize),dp(iconSize));gap(label,compact?4:8);
        TextView title=txt(s,18,fg,true);title.setMaxLines(1);
        title.setAutoSizeTextTypeUniformWithConfiguration(12,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        label.addView(title,H,dp(30));
        if(art)card.addView(new ScanArt(),dp(80),dp(88));
    }
    private final class ScanArt extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        ScanArt(){super(Main.this);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        protected void onDraw(Canvas c){
            c.scale(getWidth()/80f,getHeight()/88f);
            c.save();c.rotate(13,40,46);p.setColor(0x5576efd0);c.drawRoundRect(15,19,64,78,6,6,p);c.restore();
            c.save();c.rotate(-8,38,45);p.setColor(0xffd6faee);c.drawRoundRect(8,10,57,74,6,6,p);
            p.setColor(PINE);p.setStrokeWidth(3);p.setStrokeCap(Paint.Cap.ROUND);c.drawLine(18,24,33,24,p);
            p.setColor(0xff7fc9b6);for(int y=33;y<66;y+=7)c.drawLine(18,y,y==61?32:46,y,p);
            c.restore();p.setColor(0x66006451);c.drawRect(1,39,68,49,p);
            p.setColor(MINT);c.drawLine(2,44,68,44,p);
        }
    }
    // A ruled index card inside the four focus marks.
    class Paper extends View {
        Paper(Context c){super(c);}
        protected void onDraw(Canvas c){
            c.scale(getWidth()/178f,getHeight()/147f);Paint p=new Paint(3);
            c.save();c.rotate(-12,89,74);p.setColor(dark()?0xff244941:0xffc4e7db);c.drawRoundRect(41,18,129,133,9,9,p);c.restore();
            c.save();c.rotate(6,89,74);p.setColor(dark()?0xffe2f1eb:WHITE);c.drawRoundRect(50,14,137,128,9,9,p);
            p.setStrokeCap(Paint.Cap.ROUND);p.setColor(PINE);p.setStrokeWidth(5);c.drawLine(65,34,97,34,p);
            p.setStrokeWidth(3);for(int i=0;i<6;i++){p.setColor(0xff92b4ad);c.drawLine(65,50+i*12,i==5?96:121,50+i*12,p);}c.restore();
            p.setColor(accent);p.setStrokeWidth(3);for(int i=0;i<4;i++){c.save();c.translate(i%2==0?25:153,i<2?10:137);c.scale(i%2==0?1:-1,i<2?1:-1);c.drawLine(0,16,0,0,p);c.drawLine(0,0,16,0,p);c.restore();}
            p.setColor(0x483adaac);c.drawRect(26,65,153,79,p);p.setColor(0xff00a888);c.drawLine(19,79,159,79,p);
        }
    }
    abstract class Rows extends BaseAdapter{
        int count; Rows(int n){count=n;}public int getCount(){return count;}public Object getItem(int n){return n;}public long getItemId(int n){return n;}
    }
    void languageSettings(boolean ocr){
        String[] options=ocr?new String[]{t("中英文","Chinese & English"),t("仅英文","English only")}
                            :new String[]{t("简体中文","Simplified Chinese"),"English"};
        boolean active=ocr?Lang.englishOcr():Lang.english();
        select(ocr?t("本机识别语言","On-device OCR language"):t("界面语言","Language"),
            options,active?1:0,index->{
                if(active==(index==1))return;
                ((Ink)getApplication()).languages(ocr?Lang.english():index==1,ocr?index==1:Lang.englishOcr());
                if(screen==5)settings();else home();
                if(ocr)toast(t("本机识别语言 · ","OCR language · ")+Lang.ocrLabel());
            });
    }
    private void setting(LinearLayout list,int icon,String name,String value,Runnable open){
        LinearLayout line=box(true);pad(line,12,12);line.setMinimumHeight(dp(68));press(line,tile,16,open);gap(list,6);
        list.addView(line,W,H);ImageView mark=pic(icon,accent,22);mark.setBackground(round(tint,12));pad(mark,9,9);line.addView(mark,dp(40),dp(40));gap(line,12);
        LinearLayout labels=box(false);line.addView(labels,new LinearLayout.LayoutParams(0,H,1));
        labels.addView(txt(name,16,ink,false),W,H);
        if(!value.isEmpty())labels.addView(txt(value,13,sub,false),W,H);
        gap(line,6);line.addView(pic(R.drawable.i_chevron_right,sub,19),dp(19),dp(19));
    }
    void settings(){
        screen=5;screen(dark());
        bar(t("设置","Settings"),this::home);
        ScrollView scroll=fill(root,new ScrollView(this));
        LinearLayout list=box(false);pad(list,16,8);scroll.addView(list);
        String[] themes={t("跟随系统","System"),t("浅色","Light"),t("深色","Dark")};
        section(list,t("显示与语言","Display and language")).setTextColor(accent);
        setting(list,R.drawable.i_palette,t("外观","Theme"),themes[theme],()->
            ChoiceSheet.show(this,t("外观","Theme"),ChoiceSheet.items(themes,R.drawable.i_palette,
                R.drawable.i_sun,R.drawable.i_moon),theme,i->{
                theme=i;getPreferences(0).edit().putInt("theme",i).apply();settings();
            }));
        setting(list,R.drawable.i_languages,t("界面语言","App language"),t("简体中文","English"),()->languageSettings(false));
        section(list,t("识别与隐私","Recognition and privacy")).setTextColor(accent);
        if(Offline.available(this))setting(list,R.drawable.i_scan_text,t("本机识别语言","OCR language"),Lang.ocrLabel(),()->languageSettings(true));
        setting(list,R.drawable.i_shield_check,t("存储与隐私","Storage & privacy"),"",()->
            new AlertDialog.Builder(this).setTitle(t("存储与隐私","Storage & privacy")).setMessage(t("扫描、编辑和识别均在本机完成。仅点“检查更新”时联网查询 GitHub 版本，不上传文档。分享或导出前，请确认接收应用和保存位置。\n\n文档和原图保存在应用内，卸载前请导出重要资料。","Scanning, editing and recognition run on this device. Only a manual update check contacts GitHub. No documents are sent. Check the destination before sharing or exporting files.\n\nDocuments and originals are stored in the app. Export important files before uninstalling."))
                .setPositiveButton(t("知道了","OK"),null).show());
        gap(list,16);
        setting(list,R.drawable.i_file_text,t("关于墨页","About InkScan"),versionLabel(),this::about);
    }
    private String installedVersion(){
        try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){return "1.1.9-test";}
    }
    private String versionLabel(){
        return t("内测版 ","Test build ")+installedVersion()+"  ·  "+(Deep.available()?t("公式增强版","Formula"):Offline.available(this)?t("标准版","Standard"):t("精简版","Lite"));
    }
    private void browse(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException|SecurityException ex){toast(t("无法打开浏览器，可先复制地址","Copy the link to open it in a browser later"));}
    }
    private void address(LinearLayout list,String title,String url,String copy){
        gap(list,12);
        LinearLayout row=box(true);row.setBackground(round(bg,14));pad(row,6,4);list.addView(row,W,H);
        LinearLayout link=box(false);pad(link,8,6);press(link,0,10,()->browse(url));
        link.addView(txt(title,15,ink,true),W,H);
        TextView value=txt(url,13,accent,false);value.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        link.addView(value,W,H);
        row.addView(link,new LinearLayout.LayoutParams(0,H,1));
        row.addView(icon(R.drawable.i_copy,accent,copy,()->{
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(title,url));
            if(Build.VERSION.SDK_INT<33)toast(t("地址已复制","Link copied"));
        }));
    }
    private void checkUpdate(){
        String local=installedVersion();
        String[] latest={null};
        work(t("正在检查 GitHub 发布版本…","Checking GitHub releases…"),()->{
            try{latest[0]=Updates.check();}
            catch(IOException|RuntimeException e){throw new IOException(t("暂时无法检查更新。请稍后重试，或复制下载地址。","Could not check for updates. Retry later or copy the download link."));}
        },()->{
            boolean update=Updates.newer(latest[0],local);
            AlertDialog.Builder result=new AlertDialog.Builder(this)
                .setTitle(update?t("发现新版本","Update available"):t("暂无更新","No newer release"))
                .setMessage(t("本机版本  ","Installed  ")+local+t("\nGitHub 最新正式版  ","\nLatest GitHub release  ")+latest[0]);
            if(update)result.setPositiveButton(t("前往下载","View release"),(d,i)->browse(Updates.LATEST));
            result.setNegativeButton(t("关闭","Close"),null).show();
        });
    }
    void about(){
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=box(false);pad(list,20,10);scroll.addView(list);
        list.addView(txt(versionLabel(),15,ink,true),W,H);
        gap(list,12);
        TextView check=action(t("检查更新","Check for updates"),bg==NIGHT?NIGHT:WHITE,this::checkUpdate);
        surface(check,accent,14);list.addView(check,W,H);
        gap(list,8);
        list.addView(txt(t("仅在检查时连接 GitHub。地址可离线复制，点地址用浏览器打开。","Only checks GitHub on request. Copy links offline or tap to open in your browser."),13,sub,false),W,H);
        address(list,t("GitHub 主页","GitHub profile"),Updates.PROFILE,t("复制主页地址","Copy profile link"));
        address(list,t("安装包下载","Download APKs"),Updates.LATEST,t("复制下载地址","Copy download link"));
        gap(list,16);
        list.addView(txt(t("作者  ArkAsh\n扫描内核  墨页\n本机 OCR  ","Author  ArkAsh\nScanning engine  InkScan\nOn-device OCR  ")
            +(Offline.available(this)?"Tesseract · Apache 2.0":t("精简版未安装","Not included in Lite"))
            +t("\n图标  Lucide · ISC / MIT\n二维码  ZXing · Apache 2.0\n许可文件随应用一并提供。","\nIcons  Lucide · ISC / MIT\nQR codes  ZXing · Apache 2.0\nLicenses are included with the app."),13,sub,false),W,H);
        new AlertDialog.Builder(this).setTitle(t("关于墨页","About InkScan")).setView(scroll)
            .setPositiveButton(t("关闭","Close"),null).show();
    }

    void change(Book b,String k,String v){
        b.meta.setProperty(k,v);try{b.save();}catch(Exception e){toast(t("保存失败","Could not save"));}
        if(current==b&&!b.yes("trash"))show(b,at);else home();
    }
    void manage(Book b){
        if(b.yes("trash")){recycle(b);return;}
        choose(b.get("name"),new String[]{t("重命名","Rename"),t("编辑标签","Edit tag"),b.yes("star")?t("取消收藏","Unstar"):t("收藏","Starred"),
                t("导出图片或 PDF","Export photos or PDF"),t("移到回收站","Move to trash")},
                new int[]{R.drawable.i_pencil_line,R.drawable.i_tag,R.drawable.i_star,R.drawable.i_file_output,R.drawable.i_trash_2},i->{
            if(i<2){String k=i==0?"name":"tag";prompt(i==0?t("文档名称","Document name"):t("文档标签","Document tag"),b.get(k),s->{if(i==1||!s.isEmpty())change(b,k,s);});}
            else if(i==2)change(b,"star",b.yes("star")?"":"1");
            else if(i==3){if(current!=b)show(b);if(current==b)exportMenu(at);}
            else change(b,"trash","1");
        });
    }
    void recycle(Book b){
        choose(b.get("name"),new String[]{t("还原文档","Restore document"),t("永久删除","Delete forever")},new int[]{R.drawable.i_archive_restore,R.drawable.i_trash_2},i->{
            if(i==0)change(b,"trash","");else confirmErase(Collections.singletonList(b));
        });
    }
    private void confirmErase(List<Book> books){
        if(books.isEmpty()||tab!=2)return;
        int pages=0;
        for(Book b:books)pages+=b.ids.size();
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle(t("永久删除 ","Permanently delete ")+books.size()+t(" 份文档？"," documents?"))
            .setMessage(Lang.pages(pages)+t("及对应原图将从墨页中永久删除，无法撤销。已导出的照片和 PDF 不受影响。",
                    " and their originals will be removed from InkScan. This cannot be undone. Exported photos and PDFs are unaffected."))
            .setNegativeButton(t("取消","Cancel"),null)
            .setPositiveButton(t("永久删除","Delete forever"),(d,k)->{
                int[] failures={0};
                work(t("正在删除…","Deleting…"),()->{
                    for(Book b:books)if(!Batch.erase(getFilesDir(),b))failures[0]++;
                },()->{
                    cache.evictAll();home();
                    toast(failures[0]==0?t("已永久删除 ","Deleted ")+books.size()+t(" 份文档"," documents"):
                        t("未完整删除的文档数 ","Incomplete deletions · ")+failures[0]);
                });
            }).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(
            Design.danger(bg==NIGHT));
    }
    private void batchPhotos(){
        if(!selecting||tab==2||selection.size()==0)return;
        if(Build.VERSION.SDK_INT<29&&checkSelfPermission(WRITE)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{WRITE},BATCH_PHOTOS);return;
        }
        exportSelection(null);
    }
    private void exportSelection(Uri folder){
        if(!selecting||tab==2||selection.size()==0)return;
        boolean photos=folder==null;
        List<Book> books=selection.chosen();
        int total=photos?selection.pages().size():books.size();
        int[] saved={0};
        ArrayList<String> errors=new ArrayList<>();
        work((photos?t("正在保存照片 · ","Saving photos · "):t("正在分别导出 PDF · ","Exporting PDFs · "))+total,()->{
            Set<String> used=new HashSet<>();
            for(Book b:books){
                String name=Batch.unique(used,Gallery.title(b.get("name")));
                if(!photos){
                    try{Batch.pdf(getContentResolver(),folder,name,b);saved[0]++;}
                    catch(IOException|RuntimeException e){errors.add(name);}
                    continue;
                }
                for(int i=0;i<b.ids.size();i++){
                    try{
                        Gallery.save(getApplicationContext(),b.page(b.ids.get(i)),name+String.format(Locale.ROOT,"-%04d",i+1),false);
                        saved[0]++;
                    }catch(IOException|RuntimeException e){errors.add(name+" · "+(i+1));}
                }
            }
        },()->{
            String result=(photos?t("相册 InkScan · ","Photos · InkScan · "):"PDF · ")+saved[0]+" / "+total;
            if(errors.isEmpty()){setSelecting(false);toast(result);}
            else new AlertDialog.Builder(this).setTitle(result)
                .setMessage(t("以下项目保存失败，请检查空间和写入权限。已成功的项目无需重复保存。","Check storage and write access. Retry only the failed items below.")+"\n\n"+TextUtils.join("\n",errors))
                .setPositiveButton(t("知道了","OK"),null).show();
        });
    }
    void tools(){
        screen=2;screen(current!=null||dark());
        bar(t("工具","Tools"),this::onBackPressed);
        ScrollView scroll=fill(root,new ScrollView(this));LinearLayout grid=box(false);scroll.addView(grid);pad(grid,16,4);
        android.content.res.Configuration cfg=getResources().getConfiguration();
        int cols=Design.columns(cfg.screenWidthDp,cfg.fontScale),cell=Math.max(96,60+Math.round(34*cfg.fontScale));
        LinearLayout r=null;
        LinearLayout scanHeader=row(grid,58);pad(scanHeader,6,0);
        fill(scanHeader,txt(t("扫描与处理","Scan & edit"),16,ink,true));
        LinearLayout cropAction=box(true);pad(cropAction,14,0);press(cropAction,tint,18,()->route(32));
        cropAction.addView(pic(R.drawable.i_crop,accent,20),dp(20),dp(20));
        gap(cropAction,7);cropAction.addView(txt(t("裁剪","Crop"),15,accent,true));
        scanHeader.addView(cropAction,H,dp(48));
        int[] local={R.drawable.i_scan_line,R.drawable.i_image_plus,R.drawable.i_qr_code,R.drawable.i_signature,R.drawable.i_stamp,R.drawable.i_eraser,R.drawable.i_file_output,R.drawable.i_combine,R.drawable.i_wand_sparkles,R.drawable.i_eraser,R.drawable.i_layers,R.drawable.i_split};
        String[] labels={t("拍摄扫描","Scan"),t("导入文件","Import"),t("二维码","QR code"),t("电子签名","Signature"),t("加水印","Watermark"),t("去彩笔","No color"),t("转 PDF","PDF"),t("合并文档","Merge"),t("照片锐化","Sharpen"),t("局部擦除","Eraser"),t("批量增强","Enhance all"),t("拆分文档","Split file")};
        for(int i=0;i<local.length;i+=cols){r=row(grid,cell);for(int j=i;j<i+cols;j++){
            if(j>=local.length){fill(r,new Space(this));continue;}
            int k=j;
            tile(r,local[j],labels[j],()->{
                if(k==0)capture(current);else if(k==1)pick(current);
                else if(k==2)choose(t("二维码","QR code"),new String[]{t("生成二维码","Create QR code"),t("识别图片中的二维码","Read QR code from image")},new int[]{R.drawable.i_qr_code,R.drawable.i_scan},z->{if(z==0)Extras.qr(this);else route(16);});
                else if(k==3)signatureMenu();else route(20+k);
            });}}
        gap(grid,12);section(grid,t("识别与转换","Recognition & conversion"));
        boolean offline=Offline.available(this);
        String info=Deep.available()?t("支持整页识别，也可框选单条手写公式转为 LaTeX。","Read a page or select a handwritten formula for LaTeX."):
                offline?t("可去除手写笔迹、识别印刷体或按大题整理试卷。","Remove handwriting, read printed text or group questions."):
                t("可试读手写短公式，或在副本上去除手写笔迹。","Find short equations or erase answers on a copy.");
        TextView note=txt(info,13,sub,false);pad(note,6,6);grid.addView(note,W,H);
        LocalTool[] tasks=LocalTool.menu(offline);
        for(int i=0;i<tasks.length;i++){
            LocalTool tool=tasks[i];
            if(i%cols==0)r=row(grid,cell);
            tile(r,tool.icon,tool.label(),()->route(tool.id));
        }
        completeRow(r,tasks.length,cols);
        gap(grid,12);section(grid,t("排版与尺寸","Layout & size"));
        String[] formats=layout();
        for(int i=0;i<formats.length;i++){if(i%cols==0)r=row(grid,cell);int k=i;tile(r,layoutIcons[i],formats[i],()->route(k<6?10+k:11+k));}
        completeRow(r,formats.length,cols);
    }
    private void completeRow(LinearLayout r,int count,int cols){
        for(int i=count%cols;i>0&&i<cols;i++){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,W,1);
            lp.setMargins(dp(3),dp(3),dp(3),dp(3));r.addView(new Space(this),lp);
        }
    }
    void tile(LinearLayout r,int id,String s,Runnable f){
        LinearLayout t=fill(r,tool(id,s,ink,f));ImageView icon=(ImageView)t.getChildAt(0);icon.setColorFilter(accent);
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)t.getLayoutParams();lp.setMargins(dp(3),dp(3),dp(3),dp(3));
        surface(t,tile,16);icon.setLayoutParams(new LinearLayout.LayoutParams(dp(40),dp(40)));icon.setBackground(round(tint,12));pad(icon,8,8);
    }
    void route(int k){
        if(k>=0&&k<9&&!LocalTool.supported(k,Offline.available(this)))return;
        if(current!=null){if(screen==2)show(current,at);act(k);return;}
        chooseBook(k);
    }
    void chooseBook(int k){
        load();ArrayList<Book> books=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
        names.add(t("拍摄新文档","Scan a new document"));names.add(t("导入图片或 PDF","Import photos or a PDF"));
        for(Book b:library)if(!b.yes("trash")){books.add(b);names.add(b.get("name")+"  ·  "+Lang.pages(b.ids.size()));}
        int[] icons=new int[names.size()];
        Arrays.fill(icons,R.drawable.i_file_text);
        icons[0]=R.drawable.i_camera;icons[1]=R.drawable.i_image_plus;
        choose(t("选取文档","Choose a document"),names.toArray(new String[0]),icons,i->{
            if(i<2){if(i==0){afterAction=k;capture(null);}else pick(null,k);}
            else toolSource(books.get(i-2),k,0);
        });
    }
    private void toolSource(Book book,int k,int index){
        if(k>=0&&k<9&&!LocalTool.supported(k,Offline.available(this))){show(book,index);return;}
        boolean single=(k>=0&&k<9)||k==13||k==16||k==17||k==18||k==23||k==24||k==25||k==28||k==29||k==32;
        if(!single||book.ids.size()==1){show(book,index);act(k);return;}
        ListView pages=new ListView(this);
        pages.setAdapter(new Rows(book.ids.size()){
            public View getView(int i,View reuse,ViewGroup parent){
                LinearLayout row=box(true);pad(row,20,6);
                ImageView photo=new ImageView(Main.this);photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
                row.addView(photo,dp(66),dp(82));thumb(photo,book.page(book.ids.get(i)),240);
                TextView name=new TextView(Main.this);pad(name,16,0);name.setTextSize(16);
                name.setText(t("第 ","Page ")+(i+1)+t(" 页",""));row.addView(name);return row;
            }
        });
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t("选择要处理的页面","Choose a page")).setView(pages)
                .setNegativeButton(t("取消","Cancel"),null).show();
        pages.setOnItemClickListener((parent,v,i,id)->{dialog.dismiss();show(book,i);act(k);});
    }
    void act(int k){act(k,page());}
    void act(int k,File target){
        if(k<0)return;
        if(k<9)Offline.choose(this,target,k);
        else if(k>=10&&k<=15)Extras.layout(this,current,k-10);
        else if(k==16)Extras.decode(this,target);
        else if(k==17)flatten(target);
        else if(k==18)reprocess();
        else if(k==26)exportPdf(Gallery.ALL);
        else if(k==27)merge();
        else if(k==28)edit(6,0);
        else if(k==29)edit(0,6);
        else if(k==32)edit(0,1);
        else if(k==30)choose(t("批量处理全部页面 · 另存副本","Process all pages and save a copy"),Capture.names(),i->copyPages(0,current.ids.size(),i));
        else if(k==31)choose(t("拆分文档 · 保留原件","Split file · Keep original"),new String[]{
            t("按页码范围另存","Save a page range"),t("每页单独保存为文档","Create a document per page")},
            new int[]{R.drawable.i_layers,R.drawable.i_split},i->{
                if(i==0)splitRange();else splitEach();
            });
        else if(k==23||k==24||k==25)edit(k==25?5:0,k==23?3:k==24?5:0);
        else toast(t("无法打开此工具","Tool unavailable"));
    }
    void splitEach(){
        Book source=current;
        new AlertDialog.Builder(this).setTitle(t("每页另存一份？","Save each page separately?"))
            .setMessage(t("首页将新增 ","New documents in library · ")+source.ids.size()+t(" 份文档。",""))
            .setNegativeButton(t("取消","Cancel"),null)
            .setPositiveButton(t("拆分","Split"),(d,w)->work(t("正在拆分","Splitting…"),()->{
                int i=0;
                for(File f:source.pages()){
                    Book dest=Book.fresh(this);
                    dest.meta.setProperty("name",source.get("name")+String.format(Locale.ROOT," · %03d",++i));
                    dest.copyPage(f);
                }
            },()->{tab=0;query="";home();toast(t("已按页拆分","Pages saved separately"));})).show();
    }
    void splitRange(){
        prompt(t("另存页码范围（如 1-3）","Save page range as a copy (e.g. 1-3)"),(at+1)+"-"+(at+1),s->{
            try{
                String[] parts=s.split("-",-1);
                if(parts.length>2)throw new IllegalArgumentException();
                int from=Integer.parseInt(parts[0].trim()),to=Integer.parseInt(parts[parts.length-1].trim());
                if(from<1||to<from||to>current.ids.size())throw new IllegalArgumentException();
                copyPages(from-1,to,0);
            }catch(IllegalArgumentException ex){toast(t("请填写文档内的有效页码","Enter a valid page range"));}
        });

    }
    void flatten(File page){
        new AlertDialog.Builder(this).setTitle(t("展平当前页","Flatten this page")).setMessage(t("适用于横线清晰且有规律的笔记页。请先裁掉桌面和相邻页面，保留至少 7 条横线。识别成功后另存副本。","For notebooks with clear, evenly spaced lines. Crop out the desk and adjacent pages, keeping at least seven lines. A successful result is saved as a copy."))
            .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("开始展平","Flatten"),(d,k)->{
                Book out=Book.fresh(this);out.meta.setProperty("name",current.get("name")+t(" · 展平"," · Flattened"));
                work(t("正在分析纸张弯曲程度","Analyzing page curvature…"),()->{
                    Bitmap b=Imaging.read(page,3000);
                    int w=b.getWidth(),h=b.getHeight();
                    int[] data=new int[w*h];b.getPixels(data,0,w,0,0,w,h);b.recycle();
                    if(!Flatten.apply(data,w,h))throw new IOException(t("未检测到稳定的弯曲横线，已保留当前页面","No consistent curved lines found. Page unchanged."));
                    Bitmap corrected=Bitmap.createBitmap(data,w,h,Bitmap.Config.ARGB_8888);
                    try{out.add(corrected,null,0,page);}finally{corrected.recycle();}
                },()->show(out));
            }).show();
    }
    void reprocess(){
        final String id=current.ids.get(at);
        final Book source=current;
        final int[] modes={1,7,8,3};
        choose(t("从原图重新处理 · 另存副本","Reprocess original and save a copy"),new String[]{t("笔记净化 · 保留彩色标记","Clean notes · Preserve colored marks"),t("铅笔增强 · 加深浅色细线","Pencil · Darken faint strokes"),t("淡化透字 · 只建议用于深色字迹","Reduce bleed · Dark ink only"),t("去横线 · 请核对公式","Remove lines · Check formulas")},
                new int[]{R.drawable.i_wand_sparkles,R.drawable.i_pencil_line,R.drawable.i_layers,R.drawable.i_eraser},i->{
            new AlertDialog.Builder(this).setTitle(t("使用未编辑的原图？","Use the unedited original?")).setMessage(t("将重新检测边缘，不继承此前的遮挡、签名、水印和编辑。原文档不会被修改。","Edges will be detected again. The copy will exclude covers, signatures, watermarks and other edits. The current document will stay unchanged."))
                .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("生成副本","Make copy"),(d,k)->{
                    int mode=modes[i];Book out=Book.fresh(this);
                    out.meta.setProperty("name",source.get("name")+" · "+Capture.names()[mode]);
                    work(t("正在重新识别纸张与笔迹","Detecting paper and ink…"),()->{
                        File raw=source.original(id);Bitmap b=Imaging.readScan(raw);
                        try{out.addScan(b,Imaging.align(b,ScanPlan.automatic(Book.find(b),mode)),raw,-1);}finally{b.recycle();}
                    },()->show(out));
                }).show();
        });
    }
    void copyPages(int start,int end,int mode){
        Book dest=Book.fresh(this);
        dest.meta.setProperty("name",current.get("name")+" · "+(mode==0?t("第 ","Pages ")+(start+1)+"–"+end+t(" 页",""):Capture.names()[mode]));
        List<File> pages=current.pages().subList(start,end);
        work(t("正在生成副本","Creating copy…"),()->{
            for(File file:pages){
                if(mode==0){dest.copyPage(file);continue;}
                Bitmap b=Imaging.readScan(file);
                try{dest.add(b,null,mode,file);}finally{b.recycle();}
            }
        },()->show(dest));
    }
    void merge(){
        load();ArrayList<Book> others=new ArrayList<>();ArrayList<String> names=new ArrayList<>();
        for(Book b:library)if(!b.yes("trash")&&!b.dir.equals(current.dir)){others.add(b);names.add(b.get("name"));}
        names.add(t("导入图片或 PDF 到合并副本","Import photos or PDF into a merged copy"));
        names.add(t("拍摄新页到合并副本","Scan pages into a merged copy"));
        Book source=current;
        choose(t("选择合并到末尾的文档","Choose a document to append"),names.toArray(new String[0]),k->{
            if(k<others.size()){mergeBooks(source,others.get(k));return;}
            if(k==others.size())pick(null,27);
            else {afterAction=27;capture(null);}
        });
    }
    void mergeBooks(Book source,Book other){
        Book out=Book.fresh(this);out.meta.setProperty("name",source.get("name")+t(" · 合并"," · Merged"));
        work(t("正在合并文档","Merging documents…"),()->{
            for(Book book:new Book[]{source,other})for(File f:book.pages())out.copyPage(f);
        },()->show(out));
    }
    void capture(Book b){
        pending=b==null?Book.fresh(this):b;
        startActivityForResult(new Intent(this,Capture.class).putExtra("name",pending.get("name")).putExtra("dir",pending.dir.getPath()).putExtra("startCrop",afterAction==32).putExtra("multi",afterAction!=32).putExtra("action",afterAction==32?-1:afterAction).putExtra("mode",afterAction==32||afterAction==10||afterAction==13||afterAction==16?0:1),1);
    }
    void pick(Book b){pick(b,-1);}
    void pick(Book b,int action){
        ChoiceSheet.show(this,t("导入方式","How to import"),ChoiceSheet.imports(),-1,k->{
            afterAction=action;crop=k!=0;pending=b==null?Book.fresh(this):b;
            Intent in=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","application/pdf"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
            startActivityForResult(in,k==2?3:2);
        });
    }
    void retake(int index){
        pending=current;
        startActivityForResult(new Intent(this,Capture.class).putExtra("dir",pending.dir.getPath())
                .putExtra("multi",false).putExtra("replace",index),1);
    }
    void opened(Book b){
        int k=afterAction;afterAction=-1;pending=null;
        if(k==27&&current!=null&&!current.dir.equals(b.dir))mergeBooks(current,b);
        else if(k>=0)toolSource(b,k,0);
        else show(b,current==null?0:b.ids.size()-1);
    }
    protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);
        if(req==FOLDER){
            if(res==RESULT_OK&&data!=null&&data.getData()!=null)exportSelection(data.getData());
            return;
        }
        if(req==BATCH_PDF){
            if(res==RESULT_OK&&data!=null&&data.getData()!=null)writeSelectedPdf(data.getData());
            return;
        }
        if(signature!=null&&signature.result(req,res,data))return;
        if(Transcription.result(this,req,res,data))return;
        if(req==1&&pending!=null){
            Book b=new Book(pending.dir);
            if(res==RESULT_OK&&data!=null&&data.hasExtra("position")){
                pending=null;cache.evictAll();show(b,data.getIntExtra("position",0));return;
            }
            if(data!=null)afterAction=data.getIntExtra("action",afterAction);
            if(res==2&&!b.ids.isEmpty()){
                int action=afterAction;afterAction=-1;pending=null;
                show(b,b.ids.size()-1);pick(b,action);
            }
            else if(!b.ids.isEmpty()&&res==RESULT_OK)opened(b);
            else if(res==2){int action=afterAction;afterAction=-1;pending=null;pick(action==27?null:current,action);}
            else {pending=null;afterAction=-1;}return;
        }
        if(res!=RESULT_OK){if(req==2||req==3)pending=null;if(req==5||req==6||req==7)exportId=null;afterAction=-1;return;}
        if(req==4&&current!=null){cache.evictAll();show(current,at);return;}
        if(data==null)return;
        if((req==2||req==3)&&pending!=null){
            ArrayList<Uri> inputs=new ArrayList<>();ClipData clips=data.getClipData();
            if(clips!=null){for(int i=0;i<clips.getItemCount();i++)inputs.add(clips.getItemAt(i).getUri());}else if(data.getData()!=null)inputs.add(data.getData());
            Book dest=pending;int before=dest.ids.size();int[] errors={0};
            work(t("正在导入文档","Importing document…"),()->{for(Uri u:inputs)try{dest.ingest(this,u,req==3?1:0,crop);}catch(Exception ex){errors[0]++;android.util.Log.e("Ink","import",ex);}},()->{
                if(errors[0]>0)toast(errors[0]+t(" 个文件未能完整导入，请检查格式和密码"," file(s) could not be fully imported. Check formats and passwords."));
                if(dest.ids.size()>before)opened(dest);else{afterAction=-1;pending=null;}
            });
        }else if((req==5||req==6||req==7)&&current!=null&&data.getData()!=null){
            // The reader may scroll while the system file picker is open.
            String id=exportId;exportId=null;
            if(id==null||(id.isEmpty()?req==6:!current.ids.contains(id))){
                toast(t("找不到待导出的页面","Export page not found"));return;
            }
            List<File> sources=Gallery.sources(current,id.isEmpty()?Gallery.ALL:current.ids.indexOf(id),false);
            work(t("正在导出","Exporting…"),()->{try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
                if(out==null)throw new IOException(t("无法写入此位置","Cannot write to this location"));
                if(req==7)Offline.searchable(this,sources,out);
                else if(req==5)Imaging.pdf(sources,out);
                else Files.copy(sources.get(0).toPath(),out);
            }},()->toast(t("文件已保存","File saved")));
        }
    }
    File page(){return current.page(current.ids.get(at));}
    void edit(int mode,int panel){
        String id=current.ids.get(at);
        startActivityForResult(new Intent(this,Edit.class).putExtra("page",page().getPath()).putExtra("original",current.original(id).getPath()).putExtra("quad",current.quad(id)).putExtra("mode",mode).putExtra("panel",panel),4);
    }
    void show(Book b){show(b,0);}
    void show(Book b,int index){
        if(b.ids.isEmpty()){home();return;}
        screen=1;screen(true);current=b;at=Math.max(0,Math.min(index,b.ids.size()-1));
        LinearLayout top=bar(b.get("name"),this::home);
        top.getChildAt(1).setOnClickListener(v->manage(b));
        top.addView(icon(R.drawable.i_layout_grid,ink,t("页面管理","Pages"),this::organize));
        top.addView(icon(R.drawable.i_ellipsis,ink,t("文档菜单","Document menu"),()->manage(b)));
        list=fill(root,new ListView(this));list.setDivider(new android.graphics.drawable.ColorDrawable(bg));list.setDividerHeight(dp(6));
        list.setAdapter(new Rows(b.ids.size()){
            public View getView(int i,View reuse,ViewGroup parent){
                File f=b.page(b.ids.get(i));BitmapFactory.Options op=new BitmapFactory.Options();op.inJustDecodeBounds=true;BitmapFactory.decodeFile(f.getPath(),op);
                int width=parent.getWidth()>0?parent.getWidth():getResources().getDisplayMetrics().widthPixels;
                int h=(int)Math.min(12000,Math.max(100,1.0*width*op.outHeight/Math.max(1,op.outWidth)));
                ImageView v=reuse==null?new ImageView(Main.this):(ImageView)reuse;v.setBackgroundColor(WHITE);v.setScaleType(ImageView.ScaleType.FIT_CENTER);
                v.setLayoutParams(new AbsListView.LayoutParams(W,h));v.setContentDescription(t("第 ","Page ")+(i+1)+t(" 页",""));thumb(v,f,Math.min(2200,Math.max(width,h)));return v;
            }
        });
        list.setOnItemClickListener((parent,v,i,id)->{at=i;zoom(false);});
        list.setOnItemLongClickListener((parent,v,i,id)->{pageMenu(i,false);return true;});
        LinearLayout info=row(root,60);pad(info,12,6);pageNum=action("",MINT,this::organize);info.addView(pageNum);
        TextView l=txt(b.get("tag").isEmpty()?t("＋ 标签","+ Tag"):b.get("tag"),13,sub,false);single(l);l.setGravity(Gravity.CENTER);pad(l,4,0);
        press(l,0,14,()->prompt(t("文档标签","Document tag"),b.get("tag"),s->change(b,"tag",s)));fill(info,l);
        info.addView(action(t("原图","Original"),ink,()->zoom(true)));
        TextView export=action(t("导出","Export"),NIGHT,()->exportMenu(at));surface(export,MINT,16);info.addView(export);
        list.setSelection(at);pageNum.setText((at+1)+" / "+b.ids.size());
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int s){}
            public void onScroll(AbsListView v,int first,int n,int total){
                if(v!=list||n==0)return;int i=v.pointToPosition(v.getWidth()/2,v.getHeight()/2);
                at=i>=0?i:Math.min(first,total-1);pageNum.setText((at+1)+" / "+total);
            }
        });
        LinearLayout foot=row(root,77);pad(foot,6,0);foot.setBackgroundColor(tile);
        fill(foot,tool(R.drawable.i_plus,t("添加","Add"),ink,()->choose(t("添加页面","Add pages"),new String[]{t("继续拍摄","Scan more"),t("导入图片或 PDF","Import photos or a PDF"),t("合并其他文档","Merge another document")},
                new int[]{R.drawable.i_camera,R.drawable.i_image_plus,R.drawable.i_combine},i->{if(i==0)capture(b);else if(i==1)pick(b);else merge();})));
        fill(foot,tool(R.drawable.i_square_pen,t("编辑","Edit"),ink,()->edit(0,0)));
        fill(foot,tool(R.drawable.i_scan_text,t("识别","Recognize"),MINT,this::recognizePage));
        fill(foot,tool(R.drawable.i_share_2,t("分享","Share"),ink,this::share));
        fill(foot,tool(R.drawable.i_layout_grid,t("工具","Tools"),ink,this::tools));
    }
    private String scanDimensions(int index){
        try{
            int[] size=Imaging.jpegSize(current.page(current.ids.get(index)));
            return size[0]+" × "+size[1]+" px";
        }catch(IOException e){return "";}
    }
    void recognizePage(){
        File selected=page();
        LocalTool[] tasks=LocalTool.menu(Offline.available(this));
        ChoiceSheet.Item[] rows=new ChoiceSheet.Item[tasks.length];
        for(int i=0;i<tasks.length;i++)rows[i]=new ChoiceSheet.Item(tasks[i].icon,tasks[i].label());
        ChoiceSheet.show(this,t("识别第 ","Recognize page ")+(at+1)+t(" 页",""),rows,-1,i->act(tasks[i].id,selected));
    }
    private void exportMenu(int index){
        String[] options={t("保存当前页到相册","Save page to Photos"),t("保存全部页面到相册","Save all pages to Photos"),
                t("整份文档转 PDF","Entire document to PDF"),t("当前页转 PDF","Current page to PDF"),
                t("高清 JPG · 原尺寸","Full-size JPG"),t("当前页转 Word","Current page to Word"),
                t("当前页转 Excel","Current page to Excel"),t("生成压缩副本","Create compressed copy")};
        int[] choices=LocalTool.exports(Offline.available(this),current.ids.size()==1);
        int[] symbols={R.drawable.i_image,R.drawable.i_images,R.drawable.i_files,R.drawable.i_file_output,
                R.drawable.i_file_image,R.drawable.i_file_text,R.drawable.i_file_spreadsheet,R.drawable.i_minimize};
        String[] labels=new String[choices.length];
        int[] icons=new int[choices.length];
        for(int i=0;i<labels.length;i++){
            labels[i]=options[choices[i]];icons[i]=symbols[choices[i]];
        }
        choose(t("导出 · 第 ","Export · Page ")+(index+1)+t(" 页","")+"  ·  "+scanDimensions(index),labels,icons,i->{
            switch(choices[i]){
                case 0:savePhotos(index,false);break;
                case 1:savePhotos(Gallery.ALL,false);break;
                case 2:exportPdf(Gallery.ALL);break;
                case 3:exportPdf(index);break;
                case 4:saveFile(index,false,false);break;
                case 5:case 6:act(choices[i]-2,current.page(current.ids.get(index)));break;
                case 7:act(14);break;
            }
        });
    }
    private void pageMenu(int index,boolean original){
        String title=t("第 ","Page ")+(index+1)+t(" 页","");
        if(original){
            choose(title,new String[]{t("保存原图到相册","Save original to Photos"),t("保存扫描成片到相册","Save scan to Photos"),t("查看扫描成片","View scan")},
                new int[]{R.drawable.i_image,R.drawable.i_file_image,R.drawable.i_scan_eye},k->{
                if(k<2)savePhotos(index,k==0);else{at=index;zoom(false);}
            });
            return;
        }
        choose(title,new String[]{t("保存照片到相册","Save photo to Photos"),t("此页转 PDF","Save this page as PDF"),
                t("查看原图","View original"),t("更多导出选项","More export options")},
                new int[]{R.drawable.i_image,R.drawable.i_file_output,R.drawable.i_scan_eye,R.drawable.i_ellipsis},k->{
            if(k==0)savePhotos(index,false);
            else if(k==1)exportPdf(index);
            else if(k==2){at=index;zoom(true);}
            else exportMenu(index);
        });
    }
    private static final int PHOTO_PERMISSION=111;
    private static final String WRITE=android.Manifest.permission.WRITE_EXTERNAL_STORAGE;
    private String photoId,exportId;
    private boolean saveOriginal;

    private void savePhotos(int index,boolean original){
        if(current==null||busy)return;
        if(Build.VERSION.SDK_INT<29&&checkSelfPermission(WRITE)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            photoId=index==Gallery.ALL?"":current.ids.get(index);
            saveOriginal=original;
            requestPermissions(new String[]{WRITE},PHOTO_PERMISSION);
            return;
        }
        List<File> sources=Gallery.sources(current,index,original);
        String name=current.get("name");
        work(t("正在保存到相册…","Saving to Photos…"),()->{
            for(int i=0;i<sources.size();i++){
                int page=index==Gallery.ALL?i:index;
                try{
                    Gallery.save(getApplicationContext(),sources.get(i),Gallery.stem(name,page,original),original);
                }catch(IOException|RuntimeException e){
                    throw new IOException(t("已保存 ","Saved ")+i+" / "+sources.size()+t("，第 ",". Page ")+(page+1)
                            +t(" 页保存失败，请检查存储空间和权限"," failed. Check storage and permissions."),e);
                }
            }
        },()->toast(t("已保存 ","Saved ")+sources.size()+t(" 张到相册 · InkScan"," to Photos · InkScan")));
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==BATCH_PHOTOS){
            if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)batchPhotos();
            else toast(t("未获写入权限，已保留勾选","Storage permission denied. Selection kept."));
            return;
        }
        if(request!=PHOTO_PERMISSION||current==null||photoId==null)return;
        String id=photoId;photoId=null;
        if(results.length==0||results[0]!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            toast(t("未获相册写入权限，可用「另存为 JPG 文件」","Permission denied. Use Save page as JPG file."));
            return;
        }
        if(!id.isEmpty()&&!current.ids.contains(id)){toast(t("找不到该页","Page not found"));return;}
        savePhotos(id.isEmpty()?Gallery.ALL:current.ids.indexOf(id),saveOriginal);
    }
    private void exportPdf(int index){
        if(Offline.available(this))ChoiceSheet.show(this,t("PDF 类型","PDF type"),new ChoiceSheet.Item[]{
                new ChoiceSheet.Item(R.drawable.i_file_image,t("高清图像","High-quality images"),t("快速导出扫描页面","Export scans quickly")),
                new ChoiceSheet.Item(R.drawable.i_scan_search,t("可搜索 PDF","Searchable PDF"),Lang.ocrLabel())
            },-1,i->saveFile(index,true,i==1));
        else saveFile(index,true,false);
    }
    private void saveFile(int index,boolean pdf,boolean searchable){
        exportId=index==Gallery.ALL?"":current.ids.get(index);
        String name=(index==Gallery.ALL?Gallery.title(current.get("name")):Gallery.stem(current.get("name"),index,false))+(pdf?".pdf":".jpg");
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(pdf?"application/pdf":"image/jpeg").putExtra(Intent.EXTRA_TITLE,name),searchable?7:pdf?5:6);
    }
    void share(){
        File dest=new File(getCacheDir(),UUID.randomUUID()+".pdf");
        work(t("正在生成 PDF","Creating PDF…"),()->{try(FileOutputStream out=new FileOutputStream(dest)){Imaging.pdf(current.pages(),out);}},()->{
            Uri uri=new Uri.Builder().scheme("content").authority("ink.scan.files").appendPath(dest.getName()).appendQueryParameter("n",current.get("name").replaceAll("[^\\p{L}\\p{N}_ .-]","_")+".pdf").build();
            Intent send=new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("PDF",uri));startActivity(Intent.createChooser(send,t("分享 PDF","Share PDF")));
        });
    }
    void organize(){
        screen=3;screen(true);LinearLayout head=bar(t("页面管理","Pages"),this::onBackPressed);
        if(current.ids.contains(current.get("newId")))head.addView(action(t("撤销重拍","Undo retake"),MINT,()->new AlertDialog.Builder(this).setTitle(t("恢复重拍前的页面？","Restore the previous page?")).setMessage(t("本次补拍的图像及后续编辑将移除。","The retake and any later edits to it will be removed."))
            .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("恢复","Restore"),(d,n)->{
                try{current.undoReplacement();organize();}catch(IOException ex){toast(t("无法恢复页面","Could not restore the page"));}
            }).show()));
        ListView pages=fill(root,new ListView(this));pages.setDivider(null);pages.setAdapter(new Rows(current.ids.size()){
            public View getView(int i,View reuse,ViewGroup parent){
                boolean compact=getResources().getConfiguration().screenWidthDp<370;
                LinearLayout b=box(true);pad(b,compact?6:12,8);ImageView v=new ImageView(Main.this);b.addView(v,dp(compact?44:66),dp(compact?64:90));
                thumb(v,current.page(current.ids.get(i)),200);gap(b,compact?6:14);
                fill(b,txt(compact?String.valueOf(i+1):t("第 ","Page ")+(i+1)+t(" 页",""),16,i==at?MINT:ink,true));press(b,0,16,()->show(current,i));
                b.setOnLongClickListener(view->{pageMenu(i,false);return true;});
                if(i>0)b.addView(icon(R.drawable.i_arrow_up,sub,t("上移","Move up"),()->move(i,i-1)));
                if(i<count-1)b.addView(icon(R.drawable.i_arrow_down,sub,t("下移","Move down"),()->move(i,i+1)));
                b.addView(icon(R.drawable.i_camera,sub,t("重拍第 ","Retake page ")+(i+1)+t(" 页",""),()->new AlertDialog.Builder(Main.this)
                    .setTitle(t("重拍第 ","Retake page ")+(i+1)+t(" 页？","?")).setMessage(t("新页面保存后替换原位置。可在页面管理中点「撤销重拍」恢复上一次的页面。","Replaces the page in place. Use Undo retake in Pages to restore the most recent replacement."))
                    .setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("重拍","Retake"),(dlg,which)->retake(i)).show()));
                b.addView(icon(R.drawable.i_trash_2,sub,t("删除页","Delete page"),()->new AlertDialog.Builder(Main.this).setTitle(count==1?t("将文档移到回收站？","Move document to trash?"):t("永久删除第 ","Permanently delete page ")+(i+1)+t(" 页及原图？"," and its original?")).setNegativeButton(t("取消","Cancel"),null).setPositiveButton(t("确定","OK"),(d,k)->{
                    if(count==1){change(current,"trash","1");return;}
                    String id=current.ids.remove(i);
                    try{current.save();current.page(id).delete();current.original(id).delete();if(id.equals(current.get("newId")))current.forgetReplacement();}catch(Exception e){current.ids.add(i,id);toast(t("删除失败","Could not delete"));}
                    at=Math.min(at,current.ids.size()-1);organize();
                }).show()));return b;
            }
        });pages.setSelection(Math.max(0,at-2));
        LinearLayout r=row(root,62);fill(r,action(t("导出","Export"),MINT,()->exportMenu(at)));fill(r,action(t("返回阅读","Back to reader"),ink,this::onBackPressed));
    }
    void move(int i,int j){Collections.swap(current.ids,i,j);try{current.save();at=j;}catch(Exception e){Collections.swap(current.ids,i,j);toast(t("保存失败","Could not save"));}organize();}
    void zoom(boolean original){
        screen=4;screen(true);LinearLayout bar=bar((original?t("原图","Original"):t("高清预览","HD preview"))+"  ·  "+(at+1)+" / "+current.ids.size(),this::onBackPressed);
        bar.addView(action(original?t("看成片","View scan"):t("看原图","Original"),MINT,()->zoom(!original)));
        int index=at;
        File f=Gallery.sources(current,index,original).get(0);
        PageZoom v=fill(root,new PageZoom(this));
        v.boundary=!original;
        if(!original){
            TextView dimensions=txt("JPG  ·  "+scanDimensions(index),13,sub,false);
            dimensions.setGravity(Gravity.CENTER);root.addView(dimensions,W,dp(26));
        }
        v.setOnLongClickListener(view->{pageMenu(index,original);return true;});
        work(t("加载高清图","Load full image"),()->v.image=Imaging.read(f,Math.max(3400,Imaging.scanLimit())),v::invalidate);
        LinearLayout footer=row(root,60);if(at>0)footer.addView(action(t("上一页","Previous"),ink,()->{at--;zoom(original);}));
        TextView save=fill(footer,action(original?t("保存原图","Save original"):t("保存照片","Save photo"),MINT,()->savePhotos(index,original)));
        pad(save,2,0);save.setMaxLines(1);save.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        if(!original)footer.addView(icon(R.drawable.i_file_output,MINT,t("导出此页","Export this page"),()->exportMenu(index)));
        if(at+1<current.ids.size())footer.addView(action(t("下一页","Next"),ink,()->{at++;zoom(original);}));
    }
    @Override public void onBackPressed(){
        if(screen==0&&selecting){setSelecting(false);return;}
        if(screen==0){if(tab!=0||!query.isEmpty()){tab=0;query="";home();}else finish();}
        else if(screen==1||current==null)home();else show(current,at);
    }
}
