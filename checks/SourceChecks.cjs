// Offline, synthetic sources only. No device, network, or external JS files.
const fs=require("node:fs"), path=require("node:path"), assert=require("node:assert/strict"),vm=require("node:vm");
const assets=path.resolve(__dirname,"../app/src/main/assets");
const read=n=>fs.readFileSync(path.join(assets,n),"utf8");
const host=read("host.js").replace("/*tools*/",()=>read("tools.js"));
assert(!host.includes("</script>"));
new vm.Script(host);
const worker=host.slice(host.indexOf("function worker()"),host.indexOf("  function start(event)"));
function start(code){
    const replies=[],queue=[],db=new Map();
    const ctx=vm.createContext({TextDecoder,TextEncoder,URLSearchParams,btoa,atob,crypto:require("node:crypto").webcrypto,postMessage:m=>queue.push(m)});
    vm.runInContext("globalThis.self=globalThis;("+worker+")()",ctx);
    async function deliver(data){
        const job=ctx.onmessage({data});
        for(let i=0;i<12;i++){
            await new Promise(resolve=>setImmediate(resolve));
            while(queue.length){
                let reply=queue.shift();
                if(reply.kind!=="native"){replies.push(reply);continue;}
                let {key,method,args}=reply.data,value;
                if(method==="storage"){
                    if(args.op==="set")db.set(args.key,args.value);
                    else if(args.op==="remove")db.delete(args.key);
                    else if(args.op==="clear")db.clear();
                    else if(args.op==="keys")value=Array.from(db.keys());
                    if(args.op==="get"||args.op==="set")value=db.get(args.key);
                }else if(method==="request"){
                    if(String(args.url).includes("fail.invalid")){
                        await ctx.onmessage({data:{op:"answer",key,error:"boom"}});
                        continue;
                    }
                    const json=JSON.stringify({method:args.method,body:args.body,headers:args.headers,timeout:args.timeout});
                    value={status:200,headers:{},bytes:Buffer.from(json).toString('base64')};
                }else throw Error("Unexpected host method");
                await ctx.onmessage({data:{op:"answer",key,value}});
            }
        }
        await job;
        if(replies.some(r=>r.kind==="broken"))throw Error("worker init failed: "+JSON.stringify(replies));
    }
    return {replies,deliver,boot:()=>deliver({op:"init",code,meta:{id:"unit"},settings:{}})};
}
(async()=>{
    const a=start('('+function(){
        splayer.register({sources:{test:{name:"Sample",actions:["musicSearch","musicUrl","musicComment"],qualities:["hq"]}},
            settings:[{key:"v",type:"switch",default:false}]});
        let changed=false,changed2=false;
        splayer.onSettingChange("v",v=>changed=v);
        splayer.onSettingChange("v",v=>changed2=v);
        splayer.on("musicSearch",async ({keyword})=>{
            const {crypto:c,base64,zlib,buffer}=splayer.utils;
            const bytes=buffer.from(keyword);
            await splayer.storage.set("qa",keyword);
            const key=c.randomBytes(16),iv=c.randomBytes(16);
            const result=c.aesDecrypt(c.aesEncrypt(keyword,key,"aes-128-cbc",iv),key,"aes-128-cbc",iv);
            const r=await splayer.request("https://example.invalid",{method:"POST",body:keyword,responseType:"json"});
            const stored=await splayer.storage.get("qa");
            await splayer.storage.clear();
            return {stored,cleared:(await splayer.storage.keys()).length,setting:splayer.getSetting("v"),changed,changed2,
                base:base64.decode(base64.encode(keyword)),aes:result.toString(),from:r.body.body,
                digest:c.sha256("abc"),gzip:zlib.gunzip(zlib.gzip(bytes)).toString(),
                zlib:zlib.inflate(zlib.deflate(bytes)).toString(),id:splayer.pluginId};
        });
        splayer.on("musicComment",({page})=>({list:[{text:"ok"}],page}));
    }.toString()+')()');
    await a.boot();
    assert.equal(a.replies[0].data.sources.test.name,"Sample");
    await a.deliver({op:"setting",key:"v",value:true});
    const keyword="安卓·赤と青";
    await a.deliver({op:"call",key:2,action:"musicSearch",args:{keyword}});
    const result=a.replies.at(-1).data.value;
    assert(result);for(const k of ["stored","base","aes","gzip","zlib","from"])assert.equal(result[k],keyword);
    assert.equal(result.digest,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    assert.equal(result.setting,true);assert.equal(result.changed,true);assert.equal(result.changed2,true);assert.equal(result.cleared,0);assert.equal(result.id,"unit");
    await a.deliver({op:"call",key:3,action:"musicComment",args:{page:2}});
    assert.equal(a.replies.at(-1).data.value.page,2);
    const b=start('('+function(){
        lx.on("request",async ({source,action,info})=>{
            if(info.musicInfo.id==="reqtest"){
                const res=await new Promise(resolve=>lx.request("https://example.invalid/form",{method:"POST",form:{a:"1",b:null},headers:{"content-type":"text/plain"}},(err,resp,body)=>resolve({err,resp,body})));
                const fail=await new Promise(resolve=>lx.request("https://fail.invalid/",undefined,(err,resp,body)=>resolve({err:!!err,respUndef:resp===undefined,body})));
                let dupAlert=false;
                try{await lx.send(lx.EVENT_NAMES.updateAlert,{updateUrl:"https://example.invalid/u.js",version:"2.0",log:"fix"});}catch(_){dupAlert=true;}
                return "https://example.invalid/"+Boolean(res.body.headers["User-Agent"])+"/"+encodeURIComponent(res.body.headers["content-type"])+"/"+fail.respUndef+"/"+dupAlert+"/"+info.musicInfo.strMediaMid;
            }
            if(source==="kg")return "https://example.invalid/kg/"+info.musicInfo.hash;
            if(action==="musicLyric")return {awlyric:"[1000,500](1000,500,0)Moon",lyric:"[00:01]Moon"};
            return "https://example.invalid/"+source+"/"+action+"/"+info.type+"/"+info.musicInfo.songmid;
        });
        lx.send(lx.EVENT_NAMES.updateAlert,{updateUrl:"https://example.invalid/u.js",version:"2.0",log:"bugfix"});
        lx.send(lx.EVENT_NAMES.inited,{status:true,sources:{
            tx:{actions:["musicUrl","musicLyric"],qualitys:["128","128k","192k","320k","flac","sq","WAV","FLAC24BIT","unknown"]},
            kg:{actions:["musicUrl"],qualitys:["128k","320k"]}
        }});
    }.toString()+')()');
    await b.boot();
    const upd=b.replies.find(r=>r.kind==="update");
    assert.equal(upd.data.log,"bugfix");
    const caps=b.replies.find(r=>r.kind==="capabilities");
    assert.equal(caps.data.sources.tx.qualities.join(","),"lq,sq,hq,lossless,hi-res");
    assert.equal(caps.data.sources.tx.actions.includes("musicLyric"),true);
    await b.deliver({op:"call",key:31,action:"musicLyric",args:{source:"tx",musicInfo:{id:"demo"}}});
    assert.equal(b.replies.at(-1).data.value.awlyric,"[1000,500](1000,500,0)Moon");
    await b.deliver({op:"call",key:4,action:"musicUrl",args:{source:"tx",quality:"hq",musicInfo:{id:"demo"}}});
    assert.equal(b.replies.at(-1).data.value.url,"https://example.invalid/tx/musicUrl/320k/demo");
    await b.deliver({op:"call",key:5,action:"musicUrl",args:{source:"kg",quality:"lq",musicInfo:{id:"0123456789abcdef0123456789abcdef"}}});
    assert.equal(b.replies.at(-1).data.value.url,"https://example.invalid/kg/0123456789abcdef0123456789abcdef");
    await b.deliver({op:"call",key:6,action:"musicUrl",args:{source:"tx",quality:"hq",musicInfo:{id:"reqtest"}}});
    assert.equal(b.replies.at(-1).data.value.url,"https://example.invalid/true/text%2Fplain/true/true/reqtest");
    await b.deliver({op:"call",key:7,action:"musicSearch",args:{}});
    assert.equal(b.replies.at(-1).data.failed,true);
    assert.equal(b.replies.at(-1).data.error,"no handler");
    const badQueue=[];
    const badCtx=vm.createContext({TextDecoder,TextEncoder,URLSearchParams,btoa,atob,crypto:require("node:crypto").webcrypto,postMessage:m=>badQueue.push(m)});
    vm.runInContext("globalThis.self=globalThis;("+worker+")()",badCtx);
    await badCtx.onmessage({data:{op:"init",code:'throw new TypeError("bad api");',meta:{id:"bad"},settings:{}}});
    assert.equal(badQueue[0].kind,"broken");
    assert.equal(badQueue[0].data.type,"TypeError");
    assert.equal(badQueue[0].data.message,"bad api");
    // Phase 3 crypto verification against Node native crypto: SHA-224/384/512, AES-256-GCM, RSA-OAEP, LX RSA-NO-PADDING, LX AES arg order
    const nodeCrypto=require("node:crypto");
    const {publicKey,privateKey}=nodeCrypto.generateKeyPairSync("rsa",{modulusLength:1024});
    const spkiPem=publicKey.export({type:"spki",format:"pem"});
    const pkcs1Pem=publicKey.export({type:"pkcs1",format:"pem"});
    const cTest=start('('+function(){
        splayer.register({sources:{c:{name:"Crypto",actions:["musicSearch"],qualities:["hq"]}}});
        splayer.on("musicSearch",({spki,pkcs1})=>{
            splayer.log.info("crypto-check",123);
            const {crypto:sc,buffer:sb}=splayer.utils;
            const gKey=sc.randomBytes(32),gIv=sc.randomBytes(12);
            const gCt=sc.aesEncrypt("gcm-ok",gKey,"aes-256-gcm",gIv);
            const gPt=sc.aesDecrypt(gCt,gKey,"aes-256-gcm",gIv).toString("utf8");
            const lxAesKey=sb.from("0123456789abcdef"),lxIv=sb.from("abcdef0123456789");
            const lxCt=lx.utils.crypto.aesEncrypt(sb.from("lx-aes-ok"),"aes-128-cbc",lxAesKey,lxIv);
            const lxPt=sc.aesDecrypt(lxCt,lxAesKey,"aes-128-cbc",lxIv).toString("utf8");
            return {
                sha224:sc.sha224("hello"),sha384:sc.sha384("hello"),sha512:sc.sha512("hello"),
                gcm:gPt,lxAes:lxPt,
                oaep:sc.rsaEncrypt(sb.from("splayer-oaep"),pkcs1).toString("base64"),
                raw:lx.utils.crypto.rsaEncrypt(sb.from("lx-raw"),spki).toString("base64"),
            };
        });
    }.toString()+')()');
    await cTest.boot();
    await cTest.deliver({op:"call",key:8,action:"musicSearch",args:{spki:spkiPem,pkcs1:pkcs1Pem}});
    const logMsg=cTest.replies.find(r=>r.kind==="log");
    assert.equal(logMsg.data.level,"INFO");
    assert.equal(logMsg.data.text,"crypto-check 123");
    const cv=cTest.replies.at(-1).data.value;
    for(const a of ["sha224","sha384","sha512"])assert.equal(cv[a],nodeCrypto.createHash(a).update("hello").digest("hex"));
    assert.equal(cv.gcm,"gcm-ok");
    assert.equal(cv.lxAes,"lx-aes-ok");
    const decOaep=nodeCrypto.privateDecrypt({key:privateKey,padding:nodeCrypto.constants.RSA_PKCS1_OAEP_PADDING},Buffer.from(cv.oaep,"base64"));
    assert.equal(decOaep.toString("utf8"),"splayer-oaep");
    const decRaw=nodeCrypto.privateDecrypt({key:privateKey,padding:nodeCrypto.constants.RSA_NO_PADDING},Buffer.from(cv.raw,"base64"));
    assert.equal(decRaw.subarray(decRaw.length-6).toString("utf8"),"lx-raw");
    console.log("Offline source checks passed (SPlayer, LX, crypto RSA/GCM/SHA, logs, storage, HTTP stub, comments, errors)");
})().catch(err=>{console.error(err);process.exitCode=1});
