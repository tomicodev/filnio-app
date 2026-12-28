package local.filehub.android;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.ExecutorService;

/** Main-thread scheduler: one current page, three ahead and one behind; source reads remain cancellable. */
final class ReaderPagePipeline {
    interface Loader { Bitmap load(int index) throws Exception; }
    interface Cache { Bitmap get(int index); void put(int index,Bitmap bitmap); }
    interface Result { void ready(Bitmap bitmap,String error); }
    final ReadScope owner;
    private final int count;
    private final ExecutorService foreground,prefetch;
    private final Loader loader;
    private final Cache cache;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<Integer,Request> requests=new HashMap<>();
    private final Map<Integer,List<Result>> deferred=new HashMap<>();
    private int current,direction=1;
    private final class Request {
        final int index;final ReadScope scope=owner.child();final List<Result> listeners=new ArrayList<>();
        boolean started,cancelled,foreground;
        Request(int index,boolean foreground){this.index=index;this.foreground=foreground;}
    }
    ReaderPagePipeline(ReadScope owner,int count,ExecutorService foreground,ExecutorService prefetch,Loader loader,Cache cache){
        this.owner=owner;this.count=count;this.foreground=foreground;this.prefetch=prefetch;this.loader=loader;this.cache=cache;
    }
    boolean isCancelled(){return owner.isCancelled();}
    private boolean wanted(int index){int delta=(index-current)*direction;return index>=0&&index<count&&delta>=-1&&delta<=3;}
    void moveTo(int index){
        if(index<0||index>=count)return;
        if(index!=current)direction=index>current?1:-1;
        current=index;
        deferred.keySet().removeIf(page -> !wanted(page));
        Iterator<Request> iterator=requests.values().iterator();
        while(iterator.hasNext()){
            Request r=iterator.next();if(wanted(r.index))continue;
            synchronized(r){r.cancelled=true;}r.scope.cancel();r.listeners.clear();iterator.remove();
        }
        request(index,null);
        for(int ahead=1;ahead<=3;ahead++)request(index+direction*ahead,null);
        request(index-direction,null);
    }
    void request(int index,Result listener){
        if(owner.isCancelled()||index<0||index>=count)return;
        // RecyclerView can bind a fling destination before its idle/selection callback.
        // Retain its subscription, but do not start off-window source work.
        if(!wanted(index)){if(listener!=null)deferred.computeIfAbsent(index,key->new ArrayList<>()).add(listener);return;}
        List<Result> waiting=deferred.remove(index);
        Bitmap hit=cache.get(index);
        if(hit!=null&&!hit.isRecycled()){if(waiting!=null)for(Result callback:waiting)callback.ready(hit,null);if(listener!=null)listener.ready(hit,null);return;}
        boolean urgent=index==current;
        Request r=requests.get(index);
        if(r!=null&&urgent&&!r.foreground){
            synchronized(r){
                if(!r.started){r.cancelled=true;r.scope.cancel();requests.remove(index);Request promoted=new Request(index,true);promoted.listeners.addAll(r.listeners);r.listeners.clear();r=promoted;}
            }
        }
        if(r!=null&&requests.get(index)==r){if(waiting!=null)r.listeners.addAll(waiting);if(listener!=null)r.listeners.add(listener);return;}
        if(r==null)r=new Request(index,urgent);
        if(waiting!=null)r.listeners.addAll(waiting);if(listener!=null)r.listeners.add(listener);requests.put(index,r);Request task=r;
        if(!task.scope.execute(task.foreground?foreground:prefetch,()->{
            synchronized(task){if(task.cancelled)return;task.started=true;}
            Bitmap bitmap=null;String error=null;
            try{ReadScope.checkCurrent();bitmap=cache.get(index);if(bitmap==null)bitmap=loader.load(index);ReadScope.checkCurrent();if(bitmap==null)error="Image preview unavailable";}
            catch(Exception ex){error=ex.getMessage()==null?"Page failed to load":ex.getMessage();}
            Bitmap result=bitmap;String failure=error;
            main.post(()->{
                if(task.scope.isCancelled()||requests.get(index)!=task){if(result!=null&&cache.get(index)!=result&&!result.isRecycled())result.recycle();return;}
                requests.remove(index);if(result!=null)cache.put(index,result);
                for(Result callback:new ArrayList<>(task.listeners))callback.ready(result,failure);
                task.listeners.clear();
                task.scope.cancel();
            });
        })) {requests.remove(index);task.scope.cancel();for(Result callback:task.listeners)callback.ready(null,"Reader is busy; retry the page");task.listeners.clear();}
    }
    void cancel(){owner.cancel();for(Request r:requests.values())r.listeners.clear();requests.clear();deferred.clear();}
}
