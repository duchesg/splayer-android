// Native Android implementation of the local library in SPlayer-Next.
// SPDX-License-Identifier: AGPL-3.0-only
package app.splayer.mobile;

import android.app.Application;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.util.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class Library extends Application {
    SharedPreferences prefs;
    Online net;
    Mixes mixes;
    final ExecutorService network=Executors.newFixedThreadPool(5);
    void retain(Collection<Song> list){
        boolean dirty=false;
        for(Song s:list)if(s!=null&&s.online()){
            Song old=songs.get(s.id),chosen=Song.preferCatalog(old,s);
            if(chosen!=old){songs.put(s.id,chosen);dirty=true;}
        }
        if(dirty)save();
    }
    List<Song> localQueue(Song s){
        ArrayList<Song> list=new ArrayList<>();
        Set<String> containers=new HashSet<>();
        if(!s.online())for(Song it:songs.values())if(it.cueStartMs>=0)containers.add(Song.audioId(it.id));
        for(Song it:songs.values())if(s.online()==it.online()&&!containers.contains(it.id)&&
            (!s.online()||s.source().equals(it.source())&&s.plugin().equals(it.plugin())))list.add(it);
        return list;
    }
    boolean hasLocal(){for(Song s:songs.values())if(!s.online())return true;return false;}
    void onlineCover(Song s){
        cache.remove(s.id);thumbs.remove(s.id);
    }
    final LinkedHashMap<String,Song> songs=new LinkedHashMap<>();
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final ExecutorService images=Executors.newFixedThreadPool(2);
    final Handler ui=new Handler(Looper.getMainLooper());
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(12*1024*1024) {
        protected int sizeOf(String k,Bitmap v){return v.getByteCount();}
    };
    private final LruCache<String,Bitmap> thumbs=new LruCache<String,Bitmap>(6*1024*1024){
        protected int sizeOf(String k,Bitmap v){return v.getByteCount();}
    };
    Runnable changed;
    volatile boolean scanning,ready;
    String progress="";
    AtomicFile file;
    public void onCreate(){
        super.onCreate();
        prefs=getSharedPreferences("local",MODE_PRIVATE);
        net=new Online(this);mixes=new Mixes(this);
        file=new AtomicFile(new File(getFilesDir(),"library.json"));
        io.execute(()->LibraryStore.open(this));
    }
    public volatile String storageMode="正在载入";
    void notifyUI(){ if(changed!=null) changed.run(); }
    public void message(String msg){ui.post(()->Toast.makeText(this,msg,Toast.LENGTH_SHORT).show());}
    void save(){MediaStorage.updateLocalCovers(this);LibraryStore.request(this,true);}
    boolean liked(Song s){return prefs.getBoolean("liked:"+s.id,false);}
    long last(Song s){return prefs.getLong("last:"+s.id,0);}
    int mark(Song s){return prefs.getInt("mark:"+s.id,-1);}
    long markedAt(Song s){return prefs.getLong("marked:"+s.id,0);}
    void mark(Song s,int ms){
        SharedPreferences.Editor e=prefs.edit();
        if(ms>=0)e.putInt("mark:"+s.id,ms).putLong("marked:"+s.id,System.currentTimeMillis());
        else e.remove("mark:"+s.id).remove("marked:"+s.id);
        e.apply();
    }
    int cue(Song song){return Loop.cue(mark(song),prefs.getInt("lead",0));}
    void flipLike(Song s){retain(Collections.singleton(s));prefs.edit().putBoolean("liked:"+s.id,!liked(s)).apply();}
    void forget(Song s){
        songs.remove(s.id);mixes.forget(s.id);save();
        prefs.edit().remove("liked:"+s.id).remove("last:"+s.id).remove("mark:"+s.id)
            .remove("marked:"+s.id).remove("tags:"+s.id).remove("manual:"+s.id)
            .remove("sidecars:"+s.id).remove("previousLyric:"+s.id).remove("plays:"+s.id).remove("listened:"+s.id).remove("offset:"+s.id).apply();
        thumbs.remove(s.id);cache.remove(s.id);
        if(songs.values().stream().noneMatch(x->Song.audioId(x.id).equals(Song.audioId(s.id))))
            io.execute(()->artFile(s.id).delete());
    }
    void grant(Uri uri){
        try{getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
        catch(SecurityException ex){message("文件来源未提供长期访问权限，建议改用添加文件夹");}
    }
    Set<String> folders(){return new LinkedHashSet<>(prefs.getStringSet("roots",Collections.emptySet()));}
    void folder(Uri uri){
        grant(uri);
        Set<String> f=folders();f.add(uri.toString());prefs.edit().putStringSet("roots",f).apply();
        scan(Collections.singletonList(uri),true);
    }
    void refresh(){
        List<Uri> f=new ArrayList<>();
        for(String root:folders())f.add(Uri.parse(root));
        if(f.isEmpty()){message("请先添加一个音乐文件夹");return;}
        scan(f,true);
    }
    private static class Entry {
        final Uri uri;
        final String name;
        final String base,prefix;
        Entry(Uri u,String n,String prefix){
            uri=u;name=n;this.prefix=prefix;
            int dot=n.lastIndexOf('.');
            base=prefix+(dot>0?n.substring(0,dot):n).toLowerCase(Locale.ROOT);
        }
    }
    String name(Uri u){
        try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst() && c.getString(0)!=null)return c.getString(0);
        }catch(Exception ignored){}
        String n=u.getLastPathSegment();
        return n==null?"音频文件":n.substring(n.lastIndexOf('/')+1);
    }
    private static final String[] COLS={
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    };
    private int collect(Uri tree,List<Entry> audio,Map<String,JSONArray> lyrics,Map<String,CueSheet> cues){
        int failures=0;
        ArrayDeque<String> dirs=new ArrayDeque<>();
        HashSet<String> visited=new HashSet<>();
        dirs.add(DocumentsContract.getTreeDocumentId(tree));
        while(!dirs.isEmpty()){
            String parent=dirs.removeFirst();
            if(!visited.add(parent))continue;
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent);
            try(Cursor c=getContentResolver().query(children,COLS,null,null,null)){
                if(c==null){failures++;continue;}
                while(c.moveToNext()){
                    String id=c.getString(0),n=c.getString(1),mime=c.getString(2);
                    if(id==null||n==null||n.startsWith("."))continue;
                    if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){dirs.addLast(id);continue;}
                    Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);
                    Entry e=new Entry(uri,n,tree.getAuthority()+":"+parent+"/");
                    String lower=n.toLowerCase(Locale.ROOT);
                    String ext=lower.substring(lower.lastIndexOf('.')+1);
                    if(LyricSources.sidecar(ext)){
                        JSONArray files=lyrics.computeIfAbsent(e.base,k->new JSONArray());
                        if(files.length()<16)files.put(new JSONArray().put(ext).put(uri.toString()));
                    }
                    else if(lower.endsWith(".cue")){
                        try(InputStream stream=getContentResolver().openInputStream(uri)){
                            CueSheet cue=CueSheet.parse(Net.read(stream,1024*1024));
                            if(cue!=null)cues.put(e.prefix+cue.file.toLowerCase(Locale.ROOT),cue);
                        }catch(Exception ignored){}
                    }
                    else if((mime!=null&&mime.startsWith("audio/")) ||
                        lower.matches(".*\\.(mp3|wav|m4a|aac|flac|ogg|opus|oga|amr|mid|mka|aif|alac|ape|wma)$"))
                        audio.add(e);
                }
            }catch(Exception ex){failures++;}
        }
        return failures;
    }
    private void setProgress(String value){
        ui.post(()->{progress=value;notifyUI();});
    }
    void scan(List<Uri> items,boolean tree){
        if(scanning || !ready){message("请等待本次扫描完成");return;}
        scanning=true;progress="正在查找歌曲…";notifyUI();
        io.execute(()->{
            ArrayList<Entry> input=new ArrayList<>();
            Map<String,JSONArray> lyrics=new HashMap<>();
            Map<String,CueSheet> cues=new HashMap<>();
            LinkedHashMap<String,Song> found=new LinkedHashMap<>();
            Map<String,String> sidecars=new HashMap<>();
            int failed=0;
            for(Uri uri:items){
                try{
                    if(tree) failed+=collect(uri,input,lyrics,cues);
                    else {grant(uri);input.add(new Entry(uri,name(uri),""));}
                }catch(Exception ex){failed++;}
            }
            for(int i=0;i<input.size();i++){
                if(i%20==0)setProgress("正在读取 "+(i+1)+" / "+input.size());
                Entry e=input.get(i);
                try{
                    String files=lyrics.containsKey(e.base)?lyrics.get(e.base).toString():"[]";
                    Song s=inspect(e,LyricSources.select(this,files));
                    if(tree)sidecars.put(s.id,files);
                    CueSheet cue=cues.get(e.prefix+e.name.toLowerCase(Locale.ROOT));
                    if(cue==null)found.put(s.id,s);
                    else for(Song part:cue.split(s))found.put(part.id,part);
                }catch(Exception ex){failed++;}
            }
            final int errors=failed;
            ui.post(()->{
                int added=0;
                SharedPreferences.Editor tags=prefs.edit();
                for(Song s:found.values()){
                    Song old=songs.get(s.id);
                    if(old==null)added++;
                    else if(!tree || prefs.getBoolean("manual:"+old.id,false))s.lyric=old.lyric;
                    if(tree){
                        String files=sidecars.get(Song.audioId(s.id));
                        if(files!=null&&!files.equals("[]"))tags.putString("sidecars:"+s.id,files);
                        else tags.remove("sidecars:"+s.id);
                        tags.remove("previousLyric:"+s.id);
                    }
                    songs.put(s.id,LibraryTags.scanned(this,s,tags));cache.remove(s.id);thumbs.remove(s.id);
                }
                tags.apply();save();scanning=false;progress="";
                String result=found.isEmpty()?"未发现可读取的音频":"共读取 "+found.size()+" 首，新增 "+added+" 首";
                message(result+(errors>0?"，"+errors+" 项无法读取":""));
                notifyUI();
            });
        });
    }
    static String text(MediaMetadataRetriever mm,int field,String fallback){
        String v=mm.extractMetadata(field);
        return v==null||v.trim().isEmpty()||"<unknown>".equals(v)?fallback:v.trim();
    }
    Song inspect(Entry e,String lyric)throws Exception{
        MediaMetadataRetriever mm=new MediaMetadataRetriever();
        try {
            mm.setDataSource(this,e.uri);
            String n=e.name;
            if(n.lastIndexOf('.')>0)n=n.substring(0,n.lastIndexOf('.'));
            String title=text(mm,MediaMetadataRetriever.METADATA_KEY_TITLE,n);
            String artist=text(mm,MediaMetadataRetriever.METADATA_KEY_ARTIST,"未知歌手");
            String album=text(mm,MediaMetadataRetriever.METADATA_KEY_ALBUM,"未知专辑");
            int duration=0;
            try{duration=(int)Math.max(0,Math.round(Double.parseDouble(text(mm,MediaMetadataRetriever.METADATA_KEY_DURATION,"0"))));}catch(Exception ignored){}
            String id=Song.key(this,e.uri);
            boolean hasArt=false;
            try{
                byte[] raw=mm.getEmbeddedPicture();
                if(raw!=null&&raw.length>0){
                    BitmapFactory.Options opts=new BitmapFactory.Options();
                    opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(raw,0,raw.length,opts);
                    opts.inSampleSize=1;
                    while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1000)opts.inSampleSize*=2;
                    opts.inJustDecodeBounds=false;
                    Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length,opts);
                    if(b!=null){
                        AtomicFile writer=new AtomicFile(artFile(id));
                        FileOutputStream out=null;
                        try{
                            out=writer.startWrite();
                            hasArt=b.compress(Bitmap.CompressFormat.JPEG,90,out);
                            if(hasArt)writer.finishWrite(out);else writer.failWrite(out);
                        }catch(Exception ex){if(out!=null)writer.failWrite(out);hasArt=false;}
                        finally{b.recycle();}
                    }
                }
            }catch(Exception ignored){}
            Song result=new Song(id,e.uri.toString(),title,artist,album,duration,hasArt,lyric);
            result.albumArtist=text(mm,MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST,"");
            result.discNo=numberTag(mm,MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER);
            result.trackNo=numberTag(mm,MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER);
            return result;
        }finally{mm.release();}
    }
    private static int numberTag(MediaMetadataRetriever mm,int tag){
        try{return Math.max(0,Integer.parseInt(text(mm,tag,"0").split("/",2)[0].trim()));}
        catch(Exception ignored){return 0;}
    }
    File artFile(String key) {
        return new File(getFilesDir(),UUID.nameUUIDFromBytes(Song.audioId(key).getBytes(java.nio.charset.StandardCharsets.UTF_8))+".jpg");
    }
    private File displayArt(Song s){
        if(s.online()){
            File pinned=ScriptExtras.artwork(this,s.id);
            if(pinned.isFile())return pinned;
        }
        return artFile(s.id);
    }
    Bitmap cover(Song s){
        Bitmap b=cache.get(s.id);
        if(b==null && s.art) {
            File f=displayArt(s);
            if(!f.isFile())return null;
            if(s.online())f.setLastModified(System.currentTimeMillis());
            String path=f.getPath();
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(path,opts);
            if(opts.outWidth>0&&opts.outHeight>0){
                opts.inSampleSize=1;
                while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>1000)opts.inSampleSize*=2;
                opts.inJustDecodeBounds=false;
                b=BitmapFactory.decodeFile(path,opts);
                if(b!=null)cache.put(s.id,b);
            }
        }
        return b;
    }
    Bitmap thumbnail(Song s){
        Bitmap b=thumbs.get(s.id);
        if(b==null && s.art){
            File f=displayArt(s);
            if(!f.isFile())return null;
            if(s.online())f.setLastModified(System.currentTimeMillis());
            BitmapFactory.Options options=new BitmapFactory.Options();
            options.inJustDecodeBounds=true;
            String path=f.getPath();
            BitmapFactory.decodeFile(path,options);
            if(options.outWidth<=0||options.outHeight<=0)return null;
            options.inSampleSize=1;
            while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>260)options.inSampleSize*=2;
            options.inJustDecodeBounds=false;
            b=BitmapFactory.decodeFile(path,options);
            if(b!=null)thumbs.put(s.id,b);
        }
        return b;
    }
    List<Song> snapshotSongs(){return new ArrayList<>(songs.values());}
    void clearMemoryCovers(){cache.evictAll();thumbs.evictAll();}
    void removeArtworkCache(String id){cache.remove(id);thumbs.remove(id);}
    Runnable onDataMutated;
    void notifyDataMutated(){notifyDataMutated(null);}
    void notifyDataMutated(String id){
        LibraryStore.request(this,false,id);
        if(onDataMutated!=null)onDataMutated.run();
    }
    void coverView(ImageView v,Song song){coverView(v,song,false);}
    void coverView(ImageView v,Song song,boolean large){
        v.setTag(song.id);
        Bitmap known=large?cache.get(song.id):thumbs.get(song.id);
        if(known!=null) {v.setImageBitmap(known);return;}
        v.setImageDrawable(new Artwork(song.album.equals("未知专辑")?song.title:song.album));
        if(song.art)images.execute(()->{
            Bitmap loaded=large?cover(song):thumbnail(song);
            if(loaded!=null)ui.post(()->{if(song.id.equals(v.getTag()))v.setImageBitmap(loaded);});
        });
    }
}
