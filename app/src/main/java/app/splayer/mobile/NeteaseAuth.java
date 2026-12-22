// User opt-in NetEase session encrypted with Android Keystore. Never shared with plugins or exports.
package app.splayer.mobile;

import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.spec.GCMParameterSpec;
import org.json.*;
import static app.splayer.mobile.Net.*;

final class NeteaseAuth {
    static final String ALIAS="SPlayer.Netease.Session.v1";
    static final String PREF_KEY="netease.auth.sealed";
    static final String PREF_SCROBBLE="netease.scrobble";
    static final String PREF_SYNC_LIKE="netease.syncLike";
    static final String PREF_LIKED_PID="netease.likedPid";
    static final String PREF_FM_MODE="netease.fm.mode";
    static final String PREF_FM_SUB="netease.fm.subMode";

    static String fmMode(Library lib){return lib.prefs.getString(PREF_FM_MODE,"DEFAULT");}
    static String fmSubMode(Library lib){return lib.prefs.getString(PREF_FM_SUB,"EXERCISE");}
    static void setFmMode(Library lib,String mode,String subMode){
        lib.prefs.edit()
            .putString(PREF_FM_MODE,(mode==null||mode.isEmpty())?"DEFAULT":mode)
            .putString(PREF_FM_SUB,(subMode==null||subMode.isEmpty())?"EXERCISE":subMode)
            .apply();
    }

    static final class Account {
        final String userId,nickname,avatarUrl,musicU,csrf;
        Account(String uid,String nick,String avatar,String u){
            this(uid,nick,avatar,u,"");
        }
        Account(String uid,String nick,String avatar,String u,String csrfToken){
            userId=uid;nickname=nick;avatarUrl=avatar;musicU=u;csrf=csrfToken==null?"":csrfToken;
        }
        String cookieHeader(){
            String base="MUSIC_U="+musicU+"; os=ios; appver=8.10.35";
            return csrf.isEmpty()?base:base+"; __csrf="+csrf;
        }
    }

    private static synchronized Key key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return ks.getKey(ALIAS,null);
        KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    private static String encrypt(JSONObject data)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        c.updateAAD(ALIAS.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+
            Base64.encodeToString(c.doFinal(data.toString().getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
    }

    private static JSONObject decrypt(String sealed)throws Exception{
        String[] parts=sealed.split(":");
        if(parts.length!=2)throw new Issue("登录状态无效，请重新登录");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.DEFAULT)));
        c.updateAAD(ALIAS.getBytes(StandardCharsets.UTF_8));
        return new JSONObject(new String(c.doFinal(Base64.decode(parts[1],Base64.DEFAULT)),StandardCharsets.UTF_8));
    }

    static String extractCookieValue(String raw,String name){
        if(raw==null||name==null||name.isEmpty())return "";
        String prefix=name+"=";
        for(String part:raw.trim().split(";")){
            String p=part.trim();
            if(p.startsWith(prefix))return p.substring(prefix.length()).trim();
        }
        return "";
    }

    static String extractMusicU(String raw){return extractCookieValue(raw,"MUSIC_U");}

    static Account current(Library lib){
        try{
            String sealed=lib.prefs.getString(PREF_KEY,"");
            if(sealed.isEmpty())return null;
            JSONObject o=decrypt(sealed);
            String u=o.optString("musicU","");
            if(u.isEmpty())return null;
            return new Account(o.optString("userId",""),o.optString("nickname","网易云用户"),
                o.optString("avatarUrl",""),u,o.optString("csrf",""));
        }catch(Exception e){return null;}
    }

    static String optionalCookie(Library lib){
        Account a=current(lib);
        return a==null?null:a.cookieHeader();
    }

    static Account verifyWebSession(String rawInput)throws Exception{
        String musicU=extractMusicU(rawInput);
        String csrf=extractCookieValue(rawInput,"__csrf");
        if(musicU.length()<16||musicU.contains("\r")||musicU.contains("\n")||musicU.contains(";"))
            throw new Issue("请先在网易云网页中完成登录");
        if(csrf.contains("\r")||csrf.contains("\n")||csrf.contains(";"))csrf="";
        String cookie="MUSIC_U="+musicU+"; os=ios; appver=8.10.35"+(csrf.isEmpty()?"":"; __csrf="+csrf);
        JSONObject res=fetch(Online.WY+"api/nuser/account/get",
            obj("Referer",Online.WY,"Cookie",cookie),null,10000,MB,false,false).json();
        JSONObject profile=res.optJSONObject("profile");
        if(profile==null||res.optInt("code",0)!=200)throw new Issue("登录尚未完成或已过期，请重新登录");
        String uid=profile.optString("userId","");
        if(uid.isEmpty())throw new Issue("未读取到账号信息");
        String nick=profile.optString("nickname","网易云用户");
        String avatar=profile.optString("avatarUrl","");
        return new Account(uid,nick,avatar,musicU,csrf);
    }

    static void saveSession(Library lib,Account acc)throws Exception{
        JSONObject sealed=obj("userId",acc.userId,"nickname",acc.nickname,"avatarUrl",acc.avatarUrl,
            "musicU",acc.musicU,"csrf",acc.csrf);
        lib.prefs.edit().putString(PREF_KEY,encrypt(sealed)).apply();
    }

    static void logout(Library lib){
        lib.prefs.edit().remove(PREF_KEY).remove(PREF_LIKED_PID)
            .putBoolean(PREF_SCROBBLE,false).putBoolean(PREF_SYNC_LIKE,false).apply();
    }

    static boolean scrobbleEnabled(Library lib){
        return lib.prefs.getBoolean(PREF_SCROBBLE,false)&&current(lib)!=null;
    }

    static boolean syncLikeEnabled(Library lib){
        return lib.prefs.getBoolean(PREF_SYNC_LIKE,false)&&current(lib)!=null;
    }

    static void setSyncLikeEnabled(Library lib,boolean enabled){
        lib.prefs.edit().putBoolean(PREF_SYNC_LIKE,enabled).apply();
    }

    private static JSONObject weapiPost(Account acc,String apiPath,JSONObject payload)throws Exception{
        Map<String,String> form=NeteaseCrypto.weapi(payload,acc.csrf);
        JSONObject headers=wyHeaders(acc);
        headers.put("Content-Type","application/x-www-form-urlencoded");
        headers.put("Origin","https://music.163.com");
        headers.put("User-Agent","Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36");
        String wePath=apiPath.startsWith("/api/")?("/weapi/"+apiPath.substring(5)):apiPath;
        String url="https://music.163.com"+wePath+(acc.csrf.isEmpty()?"":"?csrf_token="+enc(acc.csrf));
        return fetch(url,headers,NeteaseCrypto.formBytes(form),12000,2*MB,false,false).json();
    }

    private static JSONObject eapiPost(Account acc,String apiPath,JSONObject payload)throws Exception{
        JSONObject body=new JSONObject(payload.toString());
        body.put("e_r",false);
        JSONObject header=obj("os","pc","appver","3.1.29.205117","__csrf",acc.csrf,"MUSIC_U",acc.musicU,
            "requestId",System.currentTimeMillis()+"_1000");
        body.put("header",header);
        Map<String,String> form=NeteaseCrypto.eapi(apiPath,body);
        JSONObject headers=wyHeaders(acc);
        headers.put("Content-Type","application/x-www-form-urlencoded");
        String ePath=apiPath.startsWith("/api/")?("/eapi/"+apiPath.substring(5)):apiPath;
        return fetch("https://interfacepc.music.163.com"+ePath,headers,NeteaseCrypto.formBytes(form),12000,2*MB,false,false).json();
    }

    private static void checkCode(JSONObject res,String fallback)throws Issue{
        int code=res.optInt("code",0);
        if(code==200)return;
        if(code==301||code==401||code==403)throw new Issue("登录已失效或无权限，请重新登录网易云");
        String msg=res.optString("message",res.optString("msg",""));
        throw new Issue(msg.isEmpty()?(fallback+"（错误码 "+code+"）"):msg);
    }

    static JSONObject wyHeaders(Account acc){
        return obj("Referer",Online.WY,"Cookie",acc.cookieHeader());
    }

    static Online.Page dailyRecommend(Library lib)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        JSONObject res=fetch(Online.WY+"api/v3/discovery/recommend/songs",
            wyHeaders(acc),new byte[0],12000,4*MB,false,false).json();
        if(res.optInt("code",0)!=200)throw new Issue("获取每日推荐失败，请检查登录状态");
        JSONObject data=res.optJSONObject("data");
        JSONArray rows=data==null?null:data.optJSONArray("dailySongs");
        Online.Page page=new Online.Page();
        Set<String> seen=new HashSet<>();
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null)try{
                Song song=Catalog.wySong(row);
                if(seen.add(song.id))page.items.add(song);
            }catch(Exception ignored){}
        }
        page.note="每日推荐 · "+page.items.size()+" 首";
        return page;
    }

    static Online.Page personalFm(Library lib,String owner,boolean initial)throws Exception{
        Account acc=current(lib);
        if(!owner.equals(acc==null?"":acc.userId)|| (acc==null && lib.prefs.contains(PREF_KEY)))
            throw new Issue("账号状态已变化，请重新打开私人 FM");
        JSONObject headers=acc==null?obj("Referer",Online.WY):wyHeaders(acc);
        // The radio endpoint can return a guest track even for an expired session.
        if(initial && acc!=null){
            JSONObject profile=fetch(Online.WY+"api/nuser/account/get",
                headers,null,10000,MB,false,false).json().optJSONObject("profile");
            if(profile==null||!owner.equals(profile.optString("userId")))
                throw new Issue("登录已失效，请退出后重新登录网易云");
        }
        String mode=fmMode(lib);
        String url=Online.WY+"api/v1/radio/get";
        if(acc!=null&&!"DEFAULT".equals(mode)){
            url+="?mode="+enc(mode);
            if("SCENE_RCMD".equals(mode))url+="&subMode="+enc(fmSubMode(lib));
        }
        JSONObject res=fetch(url,headers,null,10000,2*MB,false,false).json();
        return Catalog.radioPage(res,acc==null);
    }

    static List<Catalog.BrowseEntry> userPlaylists(Library lib)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        JSONObject res=fetch(Online.WY+"api/user/playlist?uid="+enc(acc.userId)+"&limit=100&offset=0",
            wyHeaders(acc),null,10000,3*MB,false,false).json();
        if(res.optInt("code",0)!=200)throw new Issue("获取云歌单失败");
        JSONArray rows=res.optJSONArray("playlist");
        ArrayList<Catalog.BrowseEntry> out=new ArrayList<>();
        String likedPid="";
        if(rows!=null)for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);if(r==null)continue;
            Catalog.BrowseEntry entry=Catalog.wyUserPlaylistEntry(r,acc.userId);
            if(entry.editable&&entry.specialType==5&&likedPid.isEmpty())likedPid=entry.id;
            out.add(entry);
        }
        if(!likedPid.isEmpty())lib.prefs.edit().putString(PREF_LIKED_PID,likedPid).apply();
        return out;
    }

    static String likedPlaylistId(Library lib)throws Exception{
        String cached=lib.prefs.getString(PREF_LIKED_PID,"");
        if(cached.matches("\\d{1,19}"))return cached;
        for(Catalog.BrowseEntry e:userPlaylists(lib)){
            if(e.editable&&e.specialType==5)return e.id;
        }
        throw new Issue("未找到「我喜欢的音乐」云歌单");
    }

    static Catalog.BrowseEntry createPlaylist(Library lib,String name,int privacy)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        String clean=name==null?"":name.trim();
        if(clean.isEmpty()||clean.length()>40)throw new Issue("歌单名称需为 1 至 40 个字");
        JSONObject res=weapiPost(acc,"/api/playlist/create",
            obj("name",clean,"privacy",privacy==10?10:0,"type","NORMAL"));
        checkCode(res,"新建云歌单失败");
        JSONObject pl=res.optJSONObject("playlist");
        String id=pl!=null?pl.optString("id",res.optString("id","")):res.optString("id","");
        if(!id.matches("\\d{1,19}"))throw new Issue("云歌单已请求创建，请刷新列表确认");
        if(pl!=null)return Catalog.wyUserPlaylistEntry(pl,acc.userId);
        return new Catalog.BrowseEntry(id,clean,(privacy==10?"私密":"自建")+" · 0 首","","playlist","wy",true,false,0,"",privacy==10?10:0);
    }

    static void deletePlaylist(Library lib,String playlistId)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        if(!playlistId.matches("\\d{1,19}"))throw new Issue("无效的云歌单编号");
        JSONObject res=weapiPost(acc,"/api/playlist/remove",obj("ids","["+playlistId+"]"));
        checkCode(res,"删除云歌单失败");
    }

    static void renamePlaylist(Library lib,String playlistId,String newName)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        String clean=newName==null?"":newName.trim();
        if(!playlistId.matches("\\d{1,19}")||clean.isEmpty()||clean.length()>40)throw new Issue("歌单名称需为 1 至 40 个字");
        JSONObject res=eapiPost(acc,"/api/playlist/update/name",obj("id",playlistId,"name",clean));
        checkCode(res,"修改云歌单名称失败");
    }

    static void updatePlaylistDesc(Library lib,String playlistId,String desc)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        if(!playlistId.matches("\\d{1,19}"))throw new Issue("无效的云歌单编号");
        String clean=desc==null?"":desc.trim();
        if(clean.length()>1000)clean=clean.substring(0,1000);
        JSONObject res=eapiPost(acc,"/api/playlist/desc/update",obj("id",playlistId,"desc",clean));
        checkCode(res,"修改云歌单简介失败");
    }

    /** Returns result message describing outcome; handles 502 duplicate track gracefully. */
    static String manipulatePlaylistTracks(Library lib,String op,String playlistId,List<String> trackIds)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        if(!playlistId.matches("\\d{1,19}"))throw new Issue("无效的云歌单编号");
        if(!"add".equals(op)&&!"del".equals(op))throw new Issue("不支持的歌单操作");
        ArrayList<String> clean=new ArrayList<>();
        Set<String> seen=new LinkedHashSet<>();
        for(String id:trackIds)if(id!=null&&id.matches("\\d{1,19}")&&seen.add(id))clean.add(id);
        if(clean.isEmpty())throw new Issue("没有可操作的网易云曲目");
        JSONObject res=weapiPost(acc,"/api/playlist/manipulate/tracks",obj(
            "op",op,"pid",playlistId,"trackIds",new JSONArray(clean).toString(),"imme","true"
        ));
        int code=res.optInt("code",0);
        if(code==502)return "add".equals(op)?"歌曲已在云歌单中":"歌曲已不在云歌单中";
        checkCode(res,"add".equals(op)?"添加到云歌单失败":"移出云歌单失败");
        return ("add".equals(op)?"已添加到云歌单 ":"已从云歌单移出 ")+clean.size()+" 首";
    }

    static void subscribePlaylist(Library lib,String playlistId,boolean subscribe)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        if(!playlistId.matches("\\d{1,19}"))throw new Issue("无效的云歌单编号");
        String path=subscribe?"/api/playlist/subscribe":"/api/playlist/unsubscribe";
        JSONObject res=weapiPost(acc,path,obj("id",playlistId));
        checkCode(res,subscribe?"收藏歌单失败":"取消收藏失败");
    }

    static Set<String> likeList(Library lib)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号");
        JSONObject res=fetch(Online.WY+"api/song/like/get?uid="+enc(acc.userId),
            wyHeaders(acc),null,10000,2*MB,false,false).json();
        checkCode(res,"拉取红心列表失败");
        JSONArray arr=res.optJSONArray("ids");
        Set<String> ids=new LinkedHashSet<>();
        if(arr!=null)for(int i=0;i<arr.length();i++){
            String id=arr.optString(i,"");
            if(id.matches("\\d{1,19}"))ids.add(id);
        }
        return ids;
    }

    static void likeSong(Library lib,String songId,boolean like)throws Exception{
        Account acc=current(lib);
        if(acc==null||!songId.matches("\\d{1,19}"))return;
        JSONObject res=weapiPost(acc,"/api/radio/like",obj(
            "alg","itembased","trackId",songId,"like",like,"time","3"
        ));
        checkCode(res,like?"网易云红心同步失败":"取消网易云红心失败");
    }

    static void fmTrash(Library lib,String owner,String songId,int playedSec)throws Exception{
        Account acc=current(lib);
        if(acc==null||owner.isEmpty()||!owner.equals(acc.userId)||!songId.matches("\\d{1,19}"))return;
        JSONObject res=weapiPost(acc,"/api/radio/trash/add",obj(
            "songId",songId,"alg","RT","time",Math.max(1,playedSec)
        ));
        checkCode(res,"减少推荐上报失败");
    }

    static Online.Page intelligenceList(Library lib,String seedSongId,String playlistId,int count)throws Exception{
        Account acc=current(lib);
        if(acc==null)throw new Issue("请先登录网易云账号以开启心动模式");
        String pid=(playlistId!=null&&playlistId.matches("\\d{1,19}"))?playlistId:likedPlaylistId(lib);
        String seed=seedSongId!=null&&seedSongId.matches("\\d{1,19}")?seedSongId:"";
        if(seed.isEmpty()){
            Online.Page likedPage=Catalog.playlist(pid,acc.cookieHeader());
            if(likedPage.items.isEmpty())throw new Issue("「我喜欢的音乐」暂无歌曲，无法开启心动模式");
            seed=likedPage.items.get(0).info().optString("id","");
        }
        if(!seed.matches("\\d{1,19}"))throw new Issue("未找到有效的网易云种子曲目");
        JSONObject res=weapiPost(acc,"/api/playmode/intelligence/list",obj(
            "songId",seed,"type","fromPlayOne","playlistId",pid,
            "startMusicId",seed,"count",Math.max(1,Math.min(count,50))
        ));
        return Catalog.intelligencePage(res);
    }

    static void scrobble(Library lib,String songId,int durationSec){
        if(!scrobbleEnabled(lib)||!songId.matches("\\d{1,19}"))return;
        Account acc=current(lib);if(acc==null)return;
        try{
            JSONArray logs=new JSONArray().put(obj(
                "action","play",
                "json",obj("download",0,"end","playend","id",songId,"sourceId","","time",Math.max(10,durationSec),"type","song","wifi",0,"source","list")
            ));
            String form="logs="+enc(logs.toString());
            JSONObject headers=wyHeaders(acc);
            headers.put("Content-Type","application/x-www-form-urlencoded");
            fetch(Online.WY+"api/feedback/weblog",headers,form.getBytes(StandardCharsets.UTF_8),8000,MB,false,false);
        }catch(Exception ignored){}
    }
}
