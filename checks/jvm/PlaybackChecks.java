package app.splayer.mobile;

import java.util.*;
import org.json.*;
import static app.splayer.mobile.Net.*;

public final class PlaybackChecks {
    private static int count;
    private static void check(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        count++;
    }
    private static void issue(OnlineChecks.Run run,String expected)throws Exception{
        try{run.execute();throw new AssertionError("Expected failure: "+expected);}
        catch(Issue e){check(e.getMessage().contains(expected),expected);}
    }
    static JSONObject result(JSONArray rows){
        return obj("code",0,"req_0",obj("code",0,"data",obj("midurlinfo",rows,"sip",new JSONArray())));
    }
    static JSONObject entry(String id,String media){
        return obj("songmid",id,"filename","M500"+media+".mp3","result",0,"purl","M500"+media+".mp3");
    }
    public static void main(String[] args)throws Exception{
        Library lib=new Library();
        Online online=new Online(lib);
        Sources.Plugin script=online.scripts.new Plugin(obj("id","unit","name","Unit","caps",obj(
            "tx",obj("actions",new JSONArray().put("musicUrl")),"kg",obj("actions",new JSONArray().put("musicUrl")))));
        script.active=true;
        online.scripts.list.add(script);
        online.scripts.db.edit().putBoolean("unit#network",true).apply();
        String hash="0123456789ABCDEF0123456789ABCDEF";
        Song tx=Song.online("tx","","QQ 音乐",obj("id","song1","name","Track","strMediaMid","song1"));
        Song kg=Song.online("kg","","酷狗",obj("id",hash,"hash",hash,"name","Track"));
        Song own=Song.online("kg","unit","Plugin",kg.info());
        check(online.route(tx).equals(Arrays.asList("","unit")),"guest first");
        check(online.route(kg).equals(Arrays.asList("","unit")),"kg first");
        check(online.route(own).equals(Collections.singletonList("unit")),"plugin owned");
        check(online.route(kg,true).equals(Collections.singletonList("unit")),"no public download");
        check(online.qualityRoutes(tx,"hq").equals(Arrays.asList("","unit")),"switch quality");
        lib.prefs.edit().putBoolean("pluginsFirst",true).apply();
        check(online.route(tx).equals(Arrays.asList("unit","")),"script first");
        lib.prefs.edit().putBoolean("fallback",false).apply();
        check(online.route(kg).equals(Collections.singletonList("unit")),"no fallback");
        lib.prefs.edit().putBoolean("catalogAudio",false).putBoolean("fallback",true).apply();
        check(online.route(tx).equals(Collections.singletonList("unit")),"opt out");
        JSONObject backup=SourceConfig.snapshot(online);
        check(!backup.getBoolean("catalogAudio"),"persist option");
        backup.remove("catalogAudio");SourceConfig.apply(online,SourceConfig.parse(backup.toString()));
        check(!online.option("catalogAudio",true),"old profiles preserve option");
        issue(()->online.resolve(kg,""),"未开启");
        issue(()->PublicAudio.resolve(own,"hq",true),"内置");
        JSONObject song=obj("mid","song1","id",33,"name","Track","interval",252,"pay",obj("pay_play",1),
            "file",obj("media_mid","file2"),"album",obj("mid","alb3","name","Album"));
        JSONObject response=obj("req_0",obj("code",0,"data",obj("track_info",song)));
        Song detail=Catalog.qqDetailRows(Collections.singletonList("song1"),response).get("song1");
        check(detail.id.equals(tx.id)&&detail.duration==252000,"stable id and duration");
        check(detail.info().getString("strMediaMid").equals("file2")&&detail.info().getInt("payPlay")==1,"actual media id");
        check(Catalog.qqDetailRows(Collections.singletonList("different"),response).isEmpty(),"reject substitution");
        tx.lyric="local.lrc";
        Song merged=Song.preferCatalog(tx,detail);
        check(merged.duration==252000&&merged.lyric.equals("local.lrc")&&merged.album.equals("Album"),"old saved suggestion");
        check(Song.preferCatalog(merged,tx)==merged,"no downgrade");
        check(Song.preferCatalog(kg,detail)==kg,"no cross match");
        JSONObject param=PublicAudio.qqRequest("song1","file2","hq",true).getJSONObject("req_0").getJSONObject("param");
        check(param.getJSONArray("filename").getString(0).equals("M800file2.mp3"),"QQ filename");
        check(param.getJSONArray("songmid").getString(0).equals("song1"),"QQ MID");
        check(param.getJSONArray("filename").length()==param.getJSONArray("songtype").length(),"aligned arrays");
        JSONArray replies=new JSONArray().put(entry("wrong","file2")).put(entry("song1","file2"));
        Online.Stream stream=PublicAudio.qqStream("song1","file2",0,"hq",true,result(replies));
        check(stream.title.contains("128 kbps")&&stream.title.contains("降级"),"QQ fallback");
        check(stream.url.equals("https://isure.stream.qqmusic.qq.com/M500file2.mp3"),"empty mirror");
        issue(()->PublicAudio.qqStream("song1","file2",0,"hq",false,result(replies)),"关闭降级");
        issue(()->PublicAudio.qqStream("song1","file2",1,"hq",true,result(new JSONArray().put(entry("song1","file2").put("result",104003)))),"权益");
        issue(()->PublicAudio.qqStream("song1","file2",0,"hq",true,result(new JSONArray().put(entry("song1","file2").put("purl","https://other.example/song")))),"有效");
        issue(()->PublicAudio.qqStream("song1","file2",0,"hq",true,result(new JSONArray().put(entry("other","file2")))),"未提供");
        JSONObject free=obj("status",1,"hash",hash,"bitRate",128,"privilege",0,"url","https://sharefs.kugou.com/file.mp3");
        check(PublicAudio.kgStream(hash,free,"lq",false).title.contains("128 kbps"),"KG stream");
        issue(()->PublicAudio.kgStream(hash,free,"hq",false),"关闭降级");
        issue(()->PublicAudio.kgStream("other",free,"hq",true),"不符");
        issue(()->PublicAudio.kgStream(hash,free.put("privilege",10),"hq",true),"完整音频");
        issue(()->PublicAudio.kgStream(hash,free.put("privilege",0).put("is_free_part",1),"hq",true),"完整音频");
        System.out.println(count+" playback checks passed.");
        if(!Arrays.asList(args).contains("--public"))return;
        String first="003Rxsvb1Vwl5U",second="002X341p3h2B9F";
        Map<String,Song> tracks=Catalog.qqDetails(Arrays.asList(first,second));
        check(tracks.get(first).duration>0&&tracks.get(second).duration>0,"QQ lookup");
        for(Song sample:Arrays.asList(tracks.get(first),tracks.get(second),
            Song.online("kg","","酷狗",obj("id","20C56435B85D0EC55ED2D3686C05DD58","name","One Last Kiss")))){
            try{
                Online.Stream pub=PublicAudio.resolve(sample,"hq",true);
                Response audio=fetch(pub.url,obj("Referer",pub.headers.get("Referer")),null,10000,0,false,true);
                check(audio.code==200||audio.code==206,"guest audio");
                System.out.println(pub.title+" HTTP "+audio.code);
            }catch(Issue e){
                if(sample==tracks.get(first)&&e.getMessage().contains("权益"))System.out.println("QQ restricted result correctly identified");
                else throw e;
            }
        }
    }
}
