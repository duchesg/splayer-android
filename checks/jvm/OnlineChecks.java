package app.splayer.mobile;
import java.util.*;
import java.io.*;
import java.util.zip.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
import static app.splayer.mobile.Net.*;
public final class OnlineChecks {
    static int count;
    static void eq(Object a,Object b){
        if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);
        count++;
    }
    interface Run {void execute()throws Exception;}
    static void refused(Run f)throws Exception{
        try{f.execute();throw new AssertionError("Expected rejection");}catch(Net.Issue expected){count++;}
    }
    static Sources.Plugin plugin(Sources scripts,String id){
        Sources.Plugin p=scripts.new Plugin(obj("id",id,"name",id,"caps",obj("wy",obj(
            "actions",new JSONArray(Arrays.asList("musicUrl","musicComment")),"qualities",new JSONArray(Arrays.asList("hq","lq"))))));
        p.active=true;scripts.list.add(p);return p;
    }
    public static void main(String[] args)throws Exception{
        Library lib=new Library();
        Online online=new Online(lib);
        Sources scripts=online.scripts;
        String code="/**\n * @id unit.one\n * @name 单元测试\n * @apiLevel 5\n */\nsplayer.register({});";
        byte[] bytes=code.getBytes(StandardCharsets.UTF_8);
        Sources.Import parsed=Sources.parse(bytes);
        eq(parsed.meta.getString("id"),"unit.one");
        eq(parsed.meta.getString("name"),"单元测试");
        ByteArrayOutputStream compressed=new ByteArrayOutputStream();
        try(DeflaterOutputStream out=new DeflaterOutputStream(compressed)){out.write(bytes);}
        String raw="gz_"+Base64.getEncoder().encodeToString(compressed.toByteArray());
        eq(Sources.parse(raw.getBytes(StandardCharsets.UTF_8)).code,code);
        refused(()->Sources.parse("<html>not a source</html>".getBytes(StandardCharsets.UTF_8)));
        refused(()->Sources.parse(code.replace("Level 5","Level 6").getBytes(StandardCharsets.UTF_8)));
        eq(Sources.parse(code.replace("Level 5","Level 0").getBytes(StandardCharsets.UTF_8)).meta.getInt("apiLevel"),1);
        eq(Catalog.playlistId("分享 https://music.163.com/#/playlist?id=12345&foo=0"),"12345");
        eq(Catalog.playlistId("https://y.music.163.com/m/playlist/9876/"),"9876");
        eq(Catalog.playlistId("3778678"),"3778678");
        refused(()->Catalog.playlistId("https://example.invalid/?id=456"));
        eq(https("http://example.invalid/a"),"https://example.invalid/a");
        refused(()->https("file:///data/local"));
        refused(()->https("https://tester@example.invalid/files"));
        refused(()->checkPublic("127.0.0.1"));
        refused(()->checkPublic("192.168.40.1"));
        refused(()->checkPublic("::1"));
        refused(()->read(new ByteArrayInputStream(new byte[10]),4));
        Sources.Plugin a=plugin(scripts,"unit.one"),b=plugin(scripts,"unit.two");
        eq(a.quality("wy","hi-res",true),"hq");eq(a.quality("wy","hi-res",false),null);
        eq(a.quality("wy","sq",true),"lq");eq(b.network(),false);
        JSONObject info=obj("id","9876","name","演示","singer","Artist","durationMs",8800);
        Song song=Song.online("wy","","网易云",info);
        Song original=Song.online("wy",b.id,"独立",info);
        eq(online.route(song),Arrays.asList("",a.id,b.id));
        eq(online.route(song,true),Arrays.asList(a.id,b.id));
        eq(online.route(Song.online("itunes","","试听",info),true).isEmpty(),true);
        eq(online.route(Song.online("direct","","HTTPS",info),true),Collections.singletonList(""));
        lib.prefs.edit().putBoolean("fallback",false).apply();
        eq(online.route(song),Collections.singletonList(""));
        eq(online.route(song,true),Collections.singletonList(a.id));
        eq(online.downloadQuality(),online.quality());
        lib.prefs.edit().putBoolean("fallback",true).putString("downloadQuality","lossless").apply();
        eq(online.downloadQuality(),"lossless");eq(online.quality(),"hq");
        eq(online.route(original),Collections.singletonList(b.id));
        eq(new Song(new JSONObject(original.json().toString())).plugin(),b.id);
        eq(Catalog.hasComments(online,original),true);
        lib.prefs.edit().putBoolean("pluginsFirst",true).putString("priority.wy",b.id).putString("quality","sq").apply();
        eq(online.route(song),Arrays.asList(b.id,a.id,""));
        lib.prefs.edit().putBoolean("fallback",false).apply();
        eq(online.route(song),Collections.singletonList(b.id));
        b.active=false;
        eq(online.route(song),Collections.singletonList(a.id));b.active=true;
        lib.prefs.edit().putString("auth:dummy","sensitive").apply();
        scripts.db.edit().putString(a.id+"#cfg","sensitive").putBoolean(a.id+"#enabled",true).apply();
        String serialized=SourceConfig.snapshot(online).toString();
        eq(serialized.contains("sensitive"),false);
        eq(serialized.contains("enabled"),false);
        scripts.move(b,-1);
        eq(scripts.list.get(0),b);
        lib.prefs.edit().putString("quality","hi-res").remove("priority.wy").apply();
        lib.prefs.edit().putString("downloadQuality","hi-res").apply();
        JSONObject legacy=new JSONObject(serialized);
        legacy.remove("downloadQuality");
        SourceConfig.apply(online,SourceConfig.parse(legacy.toString()));
        eq(online.downloadQuality(),"hi-res");
        SourceConfig.apply(online,SourceConfig.parse(serialized));
        eq(online.downloadQuality(),"lossless");
        refused(()->SourceConfig.parse(new JSONObject(serialized).put("downloadQuality","other").toString()));
        eq(online.quality(),"sq");eq(scripts.list.get(0),a);
        eq(online.route(song),Collections.singletonList(b.id));
        eq(a.network(),false);eq(scripts.db.getBoolean(a.id+"#enabled",false),true);
        eq(lib.prefs.getString("auth:dummy",""),"sensitive");
        refused(()->SourceConfig.parse("{}"));
        refused(()->SourceConfig.parse(serialized.replace("\"sq\"","\"bogus\"")));
        String cue="TITLE \"Two Tracks\"\nPERFORMER \"Group\"\nFILE \"Disc A.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"Opening\"\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nPERFORMER \"Guest\"\nINDEX 00 00:58:00\nINDEX 01 01:00:15\n";
        CueSheet sheet=CueSheet.parse(cue.getBytes(StandardCharsets.UTF_8));
        eq(sheet.file,"Disc A.mp3");
        Song disc=new Song("local:a","","Disc","Single","A",120000,true,"file.lrc");
        List<Song> parts=sheet.split(disc);
        eq(parts.size(),2);
        eq(parts.get(0).title,"Opening");
        eq(parts.get(0).artist,"Group");
        eq(parts.get(0).duration,60200);
        eq(parts.get(1).cueStartMs,60200);
        eq(parts.get(1).duration,59800);
        eq(parts.get(1).album,"Two Tracks");
        eq(parts.get(1).artist,"Guest");
        eq(parts.get(1).trackNo,2);
        eq(Song.audioId(parts.get(1).id),"local:a");
        eq(new Song(parts.get(1).json()).cueStartMs,60200);
        eq(CueSheet.parse(cue.replace("01:00:15","00:00:00").getBytes(StandardCharsets.UTF_8)),null);
        eq(CueSheet.parse(cue.replace("01:00:15","01:00:75").getBytes(StandardCharsets.UTF_8)),null);
        eq(CueSheet.parse((cue+"FILE \"extra.wav\" WAVE").getBytes(StandardCharsets.UTF_8)),null);
        eq(CueSheet.parse(cue.replace("Disc A.mp3","../a.mp3").getBytes(StandardCharsets.UTF_8)),null);
        eq(CueSheet.parse(cue.replace("01:00:15","04:01:15").getBytes(StandardCharsets.UTF_8)).split(disc).get(0),disc);
        Mixes mixes=new Mixes(lib);
        Song local=new Song("unit:file","","本地","歌手","",1000,false,"");
        eq(mixes.add("测试",Arrays.asList(local,song,original,song)),3);
        eq(mixes.add("测试",Arrays.asList(original,local)),0);
        eq(new Mixes(lib).songs("测试"),Arrays.asList(local,song,original));
        mixes.forget(song.id);
        eq(new Mixes(lib).songs("测试"),Arrays.asList(local,original));
        // Regressions: the legacy API sometimes returns HTTP 200 but an empty track list.
        JSONArray radioRows=new JSONArray()
            .put(JSONObject.NULL).put(obj("id","bad","name","Invalid"))
            .put(obj("id","123","name","  ")).put(obj("id",123,"name","One","duration",45000,
                "artists",new JSONArray().put(obj("name","Artist")),"album",obj("name","Record")))
            .put(obj("id",123,"name","Duplicate")).put(obj("id","456","name","Two","dt",62000));
        JSONObject station=obj("code",200,"data",radioRows);
        Online.Page guest=Catalog.radioPage(station,true);
        eq(guest.items.size(),2);
        eq(guest.items.get(0).artist,"Artist");
        eq(guest.items.get(0).duration,45000);
        eq(guest.items.get(1).duration,62000);
        eq(guest.note,"私人 FM · 访客试听");
        eq(Catalog.radioPage(station,false).note,"私人 FM · 个性推荐");
        refused(()->Catalog.radioPage(obj("code",301,"data",radioRows),false));
        refused(()->Catalog.radioPage(obj("code",403),true));
        refused(()->Catalog.radioPage(obj("code",200),true));
        refused(()->Catalog.radioPage(obj("code",200,"data",new JSONArray()),false));
        eq(AudioTransfer.validate(200,null,13L,50L),50L);
        eq(AudioTransfer.validate(206,"bytes 5-49/50",5L,45L),50L);
        refused(()->AudioTransfer.validate(206,"bytes 0-49/50",5L,50L));
        refused(()->AudioTransfer.validate(206,"bytes 5-50/50",5L,46L));
        refused(()->AudioTransfer.validate(206,"bytes 5-49/50",5L,80L));
        refused(()->AudioTransfer.validate(200,null,0L,AudioTransfer.LIMIT+1L));
        refused(()->AudioTransfer.validate(206,null,0L,25L));
        eq(AudioTransfer.audioMime("audio/mpeg; charset=UTF-8"),true);
        eq(AudioTransfer.audioMime("audio/x-mpegurl"),false);
        eq(AudioTransfer.audioMime("text/html"),false);
        eq(AudioTransfer.audioMime("application/json"),false);
        JSONObject validAlbum=obj("code",200,"album",obj("name","Demo"),"songs",new JSONArray()
            .put(JSONObject.NULL).put(obj("id",12,"name","Track A","dt",9000,"al",obj("name","Demo"))));
        List<String> requested=new ArrayList<>();
        Online.Page first=Catalog.readAlbum(path->{requested.add(path);return validAlbum;});
        eq(requested,Collections.singletonList("api/v1/album/"));
        eq(first.items.size(),1);eq(first.items.get(0).duration,9000);
        requested.clear();
        Online.Page fallback=Catalog.readAlbum(path->{
            requested.add(path);
            return requested.size()==1?obj("code",200,"songs",new JSONArray()):validAlbum;
        });
        eq(requested,Arrays.asList("api/v1/album/","api/album/"));
        eq(fallback.items.get(0).title,"Track A");
        eq(Catalog.readAlbum(path->{if(path.startsWith("api/v1/"))throw new java.io.IOException();return validAlbum;}).items.size(),1);
        refused(()->Catalog.readAlbum(path->obj("code",200,"songs",new JSONArray())));
        refused(()->Catalog.wyAlbum("abc"));
        Lrc enhanced=Online.parsedLyrics(obj("awlyric","[1200,500](1200,500,0)Blue","lyric","[00:01]other","tlyric","[00:01.20]蓝","rlyric","[00:01.20]lan"),"SPlayer");
        eq(enhanced.wordTimed,true);eq(enhanced.rows.get(0).translation,"蓝");eq(enhanced.rows.get(0).romanization,"lan");
        Lrc rich=Online.parsedLyrics(obj("yrc",obj("lyric","[1000,800](1000,800,0)Blue"),"lrc",obj("lyric","[00:01]ignored"),
            "ytlrc",obj("lyric","[00:01]译文"),"tlyric",obj("lyric","[00:01]old")),"WY");
        eq(rich.format,"YRC");eq(rich.rows.get(0).translation,"译文");
        eq(Online.parsedLyrics(obj("yrc","bad","lrc","[00:01]ok"),"WY").rows.get(0).text,"ok");
        eq(Online.parsedLyrics(obj("lyric","no timestamps"),"fallback"),null);
        Lrc plainQrc=Online.parsedLyrics(obj("qrc",obj("lyric","<Lyric_1 LyricContent='[0,800]字(0,700)&#10;[800,500]词(800,400)'/>"),"lyric","[00:00]other"),"QA");
        eq(plainQrc.format,"QRC");eq(plainQrc.rows.size(),2);eq(plainQrc.wordTimed,true);
        Lrc plainKrc=Online.parsedLyrics(obj("krc","[500, 800]<0, 300,0>雨","translation","[00:00.50]Rain"),"QA");
        eq(plainKrc.format,"KRC");eq(plainKrc.rows.get(0).translation,"Rain");
        eq(Online.parsedLyrics(obj("qrc","bad","krc","bad","lyric","[00:01]fallback"),"QA").rows.get(0).text,"fallback");
        System.out.println(count+" online, source, preferences and playlist checks passed.");
        if(args.length>0&&args[0].equals("--public")){
            Online.Page radio=Catalog.radioPage(fetch(Online.WY+"api/v1/radio/get",
                obj("Referer",Online.WY),null,10000,2*MB,false,false).json(),true);
            if(radio.items.isEmpty())throw new AssertionError("No guest radio tracks");
            System.out.println("Public FM: "+radio.items.size()+" tracks");
            Online.Page album=Catalog.wyAlbum("3124243");
            if(album.items.isEmpty())throw new AssertionError("No public album tracks");
            System.out.println("Public album 3124243: "+album.items.size()+" tracks");
            Online.Page chart=Catalog.playlist("3778678");
            if(chart.items.size()<1)throw new AssertionError();
            Song test=Song.online("wy","","网易云",obj("id","2068215868","name","赤と青"));
            Online unconfigured=new Online(new Library());
            Lrc publicLyrics=unconfigured.lyrics(test);
            if(publicLyrics==null||publicLyrics.rows.isEmpty())throw new AssertionError("Missing public lyrics");
            System.out.println("Public lyrics: "+publicLyrics.format+", rows="+publicLyrics.rows.size());
            int hot=Catalog.comments(unconfigured,test,true,1).getJSONArray("list").length();
            int fresh=Catalog.comments(unconfigured,test,false,2).getJSONArray("list").length();
            System.out.println("Public playlist "+chart.items.size()+", hot "+hot+", latest "+fresh);
        }
    }
}
