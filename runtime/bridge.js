// SPlayer source-compatible, synchronous utilities. For plugin interoperability only.
import {Buffer} from "buffer";
import {md5,sha1} from "@noble/hashes/legacy";
import {sha256,sha512,sha384,sha224} from "@noble/hashes/sha2";
import {hmac} from "@noble/hashes/hmac";
import {cbc,ecb,ctr,gcm} from "@noble/ciphers/aes";
import {zlibSync,gzipSync,Unzlib,Gunzip} from "fflate";

const bytes=(value,encoding)=>Buffer.from(value,encoding);
const text=(value,encoding="utf8")=>bytes(value).toString(encoding);
const hex=value=>text(value,"hex");
const asBytes=v=>Uint8Array.from(bytes(v));
const algos={md5,sha1,sha256,sha512,sha384,sha224};
const hash=algorithm=>input=>hex(algorithm(asBytes(input)));
function aes(action){
    return (data,key,mode,iv)=>{
        const m=/^aes-(128|192|256)-(cbc|ecb|ctr|gcm)$/i.exec(String(mode));
        const k=asBytes(key);
        if(!m||k.length*8!==Number(m[1]))throw Error("Unsupported algorithm or key");
        const flavor=m[2].toLowerCase();
        const cipher=flavor==="ecb"?ecb(k):(flavor==="ctr"?ctr:flavor==="gcm"?gcm:cbc)(k,asBytes(iv));
        return bytes(cipher[action](asBytes(data)));
    };
}
function bytesToBigInt(arr){
    let r=0n;
    for(let i=0;i<arr.length;i++)r=(r<<8n)|BigInt(arr[i]);
    return r;
}
function bigIntToBytes(n,len){
    const out=new Uint8Array(len);
    let v=n;
    for(let i=len-1;i>=0;i--){out[i]=Number(v&0xffn);v>>=8n;}
    return out;
}
function modPow(base,exp,mod){
    if(mod===1n)return 0n;
    let res=1n,b=base%mod,e=exp;
    while(e>0n){
        if(e&1n)res=(res*b)%mod;
        e>>=1n;
        b=(b*b)%mod;
    }
    return res;
}
function readDerNode(der,pos){
    if(pos>=der.length)throw Error("Invalid RSA key");
    const tag=der[pos++];
    let len=der[pos++];
    if(len&0x80){
        const count=len&0x7f;
        if(count===0||count>4||pos+count>der.length)throw Error("Invalid DER length");
        len=0;
        for(let i=0;i<count;i++)len=(len<<8)|der[pos++];
    }
    const start=pos,end=pos+len;
    if(end>der.length)throw Error("Truncated DER node");
    return {tag,start,end,next:end};
}
function parseRsaPublicKey(pem){
    const body=String(pem||"").replace(/-----BEGIN [^-]+-----/g,"").replace(/-----END [^-]+-----/g,"").replace(/\s+/g,"");
    if(!body)throw Error("Invalid RSA public key");
    const der=asBytes(Buffer.from(body,"base64"));
    let seq=readDerNode(der,0);
    if(seq.tag!==0x30)throw Error("Expected ASN.1 SEQUENCE");
    let first=readDerNode(der,seq.start);
    if(first.tag===0x30){
        const bitStr=readDerNode(der,first.next);
        if(bitStr.tag!==0x03||bitStr.start>=bitStr.end)throw Error("Invalid SPKI BIT STRING");
        seq=readDerNode(der,bitStr.start+1);
        if(seq.tag!==0x30)throw Error("Expected RSAPublicKey SEQUENCE");
        first=readDerNode(der,seq.start);
    }
    if(first.tag!==0x02)throw Error("Expected RSA modulus");
    const second=readDerNode(der,first.next);
    if(second.tag!==0x02)throw Error("Expected RSA exponent");
    let modBytes=der.subarray(first.start,first.end);
    while(modBytes.length>1&&modBytes[0]===0)modBytes=modBytes.subarray(1);
    let expBytes=der.subarray(second.start,second.end);
    while(expBytes.length>1&&expBytes[0]===0)expBytes=expBytes.subarray(1);
    const n=bytesToBigInt(modBytes),e=bytesToBigInt(expBytes);
    if(n<=1n||e<=0n)throw Error("Invalid RSA parameters");
    return {n,e,keyLen:modBytes.length};
}
function mgf1Sha1(seed,len){
    const out=new Uint8Array(len),buf=new Uint8Array(seed.length+4);
    buf.set(seed,0);
    let off=0,ctrVal=0;
    while(off<len){
        buf[seed.length]=(ctrVal>>>24)&0xff;
        buf[seed.length+1]=(ctrVal>>>16)&0xff;
        buf[seed.length+2]=(ctrVal>>>8)&0xff;
        buf[seed.length+3]=ctrVal&0xff;
        const d=sha1(buf);
        const take=Math.min(d.length,len-off);
        out.set(d.subarray(0,take),off);
        off+=take;ctrVal++;
    }
    return out;
}
function rsaEncryptRaw(data,pem){
    const {n,e,keyLen}=parseRsaPublicKey(pem);
    const src=asBytes(data);
    if(src.length>keyLen)throw Error("Data too large for RSA key");
    const padded=new Uint8Array(keyLen);
    padded.set(src,keyLen-src.length);
    const c=modPow(bytesToBigInt(padded),e,n);
    return bytes(bigIntToBytes(c,keyLen));
}
function rsaEncryptOaep(data,pem){
    const {n,e,keyLen}=parseRsaPublicKey(pem);
    const msg=asBytes(data),hLen=20;
    if(msg.length>keyLen-2*hLen-2)throw Error("Message too long for RSA-OAEP");
    const lHash=sha1(new Uint8Array(0));
    const dbLen=keyLen-hLen-1;
    const db=new Uint8Array(dbLen);
    db.set(lHash,0);
    db[dbLen-msg.length-1]=0x01;
    db.set(msg,dbLen-msg.length);
    const seed=globalThis.crypto.getRandomValues(new Uint8Array(hLen));
    const dbMask=mgf1Sha1(seed,dbLen);
    const maskedDb=new Uint8Array(dbLen);
    for(let i=0;i<dbLen;i++)maskedDb[i]=db[i]^dbMask[i];
    const seedMask=mgf1Sha1(maskedDb,hLen);
    const maskedSeed=new Uint8Array(hLen);
    for(let i=0;i<hLen;i++)maskedSeed[i]=seed[i]^seedMask[i];
    const em=new Uint8Array(keyLen);
    em[0]=0x00;
    em.set(maskedSeed,1);
    em.set(maskedDb,1+hLen);
    const c=modPow(bytesToBigInt(em),e,n);
    return bytes(bigIntToBytes(c,keyLen));
}
function inflate(Decoder,data){
    const input=asBytes(data),parts=[];
    let n=0;
    const stream=new Decoder(chunk=>{
        n+=chunk.length;
        if(n>8*1024*1024)throw Error("Output too large");
        parts.push(bytes(chunk));
    });
    for(let i=0;i<input.length;i+=2048)stream.push(input.subarray(i,i+2048),i+2048>=input.length);
    return Buffer.concat(parts);
}
globalThis.Buffer=Buffer;
globalThis.sourceTools={
    buffer:{from:bytes,bufToString:text,concat:arr=>Buffer.concat(arr)},
    base64:{encode:d=>text(d,"base64"),decode:d=>bytes(d,"base64").toString("utf8")},
    crypto:{
        md5:hash(md5),sha1:hash(sha1),sha224:hash(sha224),sha256:hash(sha256),sha384:hash(sha384),sha512:hash(sha512),
        hmac:(algo,key,data)=>{
            const f=algos[String(algo).toLowerCase().replace("-","")];
            if(!f)throw Error("Unknown digest");
            return hex(hmac(f,asBytes(key),asBytes(data)));
        },
        randomBytes:n=>bytes(globalThis.crypto.getRandomValues(new Uint8Array(n))),
        aesEncrypt:aes("encrypt"),aesDecrypt:aes("decrypt"),
        rsaEncrypt:rsaEncryptOaep,
        rsaEncryptRaw:rsaEncryptRaw
    },
    zlib:{
        deflate:data=>bytes(zlibSync(asBytes(data))),inflate:data=>inflate(Unzlib,data),
        gzip:data=>bytes(gzipSync(asBytes(data))),gunzip:data=>inflate(Gunzip,data)
    }
};
