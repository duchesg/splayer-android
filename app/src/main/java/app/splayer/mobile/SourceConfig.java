// Portable, allowlisted Android settings. No scripts, tokens or script-owned data.
package app.splayer.mobile;

import android.content.SharedPreferences;
import java.util.*;
import org.json.*;

final class SourceConfig {
    static final String FORMAT="splayer.android.sources.1";
    static final String[] PLATFORMS={"wy","kg","tx"};
    static final String[] REGIONS={"CN","JP","US","HK","TW","GB","KR"};
    static final String[] OPTIONS={"pluginsFirst","nativeSource","fallback","qualityDown","netCover","netLyric","translate","romanize"};
    static final boolean[] DEFAULTS={false,true,true,true,true,true,true,false};
    static JSONObject snapshot(Online online)throws Exception{
        SharedPreferences prefs=online.lib.prefs;
        JSONObject profile=Net.obj("format",FORMAT,"quality",online.quality(),"itunesCountry",prefs.getString("itunesCountry","JP"));
        profile.put("catalogAudio",prefs.getBoolean("catalogAudio",true));
        profile.put("preferPluginLyric",prefs.getBoolean("preferPluginLyric",false));
        profile.put("downloadQuality",prefs.getString("downloadQuality",""));
        for(int i=0;i<OPTIONS.length;i++)profile.put(OPTIONS[i],prefs.getBoolean(OPTIONS[i],DEFAULTS[i]));
        JSONArray order=new JSONArray();
        for(Sources.Plugin p:online.scripts.list)order.put(p.id);
        for(String source:PLATFORMS)profile.put("priority."+source,prefs.getString("priority."+source,""));
        return profile.put("priority",order);
    }
    static JSONObject parse(String text)throws Exception{
        JSONObject profile=new JSONObject(text);
        if(!FORMAT.equals(profile.optString("format"))||
            !Arrays.asList(Online.QUALITIES).contains(profile.optString("quality"))||
            (profile.has("downloadQuality")&&!profile.optString("downloadQuality").isEmpty()&&
                !Arrays.asList(Online.QUALITIES).contains(profile.optString("downloadQuality")))||
            !Arrays.asList(REGIONS).contains(profile.optString("itunesCountry"))||
            profile.optJSONArray("priority")==null||profile.getJSONArray("priority").length()>1000)
            throw new Net.Issue("请选择本应用导出的音源设置文件");
        for(String k:OPTIONS)if(!(profile.opt(k) instanceof Boolean))throw new Net.Issue("音源设置不完整");
        return profile;
    }
    static List<Sources.Plugin> matching(Online online,JSONObject profile){
        LinkedHashSet<Sources.Plugin> ordered=new LinkedHashSet<>();
        JSONArray a=profile.optJSONArray("priority");
        for(int i=0;i<a.length();i++){
            Sources.Plugin p=online.scripts.find(a.optString(i));
            if(p!=null)ordered.add(p);
        }
        return new ArrayList<>(ordered);
    }
    static void apply(Online online,JSONObject profile){
        SharedPreferences.Editor edit=online.lib.prefs.edit();
        for(String k:OPTIONS)edit.putBoolean(k,profile.optBoolean(k));
        edit.putString("quality",profile.optString("quality"));
        if(profile.opt("catalogAudio") instanceof Boolean)edit.putBoolean("catalogAudio",profile.optBoolean("catalogAudio"));
        if(profile.opt("preferPluginLyric") instanceof Boolean)edit.putBoolean("preferPluginLyric",profile.optBoolean("preferPluginLyric"));
        if(profile.has("downloadQuality"))edit.putString("downloadQuality",profile.optString("downloadQuality"));
        edit.putString("itunesCountry",profile.optString("itunesCountry"));
        for(String code:PLATFORMS){
            String key="priority."+code,id=profile.optString(key);
            if(id.isEmpty()||online.scripts.find(id)!=null)edit.putString(key,id);
            else edit.remove(key);
        }
        edit.apply();
        List<Sources.Plugin> selected=matching(online,profile);
        final Map<Sources.Plugin,Integer> rank=new HashMap<>();
        for(Sources.Plugin p:selected)rank.put(p,rank.size());
        online.scripts.list.sort(Comparator.comparingInt(p->rank.getOrDefault(p,Integer.MAX_VALUE)));
        online.scripts.persist();
    }
}
