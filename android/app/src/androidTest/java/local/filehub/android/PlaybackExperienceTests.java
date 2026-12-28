package local.filehub.android;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.os.Bundle;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** Actual production player, URI data source, UI and service; generated content only. */
final class PlaybackExperienceTests {
    final Instrumentation ins;
    final FilnioExtendedTests h;
    File folder;
    final List<FileItem> items=new ArrayList<>();
    final List<Uri> uris=new ArrayList<>();
    PlaybackExperienceTests(Instrumentation ins) {this.ins=ins;h=new FilnioExtendedTests(ins);}
    <T>T value(Callable<T> action)throws Exception {
        AtomicReference<T> result=new AtomicReference<>();h.main(()->result.set(action.call()));return result.get();
    }
    void until(Callable<Boolean> action,String message)throws Exception {
        long end=System.currentTimeMillis()+15000;
        while(System.currentTimeMillis()<end){if(action.call())return;Thread.sleep(40);}
        throw new Exception(message);
    }
    ExoPlayer player()throws Exception{return value(PlaybackEngine::peek);}
    void test(String name,FilnioExtendedTests.Checked action){
        android.util.Log.i("FILNIOExperience","START "+name);
        h.test(name,action);
        android.util.Log.i("FILNIOExperience",h.report.toString().substring(h.report.toString().lastIndexOf('\n',Math.max(0,h.report.length()-2))+1));
    }
    boolean clickResume(AccessibilityNodeInfo node,String name){
        if(node==null)return false;
        String description=String.valueOf(node.getContentDescription());
        if((description.equals("途中から再開 "+name)||description.equals("Resume "+name))&&node.isClickable())return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        for(int i=0;i<node.getChildCount();i++)if(clickResume(node.getChild(i),name))return true;
        return false;
    }
    boolean clickPlayerClose(AccessibilityNodeInfo node){
        if(node==null)return false;
        String description=String.valueOf(node.getContentDescription());
        if((description.equals("Close player")||description.equals("プレーヤーを閉じる"))&&node.isClickable())return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        for(int i=0;i<node.getChildCount();i++)if(clickPlayerClose(node.getChild(i)))return true;
        return false;
    }
    boolean clickAction(AccessibilityNodeInfo node,String text){
        if(node==null)return false;
        if(text.equals(String.valueOf(node.getText()))||text.equals(String.valueOf(node.getContentDescription()))){
            AccessibilityNodeInfo target=node;
            while(target!=null){if(target.isClickable())return target.performAction(AccessibilityNodeInfo.ACTION_CLICK);target=target.getParent();}
        }
        for(int i=0;i<node.getChildCount();i++)if(clickAction(node.getChild(i),text))return true;
        return false;
    }
    void fixture()throws Exception {
        folder=new File(ins.getTargetContext().getCacheDir(),"audio-experience");folder.mkdirs();
        for(int i=0;i<3;i++){
            File file=new File(folder,"track-"+(i+1)+".wav");
            if(!file.isFile()){
                int sampleRate=22050, count=sampleRate*90;
                ByteBuffer header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
                header.put("RIFF".getBytes("US-ASCII")).putInt(36+count*2).put("WAVEfmt ".getBytes("US-ASCII"))
                    .putInt(16).putShort((short)1).putShort((short)1).putInt(sampleRate).putInt(sampleRate*2)
                    .putShort((short)2).putShort((short)16).put("data".getBytes("US-ASCII")).putInt(count*2);
                try(OutputStream output=new FileOutputStream(file)){
                    output.write(header.array());ByteBuffer block=ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
                    for(int sample=0;sample<count;sample++){block.putShort((short)(Math.sin(sample*2*Math.PI*(220+i*110)/sampleRate)*2500));if(!block.hasRemaining()){output.write(block.array());block.clear();}}
                    if(block.position()>0)output.write(block.array(),0,block.position());
                }
            }
            Uri uri=FileProvider.getUriForFile(ins.getTargetContext(),"app.filnio.android.files",file);
            uris.add(uri);items.add(new FileItem(file.getName(),uri.toString(),false,file.length(),file.lastModified()));
        }
    }
    void startQueue()throws Exception {
        h.main(()->{
            h.call("stopActiveAudio",new Class[]{});
            PlaybackEngine.clearSavedQueue();
            ins.getTargetContext().getSharedPreferences(PlaybackQueueStore.PREFS,0).edit().clear().commit();
            h.field("remote",false);h.field("browseHome",false);h.field("bookshelfMode",false);h.field("typeFilter","all");h.field("filterQuery","");
            h.call("render",new Class[]{List.class},items);
            h.call("showAudioPlayer",new Class[]{FileItem.class,Uri.class,String.class,String.class},items.get(0),uris.get(0),"content:"+uris.get(0),"");
        });
        until(()->value(()->PlaybackEngine.peek()!=null&&PlaybackEngine.peek().isPlaying()),"content audio did not start");
    }
    void run(String phase){
        Locale original=Locale.getDefault();Locale.setDefault(Locale.JAPAN);
        try {
            h.activity=(MainActivity)ins.startActivitySync(new Intent(ins.getTargetContext(),MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            h.main(()->Locale.setDefault(Locale.JAPAN));
            fixture();
            if("verify".equals(phase)){
                test("cold process restores full content queue paused at its selected track and position",()->{
                    h.main(()->h.call("restoreAudioUiFromService",new Class[]{}));
                    ExoPlayer player=player();h.require(player!=null,"saved player missing");
                    until(()->value(()->PlaybackService.isRunning()&&PlaybackService.player()==player),"cold restored controls have no media service");
                    h.require(value(()->player.getMediaItemCount()==3&&player.getCurrentMediaItemIndex()==1),"wrong cold queue/index");
                    h.require(value(()->Math.abs(player.getCurrentPosition()-22000)<500&&!player.getPlayWhenReady()),"cold position or unexpected autoplay");
                    h.require(value(()->Math.abs(player.getPlaybackParameters().speed-1.25f)<.01f&&player.getRepeatMode()==Player.REPEAT_MODE_ALL),"cold speed/repeat lost");
                    h.require(((List<?>)h.field("activeAudioQueue")).size()==3,"cold UI lost queue");
                    h.main(()->h.call("openLocal",new Class[]{String.class,String.class},new File(folder,"ColdBooks").getAbsolutePath(),"ColdBooks"));
                    until(()->Boolean.TRUE.equals(h.field("bookshelfMode")),"folder default lost after process death");
                    h.main(()->h.call("reopenActiveAudioPlayer",new Class[]{}));
                    until(()->clickAction(ins.getUiAutomation().getRootInActiveWindow(),"Play")||clickAction(ins.getUiAutomation().getRootInActiveWindow(),"再生"),"cold full-player resume control missing");
                    until(()->value(player::isPlaying),"cold content playback did not resume");
                    h.require(value(()->player.getCurrentPosition()>=22000),"cold queue restarted from zero");
                });
            }else{
                startQueue();
                if("seed".equals(phase)){
                    test("seed resumable content queue for force-stop and cold-process verification",()->{
                        ExoPlayer player=player();
                        File coldBooks=new File(folder,"ColdBooks");coldBooks.mkdirs();
                        h.main(()->{h.field("remote",false);h.call("setFolderViewMode",new Class[]{FileItem.class,int.class},new FileItem("ColdBooks",coldBooks.getAbsolutePath(),true,0,0),3);});
                        h.main(()->{player.pause();player.seekTo(1,22000);player.setPlaybackSpeed(1.25f);player.setRepeatMode(Player.REPEAT_MODE_ALL);PlaybackEngine.save();});
                        Thread.sleep(300);
                        PlaybackQueueStore.Snapshot saved=new PlaybackQueueStore(ins.getTargetContext()).load();
                        h.require(saved!=null&&saved.items.size()==3&&saved.index==1&&saved.position==22000,"seed state not stored");
                    });
                }else{
                    test("same queue item resumes at the current position, rather than jumping to its beginning",()->{
                        ExoPlayer player=player();
                        h.main(()->{player.seekTo(0,12500);player.pause();PlaybackEngine.save();h.call("showAudioQueueEditor",new Class[]{});});
                        until(()->clickResume(ins.getUiAutomation().getRootInActiveWindow(),items.get(0).name),"resume row missing");
                        until(()->value(player::isPlaying),"queue did not resume");
                        h.require(value(()->player.getCurrentMediaItemIndex()==0&&player.getCurrentPosition()>=12500),"same queue row reset playback");
                    });
                    test("another app takes audio focus; queue survives and explicitly resumes afterwards",()->{
                        ExoPlayer player=player();h.main(()->{player.seekTo(1,18000);PlaybackEngine.resume(player,1);});
                        until(()->value(player::isPlaying),"second track did not start");
                        Intent movie=new Intent().setClassName(ins.getContext().getPackageName(),FocusStealerActivity.class.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        ins.getContext().startActivity(movie);
                        until(()->value(()->!player.getPlayWhenReady()&&player.getPlaybackState()==Player.STATE_IDLE),"movie focus did not suspend audio/read loading");
                        long position=value(player::getCurrentPosition);
                        h.require(position>=18000,"focus loss reset the track");
                        h.require(value(()->player.getMediaItemCount()==3),"focus loss erased queue");
                        ins.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                        until(()->{AccessibilityNodeInfo root=ins.getUiAutomation().getRootInActiveWindow();return root!=null&&"app.filnio.android".contentEquals(root.getPackageName());},"app did not return from movie fixture");
                        h.require(value(()->!player.getPlayWhenReady()),"returning stole focus and autoplayed");
                        h.main(()->h.call("resumeAudioQueueIndex",new Class[]{int.class},1));
                        until(()->value(player::isPlaying),"audio did not resume after external focus");
                        h.require(value(()->player.getCurrentPosition()>=position),"resume lost focus-interruption position");
                    });
                    test("queue order, selected item, per-track positions, speed and repeat are durably saved",()->{
                        ExoPlayer player=player();
                        h.main(()->{player.pause();player.moveMediaItem(0,2);player.seekTo(1,23700);player.setPlaybackSpeed(1.25f);player.setRepeatMode(Player.REPEAT_MODE_ALL);PlaybackEngine.save();});
                        PlaybackQueueStore.Snapshot saved=new PlaybackQueueStore(ins.getTargetContext()).load();
                        h.require(saved!=null&&saved.items.size()==3&&saved.index==1,"queue size/index changed");
                        h.require(saved.items.get(0).mediaId.equals(items.get(1).path)&&saved.items.get(2).mediaId.equals(items.get(0).path),"queue reorder lost");
                        h.require(Math.abs(saved.position-23700)<500,"saved position wrong");
                        h.require(Math.abs(saved.speed-1.25f)<.01&&saved.repeatMode==Player.REPEAT_MODE_ALL,"speed/repeat lost");
                        h.main(()->h.call("resumeAudioQueueIndex",new Class[]{int.class},2));
                        until(()->value(player::isPlaying),"earlier track did not resume");
                        h.require(value(()->player.getCurrentPosition()>=12500),"earlier track lost its own position");
                    });
                    test("closing the player sheet retains the queue and mini-player",()->{
                        h.main(()->h.call("reopenActiveAudioPlayer",new Class[]{}));
                        until(()->clickPlayerClose(ins.getUiAutomation().getRootInActiveWindow()),"player close action missing");
                        h.require(value(()->PlaybackEngine.peek().getMediaItemCount()==3),"closing sheet cleared queue");
                        h.require(h.field("activeAudioPlayer")!=null,"closing sheet detached all controls");
                    });
                    test("media session resumes a stopped queue after a sustained pause without a service-start crash",()->{
                        ExoPlayer player=player();
                        com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController> connection=value(()->
                            new androidx.media3.session.MediaController.Builder(ins.getTargetContext(),new androidx.media3.session.SessionToken(ins.getTargetContext(),
                                new ComponentName(ins.getTargetContext(),PlaybackService.class))).buildAsync());
                        androidx.media3.session.MediaController controller=connection.get(10,java.util.concurrent.TimeUnit.SECONDS);
                        try{
                            h.main(()->{player.pause();player.stop();});
                            long position=value(player::getCurrentPosition);
                            Thread.sleep(6500);
                            h.main(controller::play);
                            until(()->value(player::isPlaying),"notification/session command did not prepare stopped queue");
                            h.require(value(()->player.getCurrentPosition()>=position&&player.getMediaItemCount()==3),"session resume lost queue/position");
                        }finally{h.main(controller::release);}
                    });
                    test("local, remote account and Drive folder defaults are isolated and persistent",()->{
                        android.content.SharedPreferences prefs=ins.getTargetContext().getSharedPreferences("folder-view-fixture",0);
                        prefs.edit().clear().commit();FolderViewPreferences views=new FolderViewPreferences(prefs);
                        String local=FolderViewPreferences.identity("/storage/emulated/0/Books","");
                        String remote=FolderViewPreferences.identity("/Books/","smb|NAS|445|alice");
                        String other=FolderViewPreferences.identity("/Books","smb|NAS|445|bob");
                        String drive=FolderViewPreferences.identity("content://drive.fixture/tree/root/document/book-id","");
                        String sameDrive=FolderViewPreferences.identity("content://drive.fixture/tree/book-id/document/book-id","");
                        views.set(local,3);views.set(remote,2);views.set(drive,3);
                        views=new FolderViewPreferences(prefs);
                        h.require(views.get(local)==3&&views.get(remote)==2&&views.get(other)==null,"folder/account defaults leaked");
                        h.require(views.get(sameDrive)==3,"Drive grant tree changed folder identity");
                        views.remove(drive);h.require(views.get(drive)==null&&views.get(local)==3,"reset changed another folder");
                    });
                    test("folder action saves bookshelf default, other folders keep their own view, and reset works",()->{
                        File books=new File(folder,"Books"),other=new File(folder,"Ordinary");books.mkdirs();other.mkdirs();
                        FileItem book=new FileItem("Books",books.getAbsolutePath(),true,0,0);
                        h.main(()->{h.field("remote",false);h.field("currentPath",folder.getAbsolutePath());h.call("showFileActions",new Class[]{FileItem.class},book);});
                        until(()->clickAction(ins.getUiAutomation().getRootInActiveWindow(),"このフォルダーは本棚で開く")
                            ||clickAction(ins.getUiAutomation().getRootInActiveWindow(),"Always open this folder as a bookshelf"),"folder bookshelf action missing");
                        h.main(()->h.call("openLocal",new Class[]{String.class,String.class},books.getAbsolutePath(),"Books"));
                        until(()->Boolean.TRUE.equals(h.field("bookshelfMode")),"folder did not default to bookshelf");
                        h.main(()->h.call("openLocal",new Class[]{String.class,String.class},other.getAbsolutePath(),"Ordinary"));
                        until(()->other.getAbsolutePath().equals(h.field("currentPath")),"other folder did not open");
                        h.main(()->h.require(!Boolean.TRUE.equals(h.field("bookshelfMode")),"bookshelf leaked to an unconfigured folder"));
                        h.main(()->h.call("openLocal",new Class[]{String.class,String.class},books.getAbsolutePath(),"Books"));
                        until(()->Boolean.TRUE.equals(h.field("bookshelfMode")),"bookshelf default did not persist on revisit");
                        h.main(()->h.call("resetFolderViewMode",new Class[]{}));
                        h.require(!Boolean.TRUE.equals(h.field("bookshelfMode")),"folder default did not reset");
                    });
                }
            }
        }catch(Throwable error){h.failures++;h.report.append("FAIL setup: ").append(error).append('\n');}
        finally{Locale.setDefault(original);if(h.activity!=null)try{h.main(()->{PlaybackEngine.save();h.call("detachAudioUiFromService",new Class[]{});h.activity.finish();});}catch(Exception ignored){}}
        Bundle result=new Bundle();result.putString("stream",h.report.toString());result.putInt("failures",h.failures);
        ins.finish(h.failures==0?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
}
