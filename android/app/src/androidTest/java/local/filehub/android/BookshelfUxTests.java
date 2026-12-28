package local.filehub.android;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import androidx.recyclerview.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.zip.*;

/** Generated artwork and actual shelf/reader gestures; no personal library is accessed. */
final class BookshelfUxTests {
    final Instrumentation ins;final FilnioExtendedTests h;
    final File root=new File("/sdcard/Download/FILNIO-bookshelf-UX/わたしの本棚");
    File moon,series,pdf,epub,cbz;
    BookshelfUxTests(Instrumentation ins){this.ins=ins;h=new FilnioExtendedTests(ins);}
    void until(Callable<Boolean> action,String message)throws Exception{long end=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<end){if(action.call())return;Thread.sleep(50);}throw new Exception(message);}
    boolean click(AccessibilityNodeInfo node,String text){
        if(node==null)return false;
        if(node.isVisibleToUser()&&(text.equals(String.valueOf(node.getText()))||text.equals(String.valueOf(node.getContentDescription())))){
            AccessibilityNodeInfo current=node;while(current!=null){if(current.isClickable()&&current.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;current=current.getParent();}
        }
        for(int i=0;i<node.getChildCount();i++)if(click(node.getChild(i),text))return true;return false;
    }
    void click(String text)throws Exception{until(()->click(ins.getUiAutomation().getRootInActiveWindow(),text),"action missing: "+text);}
    void tile(String name)throws Exception{
        for(int i=0;i<12;i++){
            if(click(ins.getUiAutomation().getRootInActiveWindow(),name))return;
            h.main(()->((RecyclerView)h.field("list")).scrollBy(0,180));Thread.sleep(100);
        }
        throw new Exception("book tile missing: "+name);
    }
    void top()throws Exception{h.main(()->((RecyclerView)h.field("list")).scrollToPosition(0));Thread.sleep(300);}
    void close()throws Exception{h.require(h.clickClose(ins.getUiAutomation().getRootInActiveWindow()),"reader close");ins.waitForIdleSync();}
    void tap()throws Exception{BookTapTests t=new BookTapTests(ins);t.h.activity=h.activity;t.tap(.85);Thread.sleep(450);}
    void openRoot()throws Exception{
        h.main(()->h.call("openLocal",new Class[]{String.class,String.class},root.getAbsolutePath(),"わたしの本棚"));
        until(()->root.getAbsolutePath().equals(h.field("currentPath")),"shelf root");
        h.main(()->h.call("setViewMode",new Class[]{int.class},3));top();
    }
    FileItem item(File f){return h.item(f);}
    TextView label(View view,String text){
        if(view instanceof TextView && text.contentEquals(((TextView)view).getText()))return (TextView)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                TextView found=label(group.getChildAt(i),text);
                if(found!=null)return found;
            }
        }
        return null;
    }
    void checkScaledHeader()throws Exception{
        RecyclerView list=(RecyclerView)h.field("list");
        View header=list.findViewHolderForAdapterPosition(0).itemView;
        int target=Math.round(48*header.getResources().getDisplayMetrics().density);
        for(String text:new String[]{"すべて","読書中","未読","読了","並べ替え  ↓","続きを読む  →"}){
            TextView control=label(header,text);
            h.require(control!=null && control.getLayout()!=null,"control missing: "+text);
            android.text.Layout layout=control.getLayout();
            h.require(control.getWidth()>=target && control.getHeight()>=target,"small control: "+text);
            h.require(layout.getHeight()+control.getCompoundPaddingTop()+control.getCompoundPaddingBottom()<=control.getHeight(),"clipped height: "+text);
            for(int i=0;i<layout.getLineCount();i++){
                h.require(layout.getEllipsisCount(i)==0 && layout.getLineWidth(i)<=control.getWidth()-control.getCompoundPaddingLeft()-control.getCompoundPaddingRight()+1,"clipped width: "+text);
            }
        }
        View resume=label(header,"続きを読む  →");
        View card=(View)resume.getParent().getParent();
        h.require(card.isClickable() && card.isFocusable() && card.getWidth()>resume.getWidth(),"continuation cover is not a target");
    }
    BookProgressStore.Entry progress(File f)throws Exception{return (BookProgressStore.Entry)h.call("shelfState",new Class[]{FileItem.class},item(f));}
    void screenshot(String name)throws Exception{
        top();Thread.sleep(2600);Bitmap bitmap=ins.getUiAutomation().takeScreenshot();
        File shots=new File("/sdcard/Download/FILNIO-bookshelf-UX-shots");shots.mkdirs();
        try(OutputStream out=new FileOutputStream(new File(shots,name+".png"))){h.require(bitmap!=null,"screenshot unavailable");bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}finally{if(bitmap!=null)bitmap.recycle();}
    }
    void cover(File file,String title,int color)throws Exception{
        if(file.isFile())return;file.getParentFile().mkdirs();Bitmap b=Bitmap.createBitmap(480,700,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(color);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(0x30ffffff);c.drawCircle(410,180,260,p);p.setColor(0x18000000);c.drawCircle(50,650,330,p);
        p.setColor(0xfff4e8c8);p.setStrokeWidth(3);c.drawLine(48,64,200,64,p);p.setTextSize(43);p.setTypeface(Typeface.create(Typeface.SERIF,Typeface.BOLD));
        int y=240;for(String line:title.split("/")){c.drawText(line,48,y,p);y+=66;}p.setTextSize(17);p.setTypeface(Typeface.DEFAULT);c.drawText("FILNIO · READING COLLECTION",48,640,p);
        try(OutputStream out=new FileOutputStream(file)){b.compress(Bitmap.CompressFormat.PNG,100,out);}finally{b.recycle();}
    }
    void fixture()throws Exception{
        root.mkdirs();moon=new File(root,"月を読む");series=new File(root,"青の旅路");
        cover(new File(moon,"page01.png"),"月を/読む",0xff635475);for(int i=2;i<=12;i++)cover(new File(moon,String.format(Locale.ROOT,"page%02d.png",i)),"月を読む/"+i,0xff635475);
        cover(new File(series,"cover.png"),"青の/旅路",0xff315d70);
        for(int n:new int[]{1,2,10}){File volume=new File(series,"第"+n+"巻");for(int i=1;i<=4;i++)cover(new File(volume,"page"+i+".png"),"青の旅路/第"+n+"巻",0xff315d70);}
        File forest=new File(root,"森の余白");cover(new File(forest,"page1.png"),"森の/余白",0xff4c6552);cover(new File(forest,"page2.png"),"森の余白/2",0xff4c6552);
        File letter=new File(root,"夜の手紙");cover(new File(letter,"page1.png"),"夜の/手紙",0xff724c4a);cover(new File(letter,"page2.png"),"夜の手紙/2",0xff724c4a);
        pdf=new File(root,"星の地図.pdf");if(!pdf.isFile()){
            PdfDocument doc=new PdfDocument();try{for(int i=0;i<5;i++){PdfDocument.Page page=doc.startPage(new PdfDocument.PageInfo.Builder(240,360,i+1).create());page.getCanvas().drawColor(0xffbaa57b);Paint p=new Paint();p.setColor(0xff303c4a);p.setTextSize(25);page.getCanvas().drawText("星の地図",25,150,p);page.getCanvas().drawText(""+(i+1),25,200,p);doc.finishPage(page);}try(OutputStream out=new FileOutputStream(pdf)){doc.writeTo(out);}}finally{doc.close();}
        }
        cbz=new File(root,"風をあつめて.cbz");if(!cbz.isFile())try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(cbz))){for(File f:Objects.requireNonNull(forest.listFiles())){zip.putNextEntry(new ZipEntry(f.getName()));java.nio.file.Files.copy(f.toPath(),zip);zip.closeEntry();}}
        epub=new File(root,"山と静けさ.epub");if(!epub.isFile())try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(epub))){
            entry(zip,"mimetype","application/epub+zip");entry(zip,"META-INF/container.xml","<container xmlns='urn:oasis:names:tc:opendocument:xmlns:container'><rootfiles><rootfile full-path='book.opf' media-type='application/oebps-package+xml'/></rootfiles></container>");
            entry(zip,"book.opf","<package xmlns='http://www.idpf.org/2007/opf' version='3.0'><metadata/><manifest><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/><item id='b' href='b.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='a'/><itemref idref='b'/></spine></package>");
            entry(zip,"a.xhtml","<html xmlns='http://www.w3.org/1999/xhtml'><head><title>第一章</title></head><body><h1>山と静けさ</h1><p>Generated reading fixture</p></body></html>");entry(zip,"b.xhtml","<html xmlns='http://www.w3.org/1999/xhtml'><head><title>第二章</title></head><body><h1>第二章</h1><p>Generated reading fixture</p></body></html>");
        }
    }
    void entry(ZipOutputStream zip,String name,String text)throws Exception{zip.putNextEntry(new ZipEntry(name));zip.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();}
    void run(String phase){
        try{
            h.activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            h.main(()->{Locale.setDefault(Locale.JAPAN);h.field("globalViewMode",1);});fixture();
            if("full".equals(phase))h.main(()->{
                android.content.SharedPreferences p=ins.getTargetContext().getSharedPreferences("filehub",0);
                android.content.SharedPreferences.Editor edit=p.edit().putInt("shelf_columns",3).putString("shelf_sort","title");
                for(String key:p.getAll().keySet())if(key.startsWith("media_pos:")&&key.contains(root.getAbsolutePath()))edit.remove(key);
                edit.commit();ins.getTargetContext().getSharedPreferences("filnio_bookshelf",0).edit().clear().commit();h.field("shelfProgress",null);
            });
            openRoot();
            if("accessibility".equals(phase)){
                h.test("long press selects a visible book and suppresses nested continuation actions",()->{
                    RecyclerView list=(RecyclerView)h.field("list");
                    h.main(()->list.scrollToPosition(1));
                    until(()->list.findViewHolderForAdapterPosition(1)!=null,"first book not on screen");
                    h.main(()->h.require(list.findViewHolderForAdapterPosition(1).itemView.performLongClick(),"long press failed"));
                    h.require(((Set<?>)h.field("selectedPaths")).size()==1,"long press did not select exactly one book");
                    top();
                    h.main(()->{
                        View header=list.findViewHolderForAdapterPosition(0).itemView;
                        h.require(label(header,"続きを読む  →")==null,"selection exposed the resume action");
                        h.call("clearSelection",new Class[]{});
                    });
                });
                h.test("maximum font size retains full shelf labels and card-size continuation",()->{
                    h.main(()->{
                        Configuration config=new Configuration(h.activity.getResources().getConfiguration());
                        config.fontScale=2f;
                        h.activity.getResources().updateConfiguration(config,h.activity.getResources().getDisplayMetrics());
                        h.call("buildUi",new Class[]{});
                    });
                    openRoot();Thread.sleep(1200);screenshot("bookshelf-maximum-text");
                    h.main(this::checkScaledHeader);
                });
            }else if("capture".equals(phase)){
                Thread.sleep(3500);screenshot("bookshelf-light");
                h.main(()->{Configuration config=new Configuration(h.activity.getResources().getConfiguration());config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|Configuration.UI_MODE_NIGHT_YES;config.fontScale=1.3f;h.activity.getResources().updateConfiguration(config,h.activity.getResources().getDisplayMetrics());h.call("buildUi",new Class[]{});});openRoot();Thread.sleep(3500);screenshot("bookshelf-dark-large-text");
            }else if("verify".equals(phase)){
                h.test("cold start restores reading progress and continuation opens the saved page",()->{
                    h.require(progress(moon)!=null&&progress(moon).page==1,"cold progress missing");
                    click("続きを読む: 月を読む");h.waitText("2 / 12");close();
                });
            }else{
                if("seed".equals(phase)){
                    h.test("seed actual reader progress for a process restart",()->{h.main(()->h.call("markShelfBook",new Class[]{FileItem.class,boolean.class},item(moon),false));tile("月を読む");h.waitText("1 / 12");tap();h.waitText("2 / 12");close();});
                }else{
                    h.test("dedicated cover shelf has readable controls and three-column layout",()->{
                        h.require(h.field("bookshelfAdapter")!=null,"generic file list still used");
                        RecyclerView list=(RecyclerView)h.field("list");h.require(((GridLayoutManager)list.getLayoutManager()).getSpanCount()==3,"default cover density");
                        h.waitText("わたしの本棚");h.waitText("読書中");h.require(!h.text().contains("Modified"),"file metadata chrome visible");
                    });
                    h.test("actual reader updates shelf progress and continue reading resumes that exact page",()->{
                        tile("月を読む");h.waitText("1 / 12");
                        String id=(String)h.call("bookIdentity",new Class[]{FileItem.class},item(moon));
                        File cover=(File)h.call("shelfCoverFile",new Class[]{String.class},id);
                        until(()->cover.isFile()&&cover.length()>100,"read cover was not cached as an image");
                        h.require(BitmapFactory.decodeFile(cover.getAbsolutePath())!=null,"cached cover is corrupt");
                        tap();h.waitText("2 / 12");close();top();
                        h.require(progress(moon)!=null&&progress(moon).page==1&&progress(moon).total==12,"shelf progress not linked to reader");
                        click("続きを読む: 月を読む");h.waitText("2 / 12");close();
                    });
                    h.test("reading filters, explicit read status and unread reset affect the reader as well as the shelf",()->{
                        top();click("読書中");h.require(((BookshelfAdapter)h.field("bookshelfAdapter")).items.stream().anyMatch(i->i.path.equals(moon.getAbsolutePath())),"reading filter lost current book");
                        click("すべて");tile("本の操作: 月を読む");click("読了にする");h.require(progress(moon).complete,"mark read failed");top();click("読了");
                        h.require(((BookshelfAdapter)h.field("bookshelfAdapter")).items.stream().filter(i->!i.path.startsWith("action://")).count()==1,"completed filter inaccurate");
                        tile("本の操作: 月を読む");click("未読に戻す");top();click("すべて");tile("月を読む");h.waitText("1 / 12");tap();h.waitText("2 / 12");close();
                    });
                    h.test("shelf density and recently read sorting are usable and persist",()->{
                        top();click("表紙を大きく表示");h.require(((GridLayoutManager)((RecyclerView)h.field("list")).getLayoutManager()).getSpanCount()==2,"large cover mode missing");
                        click("本棚の並べ替え");click("最近読んだ順");h.require(ins.getTargetContext().getSharedPreferences("filehub",0).getString("shelf_sort","").equals("recent"),"sort choice not saved");
                        top();click("表紙を小さく表示");
                    });
                    h.test("book selection exposes file actions and clearing it restores the quiet shelf",()->{
                        tile("本の操作: 月を読む");click("選択");
                        h.require(!((Set<?>)h.field("selectedPaths")).isEmpty(),"book was not selected");
                        h.require(((View)h.field("bottomBar")).getVisibility()==View.VISIBLE,"selection actions are inaccessible");
                        h.main(()->h.call("clearSelection",new Class[]{}));
                        h.require(((View)h.field("bottomBar")).getVisibility()==View.GONE,"file action bar remained on shelf");
                        h.require(h.call("t",new Class[]{String.class},"Up one folder").equals(((View)h.field("upButton")).getContentDescription()),"clear selection did not restore back navigation");
                    });
                    h.test("PDF and EPUB readers contribute real page and chapter progress",()->{
                        h.main(()->h.call("showPdfViewer",new Class[]{FileItem.class,File.class},item(pdf),pdf));h.waitText("1 / 5");tap();h.waitText("2 / 5");close();h.require(progress(pdf).page==1&&progress(pdf).total==5,"PDF progress missing");
                        h.main(()->h.call("showEpubViewer",new Class[]{FileItem.class,File.class},item(epub),epub));h.waitText("1 / 2");close();h.require(progress(epub)!=null&&progress(epub).total==2,"EPUB chapter progress missing");
                    });
                    h.test("archive progress keeps the source book identity and series state is based on opened children",()->{
                        h.main(()->h.call("showCbzViewer",new Class[]{FileItem.class,File.class},item(cbz),cbz));h.waitText("1 / 2");close();h.require(progress(cbz)!=null&&progress(cbz).item.path.equals(cbz.getAbsolutePath()),"archive indexed a temporary extracted page");
                        openRoot();tile("青の旅路");until(()->series.getAbsolutePath().equals(h.field("currentPath")),"series navigation");tile("第1巻");h.waitText("1 / 4");tap();h.waitText("2 / 4");close();
                        h.main(()->h.call("navigateHistory",new Class[]{int.class},-1));until(()->root.getAbsolutePath().equals(h.field("currentPath")),"return to library");top();
                        h.require(((String)h.call("shelfDetail",new Class[]{FileItem.class},item(series))).equals("3巻のシリーズ"),"known volume count missing");
                    });
                    h.test("reading status survives eviction from the bounded recent-reading cache",()->{
                        BookProgressStore store=(BookProgressStore)h.call("shelfStore",new Class[]{});
                        h.main(()->{for(int i=0;i<205;i++)store.update("history-fixture-"+i,new FileItem("Generated history "+i,"/generated-history/"+i+".pdf",false,1,1),Collections.singletonList("history-only"),"Generated history","",i%3,10);});
                        BookProgressStore reopened=new BookProgressStore(ins.getTargetContext());
                        h.require(reopened.get("history-fixture-0")!=null&&reopened.get("history-fixture-0").page==0,"older reading status was discarded");
                        h.require(progress(moon)!=null&&progress(moon).page==1,"real book progress disappeared from shelf");
                    });
                    screenshot("bookshelf-light");
                    h.test("dark theme and larger type keep the shelf and its controls operable",()->{
                        h.main(()->{Configuration config=new Configuration(h.activity.getResources().getConfiguration());config.uiMode=(config.uiMode&~Configuration.UI_MODE_NIGHT_MASK)|Configuration.UI_MODE_NIGHT_YES;config.fontScale=1.3f;h.activity.getResources().updateConfiguration(config,h.activity.getResources().getDisplayMetrics());h.call("buildUi",new Class[]{});});openRoot();h.waitText("わたしの本棚");screenshot("bookshelf-dark-large-text");click("続きを読む: 第1巻");h.waitText("2 / 4");close();
                        h.require("青の旅路".equals(progress(new File(series,"第1巻")).parentTitle),"resuming from the root replaced the volume's series title");
                    });
                }
            }
        }catch(Throwable error){h.failures++;h.report.append("FAIL setup: ").append(error).append('\n');}
        finally{if(h.activity!=null)try{h.main(()->h.activity.finish());}catch(Exception ignored){}}
        Bundle result=new Bundle();result.putString("stream",h.report.toString());result.putInt("failures",h.failures);ins.finish(h.failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
