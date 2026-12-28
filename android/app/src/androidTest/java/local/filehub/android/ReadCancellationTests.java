package local.filehub.android;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.Bundle;
import android.view.KeyEvent;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Real production clients and UI lifetimes against a throttled, disposable loopback server. */
final class ReadCancellationTests {
    private final Instrumentation ins;
    private MainActivity activity;
    private final StringBuilder report = new StringBuilder();
    private int failures;
    ReadCancellationTests(Instrumentation ins) { this.ins = ins; }
    interface Checked { void run() throws Exception; }
    void test(String name, Checked action) {
        try { action.run(); report.append("PASS ").append(name).append('\n'); }
        catch (Throwable error) { failures++; report.append("FAIL ").append(name).append(": ").append(error).append('\n'); }
    }
    Object field(String name) throws Exception { Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); return f.get(activity); }
    void field(String name, Object value) throws Exception { Field f = MainActivity.class.getDeclaredField(name); f.setAccessible(true); f.set(activity,value); }
    Object call(String name, Class<?>[] types, Object... args) throws Exception {
        Method method = MainActivity.class.getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(activity,args);
    }
    void main(Checked action) throws Exception {
        AtomicReference<Throwable> error = new AtomicReference<>();
        ins.runOnMainSync(() -> { try { action.run(); } catch (Throwable e) { error.set(e); } });
        if (error.get()!=null) throw new Exception(error.get());
    }
    void require(boolean condition, String message) throws Exception { if (!condition) throw new Exception(message); }
    void until(Callable<Boolean> condition, String message) throws Exception {
        long end = System.currentTimeMillis()+6000;
        while(System.currentTimeMillis()<end) { if(condition.call()) return; Thread.sleep(30); }
        throw new Exception(message);
    }
    void configure(FtpFixture ftp) throws Exception {
        main(() -> {
            call("showStartPage",new Class[]{});
            call("rememberActiveRemote",new Class[]{String.class,String.class,int.class,String.class,String.class,String.class},"ftp","127.0.0.1",ftp.port(),"fixture","fixture","");
            field("activeRemoteHostSpec", "127.0.0.1"); field("remote",true); field("remoteLabel","QA loopback"); field("currentPath","/books");
            field("bookshelfMode",true);
        });
    }
    void assertStopped(FtpFixture ftp, String context) throws Exception {
        until(() -> ftp.dataActive.get()==0, context+" kept its data connection");
        long stopped=ftp.bytes.get(); int commands=ftp.commands.get(); Thread.sleep(350);
        require(stopped==ftp.bytes.get(), context+" continued bytes after cancellation");
        require(commands==ftp.commands.get(), context+" issued a retry after cancellation");
        report.append("  sender byte counter stable at ").append(stopped).append("; active data sockets 0\n");
    }
    void run() {
        try {
            activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            try (FtpFixture ftp = new FtpFixture()) {
                test("Back from a stalled folder closes its actual LIST socket and queued work; reopening succeeds", () -> {
                    configure(ftp); ftp.stallList=true;
                    main(() -> call("openRemote",new Class[]{String.class,String.class},"/books","Books"));
                    until(() -> ftp.dataActive.get()>0,"LIST did not start");
                    main(() -> call("goBack",new Class[]{}));
                    assertStopped(ftp,"folder LIST");
                    require("filehub://start".equals(field("currentPath")),"late folder callback replaced Home");
                    ftp.stallList=false; configure(ftp);
                    main(() -> call("openRemote",new Class[]{String.class,String.class},"/books","Books"));
                    until(() -> ((List<?>)field("lastEntries")).stream().anyMatch(row -> ((FileItem)row).name.equals("page01.jpg")),"reopened folder did not list");
                });
                test("Cancelling preview preparation stops RETR and never opens a late book", () -> {
                    configure(ftp); ftp.slow=true;
                    main(() -> call("openRemoteFile",new Class[]{FileItem.class},new FileItem("qa-book.cbz","/books/qa-book.cbz",false,ftp.payload.length,0)));
                    until(() -> ftp.dataActive.get()>0,"preview RETR did not start");
                    main(() -> call("goBack",new Class[]{})); assertStopped(ftp,"book preparation");
                    require("filehub://start".equals(field("currentPath")),"cancelled preview changed the browser");
                    require(field("activeImageSession")==null,"cancelled preview opened a reader");
                });
                test("Cancelling initial connection stops its listing and cannot publish a stale server", () -> {
                    configure(ftp); ftp.stallList=true;
                    main(() -> call("connectRemote",new Class[]{String.class,String.class,String.class,int.class,String.class,String.class,String.class,String.class},"ftp","Cancelled connection","127.0.0.1",ftp.port(),"fixture","fixture","","/books"));
                    until(()->ftp.dataActive.get()>0,"initial connection LIST did not start");
                    main(()->call("goBack",new Class[]{}));
                    assertStopped(ftp,"initial connection");
                    require("filehub://start".equals(field("currentPath")),"cancelled connection replaced Home");
                    require(!"Cancelled connection".equals(field("remoteLabel")),"cancelled server was published");
                    ftp.stallList=false;
                });
                test("Closing image book cancels current page, adjacent preloads and next-folder reads", () -> {
                    configure(ftp); ftp.slow=true;
                    List<FileItem> pages = new ArrayList<>();
                    for(int i=1;i<=3;i++) pages.add(new FileItem("page0"+i+".jpg","/books/reader-"+System.nanoTime()+"-"+i+".jpg",false,ftp.payload.length,0));
                    main(() -> call("showImageViewer",new Class[]{FileItem.class,File.class,List.class,FileItem.class,String.class},pages.get(0),null,pages,new FileItem("Book","/books",true,0,0),"read-cancel-qa"));
                    until(() -> ftp.dataActive.get()>0,"reader page RETR did not start");
                    ImagePagerSession session=(ImagePagerSession)field("activeImageSession");
                    ins.waitForIdleSync();
                    until(() -> new FilnioExtendedTests(ins).clickClose(ins.getUiAutomation().getRootInActiveWindow()),"reader close button was missing");
                    until(() -> session.reads.isCancelled(),"dialog dismissal did not cancel its reads");
                    assertStopped(ftp,"reader and prefetch");
                    require(field("activeImageSession")==null,"closed reader retained its session");
                    File folder=new File(ins.getTargetContext().getCacheDir(),"viewer-pages");
                    until(() -> folder.listFiles((dir,name)->name.endsWith(".part")).length==0,"cancelled reader left partial page files");
                });
                test("Shelf thumbnail detach cancels in-flight RETR, with no fallback or retry", () -> {
                    configure(ftp); ftp.slow=true;
                    android.widget.ImageView image=new android.widget.ImageView(activity);
                    FileItem page=new FileItem("cover.jpg","/books/cover-"+System.nanoTime()+".jpg",false,ftp.payload.length,0);
                    main(() -> {image.setTag(page.path); call("loadThumbnail",new Class[]{FileItem.class,android.widget.ImageView.class},page,image);});
                    until(() -> ftp.dataActive.get()>0,"thumbnail RETR did not start");
                    main(() -> call("cancelThumbnail",new Class[]{android.widget.ImageView.class},image));
                    assertStopped(ftp,"shelf cover");
                });
                test("Leaving the app cancels a pending read without waiting for its network timeout", () -> {
                    configure(ftp); ftp.slow=true;
                    main(() -> call("openRemoteFile",new Class[]{FileItem.class},new FileItem("background.cbz","/books/background-"+System.nanoTime()+".cbz",false,ftp.payload.length,0)));
                    until(() -> ftp.dataActive.get()>0,"background RETR did not start");
                    ins.sendKeyDownUpSync(KeyEvent.KEYCODE_HOME);
                    assertStopped(ftp,"background preparation");
                    main(() -> activity.startActivity(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
                    until(() -> activity.hasWindowFocus(),"browser did not return after leaving the app");
                });
                test("Closing one media stream stops its source transfer and preserves another registered item", () -> {
                    configure(ftp); ftp.slow=true;
                    FileItem video=new FileItem("video.mp4","/books/video.mp4",false,ftp.payload.length,0);
                    FileItem audio=new FileItem("audio.mp3","/books/audio.mp3",false,ftp.payload.length,0);
                    android.net.Uri uri=(android.net.Uri)call("remoteStreamUri",new Class[]{FileItem.class},video);
                    call("remoteStreamUri",new Class[]{FileItem.class},audio);
                    CountDownLatch stopped=new CountDownLatch(1);
                    Thread consumer=new Thread(()->{try {java.net.HttpURLConnection connection=(java.net.HttpURLConnection)new URL(uri.toString()).openConnection();connection.setReadTimeout(4000);try(InputStream input=connection.getInputStream()){byte[] b=new byte[4096];while(input.read(b)>=0){}}finally{connection.disconnect();}}catch(Exception expected){}finally{stopped.countDown();}});
                    consumer.start();
                    until(()->ftp.dataActive.get()>0,"stream RETR did not start");
                    main(()->call("revokeRemoteStream",new Class[]{FileItem.class},video));
                    assertStopped(ftp,"closed video stream");
                    require(stopped.await(3,TimeUnit.SECONDS),"HTTP request did not terminate");
                    Map<?,?> streams=(Map<?,?>)field("remoteStreamItems");
                    require(streams.size()==1&&((StreamItem)streams.values().iterator().next()).item.path.equals(audio.path),"closing video removed unrelated audio");
                    main(()->call("revokeRemoteStream",new Class[]{FileItem.class},audio));
                });
            }
            test("A completed empty SAF folder is returned after exactly one query", () -> {
                AtomicInteger queries=new AtomicInteger();
                ContentProvider provider=new ContentProvider() {
                    public boolean onCreate(){return true;}
                    public android.database.Cursor query(android.net.Uri uri,String[] columns,String selection,String[] args,String sort){queries.incrementAndGet();return new android.database.MatrixCursor(columns);}
                    public String getType(android.net.Uri uri){return "vnd.android.document/directory";}
                    public android.net.Uri insert(android.net.Uri uri,ContentValues values){throw new UnsupportedOperationException();}
                    public int update(android.net.Uri uri,ContentValues values,String selection,String[] args){throw new UnsupportedOperationException();}
                    public int delete(android.net.Uri uri,String selection,String[] args){throw new UnsupportedOperationException();}
                };
                ReadScope scope=new ReadScope();
                try {
                    android.content.pm.ProviderInfo info=new android.content.pm.ProviderInfo();
                    info.authority="app.filnio.android.files";
                    provider.attachInfo(ins.getTargetContext(),info);
                    long start=System.currentTimeMillis();
                    List<FileItem> entries=scope.call(()->DocumentFolderRead.read(ContentResolver.wrap(provider),android.net.Uri.parse("content://app.filnio.android.files/tree/empty/document/empty")));
                    require(entries.isEmpty()&&queries.get()==1,"empty folder was polled repeatedly");
                    require(System.currentTimeMillis()-start<1500,"completed empty folder unnecessarily waited");
                }finally{scope.cancel();}
            });
            test("SMB negotiation blackhole is aborted at the actual TCP connection", () -> {
                try(ServerSocket server=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"))) {
                    ExecutorService worker=Executors.newFixedThreadPool(2); ReadScope scope=new ReadScope();
                    CountDownLatch negotiated=new CountDownLatch(1), disconnected=new CountDownLatch(1);
                    try {
                        worker.execute(() -> {try(Socket socket=server.accept()) {byte[] b=new byte[4096]; if(socket.getInputStream().read(b)>0) negotiated.countDown(); while(socket.getInputStream().read(b)>=0){} disconnected.countDown();}catch(Exception expected){disconnected.countDown();}});
                        scope.execute(worker, () -> {SmbClient client=new SmbClient();try(ReadScope.Resource resource=scope.track(client::abort)){client.connect("127.0.0.1",server.getLocalPort(),"fixture","fixture","","");client.list("/QA");}catch(Exception expected){}finally{client.abort();}});
                        require(negotiated.await(5,TimeUnit.SECONDS),"SMB negotiation did not start");
                        scope.cancel(); require(disconnected.await(3,TimeUnit.SECONDS),"SMB socket remained open waiting for timeout");
                    }finally{scope.cancel();worker.shutdownNow();}
                }
            });
        } catch(Throwable error) {failures++; report.append("FAIL setup: ").append(error).append('\n');}
        finally { if(activity!=null) try {main(()->{call("showStartPage",new Class[]{});activity.finish();});}catch(Exception ignored){} }
        Bundle result=new Bundle(); result.putString("stream",report.toString());result.putInt("failures",failures);
        ins.finish(failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }

    private static final class FtpFixture implements AutoCloseable {
        final ServerSocket server=new ServerSocket(0,16,InetAddress.getByName("127.0.0.1"));
        final ExecutorService threads=Executors.newCachedThreadPool();
        final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
        final AtomicLong bytes=new AtomicLong(); final AtomicInteger dataActive=new AtomicInteger(),commands=new AtomicInteger();
        final byte[] payload;
        volatile boolean closed,slow=true,stallList;
        FtpFixture() throws Exception {
            Bitmap bitmap=Bitmap.createBitmap(96,96,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.BLUE);
            ByteArrayOutputStream out=new ByteArrayOutputStream();bitmap.compress(Bitmap.CompressFormat.JPEG,90,out);bitmap.recycle();
            payload=Arrays.copyOf(out.toByteArray(),4*1024*1024);
            threads.execute(()->{while(!closed)try{Socket socket=server.accept();sockets.add(socket);threads.execute(()->control(socket));}catch(Exception e){if(!closed)throw new RuntimeException(e);}});
        }
        int port(){return server.getLocalPort();}
        void control(Socket socket) {
            ServerSocket passive=null;
            try(Socket control=socket; BufferedReader input=new BufferedReader(new InputStreamReader(control.getInputStream(),"UTF-8"));PrintWriter reply=new PrintWriter(new OutputStreamWriter(control.getOutputStream(),"UTF-8"),true)) {
                send(reply,"220 Fixture"); String line;
                while((line=input.readLine())!=null) {
                    commands.incrementAndGet(); String verb=line.split(" ",2)[0].toUpperCase(Locale.US);
                    if(verb.equals("USER"))send(reply,"331 Password");
                    else if(verb.equals("PASS"))send(reply,"230 OK");
                    else if(verb.equals("FEAT")){send(reply,"211-Features");send(reply," UTF8");send(reply,"211 End");}
                    else if(verb.equals("SYST"))send(reply,"215 UNIX Type: L8");
                    else if(verb.equals("PWD"))send(reply,"257 \"/books\"");
                    else if(verb.equals("PASV")){if(passive!=null)passive.close();passive=new ServerSocket(0,8,InetAddress.getByName("127.0.0.1"));int p=passive.getLocalPort();send(reply,"227 Entering Passive Mode (127,0,0,1,"+(p/256)+","+(p%256)+")");}
                    else if(verb.equals("LIST")||verb.equals("RETR")){
                        send(reply,"150 Data");
                        try(Socket data=passive.accept()) {
                            sockets.add(data); dataActive.incrementAndGet();
                            try {
                                if(verb.equals("LIST")){
                                    if(stallList){while(!closed){data.getOutputStream().write(' ');data.getOutputStream().flush();Thread.sleep(20);}}
                                    else data.getOutputStream().write(("-rw-r--r-- 1 qa qa "+payload.length+" Dec 03 2026 page01.jpg\r\n").getBytes("UTF-8"));
                                }else for(int offset=0;offset<payload.length;offset+=4096){int n=Math.min(4096,payload.length-offset);data.getOutputStream().write(payload,offset,n);data.getOutputStream().flush();bytes.addAndGet(n);if(slow)Thread.sleep(12);}
                            }finally{dataActive.decrementAndGet();sockets.remove(data);}
                        }
                        send(reply,"226 Complete");
                    } else if(verb.equals("QUIT")){send(reply,"221 Bye");return;}
                    else send(reply,"200 OK");
                }
            }catch(Exception expected){}finally{sockets.remove(socket);if(passive!=null)try{passive.close();}catch(Exception ignored){}}
        }
        static void send(PrintWriter reply,String text){reply.print(text+"\r\n");reply.flush();}
        public void close(){closed=true;try{server.close();}catch(Exception ignored){}for(Socket s:sockets)try{s.close();}catch(Exception ignored){}threads.shutdownNow();}
    }
}
