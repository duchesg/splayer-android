package app.splayer.mobile;

import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;
import static app.splayer.mobile.Net.*;

/** Read-only public catalogue. No login cookies or script configuration. */
final class PublicCatalog {
    private static final String KG="https://mobiles.kugou.com/api/v3/";
    private static final int BATCH=50;
    static final class Results extends ArrayList<Catalog.BrowseEntry> { boolean more; }

    static String kindKey(String kind)throws Issue {
        switch(kind){
            case "artist":return "singer";
            case "playlist":return "special";
            case "album":return "album";
            default:throw new Issue("未知搜索分类");
        }
    }
    static String label(String value){
        return Catalog.unescapeEntities(value).replaceAll("(?i)</?em>","").trim();
    }
    private static String pic(String url){
        return url.replace("{size}","400").replaceFirst("(?i)^http://","https://");
    }
    static Results search(String source,String text,String kind,int page)throws Exception{
        String key=kindKey(kind);
        if(page<1||page>1000||text.trim().isEmpty())throw new Issue("请检查搜索关键词和页码");
        switch(source){
            case "wy":return Catalog.searchWyEntities(text,kind,page);
            case "tx":
                int type="artist".equals(kind)?1:"album".equals(kind)?2:3;
                return qqResults(Catalog.qqSearchData(text,page,Online.LIMIT,type),kind,page);
            case "kg":
                return kgResults(get(KG+"search/"+key+"?keyword="+enc(text)+"&page="+page+
                    "&pagesize="+Online.LIMIT+"&showtype=1","https://www.kugou.com/"),kind,page);
            default:throw new Issue("当前来源不支持分类搜索");
        }
    }

    static Results qqResults(JSONObject data,String kind,int page)throws Exception{
        Results out=new Results();
        JSONObject body=data.optJSONObject("body"),meta=data.optJSONObject("meta");
        if(body==null)throw new Issue("QQ 音乐未返回分类结果");
        boolean artist="artist".equals(kind),album="album".equals(kind);
        JSONArray rows=body.optJSONArray(artist?"singer":album?"item_album":"item_songlist");
        if(rows==null)return out;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String id=row.optString(artist?"singerMID":album?"albummid":"dissid");
            String name=row.optString(artist?"singerName":album?"name":"dissname");
            if(id.isEmpty()||name.isEmpty())continue;
            out.add(new Catalog.BrowseEntry(id,label(name),label(row.optString(artist?"subtitle":"description")),
                pic(row.optString(artist?"singerPic":album?"pic":"logo")),kind,"tx"));
        }
        out.more=meta!=null&&page*Online.LIMIT<meta.optInt("sum");
        return out;
    }

    static Results kgResults(JSONObject root,String kind,int page)throws Exception{
        if(root.optInt("status")!=1)throw new Issue("酷狗搜索暂不可用");
        Results out=new Results();
        String key=kindKey(kind);
        JSONObject data=root.optJSONObject("data");
        JSONArray rows=data==null?root.optJSONArray("data"):data.optJSONArray("info");
        if(rows==null)return out;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String id=row.optString(key+"id"),name=row.optString(key+"name");
            if(id.isEmpty()||name.isEmpty())continue;
            String who="artist".equals(kind)?"酷狗歌手":row.optString("singername",row.optString("nickname"));
            String sub=who+(row.has("songcount")?(who.isEmpty()?"":" · ")+row.optInt("songcount")+" 首":"");
            out.add(new Catalog.BrowseEntry(id,label(name),label(sub),pic(row.optString("imgurl")),kind,"kg"));
        }
        // The singer endpoint returns a flat list without an offset or total.
        out.more=data!=null&&page*Online.LIMIT<data.optInt("total");
        return out;
    }

    static Online.Page detail(Catalog.BrowseEntry item,int page)throws Exception{
        String key=kindKey(item.kind);
        if(!item.id.matches("[0-9a-zA-Z]{1,64}")||page<1||page>1000)throw new Issue("条目编号或页码无效");
        if("kg".equals(item.platform)){
            JSONObject root=get(KG+key+"/song?"+key+"id="+item.id+"&page="+page+"&pagesize="+BATCH,"https://www.kugou.com/");
            if(root.optInt("status")!=1||root.optJSONObject("data")==null)throw new Issue("酷狗曲目暂不可用");
            return kgTracks(root.getJSONObject("data"),item,page);
        }
        if(!"tx".equals(item.platform))throw new Issue("不支持的来源");
        if("playlist".equals(item.kind)){
            JSONObject root=get("https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1"+
                "&onlysonglist=0&platform=yqq&needNewCode=0&disstid="+item.id+"&format=json",Online.QQ);
            JSONArray lists=root.optJSONArray("cdlist");
            JSONObject list=lists==null?null:lists.optJSONObject(0);
            if(list==null||list.optJSONArray("songlist")==null)throw new Issue("QQ 音乐歌单暂不可用");
            return Catalog.qqTracks(list.getJSONArray("songlist"));
        }
        boolean album="album".equals(item.kind);
        JSONObject params=obj("begin",(page-1)*BATCH,"num",BATCH,"order",album?2:1);
        if(album)params.put("albumMid",item.id).put("albumID",0);
        else params.put("singerMid",item.id);
        JSONObject payload=obj("comm",obj("ct","11","cv","1003006","v","1003006","os_ver","12","tmeAppID","qqmusiclight","format","json"),
            "req",obj("module",album?"music.musichallAlbum.AlbumSongList":"musichall.song_list_server",
                "method",album?"GetAlbumSongList":"GetSingerSongList","param",params));
        JSONObject req=post("https://u.y.qq.com/cgi-bin/musicu.fcg",payload,obj("Referer",Online.QQ)).optJSONObject("req");
        JSONObject data=req==null?null:req.optJSONObject("data");
        if(data==null||req.optInt("code",-1)!=0||data.optJSONArray("songList")==null)throw new Issue("QQ 音乐曲目暂不可用");
        Online.Page out=Catalog.qqTracks(data.getJSONArray("songList"));
        out.more=page*BATCH<data.optInt("totalNum");
        return out;
    }

    static Online.Page kgTracks(JSONObject data,Catalog.BrowseEntry item,int page)throws Exception{
        Online.Page out=new Online.Page();
        JSONArray rows=data.optJSONArray("info");
        if(rows==null)return out;
        boolean album="album".equals(item.kind);
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);if(row==null)continue;
            String hash=row.optString("hash"),file=row.optString("filename");
            if(hash.isEmpty()||file.isEmpty())continue;
            int split=file.indexOf(" - ");
            String artist=split<0?row.optString("singername"):file.substring(0,split);
            String name=split<0?file:file.substring(split+3);
            out.items.add(Song.online("kg","","酷狗",obj("id",hash,"hash",hash,"audioId",row.optString("audio_id"),
                "mixSongId",row.optString("mixsongid"),"name",name,"singer",artist,
                "album",row.optString("album_name",album?item.title:""),"albumId",row.optString("album_id",album?item.id:""),
                "durationMs",row.optInt("duration")*1000,"cover",album?item.cover:pic(row.optString("imgurl")))));
        }
        out.more=page*BATCH<data.optInt("total");
        return out;
    }
}
