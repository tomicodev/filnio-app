package local.filehub.android;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.os.*;
import android.view.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;

/** Real touch events against the production readers; generated documents only. */
final class BookTapTests {
    final Instrumentation ins;
    final FilnioExtendedTests h;
    final File dir;
    final List<FileItem> pages=new ArrayList<>();
    BookTapTests(Instrumentation ins){this.ins=ins;h=new FilnioExtendedTests(ins);dir=new File(ins.getTargetContext().getCacheDir(),"book-tap-"+System.nanoTime());}
    void tap(double x)throws Exception{
        int width=h.activity.getResources().getDisplayMetrics().widthPixels;
        int height=h.activity.getResources().getDisplayMetrics().heightPixels;
        long at=SystemClock.uptimeMillis();
        MotionEvent down=MotionEvent.obtain(at,at,MotionEvent.ACTION_DOWN,(float)(width*x),height*.5f,0);
        MotionEvent up=MotionEvent.obtain(at,at+50,MotionEvent.ACTION_UP,(float)(width*x),height*.5f,0);
        try{ins.sendPointerSync(down);ins.sendPointerSync(up);}finally{down.recycle();up.recycle();}
        ins.waitForIdleSync();
    }
    void close()throws Exception{h.require(h.clickClose(ins.getUiAutomation().getRootInActiveWindow()),"reader close missing");ins.waitForIdleSync();}
    void imageBook(boolean rtl)throws Exception{
        h.main(()->{
            SharedPreferences p=(SharedPreferences)h.call("prefs",new Class[]{});
            p.edit().putBoolean("image_viewer_rtl",rtl).apply();
            h.call("showImageViewer",new Class[]{FileItem.class,File.class,List.class,FileItem.class,String.class},pages.get(0),new File(pages.get(0).path),pages,new FileItem("Tap book",dir.getPath(),true,0,0),"tap:"+System.nanoTime());
        });
    }
    void writeZipEntry(ZipOutputStream zip,String name,String text)throws Exception{
        zip.putNextEntry(new ZipEntry(name));zip.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
    void run(){
        SharedPreferences prefs=null;
        boolean imageRtl=false,pdfRtl=false;
        try{
            h.activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            prefs=(SharedPreferences)h.call("prefs",new Class[]{});
            imageRtl=prefs.getBoolean("image_viewer_rtl",false);pdfRtl=prefs.getBoolean("pdf_viewer_rtl",false);
            h.main(()->{h.field("bookshelfMode",true);h.field("remote",false);});
            h.require(dir.mkdirs(),"fixture directory");
            for(int i=0;i<3;i++){
                File file=new File(dir,"page-"+(i+1)+".png");
                Bitmap bmp=Bitmap.createBitmap(240,360,Bitmap.Config.ARGB_8888);
                Canvas canvas=new Canvas(bmp);canvas.drawColor(new int[]{Color.RED,Color.GREEN,Color.BLUE}[i]);
                Paint paint=new Paint();paint.setColor(Color.WHITE);paint.setTextSize(70);canvas.drawText(""+(i+1),90,200,paint);
                try(OutputStream out=new FileOutputStream(file)){bmp.compress(Bitmap.CompressFormat.PNG,100,out);}bmp.recycle();
                pages.add(h.item(file));
            }
            h.test("image book left/right taps, centre controls, swipe and page boundaries",()->{
                imageBook(false);h.waitText("1 / 3");
                tap(.85);h.waitText("2 / 3");tap(.15);h.waitText("1 / 3");
                tap(.15);Thread.sleep(450);h.require(h.text().contains("1 / 3"),"first page underflow");
                tap(.5);Thread.sleep(400);h.require(!h.text().contains("1 / 3"),"centre did not hide controls");
                tap(.5);h.waitText("1 / 3");
                int w=h.activity.getResources().getDisplayMetrics().widthPixels, y=h.activity.getResources().getDisplayMetrics().heightPixels/2;
                long at=SystemClock.uptimeMillis();
                for(int i=0;i<=12;i++){
                    MotionEvent e=MotionEvent.obtain(at,at+i*25,i==0?MotionEvent.ACTION_DOWN:i==12?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,w*(.85f-.7f*i/12),y,0);
                    ins.sendPointerSync(e);e.recycle();
                }
                h.waitText("2 / 3");tap(.85);h.waitText("3 / 3");
                close();
            });
            h.test("right-to-left image book reverses tap sides",()->{
                imageBook(true);h.waitText("1 / 3");tap(.15);h.waitText("2 / 3");tap(.85);h.waitText("1 / 3");close();
            });
            h.test("double tap and a tap while zoomed do not turn the book page",()->{
                imageBook(false);h.waitText("1 / 3");Thread.sleep(500);
                tap(.85);Thread.sleep(70);tap(.85);Thread.sleep(500);
                h.require(h.text().contains("1 / 3"),"double tap turned a page");
                tap(.15);Thread.sleep(450);h.require(!h.text().contains("2 / 3"),"zoomed tap turned a page");
                tap(.5);Thread.sleep(450);
                // Controls may be hidden by a zoomed tap; ensure Close is accessible.
                if(!h.clickClose(ins.getUiAutomation().getRootInActiveWindow())){tap(.5);Thread.sleep(400);close();}
            });
            File cbz=new File(dir,"tap-comic.cbz");
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(cbz))){for(FileItem page:pages){zip.putNextEntry(new ZipEntry(page.name));Files.copy(new File(page.path).toPath(),zip);zip.closeEntry();}}
            h.test("CBZ tap next and previous",()->{
                h.main(()->{((SharedPreferences)h.call("prefs",new Class[]{})).edit().putBoolean("image_viewer_rtl",false).apply();h.call("showCbzViewer",new Class[]{FileItem.class,File.class},h.item(cbz),cbz);});
                h.waitText("1 / 3");tap(.85);h.waitText("2 / 3");tap(.15);h.waitText("1 / 3");close();
            });
            File pdf=new File(dir,"tap-book.pdf");
            PdfDocument doc=new PdfDocument();
            try{
                for(int i=0;i<3;i++){PdfDocument.Page p=doc.startPage(new PdfDocument.PageInfo.Builder(240,360,i+1).create());p.getCanvas().drawColor(Color.WHITE);Paint text=new Paint();text.setTextSize(60);p.getCanvas().drawText(""+(i+1),90,180,text);doc.finishPage(p);}
                try(OutputStream out=new FileOutputStream(pdf)){doc.writeTo(out);}
            }finally{doc.close();}
            h.test("PDF taps respect both reading directions",()->{
                for(boolean rtl:new boolean[]{false,true}){
                    h.main(()->{((SharedPreferences)h.call("prefs",new Class[]{})).edit().putBoolean("pdf_viewer_rtl",rtl).remove("media_pos:pdf:"+pdf.getAbsolutePath()).apply();h.call("showPdfViewer",new Class[]{FileItem.class,File.class},h.item(pdf),pdf);});
                    h.waitText("1 / 3");tap(rtl?.15:.85);h.waitText("2 / 3");tap(rtl?.85:.15);h.waitText("1 / 3");close();
                }
            });
            File epub=new File(dir,"tap-book.epub");
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(epub))){
                writeZipEntry(zip,"mimetype","application/epub+zip");
                writeZipEntry(zip,"META-INF/container.xml","<container><rootfiles><rootfile full-path=\"content.opf\"/></rootfiles></container>");
                writeZipEntry(zip,"content.opf","<package><manifest><item id=\"a\" href=\"a.xhtml\" media-type=\"application/xhtml+xml\"/><item id=\"b\" href=\"b.xhtml\" media-type=\"application/xhtml+xml\"/><item id=\"c\" href=\"c.xhtml\" media-type=\"application/xhtml+xml\"/></manifest><spine><itemref idref=\"a\"/><itemref idref=\"b\"/><itemref idref=\"c\"/></spine></package>");
                for(String chapter:new String[]{"a","b","c"})writeZipEntry(zip,chapter+".xhtml","<html><head><title>Chapter "+chapter+"</title></head><body><p>Chapter "+chapter+"</p></body></html>");
            }
            h.test("EPUB taps advance and return between chapters",()->{
                h.main(()->h.call("showEpubViewer",new Class[]{FileItem.class,File.class},h.item(epub),epub));
                h.waitText("1 / 3");Thread.sleep(600);tap(.85);h.waitText("2 / 3");tap(.15);h.waitText("1 / 3");close();
            });
        }catch(Throwable e){h.failures++;h.report.append("FAIL setup: "+h.root(e)+"\n");}
        finally{
            if(prefs!=null)prefs.edit().putBoolean("image_viewer_rtl",imageRtl).putBoolean("pdf_viewer_rtl",pdfRtl).commit();
            if(h.activity!=null)ins.runOnMainSync(()->h.activity.finish());
        }
        Bundle result=new Bundle();result.putString("stream",h.report.toString());result.putInt("failures",h.failures);ins.finish(h.failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
