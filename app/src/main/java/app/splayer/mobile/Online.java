package app.splayer.mobile;

import android.graphics.*;
import android.util.AtomicFile;
import java.io.*;
import org.json.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static app.splayer.mobile.Net.*;

final class Online {
    static final String[] QUALITIES={"hi-res","lossless","hq","sq","lq"};
    static final String[] NAMES={"Hi-Res","无损","高品质","标准","流畅"};
    static final String WY="https://music.163.com/", QQ="https://y.qq.com/";
    final Library lib;
    final Sources scripts;
    final Servers servers;
    final Set<String> artPending=java.util.concurrent.ConcurrentHashMap.newKeySet();
    Online(Library library){lib=library;scripts=new Sources(lib);servers=new Servers(lib);}
    static String qualityName(String code){
        for(int i=0;i<QUALITIES.length;i++)if(QUALITIES[i].equals(code))return NAMES[i];return "来源默认";
    }
    static String label(String key){
        switch(key){case "wy":return "网易云";case "kg":return "酷狗";case "tx":return "QQ 音乐";case "itunes":return "Apple 试听";
            case "direct":return "网络地址";default:return key;}
    }
    static String clean(String s){return android.text.Html.fromHtml(s,0).toString().trim();}
    String quality(){return lib.prefs.getString("quality","hq");}
    String downloadQuality(){
        String profile=lib.prefs.getString("downloadQuality","");
        return Arrays.asList(QUALITIES).contains(profile)?profile:quality();
    }
    boolean option(String key,boolean d){return lib.prefs.getBoolean(key,d);}
    static class Choice{
        final String source,plugin,name;
        Choice(String s,String p,String n){source=s;plugin=p;name=n;}
        String key(){return plugin+":"+source;}
    }
    List<Choice> choices(){
        List<Choice> all=new ArrayList<>();
        for(String source:new String[]{"wy","kg","tx","itunes"})all.add(new Choice(source,"",label(source)));
        for(Sources.Plugin p:scripts.list){
            if(!p.active)continue;
            for(Iterator<String> it=p.capabilities.keys();it.hasNext();){
                String src=it.next();
                if(!p.supports(src,"musicSearch"))continue;
                JSONObject meta=p.capabilities.optJSONObject(src);
                all.add(new Choice(src,p.id,meta.optString("name",src)+" · "+p.name()));
            }
        }
        for(Servers.Server s:servers.list())all.add(new Choice("server."+s.id,"",s.name));
        return all;
    }
    static final class Page {
        final ArrayList<Song> items=new ArrayList<>();
        boolean more;
        String note="";
    }
    static final int LIMIT=20;
    Page search(Choice choice,String text,int index)throws Exception{
        String source=choice.source,keyword=enc(text);
        Page page=new Page();
        if(source.startsWith("server.")&&choice.plugin.isEmpty())return servers.search(choice,text,index);
        if(!choice.plugin.isEmpty()){
            Sources.Plugin p=scripts.find(choice.plugin);
            if(p==null||!p.active)throw new Issue("请先启用此音源");
            JSONObject res=scripts.call(p,"musicSearch",obj("source",source,"keyword",text,"page",index,"limit",LIMIT));
            JSONArray rows=res.optJSONArray("list");if(rows==null)throw new Issue("音源未返回歌曲列表");
            for(int i=0;i<Math.min(50,rows.length());i++){
                JSONObject raw=rows.optJSONObject(i);
                if(raw==null||raw.toString().getBytes(StandardCharsets.UTF_8).length>8192)continue;
                try{page.items.add(Song.online(source,p.id,choice.name,raw));}catch(JSONException ignored){}
            }
            page.more=res.optBoolean("hasMore",res.has("total")?res.optInt("total")>index*LIMIT:rows.length()==LIMIT);
        }else if("wy".equals(source)){
            JSONObject res=get(WY+"api/search/get/web?s="+keyword+"&type=1&offset="+((index-1)*LIMIT)+"&limit="+LIMIT,WY);
            if(res.optInt("code",200)!=200)throw new Issue("网易云当前拒绝了搜索请求");
            JSONObject result=res.optJSONObject("result");if(result==null)return page;
            JSONArray rows=result.optJSONArray("songs");if(rows==null)return page;
            StringJoiner ids=new StringJoiner(",","[","]");
            for(int i=0;i<rows.length();i++)ids.add(rows.getJSONObject(i).getString("id"));
            Map<String,String> artwork=new HashMap<>();
            if(rows.length()>0&&option("netCover",true))try{
                JSONArray full=get(WY+"api/song/detail/?ids="+enc(ids.toString()),WY).getJSONArray("songs");
                for(int i=0;i<full.length();i++){
                    JSONObject item=full.getJSONObject(i);String pic=item.getJSONObject("album").optString("picUrl","");
                    if(!pic.isEmpty())artwork.put(item.getString("id"),pic+"?param=640y640");
                }
            }catch(Exception ignored){}
            for(int i=0;i<rows.length();i++){
                JSONObject o=rows.getJSONObject(i),a=o.getJSONObject("album");JSONArray artists=o.getJSONArray("artists");
                StringJoiner singer=new StringJoiner(" / ");
                for(int j=0;j<artists.length();j++)singer.add(artists.getJSONObject(j).optString("name"));
                String id=o.getString("id");
                page.items.add(Song.online(source,"",choice.name,obj("id",id,"name",o.optString("name"),"singer",singer.toString(),
                    "album",a.optString("name"),"albumId",a.optString("id"),"durationMs",o.optInt("duration"),
                    "cover",artwork.get(id))));
            }
            page.more=index*LIMIT<result.optInt("songCount",index*LIMIT+(rows.length()==LIMIT?1:0));
        }else if("kg".equals(source)){
            JSONObject root=get("https://songsearch.kugou.com/song_search_v2?keyword="+keyword+"&page="+index+"&pagesize="+LIMIT,"https://www.kugou.com/");
            JSONObject data=root.getJSONObject("data");JSONArray rows=data.getJSONArray("lists");
            for(int i=0;i<rows.length();i++){
                JSONObject o=rows.getJSONObject(i);
                String hash=o.optString("FileHash");if(hash.isEmpty())continue;
                String pic=o.optString("Image",o.optString("AlbumImage")).replace("{size}","400");
                page.items.add(Song.online(source,"",choice.name,obj("id",hash,"hash",hash,"audioId",o.optString("Audioid"),
                    "mixSongId",o.optString("MixSongID"),"name",clean(o.optString("SongName")),"singer",clean(o.optString("SingerName")),
                    "album",clean(o.optString("AlbumName")),"albumId",o.optString("AlbumID"),"durationMs",o.optInt("Duration")*1000,"cover",pic)));
            }
            page.more=index*LIMIT<data.optInt("total");
            page.note="酷狗 · 公开音频或已启用的 kg 脚本";
        }else if("tx".equals(source)){
            try{
                return Catalog.searchQqSongs(text,index,LIMIT);
            }catch(Exception ignored){
                JSONObject res=get("https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?key="+keyword+
                    "&format=json&platform=yqq.json&inCharset=utf8&outCharset=utf-8",QQ);
                JSONObject data=res.optJSONObject("data");JSONObject songs=data==null?null:data.optJSONObject("song");
                JSONArray rows=songs==null?null:songs.optJSONArray("itemlist");
                if(index>1)throw new Issue("QQ 音乐未返回更多结果，请稍后重试");
                page=Catalog.qqSuggestions(rows);
            }
        }else if("itunes".equals(source)){
            JSONArray rows=get("https://itunes.apple.com/search?term="+keyword+"&country="+lib.prefs.getString("itunesCountry","JP")+
                "&entity=song&limit="+LIMIT+"&offset="+((index-1)*LIMIT),null).getJSONArray("results");
            for(int i=0;i<rows.length();i++){
                JSONObject r=rows.getJSONObject(i);if(!r.has("previewUrl"))continue;
                page.items.add(Song.online(source,"",choice.name,obj("id",r.optString("trackId"),"name",r.optString("trackName"),
                    "singer",r.optString("artistName"),"album",r.optString("collectionName"),"preview",r.optString("previewUrl"),
                    "cover",r.optString("artworkUrl100").replace("100x100","600x600"),"link",r.optString("trackViewUrl"))));
            }
            page.note="Apple Music · 仅提供官方试听片段";page.more=rows.length()==LIMIT;
        }
        return page;
    }
    Page direct(String url)throws Exception{
        String u=https(url);Page p=new Page();URL base=new URL(u);
        String path=base.getPath().toLowerCase(Locale.ROOT);
        if(path.endsWith(".m3u")||path.endsWith(".m3u8")||path.endsWith(".pls")){
            String txt=fetch(u,null,null,10000,2*MB,false,false).text();
            if(!txt.contains("#EXT-X-")){
                String title="";
                for(String line:txt.split("\\r?\\n")){
                    String x=line.trim();
                    if(x.startsWith("#EXTINF:")){title=x.substring(x.indexOf(',')+1).trim();continue;}
                    if(path.endsWith(".pls")){
                        if(!x.matches("(?i)^file\\d+=.*"))continue;
                        x=x.substring(x.indexOf('=')+1);
                    }
                    if(x.isEmpty()||x.startsWith("#"))continue;
                    try{String link=https(new URL(base,x).toString());p.items.add(directSong(link,title));}catch(Exception ignored){}
                    title="";if(p.items.size()>=200)break;
                }
                p.note="网络播放列表";return p;
            }
        }
        p.items.add(directSong(u,""));p.note="网络地址";return p;
    }
    Song directSong(String url,String name)throws Exception{
        URL u=new URL(url);String path=u.getPath();
        if(name.isEmpty())name=android.net.Uri.decode(path.substring(path.lastIndexOf('/')+1));
        if(name.isEmpty())name=u.getHost();
        String id=UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)).toString();
        return Song.online("direct","","网络地址",obj("id",id,"name",name,"singer",u.getHost(),"url",url));
    }
    static final class Stream {
        final String url,title;final Map<String,String> headers;
        boolean trial;
        Stream(String url,String label)throws Exception{this(url,label,new HashMap<>());}
        Stream(String u,String label,Map<String,String> extra)throws Exception{url=https(u);title=label;headers=extra;}
    }
    static JSONObject info(Song s)throws Exception{
        JSONObject o=new JSONObject(s.info().toString());String id=o.optString("id");
        o.put("songmid",id);
        if(s.plugin().isEmpty()){
            String album=o.optString("album"),albumId=o.optString("albumId"),cover=o.optString("cover");
            o.put("songId",id).put("source",s.source()).put("albumName",album).put("albumId",albumId)
                .put("img",cover).put("interval",s.duration>0?Loop.time(s.duration):JSONObject.NULL)
                .put("meta",obj("songId",id,"albumName",album,"albumId",albumId,"picUrl",cover,"hash",o.opt("hash")));
        }
        return o;
    }
    List<String> route(Song s){return route(s,false);}
    // Exclude playback-only addresses before applying the no-fallback preference.
    List<String> route(Song s,boolean download){
        if(download&&s.source().equals("itunes"))return Collections.emptyList();
        ArrayList<String> order=new ArrayList<>();
        if(!s.plugin().isEmpty()){order.add(s.plugin());return order;}
        if(s.source().equals("direct")||s.source().equals("itunes")||s.source().startsWith("server.")){order.add("");return order;}
        boolean includeDefault=!download&&(
            (s.source().equals("wy")&&option("nativeSource",true))||
            (PublicAudio.supports(s)&&option("catalogAudio",true)));
        if(includeDefault&&!option("pluginsFirst",false))order.add("");
        String first=lib.prefs.getString("priority."+s.source(),"");
        Sources.Plugin preferred=scripts.find(first);
        if(preferred!=null&&preferred.active&&preferred.supports(s.source(),"musicUrl"))order.add(preferred.id);
        for(Sources.Plugin p:scripts.list)if(p!=preferred&&p.active&&p.supports(s.source(),"musicUrl"))order.add(p.id);
        if(includeDefault&&option("pluginsFirst",false))order.add("");
        if(!option("fallback",true)&&order.size()>1)return new ArrayList<>(order.subList(0,1));
        return order;
    }
    List<String> qualityRoutes(Song s,String desired){
        List<String> candidates=new ArrayList<>();
        if(!s.online()||!Arrays.asList(QUALITIES).contains(desired))return candidates;
        for(String id:route(s)){
            if(id.isEmpty()){
                if(PublicAudio.supports(s))candidates.add(id);
                continue;
            }
            Sources.Plugin p=scripts.find(id);
            if(p!=null&&p.active&&p.network()&&p.supports(s.source(),"musicUrl")
                    &&p.quality(s.source(),desired,option("qualityDown",true))!=null)candidates.add(id);
        }
        return candidates;
    }
    static String qualityLabel(String desired,String requested,String reported,boolean trial){
        List<String> levels=Arrays.asList(QUALITIES);
        boolean known=levels.contains(reported);
        String actual=known?reported:requested;
        String suffix=known?"":"（按请求）";
        if(levels.indexOf(actual)>levels.indexOf(desired))
            suffix=actual.equals(requested)?"（音源不支持首选，已降级）":"（脚本返回较低音质）";
        return qualityName(actual)+suffix+(trial?" · 试听":"");
    }
    Stream resolve(Song s,String plugin)throws Exception{return resolve(s,plugin,quality());}
    Stream resolve(Song s,String plugin,String desired)throws Exception{
        if(!plugin.isEmpty()){
            Sources.Plugin p=scripts.find(plugin);
            if(p==null||!p.active)throw new Issue("请启用歌曲所属的音源");
            if(!p.supports(s.source(),"musicUrl"))throw new Issue("该脚本未声明播放能力");
            if(!p.network())throw new Issue("请在音源管理中允许此脚本联网");
            String q=p.quality(s.source(),desired,option("qualityDown",true));
            if(q==null)throw new Issue("该音源不支持所选音质");
            JSONObject r=scripts.call(p,"musicUrl",obj("source",s.source(),"quality",q,"musicInfo",info(s)));
            String url=https(r.optString("url"));
            if(!p.active||!p.network())throw new Issue("脚本已停用或联网权限关闭");
            checkPublic(new URL(url).getHost());
            String reported=r.optString("quality","");
            if(!option("qualityDown",true)&&Arrays.asList(QUALITIES).indexOf(reported)>Arrays.asList(QUALITIES).indexOf(desired))
                throw new Issue("脚本返回较低音质，已关闭降级");
            boolean trial=r.optBoolean("isTrial",false)||r.optBoolean("trial",false);
            Stream stream=new Stream(url,p.name()+" · "+qualityLabel(desired,q,reported,trial));
            stream.trial=trial;
            return stream;
        }
        switch(s.source()){
            case "tx":case "kg": {
                if(!PublicAudio.supports(s)||!option("catalogAudio",true))throw new Issue("未开启该平台的公开音频");
                return PublicAudio.resolve(s,desired,option("qualityDown",true));
            }
            case "direct":return new Stream(s.info().getString("url"),"网络地址");
            case "itunes":return new Stream(s.info().getString("preview"),"Apple Music · 试听");
            case "wy":{
                String u=WY+"song/media/outer/url?id="+enc(s.info().getString("id"))+".mp3";
                Response r=fetch(u,obj("Referer",WY),null,9500,0,false,true);
                return new Stream(r.address,"网易云 · 公开音频",Collections.singletonMap("Referer",WY));
            }
            default:
                if(s.source().startsWith("server."))return servers.stream(s);
                throw new Issue("未启用适用的播放音源");
        }
    }
    JSONObject fromSource(Song s,String action)throws Exception{
        if(!s.plugin().isEmpty()){
            Sources.Plugin p=scripts.find(s.plugin());
            if(p!=null&&p.active&&(!action.equals("musicPic")||p.network())&&p.supports(s.source(),action))
                return scripts.call(p,action,obj("source",s.source(),"musicInfo",info(s)));
            return null;
        }
        if(!s.source().equals("wy")&&!s.source().equals("tx")&&!s.source().equals("kg"))return null;
        for(Sources.Plugin p:scripts.list)if(p.active&&(!action.equals("musicPic")||p.network())&&p.supports(s.source(),action))try{
            JSONObject answer=scripts.call(p,action,obj("source",s.source(),"musicInfo",info(s)));
            if(answer!=null&&answer.length()>0)return answer;
        }catch(Exception ignored){}
        return null;
    }
    static String part(JSONObject data,String... keys){
        for(String key:keys){
            Object v=data.opt(key);
            String text=v instanceof JSONObject?((JSONObject)v).optString("lyric",""):v instanceof String?(String)v:"";
            if(!text.trim().isEmpty())return text;
        }
        return "";
    }
    static Lrc parsedLyrics(JSONObject data,String source){
        if(data==null)return null;
        for(String key:new String[]{"ttml","awlyric","lys","qrc","krc","yrc","lyric","lrc","content"}){
            String body=part(data,key);
            if(body.isEmpty())continue;
            Lrc main=Lrc.parse(body);
            if(main.rows.isEmpty())continue;
            boolean paired=main.wordTimed;
            String trans=part(data,paired?"ytlrc":"tlyric","tlyric","translation","ytlrc");
            String roma=part(data,paired?"yromalrc":"romalrc","rlyric","romalrc","romaji","yromalrc");
            main.source=source;
            return main.pair(trans,roma);
        }
        return null;
    }
    private Lrc scriptLyrics(Song s){
        if(s.plugin().isEmpty()&&!Arrays.asList("wy","tx","kg").contains(s.source()))return null;
        List<Sources.Plugin> order=new ArrayList<>(scripts.list);
        String first=lib.prefs.getString("priority."+s.source(),"");
        order.sort(Comparator.comparingInt(p->p.id.equals(first)?0:1));
        for(Sources.Plugin p:order){
            if(!s.plugin().isEmpty()&&!s.plugin().equals(p.id))continue;
            if(!p.active||!p.supports(s.source(),"musicLyric"))continue;
            try{
                JSONObject data=scripts.call(p,"musicLyric",obj("source",s.source(),"musicInfo",info(s)));
                Lrc result=parsedLyrics(data,"脚本 · "+p.name());
                if(result!=null&&p.active)return result;
            }catch(Exception ignored){}
            if(!option("fallback",true))break;
        }
        return null;
    }
    private Lrc nativeLyrics(Song s){
        if(!s.plugin().isEmpty())return null;
        if(s.source().equals("wy")){
            String id=enc(s.info().optString("id"));
            try{
                Lrc result=parsedLyrics(get(WY+"api/song/lyric/v1?id="+id+
                    "&cp=false&tv=0&lv=0&rv=0&kv=0&yv=0&ytv=0&yrv=0",WY),"网易云");
                if(result!=null)return result;
            }catch(Exception ignored){}
            try{return parsedLyrics(get(WY+"api/song/lyric?id="+id+"&lv=-1&kv=-1&tv=-1&rv=-1",WY),"网易云");}
            catch(Exception ignored){}
        }else if(s.source().startsWith("server.")){
            try{return parsedLyrics(servers.lyric(s),"自建曲库");}catch(Exception ignored){}
        }else if(s.source().equals("kg")){
            try{return parsedLyrics(Catalog.kugouLyric(s),"酷狗");}catch(Exception ignored){}
        }else if(s.source().equals("tx")){
            try{return parsedLyrics(Catalog.qqLyric(s),"QQ 音乐");}catch(Exception ignored){}
        }
        return null;
    }
    Lrc lyrics(Song s){
        if(!option("netLyric",true))return null;
        // A script can supply an awlyric upgrade without displacing better platform timing.
        boolean prefer=option("preferPluginLyric",false);
        Lrc plugin=prefer?scriptLyrics(s):null;
        if(plugin!=null&&plugin.wordTimed)return plugin;
        Lrc normal=nativeLyrics(s);
        if(normal!=null)return normal;
        return prefer?plugin:scriptLyrics(s);
    }
    final Object[] locks={new Object(),new Object(),new Object(),new Object()};
    void getArt(Song s,boolean selected){
        if(!s.online()||!option("netCover",true))return;
        File target=lib.artFile(s.id);
        synchronized(locks[s.id.hashCode()&3]){
            if(target.isFile())return;
            try{
                byte[] data;
                if(s.source().startsWith("server.")&&s.plugin().isEmpty())data=servers.art(s);
                else {
                    boolean viaPlugin=!s.plugin().isEmpty();
                    if(viaPlugin){Sources.Plugin p=scripts.find(s.plugin());if(p==null||!p.active||!p.network())return;}
                    String u=s.info().optString("cover","");
                    if(u.isEmpty()&&selected){
                        JSONObject art=fromSource(s,"musicPic");if(art!=null){u=art.optString("url");viaPlugin=true;}
                    }
                    if(u.isEmpty())return;
                    data=fetch(u,null,null,6000,5*MB,viaPlugin,false).bytes;
                }
                if(data==null)return;
                BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(data,0,data.length,opts);
                if(opts.outWidth<=0||opts.outHeight<=0)return;
                opts.inJustDecodeBounds=false;opts.inSampleSize=1;
                while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>900)opts.inSampleSize*=2;
                Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length,opts);if(b==null)return;
                AtomicFile writer=new AtomicFile(target);FileOutputStream out=null;
                try{
                    out=writer.startWrite();b.compress(Bitmap.CompressFormat.JPEG,90,out);writer.finishWrite(out);
                    MediaStorage.trimLater(lib);
                }catch(Exception e){if(out!=null)writer.failWrite(out);}
                finally{b.recycle();}
            }catch(Exception ignored){}
        }
    }
    void previewCover(Song s,android.widget.ImageView icon){
        if(!s.online()||lib.artFile(s.id).isFile()||!option("netCover",true))return;
        if(!s.source().startsWith("server.")&&s.info().optString("cover","").isEmpty())return;
        if(!artPending.add(s.id))return;
        thumbnails.execute(()->{
            try{
                getArt(s,false);
                if(lib.artFile(s.id).isFile())lib.ui.post(()->{if(s.id.equals(icon.getTag()))lib.coverView(icon,s);});
            }finally{artPending.remove(s.id);}
        });
    }
    final java.util.concurrent.ExecutorService thumbnails=java.util.concurrent.Executors.newFixedThreadPool(3);
}
