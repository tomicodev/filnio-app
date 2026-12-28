package local.filehub.android;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.*;
import java.util.*;
import java.util.concurrent.Callable;
import org.json.JSONObject;

/** Real shelf tiles and readers, local files and a separate-UID document provider. */
final class ShelfHierarchyTests {
    final Instrumentation ins;
    final FilnioExtendedTests h;
    final List<String> preferenceIds=new ArrayList<>();
    File root,series,one,two,ten,ordinary,mixed;
    ShelfHierarchyTests(Instrumentation ins){this.ins=ins;h=new FilnioExtendedTests(ins);}
    void until(Callable<Boolean> ready,String message)throws Exception{
        long end=System.currentTimeMillis()+12000;
        while(System.currentTimeMillis()<end){if(ready.call())return;Thread.sleep(50);}
        throw new Exception(message);
    }
    boolean click(AccessibilityNodeInfo node,String text){
        if(node==null)return false;
        if(text.equals(String.valueOf(node.getText()))&&node.isVisibleToUser()){
            AccessibilityNodeInfo target=node;
            while(target!=null){if(target.isClickable())return target.performAction(AccessibilityNodeInfo.ACTION_CLICK);target=target.getParent();}
        }
        for(int i=0;i<node.getChildCount();i++)if(click(node.getChild(i),text))return true;
        return false;
    }
    void click(String text)throws Exception{
        h.main(()->((androidx.recyclerview.widget.RecyclerView)h.field("list")).scrollToPosition(0));
        for(int i=0;i<12;i++){
            Thread.sleep(100);
            if(click(ins.getUiAutomation().getRootInActiveWindow(),text))return;
            h.main(()->((androidx.recyclerview.widget.RecyclerView)h.field("list")).scrollBy(0,180));
        }
        throw new Exception("missing shelf tile "+text);
    }
    boolean at(String path)throws Exception{java.util.concurrent.atomic.AtomicBoolean ready=new java.util.concurrent.atomic.AtomicBoolean();h.main(()->ready.set(path.equals(h.field("currentPath"))&&((List<?>)h.field("lastEntries")).stream().noneMatch(v->((FileItem)v).path.startsWith("action://loading"))));return ready.get();}
    void shelf(File dir)throws Exception{
        h.main(()->{h.call("openLocal",new Class[]{String.class,String.class},dir.getAbsolutePath(),dir.getName());});
        until(()->at(dir.getAbsolutePath()),"folder load "+dir);
        h.main(()->h.call("setViewMode",new Class[]{int.class},3));
        preferenceIds.add(FolderViewPreferences.identity(dir.getAbsolutePath(),""));
    }
    void closeReader()throws Exception{
        h.require(h.clickClose(ins.getUiAutomation().getRootInActiveWindow()),"reader close missing");
        until(()->h.field("activeImageSession")==null,"reader not closed");
    }
    ImagePagerSession session()throws Exception{return (ImagePagerSession)h.field("activeImageSession");}
    void png(File dir,String name)throws Exception{
        dir.mkdirs();Bitmap image=Bitmap.createBitmap(160,240,Bitmap.Config.ARGB_8888);image.eraseColor(Color.CYAN);
        try(OutputStream out=new FileOutputStream(new File(dir,name))){image.compress(Bitmap.CompressFormat.PNG,100,out);}finally{image.recycle();}
    }
    JSONObject stats()throws Exception{
        try(Cursor cursor=ins.getTargetContext().getContentResolver().query(ShelfDocumentsProvider.uri("stats"),null,null,null,null)){
            return new JSONObject(cursor.getExtras().getString("counts"));
        }
    }
    void grant()throws Exception{
        Intent grant=new Intent().setClassName(ins.getContext().getPackageName(),ShelfGrantActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ins.getContext().startActivity(grant);
        until(()->{
            try{ins.getTargetContext().getContentResolver().takePersistableUriPermission(ShelfDocumentsProvider.tree(),Intent.FLAG_GRANT_READ_URI_PERMISSION);return true;}
            catch(SecurityException pending){return false;}
        },"fixture tree grant missing");
        until(()->{AccessibilityNodeInfo n=ins.getUiAutomation().getRootInActiveWindow();return n!=null&&"app.filnio.android".contentEquals(n.getPackageName());},"grant activity did not return");
    }
    void documentRoot()throws Exception{
        h.main(()->h.call("openDocumentFolder",new Class[]{android.net.Uri.class,String.class},ShelfDocumentsProvider.uri("root"),"Shelf fixture"));
        until(()->at(ShelfDocumentsProvider.uri("root").toString()),"document root missing");
        h.main(()->h.call("setViewMode",new Class[]{int.class},3));
        preferenceIds.add(FolderViewPreferences.identity(ShelfDocumentsProvider.uri("root").toString(),""));
    }
    void run(){
        try{
            h.activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            h.main(()->{Locale.setDefault(Locale.US);h.field("globalViewMode",1);h.field("typeFilter","all");h.field("filterQuery","");});
            root=new File(ins.getTargetContext().getCacheDir(),"shelf-series-"+System.nanoTime());
            series=new File(root,"LocalSeries");one=new File(series,"第1巻");two=new File(series,"第2巻");ten=new File(series,"第10巻");ordinary=new File(root,"Ordinary");ordinary.mkdirs();
            for(File volume:new File[]{one,two,ten}){png(volume,"page10.png");png(volume,"page2.png");png(volume,"page1.png");new File(volume,".nomedia").createNewFile();}
            png(series,"cover.png");mixed=new File(series,"Mixed");mixed.mkdirs();png(mixed,"cover.png");try(OutputStream out=new FileOutputStream(new File(mixed,"volume.pdf"))){out.write(0);}
            h.test("series opens a volume shelf without treating its cover or nested folders as one merged book",()->{
                shelf(root);click("LocalSeries");until(()->at(series.getAbsolutePath()),"series not opened");
                h.require(Boolean.TRUE.equals(h.field("bookshelfMode")),"series lost bookshelf view");
                h.require(session()==null,"series cover opened as its whole book");
                List<FileItem> entries=(List<FileItem>)h.field("lastEntries");
                List<String> volumes=new ArrayList<>();for(FileItem f:entries)if(f.name.contains("巻"))volumes.add(f.name);
                h.require(volumes.equals(Arrays.asList("第1巻","第2巻","第10巻")),"volume order "+volumes);
                String id=FolderViewPreferences.identity(series.getAbsolutePath(),"");
                h.require(new FolderViewPreferences(ins.getTargetContext().getSharedPreferences("filehub",0)).get(id)==null,"browsing persisted a child override");
            });
            h.test("volume tap reads only that volume in natural page order and keeps its own saved page",()->{
                h.main(()->h.call("saveMediaPagePosition",new Class[]{String.class,int.class},"image-book:"+one.getAbsolutePath(),1));
                click("第1巻");h.waitText("2 / 3");
                ImagePagerSession first=session();h.require(first!=null&&first.pages.size()==3,"wrong volume pages");
                h.require(first.pages.get(0).name.equals("page1.png")&&first.pages.get(1).name.equals("page2.png")&&first.pages.get(2).name.equals("page10.png"),"lexical page order");
                h.require(first.pages.stream().allMatch(p->p.path.startsWith(one.getAbsolutePath()+File.separator)),"volumes were flattened together");
                closeReader();click("第2巻");h.waitText("1 / 3");h.require(session().bookPositionKey.equals("image-book:"+two.getAbsolutePath()),"volumes share resume key");closeReader();
                click("第1巻");h.waitText("2 / 3");closeReader();
            });
            h.test("PDF/mixed containers stay shelves and navigation back retains shelf presentation",()->{
                click("Mixed");until(()->at(mixed.getAbsolutePath()),"mixed folder not opened");h.require(session()==null&&Boolean.TRUE.equals(h.field("bookshelfMode")),"mixed folder became image reader or list");
                h.main(()->h.call("navigateHistory",new Class[]{int.class},-1));until(()->at(series.getAbsolutePath()),"series back navigation failed");
                h.require(Boolean.TRUE.equals(h.field("bookshelfMode")),"back lost shelf view");
            });
            h.test("explicit child view wins and unrelated folders do not inherit the bookshelf",()->{
                String id=FolderViewPreferences.identity(mixed.getAbsolutePath(),"");preferenceIds.add(id);
                new FolderViewPreferences(ins.getTargetContext().getSharedPreferences("filehub",0)).set(id,0);
                click("Mixed");until(()->at(mixed.getAbsolutePath()),"explicit folder not open");h.require(!Boolean.TRUE.equals(h.field("bookshelfMode")),"child override ignored");
                h.main(()->h.call("openLocal",new Class[]{String.class,String.class},ordinary.getAbsolutePath(),"Ordinary"));until(()->at(ordinary.getAbsolutePath()),"ordinary missing");
                h.require(!Boolean.TRUE.equals(h.field("bookshelfMode")),"unrelated folder inherited shelf");
            });
            grant();
            h.test("SAF series with opaque IDs keeps volume hierarchy while visible covers load",()->{
                documentRoot();click("Series");until(()->at(ShelfDocumentsProvider.uri("series").toString()),"SAF series not opened");
                h.require(Boolean.TRUE.equals(h.field("bookshelfMode"))&&session()==null,"SAF series view");
                JSONObject counts=stats();h.require(counts.optInt("v1")<=2&&counts.optInt("v2")<=2&&counts.optInt("v10")<=2,"cover loads repeated folder enumeration "+counts);
            });
            h.test("SAF volume opens its image reader at the saved page and another nested series remains navigable",()->{
                h.main(()->h.call("saveMediaPagePosition",new Class[]{String.class,int.class},"image-book:"+FolderViewPreferences.identity(ShelfDocumentsProvider.uri("v1").toString(),""),1));
                click("第1巻");h.waitText("2 / 3");ImagePagerSession s=session();h.require(s!=null&&s.pages.size()==3&&!s.remoteSession,"document book missing");
                h.require(s.pages.get(0).name.equals("page1.png")&&s.pages.get(2).name.equals("page10.png"),"SAF natural order");
                h.require(s.pages.stream().allMatch(p->p.path.startsWith("content://")),"SAF sources converted to invalid local paths");
                closeReader();click("Extra");until(()->at(ShelfDocumentsProvider.uri("nested").toString()),"nested collection missing");
                h.require(Boolean.TRUE.equals(h.field("bookshelfMode")),"nested collection lost shelf");click("Special");h.waitText("1 / 1");closeReader();
                h.main(()->h.call("navigateHistory",new Class[]{int.class},-1));until(()->at(ShelfDocumentsProvider.uri("series").toString()),"back from nested shelf missing");
            });
            h.test("leaving a loading SAF volume stops provider re-queries and never opens a late reader",()->{
                int before=stats().optInt("stall");
                click("Stalled");until(()->stats().optInt("stall")>before,"stalled query not started");
                int started=stats().optInt("stall");
                h.main(()->h.call("openLocal",new Class[]{String.class,String.class},ordinary.getAbsolutePath(),"Ordinary"));until(()->at(ordinary.getAbsolutePath()),"exit from stalled query blocked");
                Thread.sleep(1300);
                h.require(stats().optInt("stall")==started&&session()==null&&ordinary.getAbsolutePath().equals(h.field("currentPath")),"cancelled query retried or opened stale book");
            });
        }catch(Throwable error){h.failures++;h.report.append("FAIL setup: ").append(error).append('\n');}
        finally{
            if(h.activity!=null)try{h.main(()->{for(String id:preferenceIds)new FolderViewPreferences(ins.getTargetContext().getSharedPreferences("filehub",0)).remove(id);h.activity.finish();});}catch(Exception ignored){}
        }
        Bundle result=new Bundle();result.putString("stream",h.report.toString());result.putInt("failures",h.failures);ins.finish(h.failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
