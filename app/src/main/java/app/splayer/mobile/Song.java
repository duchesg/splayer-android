package app.splayer.mobile;
import android.content.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import org.json.*;
import java.util.*;

public final class Song {
    final String id,uri,title,artist,album;
    final int duration;
    final boolean art;
    String lyric;
    String albumArtist="";
    int discNo,trackNo,cueStartMs=-1;
    JSONObject remote;
    boolean online(){return remote!=null;}
    String source(){return online()?remote.optString("source"):"local";}
    String plugin(){return online()?remote.optString("plugin"):"";}
    String sourceTitle(){return online()?remote.optString("label","在线"):"本地";}
    JSONObject info(){return online()?remote.optJSONObject("info"):null;}
    static Song online(String source,String plugin,String label,JSONObject info)throws JSONException{
        String id=info.optString("id","");
        String name=info.optString("name","").trim();
        if(id.isEmpty()||name.isEmpty()||info.toString().length()>16384)throw new JSONException("曲目信息不完整");
        String key=UUID.nameUUIDFromBytes(new JSONArray().put(source).put(plugin).put(id).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        Song s=new Song("online:"+key,"",name,info.optString("singer","未知歌手"),info.optString("album","未知专辑"),
                Math.max(0,info.optInt("durationMs",0)),true,"");
        s.remote=new JSONObject().put("source",source).put("plugin",plugin).put("info",info).put("label",label);
        return s;
    }

    // Keep a retained song's identity, tags and manual lyrics when replacing a legacy
    // duration-less QQ suggestion with verified data for the same MID.
    static Song preferCatalog(Song stored,Song fresh){
        if(stored==null)return fresh;
        if(!fresh.id.equals(stored.id)||!"tx".equals(fresh.source())||!fresh.plugin().isEmpty()||
            stored.duration>0||fresh.duration<=0)return stored;
        String album=stored.album.isEmpty()||"未知专辑".equals(stored.album)?fresh.album:stored.album;
        Song merged=new Song(stored.id,stored.uri,stored.title,stored.artist,album,fresh.duration,true,stored.lyric);
        merged.remote=fresh.remote;
        merged.albumArtist=stored.albumArtist;merged.discNo=stored.discNo;merged.trackNo=stored.trackNo;
        return merged;
    }

    static String key(Context c, Uri uri) {
        try {
            if(DocumentsContract.isDocumentUri(c,uri))
                return uri.getAuthority()+":"+DocumentsContract.getDocumentId(uri);
        }catch(Exception ignored){}
        return uri.toString();
    }
    Song(String id,String uri,String title,String artist,String album,int duration,boolean art,String lyric) {
        this.id=id;this.uri=uri;this.title=title;this.artist=artist;this.album=album;
        this.duration=duration;this.art=art;this.lyric=lyric;
    }
    Song(JSONObject o) throws JSONException {
        this(o.getString("id"),o.getString("uri"),o.getString("title"),o.optString("artist","未知歌手"),
             o.optString("album","未知专辑"),o.optInt("duration"),o.optBoolean("art"),o.optString("lyric",""));
        remote=o.optJSONObject("remote");
        cueStartMs=o.optInt("cueStartMs",-1);
        albumArtist=o.optString("albumArtist","");discNo=o.optInt("discNo");trackNo=o.optInt("trackNo");
    }
    JSONObject json() throws JSONException {
        return new JSONObject().put("id",id).put("uri",uri).put("title",title).put("artist",artist)
                .put("album",album).put("duration",duration).put("art",art).put("lyric",lyric).put("remote",remote)
                .put("cueStartMs",cueStartMs).put("albumArtist",albumArtist).put("discNo",discNo).put("trackNo",trackNo);
    }
    static String audioId(String id) {
        int at=id.lastIndexOf("#track=");
        return id.startsWith("cue:")&&at>4?id.substring(4,at):id;
    }
    boolean matches(String lower) {
        return lower.isEmpty() || (title+" "+artist+" "+album).toLowerCase(Locale.ROOT).contains(lower);
    }
}
