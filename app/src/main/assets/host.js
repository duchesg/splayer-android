// Android host for SPlayer-Next sources. Each source runs in its own Worker.
// Worker network is blocked by CSP. A small set of messages goes to the Android process.
(function(){
  const jobs=new Map();
  function worker(){
    const wire=self.postMessage.bind(self),handlers=new Map(),changes=new Map(),pending=new Map();
    let seq=0,settings,meta,code,lxCall,initialized=false;
    function send(kind,data){wire({kind,data});}
    function service(method,args){
      return new Promise((resolve,reject)=>{
        const key=++seq; pending.set(key,{resolve,reject});
        send("native",{key,method,args});
      });
    }
    const encode=v=>{
      let str="";for(let i=0;i<v.length;i+=8192)str+=String.fromCharCode(...v.subarray(i,i+8192));
      return btoa(str);
    };
    const decode=str=>Uint8Array.from(atob(str),c=>c.charCodeAt(0));
    /*tools*/
    const utils=self.sourceTools,buf=utils.buffer;
    let lxRegistered=false;
    async function request(url,opts={}){
      let body=opts.body,base64=false;
      if(ArrayBuffer.isView(body)||body instanceof ArrayBuffer){body=encode(buf.from(body));base64=true;}
      if(body!=null&&typeof body!=="string")body=JSON.stringify(body);
      const r=await service("request",{url:String(url),headers:opts.headers,method:String(opts.method||"GET").toUpperCase(),body,base64,timeout:opts.timeout});
      const bytes=decode(r.bytes);
      const text=new TextDecoder().decode(bytes);
      let parsed=opts.responseType==="arraybuffer"?buf.from(bytes):text;
      if(opts.responseType==="json")try{parsed=JSON.parse(text);}catch(_){}
      return {status:r.status,headers:r.headers,body:parsed};
    }
    const map={lq:"128k",sq:"192k",hq:"320k",lossless:"flac","hi-res":"flac24bit"};
    const unmapped={
      "128k":"lq","128":"lq",standard:"lq",low:"lq",lq:"lq",
      "192k":"sq","192":"sq",
      "320k":"hq","320":"hq",high:"hq",hq:"hq",
      flac:"lossless",ape:"lossless",wav:"lossless",lossless:"lossless",sq:"lossless",
      flac24bit:"hi-res",hires:"hi-res","hi-res":"hi-res"
    };
    const defaultUA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    let lxUpdateAlerted=false;
    function normalizeLxMusicInfo(m,source){
      const raw=m&&typeof m==="object"?m:{};
      const metaRaw=raw.meta&&typeof raw.meta==="object"?raw.meta:{};
      const id=String(raw.id??raw.songmid??raw.songId??metaRaw.songId??"");
      const name=String(raw.name??raw.title??"");
      const singer=String(raw.singer??raw.artist??"");
      const albumName=String(raw.albumName??raw.album??metaRaw.albumName??"");
      const albumId=String(raw.albumId??metaRaw.albumId??"");
      const img=raw.img??raw.pic??metaRaw.picUrl??null;
      const interval=typeof raw.interval==="string"?raw.interval:null;
      const rawHash=raw.hash??metaRaw.hash;
      const isKg=source==="kg"||source==="kugou";
      const hash=typeof rawHash==="string"&&rawHash.trim()?rawHash.trim():(isKg&&/^[0-9a-fA-F]{32}$/.test(id)?id:undefined);
      const rawMid=raw.strMediaMid??metaRaw.strMediaMid;
      const strMediaMid=typeof rawMid==="string"&&rawMid.trim()?rawMid.trim():(source==="tx"||source==="qqmusic"?id:undefined);
      const rawCid=raw.copyrightId??metaRaw.copyrightId;
      const copyrightId=typeof rawCid==="string"&&rawCid.trim()?rawCid.trim():undefined;
      const meta={...metaRaw,songId:id,albumName,albumId,picUrl:img};
      if(hash)meta.hash=hash;else delete meta.hash;
      const data={...raw,id,name,singer,source,songmid:id,songId:id,albumName,albumId,interval,
        types:Array.isArray(raw.types)?raw.types:[],_types:raw._types&&typeof raw._types==="object"?raw._types:{},
        typeUrl:{},img,lrc:raw.lrc??null,otherSource:raw.otherSource??null,meta};
      if(hash)data.hash=hash;else delete data.hash;
      if(strMediaMid)data.strMediaMid=strMediaMid;else delete data.strMediaMid;
      if(copyrightId)data.copyrightId=copyrightId;else delete data.copyrightId;
      return data;
    }
    const lxUtils={
      buffer:utils.buffer,
      crypto:{
        md5:utils.crypto.md5,
        randomBytes:utils.crypto.randomBytes,
        // LX signature is (buffer, mode, key, iv) vs splayer's (data, key, mode, iv)
        aesEncrypt:(data,mode,key,iv)=>utils.crypto.aesEncrypt(data,key,mode,iv),
        // LX uses RSA_NO_PADDING left-padded to modulus length
        rsaEncrypt:(data,key)=>utils.crypto.rsaEncryptRaw(data,key)
      },
      zlib:{
        inflate:data=>Promise.resolve().then(()=>utils.zlib.inflate(data)),
        deflate:data=>Promise.resolve().then(()=>utils.zlib.deflate(data))
      }
    };
    const lx={
      version:"2.0.0",env:"desktop",EVENT_NAMES:{inited:"inited",request:"request",updateAlert:"updateAlert"},utils:lxUtils,
      async on(event,callback){if(event!=="request")throw Error("Unsupported event: "+event);lxCall=callback;},
      async send(event,o){
        if(event==="updateAlert"){
          if(lxUpdateAlerted)throw Error("The update alert can only be called once.");
          lxUpdateAlerted=true;
          if(o&&/^https:\/\//.test(o.updateUrl))send("update",{link:String(o.updateUrl).slice(0,1000),version:String(o.version||"").slice(0,36),log:typeof o.log==="string"?o.log.slice(0,400):""});
          return;
        }
        if(event!=="inited")throw Error("Unsupported event: "+event);
        if(lxRegistered)throw Error("Script is inited");
        if(!o||o.status===false)throw Error("Source initialization failed");
        lxRegistered=true;
        const sources={};
        for(const [key,v] of Object.entries(o.sources||{})){
          if(!v||!Array.isArray(v.actions))continue;
          const actions=v.actions.filter(x=>x==="musicUrl"||x==="musicLyric");
          if(!actions.length)continue;
          const seen=new Set();
          for(const q of (v.qualitys||v.qualities||[])){
            const mapped=unmapped[String(q).toLowerCase()];
            if(mapped)seen.add(mapped);
          }
          sources[key]={name:v.name||key,actions,qualities:Array.from(seen)};
        }
        const oldLyric=handlers.get("musicLyric");
        handlers.set("musicLyric",async ({source,musicInfo})=>{
          if(!sources[source]?.actions.includes("musicLyric")&&oldLyric)return oldLyric({source,musicInfo});
          if(!lxCall)throw Error("lx plugin has not registered request handler");
          const result=await lxCall({source,action:"musicLyric",info:{musicInfo:normalizeLxMusicInfo(musicInfo,source)}});
          if(typeof result==="string")return {lyric:result};
          return result&&typeof result==="object"?result:{};
        });
        const original=handlers.get("musicUrl");
        handlers.set("musicUrl",async ({source,quality,musicInfo})=>{
          if(!sources[source]&&original)return original({source,quality,musicInfo});
          if(!lxCall)throw Error("lx plugin has not registered request handler");
          const data=normalizeLxMusicInfo(musicInfo,source);
          const result=await lxCall({source,action:"musicUrl",info:{type:quality?(map[quality]||"320k"):undefined,musicInfo:data}});
          if(typeof result==="string")return {url:result};
          if(result&&typeof result==="object"&&typeof result.url==="string")return {url:result.url,isTrial:!!(result.isTrial||result.trial)};
          throw Error("lx plugin returned invalid musicUrl result");
        });
        register({sources});
      },
      request(url,options,callback){
        let aborted=false;
        const raw=options||{};
        const headers={};
        for(const [k,v] of Object.entries(raw.headers||{})){
          if(typeof v==="string")headers[k]=v;
          else if(v!=null)headers[k]=String(v);
        }
        let body=raw.body,formCT=null;
        if(body==null&&(raw.form||raw.formData)&&typeof (raw.form||raw.formData)==="object"){
          const usp=new URLSearchParams();
          for(const [fk,fv] of Object.entries(raw.form||raw.formData)){
            if(fv==null)continue;
            usp.append(fk,String(fv));
          }
          body=usp.toString();formCT="application/x-www-form-urlencoded";
        }else if(body!=null&&typeof body==="object"&&!(body instanceof Uint8Array)&&!(body instanceof ArrayBuffer)){
          try{body=JSON.stringify(body);}catch(_){body=undefined;}
        }
        if(!Object.keys(headers).some(k=>k.toLowerCase()==="user-agent"))headers["User-Agent"]=defaultUA;
        const finalHeaders=formCT?{"content-type":formCT,...headers}:headers;
        const o={method:raw.method,timeout:typeof raw.timeout==="number"?raw.timeout:15000,headers:finalHeaders,body,responseType:"arraybuffer"};
        const safe=(err,resp,data)=>{
          if(aborted)return;
          try{callback(err,resp,data);}catch(_){}
        };
        request(url,o).then(r=>{
          if(aborted)return;
          let parsed=new TextDecoder().decode(r.body);
          try{parsed=JSON.parse(parsed);}catch(_){}
          safe(null,{statusCode:r.status,statusMessage:r.status===200?"OK":"",headers:r.headers,body:parsed,raw:r.body,bytes:r.body.length},parsed);
        },err=>{if(!aborted)safe(err,undefined,null);});
        return ()=>{aborted=true;};
      }
    };
    function register(arg){
      for(const s of arg.settings||[])if(!Object.prototype.hasOwnProperty.call(settings,s.key))settings[s.key]=s.default;
      send("capabilities",{sources:arg.sources||{},settings:arg.settings||[]});
    }
    function emitLog(level,args){
      try{
        const text=Array.from(args).map(a=>{
          if(typeof a==="string")return a;
          try{return JSON.stringify(a);}catch(_){return String(a);}
        }).join(" ").slice(0,400);
        send("log",{level,text});
      }catch(_){}
    }
    const splayer={
      register,request,utils,locale:"zh-CN",appVersion:"0.5.1",apiLevel:5,
      log:{
        info(){emitLog("INFO",arguments);},
        debug(){emitLog("DEBUG",arguments);},
        warn(){emitLog("WARN",arguments);},
        error(){emitLog("ERROR",arguments);}
      },
      on:(event,callback)=>handlers.set(event,callback),
      getSetting:key=>settings[key],
      onSettingChange:(key,callback)=>{
        if(typeof callback!=="function")return;
        if(!changes.has(key))changes.set(key,[]);
        changes.get(key).push(callback);
      },
      storage:{get:key=>service("storage",{op:"get",key}),set:(key,value)=>service("storage",{op:"set",key,value}),
        remove:key=>service("storage",{op:"remove",key}),keys:()=>service("storage",{op:"keys"}),
        clear:()=>service("storage",{op:"clear"})}
    };
    self.onmessage=async ({data:m})=>{
      if(m.op==="init"){
        if(initialized)return;
        initialized=true;
        settings=m.settings||{};meta=m.meta;code=m.code;
        self.lx=lx;self.window=self;self.splayer=splayer;
        lx.currentScriptInfo={...meta,rawScript:code};splayer.pluginId=meta.id;
        try{new Function(code)();send("running",{});}catch(e){send("broken",{type:String(e&&e.name||"Error").slice(0,60),message:String(e&&e.message||"").slice(0,300)});}
      }else if(m.op==="answer"){
        const n=pending.get(m.key);if(!n)return;pending.delete(m.key);
        if(m.error)n.reject(Error(m.error));else n.resolve(m.value);
      }else if(m.op==="setting"){
        settings[m.key]=m.value;
        const listeners=changes.get(m.key);
        if(listeners)for(const fn of listeners.slice())try{fn(m.value);}catch(_){}
      }else if(m.op==="call"){
        try{
          if(!handlers.has(m.action))throw Error("no handler");
          const value=await handlers.get(m.action)(m.args);
          send("reply",{key:m.key,value});
        }catch(e){send("reply",{key:m.key,failed:true,error:String(e&&e.message||e||"").slice(0,300)});}
      }
    };
  }
  function start(event){
    if(!event.ports.length)return;
    window.removeEventListener("message",start);
    const port=event.ports[0];
    const emit=(job,kind,data)=>{try{
      const msg=JSON.stringify({job,kind,data});
      if(msg.length<=4000000){port.postMessage(msg);return;}
      if(kind==="reply"&&data&&data.key!=null){
        port.postMessage(JSON.stringify({job,kind:"reply",data:{key:data.key,failed:true,error:"响应数据超过 4 MB"}}));
      }else if(kind==="native"&&data&&data.key!=null){
        const run=jobs.get(job);
        if(run)run.postMessage({op:"answer",key:data.key,error:"请求数据超过 4 MB"});
      }
    }catch(e){
      if(kind==="reply"&&data&&data.key!=null)try{port.postMessage(JSON.stringify({job,kind:"reply",data:{key:data.key,failed:true,error:"返回值无法序列化"}}));}catch(_){}
    }};
    port.onmessage=({data})=>{
      const packet=JSON.parse(data),job=packet.job,m=packet.payload;
      if(m.op==="init"){
        if(jobs.has(job))jobs.get(job).terminate();
        const handle=URL.createObjectURL(new Blob(["("+worker.toString()+")()"],{type:"application/javascript"}));
        const run=new Worker(handle);
        URL.revokeObjectURL(handle);
        jobs.set(job,run);
        run.onmessage=({data:d})=>{if(jobs.get(job)===run&&d)emit(job,d.kind,d.data);};
        run.onerror=e=>{e.preventDefault();emit(job,"broken",{type:"WorkerError"});};
      }
      const run=jobs.get(job);
      if(!run)return;
      if(m.op==="stop"){run.terminate();jobs.delete(job);}
      else run.postMessage(m);
    };
    emit("","connected",{});
  }
  window.addEventListener("message",start);
})();
