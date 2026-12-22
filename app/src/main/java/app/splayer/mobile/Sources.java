// SPlayer-Next source and LX adapters for Android, AGPL-3.0-only.
package app.splayer.mobile;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.AtomicFile;
import android.util.Base64;
import android.webkit.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import static app.splayer.mobile.Net.*;

final class Sources {
    static final int MAX=9000000;
    static final String ORIGIN="https://sources.invalid";
    final Library lib;
    final SharedPreferences db;
    final CopyOnWriteArrayList<Plugin> list=new CopyOnWriteArrayList<>();
    final ConcurrentHashMap<Integer,Call> pending=new ConcurrentHashMap<>();
    final ExecutorService requests=Executors.newFixedThreadPool(4);
    final AtomicInteger next=new AtomicInteger();
    final ArrayList<Runnable> waiting=new ArrayList<>();
    WebMessagePort port;
    WebView engine;
    boolean connected;
    Runnable listener;
    private long lastCrashAt;
    private int crashBurst;
    static class Call {
        final String job;
        final CompletableFuture<JSONObject> promise=new CompletableFuture<>();
        Call(String id){job=id;}
    }
    final class Plugin {
        final String id;
        final JSONObject meta;
        volatile JSONObject capabilities;
        volatile JSONArray settings;
        volatile String job="",state="已停用";
        volatile String update="",newVersion="",updateLog="";
        volatile boolean active;
        final AtomicInteger tasks=new AtomicInteger();
        final ArrayDeque<String> logs=new ArrayDeque<>();
        final Object storeLock=new Object();
        JSONObject storeCache;
        Plugin(JSONObject m){
            meta=m;id=m.optString("id");
            capabilities=m.optJSONObject("caps");if(capabilities==null)capabilities=new JSONObject();
            settings=m.optJSONArray("settings");if(settings==null)settings=new JSONArray();
            active=db.getBoolean(id+"#enabled",false);
            if(active)state="等待加载";
        }
        void appendLog(String level,String text){
            String stamp=new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date());
            String line="["+stamp+" "+level+"] "+text;
            synchronized(logs){
                logs.addLast(line);
                while(logs.size()>80)logs.removeFirst();
            }
        }
        List<String> snapshotLogs(){synchronized(logs){return new ArrayList<>(logs);}}
        File storeFile(){return new File(lib.getFilesDir(),"src-store-"+id+".json");}
        JSONObject loadStore(){
            synchronized(storeLock){
                if(storeCache!=null)return storeCache;
                JSONObject data=new JSONObject();
                File f=storeFile();
                if(f.isFile())try{
                    byte[] raw=read(new FileInputStream(f),MB);
                    data=new JSONObject(new String(raw,StandardCharsets.UTF_8));
                }catch(Exception ignored){}
                // One-time migration of legacy SharedPreferences entries (<id>#data#*)
                String prefix=id+"#data#";
                SharedPreferences.Editor migrateEdit=null;
                for(Map.Entry<String,?> entry:db.getAll().entrySet()){
                    if(!entry.getKey().startsWith(prefix))continue;
                    String k=entry.getKey().substring(prefix.length());
                    try{
                        if(!data.has(k)&&entry.getValue() instanceof String){
                            Object val=new JSONArray((String)entry.getValue()).opt(0);
                            data.put(k,val==null?JSONObject.NULL:val);
                        }
                        if(migrateEdit==null)migrateEdit=db.edit();
                        migrateEdit.remove(entry.getKey());
                    }catch(Exception ignored){}
                }
                if(migrateEdit!=null){migrateEdit.apply();saveStoreLocked(data);}
                storeCache=data;
                return data;
            }
        }
        void saveStoreLocked(JSONObject data){
            AtomicFile af=new AtomicFile(storeFile());
            FileOutputStream out=null;
            try{
                out=af.startWrite();
                out.write(data.toString().getBytes(StandardCharsets.UTF_8));
                af.finishWrite(out);
            }catch(Exception e){if(out!=null)af.failWrite(out);}
        }
        void clearStore(){
            synchronized(storeLock){
                storeCache=new JSONObject();
                new AtomicFile(storeFile()).delete();
            }
        }
        String name(){return meta.optString("name",id);}
        String version(){return meta.optString("version","0.0.0");}
        boolean network(){return db.getBoolean(id+"#network",false);}
        JSONObject options(){try{return new JSONObject(db.getString(id+"#cfg","{}"));}catch(Exception e){return new JSONObject();}}
        File file(){return new File(lib.getFilesDir(),"src-"+id+".js");}
        boolean supports(String source,String action){
            JSONObject c=capabilities.optJSONObject(source);
            JSONArray a=c==null?null:c.optJSONArray("actions");
            if(a==null)return false;
            for(int i=0;i<a.length();i++)if(action.equals(a.optString(i)))return true;
            return false;
        }
        String quality(String source,String desired,boolean down){
            JSONObject c=capabilities.optJSONObject(source);
            JSONArray qs=c==null?null:c.optJSONArray("qualities");
            if(qs==null||qs.length()==0)return desired;
            boolean ok=false;
            for(String q:Online.QUALITIES){
                ok|=q.equals(desired);
                if(!ok)continue;
                for(int i=0;i<qs.length();i++)if(q.equals(qs.optString(i)))return q;
                if(!down)break;
            }
            return null;
        }
        String status(){
            StringBuilder s=new StringBuilder(state);if(!update.isEmpty())s.append(" · 有更新");
            if(active)for(Iterator<String> it=capabilities.keys();it.hasNext();){
                String key=it.next();s.append(" · ").append(Online.label(key));
            }
            return s.toString();
        }
    }
    static final class Import {
        final JSONObject meta;final String code;
        Import(JSONObject m,String text){meta=m;code=text;}
    }
    static String header(String block,String key,String fallback,int limit){
        Matcher m=Pattern.compile("(?im)^\\s*\\*?\\s*@"+key+"\\s+([^\\r\\n]+)").matcher(block);
        String s=m.find()?m.group(1).trim():fallback;
        return s.substring(0,Math.min(s.length(),limit));
    }
    static Import parse(byte[] raw)throws Exception{
        String code=new String(raw,StandardCharsets.UTF_8).replaceFirst("^\\uFEFF","").trim();
        if(code.startsWith("gz_")){
            byte[] data=Base64.decode(code.substring(3),Base64.DEFAULT);
            code=new String(read(new java.util.zip.InflaterInputStream(new ByteArrayInputStream(data)),MAX),StandardCharsets.UTF_8);
        }
        if(code.isEmpty()||code.indexOf('\0')>=0||code.startsWith("<"))throw new Issue("请选择有效的 JS 音源");
        int end=code.indexOf("*/");
        String block=code.substring(0,Math.min(code.length(),end>0?Math.min(end,16384):3000));
        String name=header(block,"name","",60),id=header(block,"id","",64).toLowerCase(Locale.ROOT);
        if(name.isEmpty()&&id.isEmpty()&&!code.contains("splayer")&&!code.contains("lx."))throw new Issue("未识别到 SPlayer 或 LX 脚本");
        if(id.isEmpty())id=name.toLowerCase(Locale.ROOT);
        id=id.replaceAll("[^a-z0-9._-]+","-").replaceAll("^[-_.]+|[-_.]+$","");
        if(id.isEmpty())id="source-"+UUID.nameUUIDFromBytes((name.isEmpty()?code:name).getBytes(StandardCharsets.UTF_8));
        int api;
        try{api=Integer.parseInt(header(block,"apiLevel","1",6));}catch(Exception e){api=1;}
        if(api<1)api=1;
        if(api>5)throw new Issue("脚本要求的 API 版本高于 5");
        return new Import(obj("id",id,"name",name.isEmpty()?id:name,"apiLevel",api,
            "author",header(block,"author","",80),"version",header(block,"version","0.0.0",32),
            "description",header(block,"description","",320),"homepage",header(block,"homepage","",1000),"updateUrl",header(block,"updateUrl","",1000)),code);
    }
    Sources(Library app){
        lib=app;db=app.getSharedPreferences("sources",Context.MODE_PRIVATE);
        try{
            JSONArray a=new JSONArray(db.getString("order","[]"));
            for(int i=0;i<a.length();i++){Plugin p=new Plugin(a.getJSONObject(i));if(p.file().isFile())list.add(p);}
        }catch(Exception ignored){}
    }
    void boot(){for(Plugin p:list)if(p.active&&p.job.isEmpty())enable(p);}
    void notifyUi(){if(listener!=null)listener.run();}
    void persist(){
        JSONArray a=new JSONArray();
        for(Plugin p:list){
            try{p.meta.put("caps",p.capabilities).put("settings",p.settings);}catch(Exception ignored){}
            a.put(p.meta);
        }
        db.edit().putString("order",a.toString()).apply();
    }
    Plugin find(String id){for(Plugin p:list)if(p.id.equals(id))return p;return null;}
    Plugin session(String job){for(Plugin p:list)if(p.active&&!job.isEmpty()&&p.job.equals(job))return p;return null;}
    void install(Import src,Runnable done){
        Plugin p=new Plugin(src.meta);p.active=false;p.state="已停用";
        lib.io.execute(()->{
            AtomicFile file=new AtomicFile(p.file());
            FileOutputStream out=null;
            try{
                out=file.startWrite();out.write(src.code.getBytes(StandardCharsets.UTF_8));file.finishWrite(out);
            }catch(Exception ex){if(out!=null)file.failWrite(out);lib.message("保存脚本失败");return;}
            lib.ui.post(()->{
                Plugin old=find(p.id);
                if(old!=null){stop(old);list.set(list.indexOf(old),p);}else list.add(p);
                db.edit().putBoolean(p.id+"#enabled",false).putBoolean(p.id+"#network",false).apply();
                persist();done.run();
            });
        });
    }
    void move(Plugin p,int delta){
        int from=list.indexOf(p);if(from<0)return;
        int to=Math.min(list.size()-1,Math.max(0,from+delta));if(to==from)return;
        list.remove(from);list.add(to,p);persist();
    }
    void delete(Plugin p){
        stop(p);list.remove(p);new AtomicFile(p.file()).delete();p.clearStore();
        SharedPreferences.Editor edit=db.edit();
        for(String k:db.getAll().keySet())if(k.startsWith(p.id+"#"))edit.remove(k);
        edit.apply();persist();
    }
    void setting(Plugin p,String key,Object value){
        JSONObject data=p.options();try{data.put(key,value);}catch(Exception e){return;}
        db.edit().putString(p.id+"#cfg",data.toString()).apply();
        if(p.active)post(p.job,obj("op","setting","key",key,"value",value));
    }
    void stop(Plugin p){
        String old=p.job;
        p.job="";p.active=false;p.state="已停用";
        db.edit().putBoolean(p.id+"#enabled",false).apply();
        if(!old.isEmpty()){
            if(connected)post(old,obj("op","stop"));
            for(Call c:pending.values())if(old.equals(c.job))c.promise.completeExceptionally(new Issue("音源已停用"));
        }
    }
    void failed(Plugin p,String why){
        p.appendLog("HOST",why);
        stop(p);p.state=why;notifyUi();
    }
    void enable(Plugin p){
        if(!list.contains(p))return;
        if(!p.job.isEmpty())stop(p);
        String job=p.job=UUID.randomUUID().toString();
        p.active=true;p.state="加载中";
        p.capabilities=new JSONObject();p.settings=new JSONArray();
        try{openEngine();}catch(Throwable error){failed(p,"系统 WebView 不可用");return;}
        lib.io.execute(()->{
            try{
                String code=new String(read(new FileInputStream(p.file()),MAX),StandardCharsets.UTF_8);
                lib.ui.post(()->{
                    if(session(job)!=p)return;
                    Runnable init=()->{
                        if(session(job)==p)post(job,obj("op","init","code",code,"meta",obj("id",p.id,"name",p.name(),
                            "author",p.meta.optString("author"),"homepage",p.meta.optString("homepage"),"description",p.meta.optString("description"),"version",p.version()),"settings",p.options()));
                    };
                    if(connected)init.run();else waiting.add(init);
                });
            }catch(Exception e){lib.ui.post(()->{if(session(job)==p)failed(p,"脚本读取失败");});}
        });
        lib.ui.postDelayed(()->{if(session(job)==p&&p.capabilities.length()==0)failed(p,"未注册支持的音源或初始化超时");},14000);
    }
    JSONObject call(Plugin p,String action,JSONObject params)throws Exception{
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException();
        String job=p.job;
        if(!p.active||job.isEmpty())throw new Issue("音源未启用");
        int id=next.incrementAndGet();Call c=new Call(job);pending.put(id,c);
        try{
            lib.ui.post(()->{if(session(job)==p)post(job,obj("op","call","key",id,"action",action,"args",params));});
            return c.promise.get(action.equals("musicUrl")?20:15,TimeUnit.SECONDS);
        }catch(TimeoutException ex){lib.ui.post(()->{if(session(job)==p)failed(p,"脚本超时，已停用");});throw ex;}
        finally{pending.remove(id);}
    }
    void post(String job,JSONObject payload){
        if(!connected||port==null)return;
        try{port.postMessage(new WebMessage(obj("job",job,"payload",payload).toString()));}
        catch(RuntimeException ex){Plugin p=session(job);if(p!=null)failed(p,"脚本通信失败");}
    }
    @android.annotation.SuppressLint("SetJavaScriptEnabled")
    void openEngine() throws Exception{
        if(engine!=null)return;
        String glue=new String(read(lib.getAssets().open("host.js"),MB),StandardCharsets.UTF_8);
        glue=glue.replace("/*tools*/",new String(read(lib.getAssets().open("tools.js"),MB),StandardCharsets.UTF_8));
        if(glue.toLowerCase(Locale.ROOT).contains("</script"))throw new Issue("宿主脚本包含非法闭合标签");
        WebView view=new WebView(lib);
        WebSettings cfg=view.getSettings();cfg.setJavaScriptEnabled(true);
        cfg.setAllowFileAccess(false);cfg.setAllowContentAccess(false);
        cfg.setBlockNetworkLoads(true);cfg.setDomStorageEnabled(false);
        cfg.setGeolocationEnabled(false);cfg.setCacheMode(WebSettings.LOAD_NO_CACHE);
        cfg.setJavaScriptCanOpenWindowsAutomatically(false);
        view.setWebViewClient(new WebViewClient(){
            public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){
                if(engine==v){
                    connected=false;port=null;engine=null;waiting.clear();
                    ArrayList<Plugin> toRestart=new ArrayList<>();
                    long now=SystemClock.elapsedRealtime();
                    if(now-lastCrashAt>60_000L)crashBurst=0;
                    lastCrashAt=now;crashBurst++;
                    boolean allowRestart=crashBurst<=2;
                    for(Plugin p:list)if(p.active){
                        if(allowRestart)toRestart.add(p);
                        failed(p,allowRestart?"运行环境已重启，正在恢复":"运行环境反复崩溃，已停用");
                    }
                    v.destroy();
                    if(allowRestart&&!toRestart.isEmpty()){
                        lib.ui.postDelayed(()->{for(Plugin p:toRestart)if(list.contains(p))enable(p);},900);
                    }
                }
                return true;
            }
            public void onPageFinished(WebView v,String url){
                if(v!=engine||port!=null||!url.startsWith(ORIGIN+"/"))return;
                WebMessagePort[] pair=v.createWebMessageChannel();port=pair[0];
                port.setWebMessageCallback(new WebMessagePort.WebMessageCallback(){
                    public void onMessage(WebMessagePort channel,WebMessage message){
                        if(channel!=port)return;
                        try{receive(new JSONObject(message.getData()));}catch(Exception ignored){}
                    }
                });
                v.postWebMessage(new WebMessage("bootstrap",new WebMessagePort[]{pair[1]}),Uri.parse(ORIGIN));
            }
        });
        engine=view;
        String html="<!doctype html><meta charset=utf-8><meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; "+
            "script-src 'unsafe-inline' 'unsafe-eval' blob:; worker-src blob:; connect-src 'none'; frame-src 'none'; base-uri 'none'; form-action 'none'\"><script>"+glue+"</script>";
        view.loadDataWithBaseURL(ORIGIN+"/",html,"text/html","utf-8",null);
    }
    void receive(JSONObject msg)throws Exception{
        String job=msg.optString("job"),kind=msg.optString("kind");
        if(job.isEmpty()&&kind.equals("connected")){
            connected=true;
            ArrayList<Runnable> jobs=new ArrayList<>(waiting);waiting.clear();
            for(Runnable r:jobs)r.run();return;
        }
        Plugin p=session(job);if(p==null)return;
        JSONObject data=msg.optJSONObject("data");if(data==null)return;
        if(kind.equals("log")){
            p.appendLog(data.optString("level","INFO").replaceAll("[^A-Z]",""),data.optString("text","").replaceAll("[\\r\\n]+"," ").trim());
            return;
        }
        if(kind.equals("broken")){
            String errType=data.optString("type","错误").replaceAll("[^a-zA-Z]","");
            String errMsg=data.optString("message","").replaceAll("[\\r\\n\\t]+"," ").trim();
            if(errMsg.length()>120)errMsg=errMsg.substring(0,120)+"…";
            failed(p,"脚本不兼容 · "+(errType.isEmpty()?"错误":errType)+(errMsg.isEmpty()?"":"："+errMsg));return;
        }
        if(kind.equals("update")&&data.optString("link").startsWith("https://")){
            p.update=data.optString("link");p.newVersion=data.optString("version");
            p.updateLog=data.optString("log","").replaceAll("[\\r\\n]+"," ").trim();
            notifyUi();return;
        }
        if(kind.equals("capabilities")){
            JSONObject sources=data.optJSONObject("sources");JSONArray settings=data.optJSONArray("settings");
            if(data.toString().length()>128*1024){failed(p,"音源声明过大");return;}
            if(settings!=null&&settings.length()>0&&settings.length()<=60)p.settings=settings;
            JSONObject nextCaps=new JSONObject(p.capabilities.toString());
            if(sources!=null)for(Iterator<String> it=sources.keys();it.hasNext()&&nextCaps.length()<32;){
                String key=it.next();JSONObject spec=sources.optJSONObject(key);
                if(key.matches("[A-Za-z0-9._-]{1,48}")&&spec!=null&&spec.optJSONArray("actions")!=null)
                    nextCaps.put(key,spec);
            }
            p.capabilities=nextCaps;
            if(p.capabilities.length()>0){
                p.state="已就绪";p.appendLog("HOST","已就绪 · "+p.capabilities.length()+" 个来源");
                db.edit().putBoolean(p.id+"#enabled",true).apply();persist();notifyUi();
            }
        }else if(kind.equals("reply")){
            Call c=pending.get(data.optInt("key",-1));if(c==null||!job.equals(c.job))return;
            if(data.optBoolean("failed")){
                String detail=data.optString("error","").replaceAll("[\\r\\n\\t]+"," ").trim();
                if(detail.length()>160)detail=detail.substring(0,160)+"…";
                c.promise.completeExceptionally(new Issue(detail.isEmpty()?"音源未返回结果，请检查脚本设置和联网权限":"音源错误："+detail));
            }
            else {
                JSONObject value=data.optJSONObject("value");
                c.promise.complete(value!=null?value:obj("url",data.optString("value","")));
            }
        }else if(kind.equals("native")){
            String method=data.optString("method");
            int key=data.optInt("key",-1);
            JSONObject args=data.optJSONObject("args");if(args==null)return;
            if(method.equals("storage")){
                String rawKey=args.optString("key","");
                String op=args.optString("op");
                if(!"keys".equals(op)&&!"clear".equals(op)&&rawKey.length()>512){
                    post(job,obj("op","answer","key",key,"error","存储键过长"));return;
                }
                Object value=JSONObject.NULL;
                synchronized(p.storeLock){
                    JSONObject store=p.loadStore();
                    switch(op){
                        case "set":
                            Object nextVal=args.opt("value");
                            String entryJson=new JSONArray().put(nextVal).toString();
                            if(entryJson.length()>65536||(!store.has(rawKey)&&store.length()>=500)){
                                post(job,obj("op","answer","key",key,"error","脚本存储超出限制"));return;
                            }
                            Object prev=store.opt(rawKey);
                            store.put(rawKey,nextVal==null?JSONObject.NULL:nextVal);
                            if(store.toString().length()>512*1024){
                                if(prev==null)store.remove(rawKey);else store.put(rawKey,prev);
                                post(job,obj("op","answer","key",key,"error","脚本存储超出 512 KB 上限"));return;
                            }
                            p.saveStoreLocked(store);break;
                        case "get":value=store.has(rawKey)?store.opt(rawKey):JSONObject.NULL;break;
                        case "remove":store.remove(rawKey);p.saveStoreLocked(store);break;
                        case "clear":p.clearStore();break;
                        case "keys":
                            JSONArray keys=new JSONArray();
                            for(Iterator<String> it=store.keys();it.hasNext();)keys.put(it.next());
                            value=keys;break;
                    }
                }
                post(job,obj("op","answer","key",key,"value",value));return;
            }
            if(!method.equals("request")||!p.network()||p.tasks.get()>=6){
                post(job,obj("op","answer","key",key,"error","联网权限关闭或请求过多"));return;
            }
            p.tasks.incrementAndGet();
            requests.execute(()->{
                JSONObject answer=obj("op","answer","key",key);
                try{
                    if(session(job)!=p||!p.network())return;
                    String verb=args.optString("method","GET");
                    if(!verb.equals("GET")&&!verb.equals("POST"))throw new Issue("仅支持 GET、POST");
                    String raw=args.optString("body","");
                    byte[] body=verb.equals("POST")?(args.optBoolean("base64")?Base64.decode(raw,Base64.DEFAULT):raw.getBytes(StandardCharsets.UTF_8)):null;
                    Response r=fetch(args.optString("url"),args.optJSONObject("headers"),body,
                        Math.min(60000,Math.max(1000,args.optInt("timeout",15000))),2*MB,true,false);
                    p.appendLog("HTTP",verb+" "+r.code+" · "+r.bytes.length+" B");
                    answer.put("value",obj("bytes",Base64.encodeToString(r.bytes,Base64.NO_WRAP),"headers",r.headers,"status",r.code));
                }catch(Exception e){
                    p.appendLog("HTTP",error(e));
                    try{answer.put("error",error(e));}catch(Exception ignored){}
                }finally{p.tasks.decrementAndGet();}
                lib.ui.post(()->{if(session(job)==p)post(job,answer);});
            });
        }
    }
}
