package local.filehub.android;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

/** Small, local reading index. Updating or displaying it never enumerates a remote folder. */
final class BookProgressStore {
    private final SharedPreferences prefs;
    private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
    private final LinkedHashMap<String,Folder> folders=new LinkedHashMap<>();
    static final class Entry {
        final String id,parentTitle,legacyPreference;
        final FileItem item;
        final List<String> ancestors;
        final int page,total;
        final long updated;
        final boolean opened,complete;
        Entry(String id,FileItem item,List<String> ancestors,String parentTitle,String legacyPreference,int page,int total,long updated,boolean opened,boolean complete){
            this.id=id;this.item=item;this.ancestors=ancestors;this.parentTitle=parentTitle;this.legacyPreference=legacyPreference;
            this.page=Math.max(0,page);this.total=Math.max(0,total);this.updated=updated;this.opened=opened;this.complete=complete;
        }
        int percent(){return complete?100:total>0?Math.min(99,(int)((page+1)*100L/total)):0;}
        boolean reading(){return opened&&!complete;}
    }
    static final class Folder {
        final boolean imageBook;
        final int pages,volumes;
        Folder(boolean imageBook,int pages,int volumes){this.imageBook=imageBook;this.pages=pages;this.volumes=volumes;}
    }
    BookProgressStore(Context context){
        prefs=context.getApplicationContext().getSharedPreferences("filnio_bookshelf",0);
        try{
            JSONObject root=new JSONObject(prefs.getString("index","{}"));
            JSONArray rows=root.optJSONArray("books");
            if(rows!=null)for(int i=0;i<Math.min(rows.length(),200);i++){
                JSONObject r=rows.getJSONObject(i);List<String> parents=new ArrayList<>();JSONArray a=r.optJSONArray("ancestors");
                if(a!=null)for(int j=0;j<Math.min(a.length(),24);j++)parents.add(a.getString(j));
                FileItem item=new FileItem(r.getString("name"),r.getString("path"),r.optBoolean("directory"),r.optLong("size"),r.optLong("modified"));
                String id=r.getString("id");entries.put(id,new Entry(id,item,parents,r.optString("parentTitle"),r.optString("legacy"),r.optInt("page"),r.optInt("total"),r.optLong("updated"),r.optBoolean("opened"),r.optBoolean("complete")));
            }
            JSONArray fs=root.optJSONArray("folders");
            if(fs!=null)for(int i=0;i<Math.min(fs.length(),200);i++){
                JSONObject r=fs.getJSONObject(i);folders.put(r.getString("id"),new Folder(r.optBoolean("imageBook"),r.optInt("pages"),r.optInt("volumes")));
            }
        }catch(Exception invalid){entries.clear();folders.clear();}
    }
    Entry get(String id){
        Entry cached=entries.get(id);if(cached!=null)return cached;
        try{
            JSONObject r=new JSONObject(prefs.getString("book:"+id,""));List<String> parents=new ArrayList<>();JSONArray a=r.optJSONArray("ancestors");
            if(a!=null)for(int j=0;j<Math.min(a.length(),24);j++)parents.add(a.getString(j));
            return new Entry(id,new FileItem(r.getString("name"),r.getString("path"),r.optBoolean("directory"),r.optLong("size"),r.optLong("modified")),parents,
                r.optString("parentTitle"),r.optString("legacy"),r.optInt("page"),r.optInt("total"),r.optLong("updated"),r.optBoolean("opened"),r.optBoolean("complete"));
        }catch(Exception absent){return null;}
    }
    Entry get(String id,FileItem current){
        Entry e=get(id);
        if(e==null||current.directory)return e;
        if(e.item.size>0&&current.size>0&&e.item.size!=current.size)return null;
        if(e.item.modified>0&&current.modified>0&&e.item.modified!=current.modified)return null;
        return e;
    }
    Folder folder(String id){
        Folder f=folders.get(id);if(f!=null)return f;
        try{JSONObject r=new JSONObject(prefs.getString("folder:"+id,""));return new Folder(r.optBoolean("imageBook"),r.optInt("pages"),r.optInt("volumes"));}catch(Exception absent){return null;}
    }
    void folder(String id,boolean imageBook,int pages,int volumes){
        if(id.isEmpty())return;
        Folder old=folders.get(id);
        if(old!=null&&old.imageBook==imageBook&&old.pages==pages&&old.volumes==volumes)return;
        folders.remove(id);folders.put(id,new Folder(imageBook,pages,volumes));trim(folders);save();
    }
    void update(String id,FileItem item,List<String> ancestors,String parentTitle,String legacyPreference,int page,int total){
        if(id.isEmpty()||total<=0)return;
        Entry old=get(id,item);LinkedHashSet<String> parents=new LinkedHashSet<>(ancestors);
        if(old!=null)parents.addAll(old.ancestors);
        List<String> chain=new ArrayList<>(parents);if(chain.size()>24)chain=new ArrayList<>(chain.subList(0,24));
        boolean complete=total>1&&page>=total-1;
        entries.remove(id);entries.put(id,new Entry(id,item,chain,parentTitle,legacyPreference,Math.min(total-1,Math.max(0,page)),total,System.currentTimeMillis(),true,complete));
        updateAncestors(entries.get(id));trim(entries);save();
    }
    void mark(String id,FileItem item,List<String> ancestors,String parentTitle,boolean complete){
        Entry old=get(id,item);
        entries.remove(id);entries.put(id,new Entry(id,item,old==null?new ArrayList<>(ancestors):old.ancestors,parentTitle,old==null?"":old.legacyPreference,
            complete&&old!=null?old.page:0,old==null?0:old.total,System.currentTimeMillis(),complete,complete));updateAncestors(entries.get(id));trim(entries);save();
    }
    boolean readingUnder(String id){
        if(!prefs.getStringSet("reading:"+id,Collections.emptySet()).isEmpty())return true;
        for(Entry e:entries.values())if(e.reading()&&e.ancestors.contains(id))return true;
        return false;
    }
    Entry latest(String scope){
        Entry remembered=get(prefs.getString("latest:"+scope,""));
        if(remembered!=null&&remembered.reading())return remembered;
        Entry result=null;
        for(Entry e:entries.values())if(e.reading()&&(e.id.equals(scope)||e.ancestors.contains(scope))&&(result==null||e.updated>result.updated))result=e;
        return result;
    }
    private void updateAncestors(Entry e){
        SharedPreferences.Editor edit=prefs.edit();
        for(String parent:e.ancestors){
            Set<String> reading=new HashSet<>(prefs.getStringSet("reading:"+parent,Collections.emptySet()));
            if(e.reading()){reading.add(e.id);edit.putString("latest:"+parent,e.id);}else{reading.remove(e.id);if(e.id.equals(prefs.getString("latest:"+parent,"")))edit.remove("latest:"+parent);}
            edit.putStringSet("reading:"+parent,reading);
        }
        edit.apply();
    }
    private static <T>void trim(LinkedHashMap<String,T> map){while(map.size()>200)map.remove(map.keySet().iterator().next());}
    private void save(){
        try{
            JSONObject root=new JSONObject();JSONArray books=new JSONArray();SharedPreferences.Editor edit=prefs.edit();
            for(Entry e:entries.values()){
                JSONObject r=new JSONObject();r.put("id",e.id);r.put("name",e.item.name);r.put("path",e.item.path);r.put("directory",e.item.directory);r.put("size",e.item.size);r.put("modified",e.item.modified);
                r.put("ancestors",new JSONArray(e.ancestors));r.put("parentTitle",e.parentTitle);r.put("legacy",e.legacyPreference);r.put("page",e.page);r.put("total",e.total);r.put("updated",e.updated);r.put("opened",e.opened);r.put("complete",e.complete);books.put(r);edit.putString("book:"+e.id,r.toString());
            }
            JSONArray fs=new JSONArray();for(Map.Entry<String,Folder> item:folders.entrySet()){
                JSONObject f=new JSONObject();f.put("id",item.getKey());f.put("imageBook",item.getValue().imageBook);f.put("pages",item.getValue().pages);f.put("volumes",item.getValue().volumes);fs.put(f);edit.putString("folder:"+item.getKey(),f.toString());
            }
            root.put("books",books);root.put("folders",fs);edit.putString("index",root.toString()).apply();
        }catch(Exception ignored){ /* Retain the last complete index. Reader position persistence is independent. */ }
    }
}
