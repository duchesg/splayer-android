package app.splayer.mobile;

import java.net.URL;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;
import static app.splayer.mobile.Net.*;

/** Guest playback of the exact public catalogue item. No account data or cross-provider matching. */
final class PublicAudio {
    private static final String QQ_CDN = "https://isure.stream.qqmusic.qq.com/";
    private static final String KG_WEB = "https://www.kugou.com/";
    private static final String[] QQ_PREFIX = {"AI00","F000","M800","M500","C400"};
    private static final String[] QQ_SUFFIX = {".flac",".flac",".mp3",".mp3",".m4a"};
    private static final String[] QQ_LEVEL = {"hi-res","lossless","hq","lq","lq"};
    private static final String[] QQ_LABEL = {"Hi-Res FLAC","无损 FLAC","320 kbps","128 kbps","AAC"};

    static boolean supports(Song song){
        return song.online()&&song.plugin().isEmpty()&&("tx".equals(song.source())||"kg".equals(song.source()));
    }

    static boolean allowed(String desired,String actual,boolean down){
        int requested=Arrays.asList(Online.QUALITIES).indexOf(desired);
        int provided=Arrays.asList(Online.QUALITIES).indexOf(actual);
        return requested>=0&&provided>=0&&(provided==requested||(down&&provided>requested));
    }

    static Online.Stream resolve(Song song,String desired,boolean down)throws Exception{
        if(!supports(song))throw new Issue("仅支持内置平台歌曲");
        if("tx".equals(song.source()))return qq(song,desired,down);
        String hash=song.info().optString("hash",song.info().optString("id"));
        if(!hash.matches("[0-9a-fA-F]{32}"))throw new Issue("酷狗歌曲标识不完整，请重新搜索");
        JSONObject reply=get("https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash="+hash,KG_WEB);
        return kgStream(hash,reply,desired,down);
    }

    private static String cdn(String url,String domain)throws Exception{
        String normalized=https(url);
        URL dest=new URL(normalized);
        String host=dest.getHost().toLowerCase(Locale.ROOT);
        if(!(host.endsWith("."+domain)||host.equals(domain))||(dest.getPort()!=-1&&dest.getPort()!=443))
            throw new Issue("平台未返回有效的音频地址");
        return normalized;
    }

    static Online.Stream kgStream(String hash,JSONObject reply,String desired,boolean down)throws Exception{
        if(reply.optInt("privilege",0)!=0||reply.optInt("is_free_part")!=0||reply.optInt("is_trial")!=0)
            throw new Issue("酷狗此版本没有公开完整音频，请查看其他版本");
        if(reply.optInt("status")!=1||reply.optString("url").isEmpty())
            throw new Issue("酷狗未提供公开播放地址");
        if(!hash.equalsIgnoreCase(reply.optString("hash")))
            throw new Issue("酷狗返回的曲目与选择不符");
        int rate=reply.optInt("bitRate");
        String level=rate>=320?"hq":rate>=192?"sq":"lq";
        if(!allowed(desired,level,down))throw new Issue("酷狗公开音频未提供所选音质，已关闭降级");
        String label="酷狗 · 公开音频"+(rate>0?" · "+rate+" kbps":"");
        if(!level.equals(desired))label+="（平台降级）";
        return new Online.Stream(cdn(reply.optString("url"),"kugou.com"),label,Collections.singletonMap("Referer",KG_WEB));
    }

    static JSONObject qqRequest(String mid,String mediaMid,String desired,boolean down)throws Exception{
        if(!mid.matches("[A-Za-z0-9]{1,48}")||!mediaMid.matches("[A-Za-z0-9]{1,96}"))
            throw new Issue("QQ 音乐歌曲标识无效，请重新搜索");
        JSONArray mids=new JSONArray(),files=new JSONArray(),types=new JSONArray();
        for(int i=0;i<QQ_LEVEL.length;i++){
            if(!allowed(desired,QQ_LEVEL[i],down))continue;
            files.put(QQ_PREFIX[i]+mediaMid+QQ_SUFFIX[i]);
            mids.put(mid);
            types.put(0);
        }
        if(files.length()==0)throw new Issue("QQ 音乐未提供所选档位，请调整音质");
        JSONObject comm=obj("uin","","format","json","ct",24,"cv",4747474,"platform","yqq.json","chid","0",
            "inCharset","utf-8","outCharset","utf-8","notice",0,"needNewCode",1);
        JSONObject args=obj("guid",UUID.randomUUID().toString().replace("-",""),"songmid",mids,
            "filename",files,"songtype",types,"uin","","ctx",0);
        return obj("comm",comm,"req_0",obj("module","music.vkey.GetVkey","method","UrlGetVkey","param",args));
    }

    private static Online.Stream qq(Song song,String desired,boolean down)throws Exception{
        JSONObject info=song.info();
        String mid=info.optString("id");
        if(!mid.matches("[A-Za-z0-9]{1,48}"))throw new Issue("QQ 音乐歌曲标识无效，请重新搜索");
        String media=info.optString("strMediaMid","");
        if(media.isEmpty()||(!info.optBoolean("mediaKnown")&&media.equals(mid))){
            // Old suggestions persisted by alpha.12 have the song MID in both fields.
            Song detail=Catalog.qqDetails(Collections.singletonList(mid)).get(mid);
            if(detail!=null){
                info=detail.info();
                media=info.optBoolean("mediaKnown")?info.optString("strMediaMid"):"";
            }else media="";
        }
        if(media.isEmpty())media=mid+mid;
        JSONObject result=post("https://u.y.qq.com/cgi-bin/musicu.fcg",qqRequest(mid,media,desired,down),
            obj("Referer",Online.QQ,"Origin","https://y.qq.com"));
        return qqStream(mid,media,info.optInt("payPlay",-1),desired,down,result);
    }

    static Online.Stream qqStream(String mid,String media,int pay,String desired,boolean down,JSONObject result)throws Exception{
        JSONObject response=result.optJSONObject("req_0");
        JSONObject data=response==null?null:response.optJSONObject("data");
        if(result.optInt("code",-1)!=0||response==null||response.optInt("code",-1)!=0||data==null)
            throw new Issue("QQ 音乐公开播放服务暂不可用");
        JSONArray rows=data.optJSONArray("midurlinfo"),mirrors=data.optJSONArray("sip");
        String base=QQ_CDN;
        if(mirrors!=null)for(int j=0;j<mirrors.length();j++){
            String candidate=mirrors.optString(j);
            if(candidate.startsWith("https://")){
                try{base=cdn(candidate,"qq.com");break;}catch(Exception ignored){}
            }
        }
        if(rows!=null)for(int i=0;i<QQ_LEVEL.length;i++){
            if(!allowed(desired,QQ_LEVEL[i],down))continue;
            String filename=QQ_PREFIX[i]+media+QQ_SUFFIX[i];
            for(int j=0;j<rows.length();j++){
                JSONObject item=rows.optJSONObject(j);
                if(item==null||item.optInt("result",-1)!=0||!mid.equals(item.optString("songmid"))||
                        !filename.equals(item.optString("filename")))continue;
                String path=item.optString("purl","").trim();
                if(path.isEmpty()||item.isNull("purl"))continue;
                String address=cdn(new URL(new URL(base),path).toString(),"qq.com");
                String label="QQ 音乐 · 公开音频 · "+QQ_LABEL[i]+(desired.equals(QQ_LEVEL[i])?"":"（平台降级）");
                return new Online.Stream(address,label,Collections.singletonMap("Referer",Online.QQ));
            }
        }
        if(pay==1)throw new Issue("QQ 音乐此版本需要播放权益");
        if(!down)throw new Issue("QQ 音乐未提供所选音质，已关闭降级");
        throw new Issue("QQ 音乐未提供公开播放地址");
    }
}
