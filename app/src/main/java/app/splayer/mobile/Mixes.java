// Device-only playlists. Keys refer to the existing song index.
package app.splayer.mobile;

import java.util.*;
import org.json.*;

final class Mixes {
    private final Library lib;
    final Map<String,List<String>> names=new LinkedHashMap<>();
    final Map<String,String> ids=new LinkedHashMap<>();
    final Map<String,String> descriptions=new LinkedHashMap<>();
    String idFor(String name){return ids.computeIfAbsent(name,k->UUID.randomUUID().toString());}
    String description(String name){String d=descriptions.get(name);return d==null?"":d;}
    void setDescription(String name,String desc){
        if(!names.containsKey(name))return;
        String clean=desc==null?"":desc.trim();
        if(clean.length()>500)clean=clean.substring(0,500);
        if(clean.isEmpty())descriptions.remove(name);
        else descriptions.put(name,clean);
        persist();
    }
    Mixes(Library app){
        lib=app;
        try{
            JSONArray data=new JSONArray(lib.prefs.getString("mixes","[]"));
            for(int i=0;i<data.length();i++){
                JSONObject o=data.getJSONObject(i);
                String name=o.getString("name");
                ids.put(name,o.optString("id",UUID.nameUUIDFromBytes(("mix:"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString()));
                names.put(o.getString("name"),new ArrayList<>(Servers.jsonList(o.getJSONArray("ids"))));
                String desc=o.optString("description","");
                if(!desc.isEmpty())descriptions.put(name,desc);
            }
        }catch(Exception ignored){}
    }
    void persist(){
        ids.keySet().retainAll(names.keySet());
        descriptions.keySet().retainAll(names.keySet());
        JSONArray data=new JSONArray();
        for(Map.Entry<String,List<String>> e:names.entrySet()){
            JSONObject obj=Net.obj("id",idFor(e.getKey()),"name",e.getKey(),"ids",new JSONArray(e.getValue()));
            String desc=descriptions.get(e.getKey());
            if(desc!=null&&!desc.isEmpty())try{obj.put("description",desc);}catch(JSONException ignored){}
            data.put(obj);
        }
        lib.prefs.edit().putString("mixes",data.toString()).apply();
    }
    void forget(String id){
        boolean dirty=false;
        for(List<String> ids:names.values())dirty|=ids.remove(id);
        if(dirty)persist();
    }
    int removeAll(String name,Collection<String> targetIds){
        List<String> list=names.get(name);
        if(list==null||targetIds==null||targetIds.isEmpty())return 0;
        Set<String> drop=new HashSet<>(targetIds);
        int before=list.size();
        list.removeIf(drop::contains);
        int removed=before-list.size();
        if(removed>0)persist();
        return removed;
    }
    ArrayList<Song> songs(String name){
        ArrayList<Song> list=new ArrayList<>();
        List<String> ids=names.get(name);
        if(ids!=null)for(String key:ids){Song s=lib.songs.get(key);if(s!=null)list.add(s);}
        return list;
    }
    int add(String name,Collection<Song> tracks){
        lib.retain(tracks);
        List<String> ids=names.computeIfAbsent(name,k->new ArrayList<>());
        Set<String> old=new HashSet<>(ids);int size=ids.size();
        int insert=0;
        for(Song s:tracks)if(old.add(s.id))ids.add(insert++,s.id);
        persist();return ids.size()-size;
    }
}
