package app.splayer.mobile;

import java.io.*;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import static app.splayer.mobile.Net.*;

/** A resumable file, keyed by the song, never by a temporary signed URL. */
final class AudioTransfer {
    interface Listener {
        boolean stopped();
        void progress(long done,long total);
        void validator(String value);
    }
    static final long LIMIT=1024L*1024*1024;
    private static final Pattern RANGE=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)",Pattern.CASE_INSENSITIVE);
    static long validate(int code,String range,long have,long contentLength)throws Issue{
        if(code==200){
            if(contentLength==0||contentLength>LIMIT)throw new Issue("音频为空或超过 1 GB");
            return contentLength;
        }
        if(code!=206||have==0)throw new Issue("音源返回 HTTP "+code);
        Matcher m=RANGE.matcher(range==null?"":range);
        if(!m.matches())throw new Issue("续传范围无效，请重试");
        try{
            long start=Long.parseLong(m.group(1)),end=Long.parseLong(m.group(2)),total=Long.parseLong(m.group(3));
            if(start!=have||end<start||end>=total||total>LIMIT||(contentLength>=0&&end-start+1!=contentLength))
                throw new Issue("续传内容不匹配，请重试");
            return total;
        }catch(NumberFormatException e){throw new Issue("续传范围无效，请重试");}
    }
    static boolean audioMime(String value){
        String type=(value==null?"":value).toLowerCase(Locale.ROOT).split(";",2)[0].trim();
        return !type.contains("mpegurl")&&(type.startsWith("audio/")||type.equals("application/octet-stream")
             ||type.equals("binary/octet-stream")||type.equals("video/mp4")||type.equals("application/ogg")||type.isEmpty());
    }
    private static String usable(String v){
        return v==null||v.length()>384||v.startsWith("W/")||v.contains("\r")||v.contains("\n")?"":v;
    }
    static void receive(Online.Stream stream,boolean plugin,File part,String previous,Listener listener)throws Exception{
        String target=https(stream.url);
        String token=usable(previous);
        long have=token.isEmpty()?0:part.length();
        boolean forward=true;
        for(int hop=0;hop<8;hop++){
            if(listener.stopped())throw new InterruptedIOException();
            URL url=new URL(target);
            if(plugin)checkPublic(url.getHost());
            HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
            try{
                c.setInstanceFollowRedirects(false);c.setUseCaches(false);
                c.setConnectTimeout(12000);c.setReadTimeout(16000);
                c.setRequestProperty("Accept-Encoding","identity");
                c.setRequestProperty("User-Agent","SPlayerNext/0.3 (Android)");
                if(forward)stream.headers.forEach(c::setRequestProperty);
                if(have>0){
                    c.setRequestProperty("Range","bytes="+have+"-");
                    c.setRequestProperty("If-Range",token);
                }
                int status=c.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){
                    String location=c.getHeaderField("Location");
                    if(location==null)throw new Issue("下载地址已失效");
                    target=https(new URL(url,location).toString());
                    URL next=new URL(target);
                    if(!next.getHost().equalsIgnoreCase(url.getHost())||next.getPort()!=url.getPort())forward=false;
                    continue;
                }
                if(have>0&&status==416){have=0;token="";continue;}
                long total=validate(status,c.getHeaderField("Content-Range"),have,c.getContentLengthLong());
                if(!audioMime(c.getContentType()))throw new Issue("此地址不是可下载的音频文件");
                String etag=usable(c.getHeaderField("ETag"));
                if(etag.isEmpty())etag=usable(c.getHeaderField("Last-Modified"));
                if(status==206&&!etag.isEmpty()&&!etag.equals(token)){have=0;token="";continue;}
                if(status==200)have=0;
                if(total>0&&total-have+8*1024*1024>part.getParentFile().getUsableSpace())
                    throw new Issue("可用空间不足");
                try(InputStream input=c.getInputStream();FileOutputStream out=new FileOutputStream(part,have>0)){
                    listener.validator(etag);
                    byte[] buffer=new byte[64*1024];
                    long done=have, last=0;
                    for(;;){
                        if(listener.stopped())throw new InterruptedIOException();
                        int n=input.read(buffer);
                        if(n<0)break;
                        done+=n;
                        if(done>LIMIT||(total>=0&&done>total))throw new Issue("下载文件大小异常");
                        out.write(buffer,0,n);
                        long now=System.nanoTime();
                        if(now-last>=300000000L){listener.progress(done,total);last=now;}
                    }
                    if(done==0||(total>0&&done!=total))throw new Issue("连接中断，点继续重试");
                    out.getFD().sync();
                    listener.progress(done,done);
                    return;
                }
            }finally{c.disconnect();}
        }
        throw new Issue("音源重定向过多");
    }
}
