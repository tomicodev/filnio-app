package local.filehub.android;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsProvider;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/** Opaque document IDs, real URI grants, provider loading state and generated images. Test APK only. */
public final class ShelfDocumentsProvider extends DocumentsProvider {
    static final String AUTHORITY="app.filnio.android.test.shelf";
    static Uri tree(){return DocumentsContract.buildTreeDocumentUri(AUTHORITY,"root");}
    static Uri uri(String id){return DocumentsContract.buildDocumentUriUsingTree(tree(),id);}
    static final String[] COLUMNS={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED,DocumentsContract.Document.COLUMN_FLAGS};
    final Map<String,String[]> children=new HashMap<>();
    final Map<String,String> names=new HashMap<>();
    final Map<String,AtomicInteger> queries=new ConcurrentHashMap<>();
    File image;
    @Override public boolean onCreate(){
        children.put("root",new String[]{"series"}); names.put("root","Shelf fixture");
        children.put("series",new String[]{"v10","v2","v1","cover","nested","stall"}); names.put("series","Series");
        children.put("unread",new String[]{"p1","p2"}); names.put("unread","Unread fixture");
        children.put("v1",new String[]{"p10","p2","p1"}); names.put("v1","第1巻");
        children.put("v2",new String[]{"q1","q2","q3"}); names.put("v2","第2巻");
        children.put("v10",new String[]{"r1"}); names.put("v10","第10巻");
        children.put("nested",new String[]{"deep"}); names.put("nested","Extra");
        children.put("deep",new String[]{"d1"}); names.put("deep","Special");
        children.put("stall",new String[0]); names.put("stall","Stalled");
        names.put("cover","cover.png");names.put("p10","page10.png");names.put("p2","page2.png");names.put("p1","page1.png");
        for(String id:new String[]{"q1","q2","q3","r1","d1"})names.put(id,id+".png");
        image=new File(getContext().getCacheDir(),"shelf-fixture.png");
        try(OutputStream output=new FileOutputStream(image)){
            Bitmap bmp=Bitmap.createBitmap(200,300,Bitmap.Config.ARGB_8888);bmp.eraseColor(Color.BLUE);bmp.compress(Bitmap.CompressFormat.PNG,100,output);bmp.recycle();
        }catch(IOException error){throw new RuntimeException(error);}
        return true;
    }
    MatrixCursor document(String id,String[] projection){
        MatrixCursor cursor=new MatrixCursor(projection==null?COLUMNS:projection);Object[] row=new Object[cursor.getColumnCount()];
        for(int i=0;i<row.length;i++){
            switch(cursor.getColumnNames()[i]){
                case DocumentsContract.Document.COLUMN_DOCUMENT_ID:row[i]=id;break;
                case DocumentsContract.Document.COLUMN_DISPLAY_NAME:row[i]=names.get(id);break;
                case DocumentsContract.Document.COLUMN_MIME_TYPE:row[i]=children.containsKey(id)?DocumentsContract.Document.MIME_TYPE_DIR:"image/png";break;
                case DocumentsContract.Document.COLUMN_SIZE:row[i]=children.containsKey(id)?0:image.length();break;
                case DocumentsContract.Document.COLUMN_LAST_MODIFIED:row[i]=1L;break;
                case DocumentsContract.Document.COLUMN_FLAGS:row[i]=0;break;
            }
        }
        cursor.addRow(row);return cursor;
    }
    @Override public Cursor queryRoots(String[] projection){return new MatrixCursor(new String[]{DocumentsContract.Root.COLUMN_ROOT_ID,DocumentsContract.Root.COLUMN_DOCUMENT_ID});}
    @Override public Cursor queryDocument(String id,String[] projection)throws FileNotFoundException{
        MatrixCursor cursor=document(id,projection);
        if(id.equals("stats")){
            Bundle extras=new Bundle();JSONObject counts=new JSONObject();
            try{for(Map.Entry<String,AtomicInteger> entry:queries.entrySet())counts.put(entry.getKey(),entry.getValue().get());}catch(Exception error){throw new RuntimeException(error);}
            extras.putString("counts",counts.toString());cursor.setExtras(extras);
        }
        return cursor;
    }
    @Override public boolean isChildDocument(String parent,String child){return "root".equals(parent)||Arrays.asList(children.getOrDefault(parent,new String[0])).contains(child);}
    @Override public Cursor queryChildDocuments(String parent,String[] projection,String sort)throws FileNotFoundException{
        queries.computeIfAbsent(parent,key->new AtomicInteger()).incrementAndGet();
        if(parent.equals("stall")){
            MatrixCursor pending=new MatrixCursor(projection==null?COLUMNS:projection);
            Bundle loading=new Bundle();loading.putBoolean(DocumentsContract.EXTRA_LOADING,true);pending.setExtras(loading);return pending;
        }
        MatrixCursor result=new MatrixCursor(projection==null?COLUMNS:projection);
        for(String child:children.getOrDefault(parent,new String[0])){
            MatrixCursor source=document(child,result.getColumnNames());source.moveToFirst();Object[] values=new Object[result.getColumnCount()];
            for(int i=0;i<values.length;i++)values[i]=source.getType(i)==Cursor.FIELD_TYPE_INTEGER?source.getLong(i):source.getString(i);
            result.addRow(values);source.close();
        }
        return result;
    }
    @Override public ParcelFileDescriptor openDocument(String id,String mode,CancellationSignal signal)throws FileNotFoundException{
        if(signal!=null)signal.throwIfCanceled();if(children.containsKey(id)||!names.containsKey(id))throw new FileNotFoundException(id);
        return ParcelFileDescriptor.open(image,ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
