package app.splayer.mobile;

import org.json.*;
import java.util.*;
import static app.splayer.mobile.Net.*;

public final class Alpha12Checks {
    static int count;
    static void check(boolean ok,String name) {
        if(!ok)throw new AssertionError(name);
        count++;
    }
    public static void main(String[] args)throws Exception {
        JSONObject row=obj("singerMID","a1","singerName","AA","subtitle","songs","singerPic","http://example.org/test");
        JSONObject data=obj("body",obj("singer",new JSONArray().put(row).put(obj("singerName","no id"))),"meta",obj("sum",31));
        PublicCatalog.Results artists=PublicCatalog.qqResults(data,"artist",1);
        check(PublicCatalog.label("<em>Jay</em> &amp; Co").equals("Jay & Co"),"search highlights");
        check(artists.size()==1&&artists.more,"tx artist paging");
        check(artists.get(0).cover.startsWith("https://"),"https cover");
        check(!PublicCatalog.qqResults(data,"artist",2).more,"last page");
        check(PublicCatalog.qqResults(data,"playlist",1).isEmpty(),"unavailable category");
        Song tx=Catalog.qqTracks(new JSONArray().put(obj("songid","12","songmid","x","songname","S","albummid","m","albumname","N"))).items.get(0);
        check(tx.title.equals("S")&&tx.album.equals("N")&&tx.info().getString("numericId").equals("12"),"legacy playlist");
        Song tx2=Catalog.qqTracks(new JSONArray().put(obj("songInfo",obj("mid","z","id",42,"name","song","interval",118)))).items.get(0);
        check(tx2.duration==118000&&tx2.source().equals("tx"),"new songInfo");
        PublicCatalog.Results kg=PublicCatalog.kgResults(obj("status",1,"data",new JSONArray().put(obj("singerid",31,"singername","artist"))),"artist",1);
        check(kg.size()==1&&!kg.more&&kg.get(0).id.equals("31"),"kg singers");
        JSONObject info=obj("albumid",21,"albumname","Album","imgurl","http://example.org/{size}/foo");
        kg=PublicCatalog.kgResults(obj("status",1,"data",obj("total",50,"info",new JSONArray().put(info))),"album",1);
        check(kg.more&&kg.get(0).cover.contains("/400/"),"kg albums");
        Online.Page tracks=PublicCatalog.kgTracks(obj("total",51,"info",new JSONArray().put(obj("hash","H","filename","A - B - C","duration","30")).put(obj("filename","no hash"))),kg.get(0),1);
        check(tracks.items.size()==1&&tracks.more,"kg songs");
        Song song=tracks.items.get(0);
        check(song.title.equals("B - C")&&song.artist.equals("A")&&song.album.equals("Album")&&song.duration==30000,"kg track");
        check(Online.qualityLabel("lossless","hq","hq",false).contains("已降级"),"capability fallback");
        check(Online.qualityLabel("hq","hq","lq",true).contains("脚本返回较低音质"),"stream fallback");
        check(Online.qualityLabel("hq","hq","",false).contains("按请求"),"unconfirmed");
        check(Online.qualityLabel("hq","hq","hq",true).contains("试听"),"trial");
        Library lib=new Library();
        Online online=new Online(lib);
        Sources.Plugin plugin=OnlineChecks.plugin(online.scripts,"test");
        Song target=Song.online("wy","","",obj("id","99","name","sample"));
        check(online.qualityRoutes(target,"hq").isEmpty(),"network off");
        online.scripts.db.edit().putBoolean("test#network",true).apply();
        check(online.qualityRoutes(target,"hq").equals(Collections.singletonList("test")),"authorized script");
        check(online.qualityRoutes(target,"bogus").isEmpty(),"unknown quality");
        lib.prefs.edit().putBoolean("qualityDown",false).apply();
        check(online.qualityRoutes(target,"lossless").isEmpty(),"fallback off");
        plugin.active=false;
        check(online.qualityRoutes(target,"hq").isEmpty(),"disabled");
        System.out.println(count+" alpha.12 checks passed.");
        if(!Arrays.asList(args).contains("--public"))return;
        for(String source:new String[]{"tx","kg","wy"})for(String kind:new String[]{"album","artist","playlist"}){
            PublicCatalog.Results list=PublicCatalog.search(source,"周杰伦",kind,1);
            check(!list.isEmpty(),source+" "+kind);
            String id=list.get(0).id;
            Online.Page results="wy".equals(source)?
                ("album".equals(kind)?Catalog.wyAlbum(id):"artist".equals(kind)?Catalog.wyArtist(id):Catalog.playlist(id)):
                PublicCatalog.detail(list.get(0),1);
            check(!results.items.isEmpty()&&results.items.get(0).source().equals(source),source+" detail "+kind);
            if(results.more&&!"wy".equals(source)){
                Online.Page more=PublicCatalog.detail(list.get(0),2);
                check(!more.items.isEmpty()&&!more.items.get(0).id.equals(results.items.get(0).id),source+" next tracks "+kind);
            }
            if(list.more){
                PublicCatalog.Results next=PublicCatalog.search(source,"周杰伦",kind,2);
                check(!next.isEmpty()&&!next.get(0).id.equals(list.get(0).id),source+" next "+kind);
            }
            System.out.println(source+" "+kind+" = "+list.size()+" results"+(list.more?", page 2 OK":"")+
                ", "+results.items.size()+" tracks"+(results.more?", continued":""));
        }
    }
}
