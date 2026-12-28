package local.filehub.android;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.pdf.PdfDocument;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Source I/O and real reader touch events, using generated files and a disposable FTP server. */
final class ReaderResponseTests {
    final Instrumentation ins;
    final FilnioExtendedTests h;
    File root;
    ReaderResponseTests(Instrumentation ins){this.ins=ins;h=new FilnioExtendedTests(ins);}
    void until(Callable<Boolean> condition,String message)throws Exception{
        long end=SystemClock.uptimeMillis()+12000;
        while(SystemClock.uptimeMillis()<end){if(condition.call())return;Thread.sleep(30);}
        throw new Exception(message);
    }
    void configure(Network source)throws Exception{
        h.main(()->{
            h.call("showStartPage",new Class[]{});
            h.call("rememberActiveRemote",new Class[]{String.class,String.class,int.class,String.class,String.class,String.class},"ftp","127.0.0.1",source.server.getLocalPort(),"fixture","fixture","");
            h.field("activeRemoteHostSpec","127.0.0.1");h.field("remote",true);h.field("bookshelfMode",true);h.field("currentPath","/series");
        });
    }
    void cover(FileItem item,boolean remote)throws Exception{
        ImageView image=new ImageView(h.activity);
        h.main(()->{
            h.field("remote",remote);image.setTag(item.path);
            ((android.view.ViewGroup)h.activity.findViewById(android.R.id.content)).addView(image,new android.view.ViewGroup.LayoutParams(100,150));
            h.call("loadShelfCover",new Class[]{FileItem.class,ImageView.class},item,image);
        });
        try{
            until(()->image.getDrawable() instanceof BitmapDrawable,"unread cover never appeared");
            h.require(h.field("activeImageSession")==null,"cover opened a reader");
            String identity=(String)h.call("bookIdentity",new Class[]{FileItem.class},item);
            h.require(new BookProgressStore(ins.getTargetContext()).get(identity)==null,"cover changed reading progress");
            File cached=(File)h.call("shelfCoverFile",new Class[]{String.class},identity);
            h.require(cached.length()>0&&BitmapFactory.decodeFile(cached.getPath())!=null,"cover was not persisted");
        }finally{h.main(()->{h.call("cancelThumbnail",new Class[]{ImageView.class},image);((ViewGroup)image.getParent()).removeView(image);});}
    }
    <T> T find(View view,Class<T> type){
        if(type.isInstance(view))return type.cast(view);
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){T result=find(((ViewGroup)view).getChildAt(i),type);if(result!=null)return result;}
        return null;
    }
    int seek(RecyclerView pager,float fraction,List<Integer> visited)throws Exception{
        SeekBar bar=find(pager.getRootView(),SeekBar.class);h.require(bar!=null,"page bar missing");
        h.main(()->pager.addOnScrollListener(new RecyclerView.OnScrollListener(){
            @Override public void onScrolled(RecyclerView v,int dx,int dy){visited.add(((LinearLayoutManager)v.getLayoutManager()).findFirstVisibleItemPosition());}
        }));
        int[] xy=new int[2];h.main(()->bar.getLocationOnScreen(xy));
        float x=xy[0]+bar.getPaddingLeft()+(bar.getWidth()-bar.getPaddingLeft()-bar.getPaddingRight())*fraction;
        float y=xy[1]+bar.getHeight()/2f;long at=SystemClock.uptimeMillis();
        MotionEvent down=MotionEvent.obtain(at,at,MotionEvent.ACTION_DOWN,x,y,0),up=MotionEvent.obtain(at,at+60,MotionEvent.ACTION_UP,x,y,0);
        try{ins.sendPointerSync(down);ins.sendPointerSync(up);}finally{down.recycle();up.recycle();}
        ins.waitForIdleSync();return bar.getProgress();
    }
    void close()throws Exception{h.require(h.clickClose(ins.getUiAutomation().getRootInActiveWindow()),"reader close missing");ins.waitForIdleSync();}
    void run(){
        try(Network source=new Network()){
            h.activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            root=new File(ins.getTargetContext().getCacheDir(),"reader-response-"+System.nanoTime());root.mkdirs();
            h.main(()->{Locale.setDefault(Locale.US);((SharedPreferences)h.call("prefs",new Class[]{})).edit().putBoolean("image_viewer_rtl",false).putBoolean("pdf_viewer_rtl",false).apply();});
            h.test("unread series gets its first volume cover without opening page one",()->{
                File volume=new File(root,"Series/第1巻");volume.mkdirs();try(OutputStream out=new FileOutputStream(new File(volume,"page1.png"))){out.write(source.image);}
                cover(h.item(volume.getParentFile()),false);
            });
            h.test("SAF without provider thumbnails gets an unread volume cover through its URI grant",()->{
                ShelfHierarchyTests helper=new ShelfHierarchyTests(ins);helper.h.activity=h.activity;helper.grant();
                cover(new FileItem("Unread volume",ShelfDocumentsProvider.uri("unread").toString(),true,0,1),false);
            });
            h.test("remote cold series cover reads only the first natural volume and persists it",()->{
                configure(source);cover(new FileItem("Series","/series",true,0,0),true);
                h.require(source.listed.equals(Arrays.asList("/series","/series/第1巻")),"cover scanned other volumes "+source.listed);
                h.require(source.reads.equals(Arrays.asList("/series/第1巻/page1.png")),"cover downloaded other pages "+source.reads);
            });
            h.test("cancelling an unread cover stops its actual source transfer with no late image",()->{
                configure(source);source.slow=true;ImageView image=new ImageView(h.activity);String path="/cold/"+System.nanoTime()+".png";
                h.main(()->{image.setTag(path);h.call("loadShelfCover",new Class[]{FileItem.class,ImageView.class},new FileItem("Cold.png",path,false,source.slowImage.length,0),image);});
                until(()->source.active.get()>0,"cold cover source did not start");
                h.main(()->h.call("cancelThumbnail",new Class[]{ImageView.class},image));
                until(()->source.active.get()==0,"cold cover socket stayed open");long bytes=source.bytes.get();Thread.sleep(350);
                h.require(bytes==source.bytes.get()&&image.getDrawable()==null,"cancelled cover transferred bytes or updated its old target");source.slow=false;
            });
            List<FileItem> pages=new ArrayList<>();for(int i=0;i<100;i++)pages.add(new FileItem("page"+i+".png","/reader-"+System.nanoTime()+"/page"+i+".png",false,source.image.length,0));
            h.test("remote image reader prepares three pages ahead with no duplicate transfers",()->{
                configure(source);source.reads.clear();
                h.main(()->h.call("showImageViewer",new Class[]{FileItem.class,File.class,List.class,FileItem.class,String.class},pages.get(0),null,pages,new FileItem("Reader","/reader",true,0,0),"reader-response:"+System.nanoTime()));
                h.waitText("1 / 100");ImagePagerSession s=(ImagePagerSession)h.field("activeImageSession");
                android.util.LruCache<String,Bitmap> cache=(android.util.LruCache<String,Bitmap>)h.field("viewerBitmapCache");
                until(()->cache.get(s.pageKey(pages.get(3)))!=null,"next three source pages not prepared");Thread.sleep(250);
                for(int i=0;i<=3;i++)h.require(cache.get(s.pageKey(pages.get(i)))!=null,"missing ahead page "+i);
                h.require(source.reads.size()==4&&new HashSet<>(source.reads).size()==4,"duplicate or unbounded prefetch "+source.reads);
            });
            h.test("real image page bar jumps across eighty pages without visiting or reading the intervening pages",()->{
                RecyclerView pager=(RecyclerView)h.field("activeImagePager");List<Integer> visited=new ArrayList<>();source.reads.clear();
                int target=seek(pager,.81f,visited);h.require(target>=75,"seek did not move far enough "+target);
                until(()->((LinearLayoutManager)pager.getLayoutManager()).findFirstVisibleItemPosition()==target,"image jump did not reach target");
                ImagePagerSession s=(ImagePagerSession)h.field("activeImageSession");
                android.util.LruCache<String,Bitmap> cache=(android.util.LruCache<String,Bitmap>)h.field("viewerBitmapCache");
                until(()->cache.get(s.pageKey(pages.get(target+3)))!=null,"jump did not reset ahead window");
                h.require(visited.stream().noneMatch(p->p>3&&p<target-1),"animated through intermediate pages "+visited);
                for(String path:source.reads){int i=Integer.parseInt(path.substring(path.lastIndexOf("page")+4,path.lastIndexOf('.')));h.require(i>=target-1&&i<=target+3,"intermediate source page read "+i);}
            });
            h.test("reversing direction prepares three previous pages and resume reloads the visible page",()->{
                RecyclerView pager=(RecyclerView)h.field("activeImagePager");List<Integer> visited=new ArrayList<>();int target=seek(pager,.5f,visited);
                ImagePagerSession session=(ImagePagerSession)h.field("activeImageSession");android.util.LruCache<String,Bitmap> cache=(android.util.LruCache<String,Bitmap>)h.field("viewerBitmapCache");
                until(()->cache.get(session.pageKey(pages.get(target-3)))!=null,"reverse ahead window missing");
                h.main(()->{ins.callActivityOnStop(h.activity);cache.evictAll();ins.callActivityOnResume(h.activity);});
                until(()->cache.get(session.pageKey(pages.get(target)))!=null,"resume did not reload its distant visible page");
                h.require(((LinearLayoutManager)pager.getLayoutManager()).findFirstVisibleItemPosition()==target,"resume changed the page");close();
            });
            h.test("re-downloaded comic resumes by source and keeps accounts separate", () -> {
                configure(source);
                String name = "comic-" + System.nanoTime() + ".cbz";
                FileItem comic = new FileItem(name, "/series/" + name, false, source.comic.length, 123L);
                h.main(() -> h.call("openRemoteFile", new Class[]{FileItem.class}, comic));
                h.waitText("1 / 4");
                ImagePagerSession first = (ImagePagerSession) h.field("activeImageSession");
                h.require(first.shelfBook.path.equals(comic.path), "shelf refers to a temporary cache file");
                seek((RecyclerView) h.field("activeImagePager"), .67f, new ArrayList<>());
                h.waitText("3 / 4");
                close();
                h.main(() -> h.call("openRemoteFile", new Class[]{FileItem.class}, comic));
                h.waitText("3 / 4");
                h.require(Collections.frequency(source.reads, comic.path) == 2, "second download not observed");
                close();
                h.main(() -> {
                    h.field("activeRemoteUser", "other-account");
                    h.call("openRemoteFile", new Class[]{FileItem.class}, comic);
                });
                h.waitText("1 / 4");
                close();
            });
            h.test("identical remote page and thumbnail paths are scoped to the account and revision", () -> {
                configure(source);
                FileItem first = new FileItem("page.png", "/same/page.png", false, 123, 10);
                FileItem newer = new FileItem(first.name, first.path, false, 123, 11);
                ImagePagerSession a = new ImagePagerSession(), b = new ImagePagerSession();
                a.source = (String) h.call("mediaSource", new Class[]{});
                File original = (File) h.call("thumbnailDiskCacheFile", new Class[]{FileItem.class}, first);
                h.main(() -> h.field("activeRemoteUser", "other-account"));
                b.source = (String) h.call("mediaSource", new Class[]{});
                h.require(!original.equals(h.call("thumbnailDiskCacheFile", new Class[]{FileItem.class}, first)), "same thumbnail");
                h.require(!a.pageKey(first).equals(b.pageKey(first)), "shared memory key");
                h.require(!a.pageKey(first).equals(a.pageKey(newer)), "stale revision");
                h.require(!h.call("viewerPageCacheFile", new Class[]{ImagePagerSession.class,FileItem.class}, a, first)
                    .equals(h.call("viewerPageCacheFile", new Class[]{ImagePagerSession.class,FileItem.class}, b, first)), "shared disk page");
            });
            h.test("closing a throttled remote reader closes source sockets and stops bytes",()->{
                configure(source);source.slow=true;source.reads.clear();
                List<FileItem> slowPages=new ArrayList<>();for(int i=0;i<20;i++)slowPages.add(new FileItem("page"+i+".png","/slow/page"+i+".png",false,source.slowImage.length,0));
                h.main(()->h.call("showImageViewer",new Class[]{FileItem.class,File.class,List.class,FileItem.class,String.class},slowPages.get(0),null,slowPages,new FileItem("Slow","/slow",true,0,0),"reader-slow"));
                until(()->source.active.get()>0,"slow source did not start");close();
                until(()->source.active.get()==0,"reader retained source sockets");long stopped=source.bytes.get();Thread.sleep(350);
                h.require(source.bytes.get()==stopped,"reader kept transferring after close");source.slow=false;
            });
            File pdf=new File(root,"hundred.pdf");PdfDocument document=new PdfDocument();
            try{for(int i=0;i<100;i++){PdfDocument.Page p=document.startPage(new PdfDocument.PageInfo.Builder(240,360,i+1).create());p.getCanvas().drawColor(Color.WHITE);document.finishPage(p);}try(OutputStream out=new FileOutputStream(pdf)){document.writeTo(out);}}finally{document.close();}
            h.test("PDF prepares three rendered pages ahead and page bar jumps directly",()->{
                h.main(()->{h.field("remote",false);h.call("showPdfViewer",new Class[]{FileItem.class,File.class},h.item(pdf),pdf);});h.waitText("1 / 100");
                PdfViewerSession session=(PdfViewerSession)h.field("activePdfSession");android.util.LruCache<String,Bitmap> cache=(android.util.LruCache<String,Bitmap>)h.field("viewerBitmapCache");
                until(()->cache.get(session.cacheKeyBase+3)!=null,"PDF next three pages not rendered");
                RecyclerView pager=(RecyclerView)h.field("activePdfPager");List<Integer> visited=new ArrayList<>();int target=seek(pager,.82f,visited);
                until(()->((LinearLayoutManager)pager.getLayoutManager()).findFirstVisibleItemPosition()==target,"PDF target not visible");
                until(()->cache.get(session.cacheKeyBase+(target+3))!=null,"PDF target ahead window not rendered");
                h.require(visited.stream().noneMatch(p->p>3&&p<target-1),"PDF traversed intermediate pages "+visited);close();
            });
            h.test("a page needed now bypasses queued prefetch and cancels obsolete source work",()->priority());
            h.test("binding a distant fling destination waits for selection and then updates its image",()->{
                ExecutorService fg=Executors.newSingleThreadExecutor(),bg=Executors.newSingleThreadExecutor();Map<Integer,Bitmap> cache=new ConcurrentHashMap<>();AtomicBoolean delivered=new AtomicBoolean();ReaderPagePipeline[] p=new ReaderPagePipeline[1];
                try{
                    h.main(()->{p[0]=new ReaderPagePipeline(new ReadScope(),100,fg,bg,i->Bitmap.createBitmap(10,10,Bitmap.Config.ARGB_8888),new ReaderPagePipeline.Cache(){public Bitmap get(int i){return cache.get(i);}public void put(int i,Bitmap b){cache.put(i,b);}});p[0].moveTo(0);p[0].request(70,(bitmap,error)->delivered.set(bitmap!=null));});
                    Thread.sleep(150);h.require(!cache.containsKey(70),"binding started off-window work");h.main(()->p[0].moveTo(70));until(delivered::get,"fling destination stayed in loading state");
                }finally{h.main(()->{if(p[0]!=null)p[0].cancel();});fg.shutdownNow();bg.shutdownNow();}
            });
        }catch(Throwable error){h.failures++;h.report.append("FAIL setup: ").append(error).append('\n');}
        finally{if(h.activity!=null)try{h.main(()->h.activity.finish());}catch(Exception ignored){}}
        Bundle result=new Bundle();result.putString("stream",h.report.toString());result.putInt("failures",h.failures);ins.finish(h.failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    void priority()throws Exception{
        ExecutorService foreground=Executors.newSingleThreadExecutor(),ahead=Executors.newSingleThreadExecutor();
        Map<Integer,Bitmap> cache=new ConcurrentHashMap<>();CountDownLatch blocking=new CountDownLatch(1);AtomicBoolean cancelled=new AtomicBoolean();ReaderPagePipeline[] pipeline=new ReaderPagePipeline[1];
        try{
            h.main(()->{pipeline[0]=new ReaderPagePipeline(new ReadScope(),100,foreground,ahead,index->{
                if(index==1){blocking.countDown();try{Thread.sleep(10000);}catch(InterruptedException expected){cancelled.set(true);throw expected;}}
                return Bitmap.createBitmap(10,10,Bitmap.Config.ARGB_8888);
            },new ReaderPagePipeline.Cache(){public Bitmap get(int i){return cache.get(i);}public void put(int i,Bitmap b){cache.put(i,b);}});pipeline[0].moveTo(0);});
            h.require(blocking.await(3,TimeUnit.SECONDS),"prefetch never started");
            h.main(()->pipeline[0].moveTo(3));until(()->cache.containsKey(3),"current page blocked behind unrelated prefetch");
            until(cancelled::get,"obsolete source was not interrupted");
        }finally{h.main(()->{if(pipeline[0]!=null)pipeline[0].cancel();});foreground.shutdownNow();ahead.shutdownNow();}
    }
    static final class Network implements AutoCloseable{
        final ServerSocket server=new ServerSocket(0,16,InetAddress.getByName("127.0.0.1"));
        final ExecutorService executor=Executors.newCachedThreadPool();final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
        final List<String> listed=new CopyOnWriteArrayList<>(),reads=new CopyOnWriteArrayList<>();
        final AtomicInteger active=new AtomicInteger();final AtomicLong bytes=new AtomicLong();final byte[] image,slowImage,comic;
        volatile boolean closed,slow;
        Network()throws Exception{
            Bitmap bitmap=Bitmap.createBitmap(240,360,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.CYAN);ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.PNG,100,out);bitmap.recycle();image=out.toByteArray();slowImage=Arrays.copyOf(image,4*1024*1024);
            ByteArrayOutputStream book = new ByteArrayOutputStream();
            try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(book)) {
                for (int i = 1; i <= 4; ++i) {
                    zip.putNextEntry(new java.util.zip.ZipEntry("page" + i + ".png"));
                    zip.write(image);
                    zip.closeEntry();
                }
            }
            comic = book.toByteArray();
            executor.execute(()->{while(!closed)try{Socket socket=server.accept();sockets.add(socket);executor.execute(()->control(socket));}catch(Exception ignored){}});
        }
        void control(Socket socket){
            ServerSocket passive=null;long restart=0;
            try(Socket c=socket;BufferedReader input=new BufferedReader(new InputStreamReader(c.getInputStream(),"UTF-8"));PrintWriter reply=new PrintWriter(new OutputStreamWriter(c.getOutputStream(),"UTF-8"),true)){
                send(reply,"220 Fixture");String line;
                while((line=input.readLine())!=null){String[] split=line.split(" ",2);String verb=split[0],path=split.length>1?split[1]:"";
                    switch(verb){
                        case "USER":send(reply,"331 Password");break;case "PASS":send(reply,"230 OK");break;
                        case "FEAT":send(reply,"211-Features");send(reply," UTF8");send(reply,"211 End");break;
                        case "SYST":send(reply,"215 UNIX Type: L8");break;case "PWD":send(reply,"257 \"/\"");break;
                        case "REST":restart=Long.parseLong(path);send(reply,"350 Restart");break;
                        case "PASV":if(passive!=null)passive.close();passive=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));int port=passive.getLocalPort();send(reply,"227 Entering Passive Mode (127,0,0,1,"+port/256+","+port%256+")");break;
                        case "LIST":case "RETR":
                            send(reply,"150 Data");try(Socket data=passive.accept()){sockets.add(data);active.incrementAndGet();try{
                                if(verb.equals("LIST")){listed.add(path);String listing=path.equals("/series")?"drwxr-xr-x 1 qa qa 0 Dec 09 2026 第2巻\r\ndrwxr-xr-x 1 qa qa 0 Dec 09 2026 第1巻\r\n":"-rw-r--r-- 1 qa qa "+image.length+" Dec 09 2026 page1.png\r\n-rw-r--r-- 1 qa qa "+image.length+" Dec 09 2026 page2.png\r\n";data.getOutputStream().write(listing.getBytes("UTF-8"));}
                                else{reads.add(path);byte[] payload=path.endsWith(".cbz")?comic:slow?slowImage:image;for(int offset=(int)restart;offset<payload.length;offset+=4096){int n=Math.min(4096,payload.length-offset);data.getOutputStream().write(payload,offset,n);data.getOutputStream().flush();bytes.addAndGet(n);if(slow)Thread.sleep(12);}restart=0;}
                            }finally{active.decrementAndGet();sockets.remove(data);}}send(reply,"226 Complete");break;
                        case "QUIT":send(reply,"221 Bye");return;default:send(reply,"200 OK");
                    }
                }
            }catch(Exception expected){}finally{sockets.remove(socket);if(passive!=null)try{passive.close();}catch(Exception ignored){}}
        }
        static void send(PrintWriter out,String line){out.print(line+"\r\n");out.flush();}
        public void close(){closed=true;try{server.close();}catch(Exception ignored){}for(Socket socket:sockets)try{socket.close();}catch(Exception ignored){}executor.shutdownNow();}
    }
}
