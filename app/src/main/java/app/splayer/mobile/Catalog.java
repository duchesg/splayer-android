// Public playlists, leaderboards, multi-type search, album/artist details, QQ full search, Kugou LRC, and comments.
package app.splayer.mobile;

import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import org.json.*;
import static app.splayer.mobile.Net.*;

final class Catalog {
    static final int SIZE=15;

    static final class BrowseEntry {
        final String id,title,subtitle,cover,kind,platform,description;
        final boolean editable,subscribed;
        final int specialType,privacy;
        BrowseEntry(String id,String title,String subtitle,String cover,String kind,String platform){
            this(id,title,subtitle,cover,kind,platform,false,false,0,"",0);
        }
        BrowseEntry(String id,String title,String subtitle,String cover,String kind,String platform,
                    boolean editable,boolean subscribed,int specialType,String description,int privacy){
            this.id=id;this.title=title;this.subtitle=subtitle;this.cover=cover;this.kind=kind;this.platform=platform;
            this.editable=editable;this.subscribed=subscribed;this.specialType=specialType;
            this.description=description==null?"":description;this.privacy=privacy;
        }
    }

    static BrowseEntry wyUserPlaylistEntry(JSONObject r,String currentUserId){
        JSONObject creator=r.optJSONObject("creator");
        String creatorId=creator!=null?creator.optString("userId",r.optString("userId","")):r.optString("userId","");
        boolean editable=currentUserId!=null&&!currentUserId.isEmpty()&&currentUserId.equals(creatorId);
        boolean subscribed=r.optBoolean("subscribed",!editable);
        int specialType=r.optInt("specialType",0);
        int privacy=r.optInt("privacy",0);
        String desc=r.optString("description","");
        if("null".equals(desc))desc="";
        String badge=specialType==5?"我喜欢":(editable?(privacy==10?"私密":"自建"):"收藏");
        String sub=badge+" · "+r.optInt("trackCount",0)+" 首";
        return new BrowseEntry(
            r.optString("id"),
            r.optString("name"),
            sub,
            r.optString("coverImgUrl","").replaceFirst("(?i)^http://","https://"),
            "playlist",
            "wy",
            editable,
            subscribed,
            specialType,
            desc,
            privacy
        );
    }

    static Online.Page intelligencePage(JSONObject response)throws Issue{
        int code=response.optInt("code",0);
        if(code==301||code==401||code==403)throw new Issue("登录已失效，请重新登录网易云");
        if(code!=200)throw new Issue("暂时无法获取心动模式，请稍后重试");
        JSONArray rows=response.optJSONArray("data");
        if(rows==null)throw new Issue("无法识别心动模式返回的曲目");
        Online.Page page=new Online.Page();
        Set<String> ids=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.optJSONObject(i);
            if(item==null)continue;
            JSONObject songObj=item.optJSONObject("songInfo");
            if(songObj==null)songObj=item;
            if(!songObj.optString("id").matches("[1-9][0-9]{0,18}"))continue;
            try{
                Song song=wySong(songObj);
                if(ids.add(song.id))page.items.add(song);
            }catch(JSONException ignored){}
        }
        if(page.items.isEmpty())throw new Issue("暂时没有可用的心动模式曲目");
        page.note="心动模式 · "+page.items.size()+" 首";
        return page;
    }

    static final String[][] WY_CHARTS={
        {"19723756","飙升榜"},{"3779629","新歌榜"},{"2884035","原创榜"},
        {"3778678","热歌榜"},{"991319590","说唱榜"},{"1978921795","电音榜"},
    };

    static List<BrowseEntry> wyCharts(){
        ArrayList<BrowseEntry> out=new ArrayList<>();
        for(String[] c:WY_CHARTS)out.add(new BrowseEntry(c[0],c[1],"网易云排行榜","","playlist","wy"));
        return out;
    }

    static Song wySong(JSONObject row)throws JSONException{
        JSONObject album=row.optJSONObject("al");
        if(album==null)album=row.optJSONObject("album");
        if(album==null)album=new JSONObject();
        String cover=album.optString("picUrl","").replaceFirst("(?i)^http://","https://");
        JSONArray artists=row.optJSONArray("ar");
        if(artists==null)artists=row.optJSONArray("artists");
        StringJoiner singer=new StringJoiner(" / ");
        if(artists!=null)for(int j=0;j<artists.length();j++){
            JSONObject a=artists.optJSONObject(j);if(a!=null)singer.add(a.optString("name"));
        }
        int dur=row.has("dt")?row.optInt("dt"):row.optInt("duration");
        return Song.online("wy","","网易云",obj(
            "id",row.optString("id"),"name",row.optString("name"),
            "singer",singer.toString(),"album",album.optString("name"),"albumId",album.optString("id"),
            "durationMs",dur,"cover",cover.isEmpty()?"":cover+"?param=640y640"
        ));
    }

    static Online.Page radioPage(JSONObject response, boolean guest) throws Issue {
        int code=response.optInt("code",0);
        if(code==301||code==401||code==403)
            throw new Issue(guest?"当前需要登录网易云才能收听私人 FM":"登录已失效，请重新登录网易云");
        if(code!=200)throw new Issue("暂时无法获取私人 FM，请稍后重试");
        JSONArray rows=response.optJSONArray("data");
        if(rows==null)throw new Issue("无法识别私人 FM 返回的曲目");
        Online.Page page=new Online.Page();
        Set<String> ids=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||!row.optString("id").matches("[1-9][0-9]{0,18}"))continue;
            try{
                Song song=wySong(row);
                if(ids.add(song.id))page.items.add(song);
            }catch(JSONException ignored){}
        }
        if(page.items.isEmpty())throw new Issue("暂时没有可用的 FM 曲目，请稍后重试");
        page.note=guest?"私人 FM · 访客试听":"私人 FM · 个性推荐";
        return page;
    }

    static String playlistId(String raw)throws Issue{
        String link=raw.trim();
        if(link.matches("[0-9]{1,19}"))return link;
        Matcher match=Pattern.compile("(?i)https?://(?:y\\.)?music\\.163\\.com/(?:#/?|m/)?(?:m/)?playlist(?:/([0-9]{1,19})|\\?[^\\s#]*?\\bid=([0-9]{1,19}))(?![0-9])").matcher(link);
        if(!match.find())throw new Issue("请输入网易云歌单编号或包含 playlist 和编号的完整链接");
        return match.group(1)!=null?match.group(1):match.group(2);
    }

    static Online.Page playlist(String link)throws Exception{return playlist(link,null);}

    static Online.Page playlist(String link,String cookie)throws Exception{
        String id=playlistId(link);
        JSONObject headers=obj("Referer",Online.WY);
        if(cookie!=null&&!cookie.isEmpty())headers.put("Cookie",cookie);
        JSONObject root=fetch(Online.WY+"api/v6/playlist/detail?id="+id+"&n=500",headers,null,12000,4*MB,false,false).json();
        JSONObject pl=root.optJSONObject("playlist");
        if(pl==null){
            root=fetch(Online.WY+"api/playlist/detail?id="+id,headers,null,12000,4*MB,false,false).json();
            pl=root.optJSONObject("result");
        }
        if(pl==null)throw new Issue("无法读取这份歌单，请检查公开状态和编号");
        Online.Page page=new Online.Page();
        Set<String> seen=new HashSet<>();
        JSONArray tracks=pl.optJSONArray("tracks");
        if(tracks!=null)for(int i=0;i<Math.min(1000,tracks.length());i++){
            JSONObject row=tracks.optJSONObject(i);
            if(row==null||!row.has("id")||row.optString("name").isEmpty())continue;
            if(!seen.add(row.optString("id")))continue;
            try{page.items.add(wySong(row));}catch(Exception ignored){}
        }
        // Fetch remaining trackIds in chunks up to 1000 total
        JSONArray trackIds=pl.optJSONArray("trackIds");
        if(trackIds!=null&&trackIds.length()>page.items.size()){
            ArrayList<String> missing=new ArrayList<>();
            for(int i=0;i<Math.min(1000,trackIds.length());i++){
                JSONObject tid=trackIds.optJSONObject(i);
                if(tid==null)continue;
                String sid=tid.optString("id");
                if(!sid.isEmpty()&&seen.add(sid))missing.add(sid);
            }
            for(int off=0;off<missing.size();off+=200){
                int end=Math.min(missing.size(),off+200);
                JSONArray c=new JSONArray();
                for(int j=off;j<end;j++)c.put(obj("id",missing.get(j)));
                try{
                    JSONObject detail=fetch(Online.WY+"api/v3/song/detail?c="+enc(c.toString()),headers,null,12000,4*MB,false,false).json();
                    JSONArray songs=detail.optJSONArray("songs");
                    if(songs!=null)for(int j=0;j<songs.length();j++){
                        JSONObject row=songs.optJSONObject(j);
                        if(row!=null)try{page.items.add(wySong(row));}catch(Exception ignored){}
                    }
                }catch(Exception ignored){break;}
            }
        }
        if(page.items.isEmpty())throw new Issue("歌单里没有可用曲目");
        int total=pl.optInt("trackCount",page.items.size());
        page.note=pl.optString("name","网易云歌单")+" · 已读取 "+page.items.size()+" / "+total+" 首";
        return page;
    }

    static JSONObject playlistMeta(String link,String cookie)throws Exception{
        String id=playlistId(link);
        JSONObject headers=obj("Referer",Online.WY);
        if(cookie!=null&&!cookie.isEmpty())headers.put("Cookie",cookie);
        JSONObject root=fetch(Online.WY+"api/v6/playlist/detail?id="+id+"&n=1",headers,null,10000,2*MB,false,false).json();
        JSONObject pl=root.optJSONObject("playlist");
        return pl==null?new JSONObject():pl;
    }

    static Online.Page wyAlbum(String albumId)throws Exception{
        if(!albumId.matches("\\d{1,19}"))throw new Issue("无效的专辑编号");
        return readAlbum(path -> get(Online.WY+path+albumId,Online.WY));
    }

    interface AlbumReader { JSONObject read(String path)throws Exception; }

    static Online.Page readAlbum(AlbumReader reader)throws Exception{
        Exception failure=null;
        for(String path:new String[]{"api/v1/album/","api/album/"}){
            JSONObject root;
            try{root=reader.read(path);}
            catch(java.io.IOException|JSONException e){failure=e;continue;}
            if(root.optInt("code",200)!=200)continue;
            JSONArray rows=root.optJSONArray("songs");
            JSONObject album=root.optJSONObject("album");
            if((rows==null||rows.length()==0)&&album!=null)rows=album.optJSONArray("songs");
            if(rows==null||rows.length()==0)continue;
            Online.Page page=new Online.Page();
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(row==null||row.optString("id").isEmpty()||row.optString("name").trim().isEmpty())continue;
                try{page.items.add(wySong(row));}catch(JSONException ignored){}
            }
            if(page.items.isEmpty())continue;
            page.note=(album==null?"专辑":album.optString("name","专辑"))+" · "+page.items.size()+" 首";
            return page;
        }
        if(failure!=null)throw failure;
        throw new Issue("这张专辑暂无可用的公开曲目，请稍后再试");
    }

    static Online.Page wyArtist(String artistId)throws Exception{
        if(!artistId.matches("\\d{1,19}"))throw new Issue("无效的歌手编号");
        JSONObject root=get(Online.WY+"api/artist/"+artistId,Online.WY);
        JSONArray rows=root.optJSONArray("hotSongs");
        Online.Page page=new Online.Page();
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);if(r!=null)try{page.items.add(wySong(r));}catch(Exception ignored){}
        }
        JSONObject art=root.optJSONObject("artist");
        page.note=(art==null?"歌手":art.optString("name","歌手"))+" · 热门 "+page.items.size()+" 首";
        return page;
    }

    static PublicCatalog.Results searchWyEntities(String keyword,String kind,int page)throws Exception{
        int type="album".equals(kind)?10:"artist".equals(kind)?100:1000;
        JSONObject root=get(Online.WY+"api/search/get/web?s="+enc(keyword)+"&type="+type+"&offset="+((page-1)*Online.LIMIT)+"&limit="+Online.LIMIT,Online.WY);
        if(root.optInt("code",200)!=200)throw new Issue("网易云搜索暂不可用");
        JSONObject result=root.optJSONObject("result");
        PublicCatalog.Results out=new PublicCatalog.Results();
        if(result==null)return out;
        out.more=page*Online.LIMIT<result.optInt(kind+"Count",0);
        if("album".equals(kind)){
            JSONArray rows=result.optJSONArray("albums");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject o=rows.optJSONObject(i);if(o==null)continue;
                JSONObject ar=o.optJSONObject("artist");
                out.add(new BrowseEntry(o.optString("id"),o.optString("name"),
                    (ar==null?"":ar.optString("name"))+" · "+o.optInt("size",0)+" 首",
                    o.optString("picUrl","").replaceFirst("(?i)^http://","https://"),"album","wy"));
            }
        }else if("artist".equals(kind)){
            JSONArray rows=result.optJSONArray("artists");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject o=rows.optJSONObject(i);if(o==null)continue;
                out.add(new BrowseEntry(o.optString("id"),o.optString("name"),
                    o.optInt("albumSize",0)+" 张专辑",
                    o.optString("picUrl",o.optString("img1v1Url","")).replaceFirst("(?i)^http://","https://"),"artist","wy"));
            }
        }else{
            JSONArray rows=result.optJSONArray("playlists");
            if(rows!=null)for(int i=0;i<rows.length();i++){
                JSONObject o=rows.optJSONObject(i);if(o==null)continue;
                JSONObject creator=o.optJSONObject("creator");
                out.add(new BrowseEntry(o.optString("id"),o.optString("name"),
                    (creator==null?"":creator.optString("nickname")+" · ")+o.optInt("trackCount",0)+" 首",
                    o.optString("coverImgUrl","").replaceFirst("(?i)^http://","https://"),"playlist","wy"));
            }
        }
        return out;
    }

    // QQ Music full search via musicu.fcg DoSearchForQQMusicLite (falls back to smartbox in Online.java)
    static JSONObject qqSearchData(String keyword,int page,int limit,int type)throws Exception{
        long group=(long)(Math.random()*20)+1;
        long rand=(long)(Math.random()*4194305);
        long today=System.currentTimeMillis()%86400000L;
        String searchId=String.valueOf(group*18014398509481984L+rand*4294967296L+today);
        JSONObject payload=obj(
            "comm",obj("ct","11","cv","1003006","v","1003006","os_ver","12","tmeAppID","qqmusiclight","format","json"),
            "req",obj(
                "module","music.search.SearchCgiService",
                "method","DoSearchForQQMusicLite",
                "param",obj(
                    "search_id",searchId,"remoteplace","search.android.keyboard","query",keyword,
                    "page_num",page,"num_per_page",limit,"search_type",type,"highlight",0,"nqc_flag",0,"page_id",1,"grp",1
                )
            )
        );
        JSONObject res=post("https://u.y.qq.com/cgi-bin/musicu.fcg",payload,obj("Referer",Online.QQ));
        JSONObject req=res.optJSONObject("req");
        if(req==null||req.optInt("code",-1)!=0)throw new Issue("QQ 搜索接口不可用");
        JSONObject data=req.optJSONObject("data");
        if(data==null||data.optInt("code",-1)!=0)throw new Issue("QQ 搜索接口不可用");
        return data;
    }

    static Online.Page searchQqSongs(String keyword,int page,int limit)throws Exception{
        JSONObject data=qqSearchData(keyword,page,limit,0);
        JSONObject body=data.optJSONObject("body");
        JSONArray rows=body==null?null:body.optJSONArray("item_song");
        if(rows==null||rows.length()==0)throw new Issue("QQ 搜索接口未返回结果");
        Online.Page out=qqTracks(rows);
        if(out.items.isEmpty())throw new Issue("QQ 搜索接口未返回可用歌曲");
        JSONObject meta=data.optJSONObject("meta");
        out.more=meta!=null&&page*limit<meta.optInt("sum",0);
        out.note="QQ 音乐 · 公开音频或已启用的 tx 脚本";
        return out;
    }

    // Smartbox results only carry a song MID. Fetch the corresponding media MID, duration
    // and artwork in one request. Never replace a result by a title-only match.
    static Map<String,Song> qqDetails(List<String> mids)throws Exception{
        JSONObject payload=obj("comm",obj("ct","11","cv","1003006","v","1003006","os_ver","12","tmeAppID","qqmusiclight","format","json"));
        for(int i=0;i<mids.size();i++){
            payload.put("req_"+i,obj("module","music.pf_song_detail_svr","method","get_song_detail_yqq",
                "param",obj("song_mid",mids.get(i),"song_id",0,"song_type",0)));
        }
        JSONObject res=post("https://u.y.qq.com/cgi-bin/musicu.fcg",payload,obj("Referer",Online.QQ));
        return qqDetailRows(mids,res);
    }

    static Map<String,Song> qqDetailRows(List<String> mids,JSONObject res)throws Exception{
        Map<String,Song> out=new HashMap<>();
        for(int i=0;i<mids.size();i++){
            JSONObject response=res.optJSONObject("req_"+i);
            if(response==null||response.optInt("code",-1)!=0)continue;
            JSONObject data=response.optJSONObject("data");
            JSONObject row=data==null?null:data.optJSONObject("track_info");
            if(row==null||!mids.get(i).equals(row.optString("mid"))||row.optString("name").trim().isEmpty())continue;
            Online.Page page=qqTracks(new JSONArray().put(row));
            if(!page.items.isEmpty())out.put(mids.get(i),page.items.get(0));
        }
        return out;
    }

    static Online.Page qqSuggestions(JSONArray rows)throws Exception{
        Online.Page page=new Online.Page();
        page.note="QQ 音乐 · 搜索建议";
        if(rows==null)return page;
        LinkedHashMap<String,Song> suggestions=new LinkedHashMap<>();
        for(int i=0;i<rows.length()&&suggestions.size()<10;i++){
            JSONObject o=rows.optJSONObject(i);if(o==null)continue;
            String mid=o.optString("mid");
            if(!mid.matches("[A-Za-z0-9]{1,48}")||o.optString("name").trim().isEmpty())continue;
            suggestions.put(mid,Song.online("tx","","QQ 音乐",obj("id",mid,"numericId",o.optString("id"),
                "name",o.optString("name"),"singer",o.optString("singer"),"album",o.optString("albumname",""))));
        }
        if(!suggestions.isEmpty())try{
            suggestions.putAll(qqDetails(new ArrayList<>(suggestions.keySet())));
        }catch(Exception ignored){ /* Keep usable MIDs if the metadata service is unavailable. */ }
        page.items.addAll(suggestions.values());
        return page;
    }

    static Online.Page qqTracks(JSONArray rows)throws Exception{
        Online.Page out=new Online.Page();
        for(int i=0;i<rows.length();i++){
            JSONObject s=rows.optJSONObject(i);if(s==null)continue;
            if(s.optJSONObject("songInfo")!=null)s=s.getJSONObject("songInfo");
            String mid=s.optString("mid",s.optString("songmid"));if(mid.isEmpty())continue;
            JSONObject alb=s.optJSONObject("album");
            String albMid=alb==null?s.optString("albummid"):alb.optString("mid","");
            String albName=alb==null?s.optString("albumname"):alb.optString("name","");
            String cover=albMid.isEmpty()?"":"https://y.gtimg.cn/music/photo_new/T002R500x500M000"+albMid+".jpg";
            JSONArray singers=s.optJSONArray("singer");
            StringJoiner sj=new StringJoiner(" / ");
            if(singers!=null)for(int j=0;j<singers.length();j++){
                JSONObject ar=singers.optJSONObject(j);if(ar!=null)sj.add(ar.optString("name"));
            }
            JSONObject file=s.optJSONObject("file");
            String mediaMid=file!=null&&!file.optString("media_mid","").isEmpty()?file.optString("media_mid"):s.optString("strMediaMid","");
            JSONObject pay=s.optJSONObject("pay");
            out.items.add(Song.online("tx","","QQ 音乐",obj(
                "id",mid,"strMediaMid",mediaMid.isEmpty()?mid:mediaMid,"numericId",s.optString("id",s.optString("songid")),
                "mediaKnown",!mediaMid.isEmpty(),"payPlay",pay==null?-1:pay.optInt("pay_play",-1),
                "name",s.optString("name",s.optString("songname")),"singer",sj.toString(),"album",albName,"albumId",albMid,
                "durationMs",s.optInt("interval")*1000,"cover",cover
            )));
        }
        return out;
    }

    // Public Kugou lyrics lookup fallback (search + download LRC)
    static JSONObject kugouLyric(Song song)throws Exception{
        String hash=song.info().optString("hash",song.info().optString("id",""));
        return kugouLyricByHash(hash,song.title,song.artist,song.duration);
    }

    static JSONObject kugouLyricByHash(String hash,String title,String artist,int durationMs)throws Exception{
        String kw=(title==null?"":title)+" "+(artist==null?"":artist);
        int dur=Math.max(0,durationMs);
        String url="https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&lrctxt=1&keyword="+enc(kw.trim())+"&duration="+dur+"&timelength="+dur;
        if(hash!=null&&!hash.isEmpty())url+="&hash="+enc(hash);
        JSONObject res=get(url,"https://www.kugou.com/");
        JSONArray cands=res.optJSONArray("candidates");
        if(cands==null||cands.length()==0)return null;
        JSONObject first=cands.optJSONObject(0);if(first==null)return null;
        String id=first.optString("id"),key=first.optString("accesskey");
        if(id.isEmpty()||key.isEmpty())return null;
        JSONObject dl=get("https://lyrics.kugou.com/download?ver=1&client=pc&id="+enc(id)+"&accesskey="+enc(key)+"&fmt=lrc&charset=utf8","https://www.kugou.com/");
        String content=dl.optString("content","");
        if(content.isEmpty())return null;
        String txt=new String(Base64.decode(content,Base64.DEFAULT),StandardCharsets.UTF_8);
        return obj("lyric",txt);
    }

    // Public QQ Music lyrics lookup via fcg_query_lyric_new.fcg (works without cookies/3DES)
    static JSONObject qqLyric(Song song)throws Exception{
        String mid=song.info().optString("songmid",song.info().optString("id",""));
        return qqLyricByMid(mid);
    }

    static JSONObject qqLyricByMid(String mid)throws Exception{
        if(mid==null||mid.trim().isEmpty())return null;
        JSONObject res=get("https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid="+enc(mid.trim())+"&format=json&nobase64=1&g_tk=5381",Online.QQ);
        if(res.optInt("retcode",-1)!=0)return null;
        String lyric=unescapeEntities(res.optString("lyric",""));
        String trans=unescapeEntities(res.optString("trans",""));
        if(lyric.trim().isEmpty())return null;
        return trans.trim().isEmpty()?obj("lyric",lyric):obj("lyric",lyric,"tlyric",trans);
    }

    static String unescapeEntities(String raw){
        if(raw==null||raw.isEmpty()||raw.indexOf('&')<0)return raw==null?"":raw;
        return raw.replace("&apos;","'").replace("&quot;","\"").replace("&lt;","<").replace("&gt;",">")
            .replace("&#10;","\n").replace("&#13;","").replace("&#32;"," ").replace("&#39;","'")
            .replace("&#40;","(").replace("&#41;",")").replace("&#45;","-").replace("&#58;",":")
            .replace("&amp;","&");
    }

    static boolean hasComments(Online online,Song song){
        if(!song.online())return false;
        if(song.plugin().isEmpty()&&"wy".equals(song.source()))return true;
        return provider(online,song)!=null;
    }
    static Sources.Plugin provider(Online online,Song song){
        if(song.plugin().isEmpty()&&!Arrays.asList(SourceConfig.PLATFORMS).contains(song.source()))return null;
        for(Sources.Plugin p:online.scripts.list)if(p.active&&(song.plugin().isEmpty()||song.plugin().equals(p.id))&&p.supports(song.source(),"musicComment"))return p;
        return null;
    }
    static List<String[]> commentProviders(Online online,Song song){
        List<String[]> out=new ArrayList<>();
        if(!song.online())return out;
        String source=song.source();
        if(song.plugin().isEmpty()&&"wy".equals(source))out.add(new String[]{"wy","网易云"});
        if(song.plugin().isEmpty()&&!Arrays.asList(SourceConfig.PLATFORMS).contains(source))return out;
        for(Sources.Plugin p:online.scripts.list){
            if(p.active&&(song.plugin().isEmpty()||song.plugin().equals(p.id))&&p.supports(source,"musicComment")){
                out.add(new String[]{"plugin:"+p.id,p.meta.optString("name",p.id)});
            }
        }
        return out;
    }
    static JSONObject comments(Online online,Song song,boolean hot,int page)throws Exception{
        return comments(online,song,hot,page,"auto");
    }
    static JSONObject comments(Online online,Song song,boolean hot,int page,String providerKey)throws Exception{
        String key=(providerKey==null||providerKey.trim().isEmpty())?"auto":providerKey.trim();
        String source=song.source();
        boolean builtin=song.plugin().isEmpty()&&"wy".equals(source);
        Sources.Plugin pickedPlugin=null;
        if(key.startsWith("plugin:")){
            String pid=key.substring("plugin:".length());
            for(Sources.Plugin p:online.scripts.list){
                if(p.active&&p.id.equals(pid)&&p.supports(source,"musicComment")){pickedPlugin=p;break;}
            }
            if(pickedPlugin==null)throw new Issue("所选评论音源已停用或不支持");
            JSONObject res=online.scripts.call(pickedPlugin,"musicComment",obj("source",source,"musicInfo",Online.info(song),"type",hot?"hot":"new",
                "page",page,"limit",SIZE));
            res.put("providerKey",key);
            res.put("providerName",pickedPlugin.meta.optString("name",pickedPlugin.id));
            return res;
        }
        if(!"wy".equals(key)){
            Sources.Plugin p=provider(online,song);
            if(p!=null&&(!builtin||online.option("pluginsFirst",false))){
                try{
                    JSONObject res=online.scripts.call(p,"musicComment",obj("source",source,"musicInfo",Online.info(song),"type",hot?"hot":"new",
                        "page",page,"limit",SIZE));
                    res.put("providerKey","plugin:"+p.id);
                    res.put("providerName",p.meta.optString("name",p.id));
                    return res;
                }catch(Exception e){if(!builtin||!online.option("fallback",true))throw e;}
            }
        }
        if(!builtin)throw new Issue("请先启用支持该平台评论的音源");
        String id=song.info().getString("id");
        if(!id.matches("\\d{1,19}"))throw new Issue("无效的歌曲编号");
        JSONObject reply=get(Online.WY+"api/v1/resource/comments/R_SO_4_"+id+"?limit="+SIZE+"&offset="+((page-1)*SIZE),Online.WY);
        JSONArray rows=reply.optJSONArray(hot?"hotComments":"comments"),out=new JSONArray();
        if(rows==null&&reply.optInt("code")!=200)throw new Issue("当前歌曲的评论不可用");
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null)continue;
            JSONObject user=row.optJSONObject("user");
            out.put(obj("userName",user==null?"听众":user.optString("nickname"),"text",row.optString("content"),
                "likedCount",row.optInt("likedCount"),"time",row.optLong("time")));
        }
        return obj("list",out,"total",hot?out.length():reply.optInt("total",out.length()),"providerKey","wy","providerName","网易云");
    }
}
