package app.splayer.mobile;

import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.util.*;
import org.json.*;
import static app.splayer.mobile.Net.*;

// Explicit user connections. Credentials are not passed to plugins or stored in the song catalogue.
final class Servers {
    static final String ALIAS="SPlayer.Library.Credentials.v1";
    final Library lib;
    Servers(Library app){lib=app;}
    static final class Server {
        final String id,kind,name,base,user;
        Server(String id,String kind,String name,String base,String user){
            this.id=id;this.kind=kind;this.name=name;this.base=base;this.user=user;
        }
        boolean sub(){return kind.equals("Subsonic");}
        String auth(){return "MediaBrowser Client=\"SPlayer\", Device=\"Android\", DeviceId=\""+id+"\", Version=\"0.6.0\"";}
        String token(String password)throws Exception{
            String salt=UUID.randomUUID().toString().replace("-","");
            byte[] bytes=MessageDigest.getInstance("MD5").digest((password+salt).getBytes(StandardCharsets.UTF_8));
            StringBuilder t=new StringBuilder();
            for(byte b:bytes)t.append(String.format(Locale.ROOT,"%02x",b&255));
            return "?u="+enc(user)+"&s="+salt+"&t="+t+"&f=json&v=1.16.1&c=SPlayerNext";
        }
        String subUrl(String action,String secret)throws Exception{return base+"/rest/"+action+".view"+token(secret);}
        JSONObject headers(String key){
            return obj("Authorization",auth()+", Token=\""+key+"\"","X-Emby-Token",key);
        }
        String path(String path){return base+(kind.equals("Emby")&&!base.endsWith("/emby")?"/emby":"")+path;}
    }
    private static synchronized java.security.Key key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return ks.getKey(ALIAS,null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    String protect(String id,JSONObject obj)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());c.updateAAD(id.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(obj.toString().getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
    }
    JSONObject secret(Server server)throws Exception{
        String[] parts=lib.prefs.getString("auth:"+server.id,"").split(":");
        if(parts.length!=2)throw new Issue("请重新连接服务器");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.DEFAULT)));
        c.updateAAD(server.id.getBytes(StandardCharsets.UTF_8));
        return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.DEFAULT)),StandardCharsets.UTF_8));
    }
    List<Server> list(){
        List<Server> result=new ArrayList<>();
        for(String id:lib.prefs.getStringSet("servers",Collections.emptySet()))try{
            JSONObject v=new JSONObject(lib.prefs.getString("srv:"+id,"{}"));
            result.add(new Server(id,v.getString("kind"),v.getString("name"),v.getString("base"),v.getString("user")));
        }catch(Exception ignored){}
        result.sort(Comparator.comparing(s->s.name));return result;
    }
    Server by(String source)throws Exception{
        for(Server s:list())if(source.equals("server."+s.id))return s;
        throw new Issue("请先连接曲目所属的服务器");
    }
    void remove(Server s){
        Set<String> ids=new HashSet<>(lib.prefs.getStringSet("servers",Collections.emptySet()));ids.remove(s.id);
        lib.prefs.edit().putStringSet("servers",ids).remove("srv:"+s.id).remove("auth:"+s.id).apply();
    }
    static JSONObject sub(String url)throws Exception{
        JSONObject reply=get(url,null).getJSONObject("subsonic-response");
        if(!"ok".equals(reply.optString("status")))throw new Issue("服务器拒绝请求，请检查账号和权限");
        return reply;
    }
    void connect(String id,String kind,String name,String address,String username,String password)throws Exception{
        if(!address.startsWith("https://")||address.contains("?")||address.contains("#"))throw new Issue("请填写 HTTPS 服务器根地址");
        Server s=new Server(id==null?UUID.randomUUID().toString():id,kind,name,https(address).replaceFirst("/+$",""),username);
        JSONObject credential;
        if(s.sub()){
            sub(s.subUrl("ping",password));credential=obj("password",password);
        }else{
            JSONObject res=post(s.path("/Users/AuthenticateByName"),obj("Username",username,"Pw",password),
                obj("Authorization",s.auth(),"X-Emby-Authorization",s.auth()));
            String token=res.getString("AccessToken");
            if(token.isEmpty())throw new Issue("登录未成功");
            credential=obj("key",token,"user",res.getJSONObject("User").getString("Id"));
        }
        String sealed=protect(s.id,credential);
        Set<String> ids=new HashSet<>(lib.prefs.getStringSet("servers",Collections.emptySet()));ids.add(s.id);
        lib.prefs.edit().putStringSet("servers",ids).putString("srv:"+s.id,obj("kind",kind,"name",name,"base",s.base,"user",username).toString())
            .putString("auth:"+s.id,sealed).apply();
    }
    Online.Page search(Online.Choice choice,String text,int index)throws Exception{
        Server s=by(choice.source);JSONObject c=secret(s);
        Online.Page page=new Online.Page();int offset=(index-1)*Online.LIMIT;
        JSONArray songs;
        if(s.sub()){
            JSONObject res=sub(s.subUrl("search3",c.getString("password"))+"&query="+enc(text)+"&artistCount=0&albumCount=0&songCount="+Online.LIMIT+"&songOffset="+offset);
            JSONObject group=res.optJSONObject("searchResult3");songs=group==null?null:group.optJSONArray("song");
        }else{
            String url=s.path("/Users/"+enc(c.getString("user"))+"/Items?Recursive=true&IncludeItemTypes=Audio&Fields=Album,Artists&Limit="+Online.LIMIT+"&StartIndex="+offset+"&SearchTerm="+enc(text));
            songs=fetch(url,s.headers(c.getString("key")),null,11000,4*MB,false,false).json().optJSONArray("Items");
        }
        if(songs==null)return page;
        for(int i=0;i<songs.length();i++){
            JSONObject o=songs.getJSONObject(i);
            String id=o.getString(s.sub()?"id":"Id");
            JSONObject song=s.sub()?obj("id",id,"name",o.getString("title"),"album",o.optString("album","未知专辑"),
                "singer",o.optString("artist","未知歌手"),"durationMs",o.optInt("duration")*1000,"coverId",o.optString("coverArt",id)):
                obj("id",id,"name",o.getString("Name"),"album",o.optString("Album","未知专辑"),
                    "singer",o.has("Artists")?android.text.TextUtils.join(" / ",jsonList(o.optJSONArray("Artists"))):"未知歌手",
                    "durationMs",o.optLong("RunTimeTicks")/10000,"coverId",o.optString("AlbumId",id));
            page.items.add(Song.online(choice.source,"",s.name,song));
        }
        page.more=songs.length()>=Online.LIMIT;return page;
    }
    static List<String> jsonList(JSONArray raw){
        ArrayList<String> result=new ArrayList<>();if(raw!=null)for(int i=0;i<raw.length();i++)result.add(raw.optString(i));return result;
    }
    Online.Stream stream(Song song)throws Exception{
        Server s=by(song.source());JSONObject c=secret(s);String id=enc(song.info().getString("id"));
        if(s.sub())return new Online.Stream(s.subUrl("stream",c.getString("password"))+"&id="+id,s.name+" · 原始音频");
        Map<String,String> headers=new HashMap<>();headers.put("X-Emby-Token",c.getString("key"));
        headers.put("Authorization",s.auth()+", Token=\""+c.getString("key")+"\"");
        return new Online.Stream(s.path("/Audio/"+id+"/stream?static=true&UserId="+enc(c.getString("user"))),s.name+" · 原始音频",headers);
    }
    byte[] art(Song song)throws Exception{
        Server s=by(song.source());JSONObject c=secret(s);String id=enc(song.info().getString("coverId"));
        if(s.sub())return fetch(s.subUrl("getCoverArt",c.getString("password"))+"&id="+id+"&size=600",null,null,7000,5*MB,false,false).bytes;
        return fetch(s.path("/Items/"+id+"/Images/Primary?maxWidth=600"),s.headers(c.getString("key")),null,7000,5*MB,false,false).bytes;
    }
    JSONObject lyric(Song song)throws Exception{
        Server s=by(song.source());JSONObject c=secret(s);String id=enc(song.info().getString("id"));
        JSONArray lines;
        if(s.sub()){
            JSONObject res=sub(s.subUrl("getLyricsBySongId",c.getString("password"))+"&id="+id);
            JSONObject list=res.optJSONObject("lyricsList");
            JSONArray structured=list==null?null:list.optJSONArray("structuredLyrics");
            JSONObject first=structured==null||structured.length()==0?null:structured.optJSONObject(0);
            lines=first==null?null:first.optJSONArray("line");
        }else{
            JSONObject res=fetch(s.path("/Audio/"+id+"/Lyrics"),s.headers(c.getString("key")),null,7000,MB,false,false).json();
            lines=res.optJSONArray("Lyrics");
        }
        if(lines==null||lines.length()==0)return obj("lyric","");
        StringBuilder txt=new StringBuilder();
        for(int i=0;i<lines.length();i++){
            JSONObject line=lines.getJSONObject(i);
            if(!line.has(s.sub()?"start":"Start"))continue;
            long ms=s.sub()?line.getLong("start"):line.getLong("Start")/10000;
            txt.append(String.format(Locale.ROOT,"[%02d:%02d.%03d]",ms/60000,ms/1000%60,ms%1000)).append(line.optString(s.sub()?"value":"Text")).append('\n');
        }
        return obj("lyric",txt.toString());
    }
    private Song parseSubSong(Server s,JSONObject o)throws JSONException{
        String id=o.getString("id");
        return Song.online("server."+s.id,"",s.name,obj("id",id,"name",o.optString("title",""),
            "album",o.optString("album","未知专辑"),"singer",o.optString("artist","未知歌手"),
            "durationMs",o.optInt("duration")*1000,"coverId",o.optString("coverArt",id)));
    }
    private Song parseJellySong(Server s,JSONObject o)throws JSONException{
        String id=o.getString("Id");
        return Song.online("server."+s.id,"",s.name,obj("id",id,"name",o.optString("Name",""),
            "album",o.optString("Album","未知专辑"),
            "singer",o.has("Artists")?android.text.TextUtils.join(" / ",jsonList(o.optJSONArray("Artists"))):"未知歌手",
            "durationMs",o.optLong("RunTimeTicks")/10000,"coverId",o.optString("AlbumId",id)));
    }
    List<Catalog.BrowseEntry> browseArtists(String serverId)throws Exception{
        Server s=by("server."+serverId);JSONObject c=secret(s);
        ArrayList<Catalog.BrowseEntry> out=new ArrayList<>();
        if(s.sub()){
            JSONObject res=sub(s.subUrl("getArtists",c.getString("password")));
            JSONObject artists=res.optJSONObject("artists");
            JSONArray index=artists==null?null:artists.optJSONArray("index");
            if(index!=null)for(int i=0;i<index.length();i++){
                JSONArray list=index.optJSONObject(i)==null?null:index.optJSONObject(i).optJSONArray("artist");
                if(list!=null)for(int j=0;j<list.length();j++){
                    JSONObject a=list.optJSONObject(j);if(a==null)continue;
                    out.add(new Catalog.BrowseEntry(a.optString("id"),a.optString("name"),
                        a.optInt("albumCount",0)+" 张专辑","","artist","server."+s.id));
                }
            }
        }else{
            String url=s.path("/Artists/AlbumArtists?UserId="+enc(c.getString("user"))+"&Limit=100");
            JSONArray items=fetch(url,s.headers(c.getString("key")),null,11000,4*MB,false,false).json().optJSONArray("Items");
            if(items!=null)for(int i=0;i<items.length();i++){
                JSONObject a=items.optJSONObject(i);if(a==null)continue;
                out.add(new Catalog.BrowseEntry(a.optString("Id"),a.optString("Name"),s.kind,"","artist","server."+s.id));
            }
        }
        return out;
    }
    List<Catalog.BrowseEntry> browseAlbums(String serverId)throws Exception{
        Server s=by("server."+serverId);JSONObject c=secret(s);
        ArrayList<Catalog.BrowseEntry> out=new ArrayList<>();
        if(s.sub()){
            JSONObject res=sub(s.subUrl("getAlbumList2",c.getString("password"))+"&type=newest&size=60");
            JSONObject group=res.optJSONObject("albumList2");
            JSONArray rows=group==null?null:group.optJSONArray("album");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject a=rows.optJSONObject(i);if(a==null)continue;
                out.add(new Catalog.BrowseEntry(a.optString("id"),a.optString("name"),
                    a.optString("artist","")+" · "+a.optInt("songCount",0)+" 首","","album","server."+s.id));
            }
        }else{
            String url=s.path("/Users/"+enc(c.getString("user"))+"/Items?Recursive=true&IncludeItemTypes=MusicAlbum&SortBy=DateCreated&SortOrder=Descending&Limit=60");
            JSONArray items=fetch(url,s.headers(c.getString("key")),null,11000,4*MB,false,false).json().optJSONArray("Items");
            if(items!=null)for(int i=0;i<items.length();i++){
                JSONObject a=items.optJSONObject(i);if(a==null)continue;
                out.add(new Catalog.BrowseEntry(a.optString("Id"),a.optString("Name"),a.optString("AlbumArtist",s.kind),"","album","server."+s.id));
            }
        }
        return out;
    }
    List<Catalog.BrowseEntry> browsePlaylists(String serverId)throws Exception{
        Server s=by("server."+serverId);JSONObject c=secret(s);
        ArrayList<Catalog.BrowseEntry> out=new ArrayList<>();
        if(s.sub()){
            JSONObject res=sub(s.subUrl("getPlaylists",c.getString("password")));
            JSONObject group=res.optJSONObject("playlists");
            JSONArray rows=group==null?null:group.optJSONArray("playlist");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject p=rows.optJSONObject(i);if(p==null)continue;
                out.add(new Catalog.BrowseEntry(p.optString("id"),p.optString("name"),
                    p.optInt("songCount",0)+" 首","","playlist","server."+s.id));
            }
        }else{
            String url=s.path("/Users/"+enc(c.getString("user"))+"/Items?Recursive=true&IncludeItemTypes=Playlist&Limit=60");
            JSONArray items=fetch(url,s.headers(c.getString("key")),null,11000,4*MB,false,false).json().optJSONArray("Items");
            if(items!=null)for(int i=0;i<items.length();i++){
                JSONObject p=items.optJSONObject(i);if(p==null)continue;
                out.add(new Catalog.BrowseEntry(p.optString("Id"),p.optString("Name"),s.kind,"","playlist","server."+s.id));
            }
        }
        return out;
    }
    Online.Page browseSongs(String serverId,String kind,String targetId)throws Exception{
        Server s=by("server."+serverId);JSONObject c=secret(s);
        Online.Page page=new Online.Page();
        JSONArray rows=null;
        if(s.sub()){
            if("album".equals(kind)){
                JSONObject r=sub(s.subUrl("getAlbum",c.getString("password"))+"&id="+enc(targetId)).optJSONObject("album");
                rows=r==null?null:r.optJSONArray("song");
                page.note=r==null?s.name:r.optString("name",s.name);
            }else if("playlist".equals(kind)){
                JSONObject r=sub(s.subUrl("getPlaylist",c.getString("password"))+"&id="+enc(targetId)).optJSONObject("playlist");
                rows=r==null?null:r.optJSONArray("entry");
                page.note=r==null?s.name:r.optString("name",s.name);
            }else if("starred".equals(kind)){
                JSONObject r=sub(s.subUrl("getStarred2",c.getString("password"))).optJSONObject("starred2");
                rows=r==null?null:r.optJSONArray("song");
                page.note=s.name+" · 收藏歌曲";
            }else if("artist".equals(kind)){
                JSONObject art=sub(s.subUrl("getArtist",c.getString("password"))+"&id="+enc(targetId)).optJSONObject("artist");
                JSONArray albums=art==null?null:art.optJSONArray("album");
                if(albums!=null)for(int i=0;i<Math.min(12,albums.length());i++){
                    String aid=albums.optJSONObject(i)==null?"":albums.optJSONObject(i).optString("id");
                    if(aid.isEmpty())continue;
                    JSONObject al=sub(s.subUrl("getAlbum",c.getString("password"))+"&id="+enc(aid)).optJSONObject("album");
                    JSONArray songs=al==null?null:al.optJSONArray("song");
                    if(songs!=null)for(int j=0;j<songs.length();j++){
                        JSONObject o=songs.optJSONObject(j);if(o!=null)page.items.add(parseSubSong(s,o));
                    }
                }
                page.note=(art==null?s.name:art.optString("name",s.name))+" · "+page.items.size()+" 首";
                return page;
            }
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject o=rows.optJSONObject(i);if(o!=null)page.items.add(parseSubSong(s,o));
            }
        }else{
            String url;
            if("album".equals(kind))url=s.path("/Users/"+enc(c.getString("user"))+"/Items?ParentId="+enc(targetId)+"&IncludeItemTypes=Audio&Fields=Album,Artists&Limit=200");
            else if("playlist".equals(kind))url=s.path("/Playlists/"+enc(targetId)+"/Items?UserId="+enc(c.getString("user"))+"&Fields=Album,Artists&Limit=200");
            else if("artist".equals(kind))url=s.path("/Users/"+enc(c.getString("user"))+"/Items?Recursive=true&IncludeItemTypes=Audio&ArtistIds="+enc(targetId)+"&Fields=Album,Artists&Limit=100");
            else url=s.path("/Users/"+enc(c.getString("user"))+"/Items?Recursive=true&IncludeItemTypes=Audio&Filters=IsFavorite&Fields=Album,Artists&Limit=100");
            rows=fetch(url,s.headers(c.getString("key")),null,11000,4*MB,false,false).json().optJSONArray("Items");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject o=rows.optJSONObject(i);if(o!=null)page.items.add(parseJellySong(s,o));
            }
            page.note=s.name+" · "+page.items.size()+" 首";
        }
        return page;
    }
    void scrobble(Song song,boolean submission){
        if(song==null||!song.source().startsWith("server."))return;
        try{
            Server s=by(song.source());JSONObject c=secret(s);String id=enc(song.info().getString("id"));
            if(s.sub()){
                fetch(s.subUrl("scrobble",c.getString("password"))+"&id="+id+"&submission="+submission,
                    null,null,7000,MB,false,false);
            }else{
                String path=submission?"/Sessions/Playing/Stopped":"/Sessions/Playing";
                post(s.path(path),obj("ItemId",song.info().getString("id")),s.headers(c.getString("key")));
            }
        }catch(Exception ignored){}
    }
}
