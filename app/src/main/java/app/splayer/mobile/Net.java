package app.splayer.mobile;

import org.json.*;
import java.net.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

final class Net {
    static final int MB=1024*1024;
    static String enc(String s){try{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}catch(Exception e){return "";}}
    static JSONObject obj(Object...fields){
        JSONObject o=new JSONObject();try{for(int i=0;i+1<fields.length;i+=2)o.put((String)fields[i],fields[i+1]);}catch(JSONException e){throw new IllegalArgumentException(e);}return o;
    }
    static final class Issue extends IOException {Issue(String s){super(s);}}
    static String error(Throwable e){
        if(e instanceof java.util.concurrent.ExecutionException&&e.getCause()!=null)return error(e.getCause());
        if(e instanceof Issue)return e.getMessage();
        if(e instanceof SocketTimeoutException||e instanceof java.util.concurrent.TimeoutException)return "请求超时，请重试或换源";
        if(e instanceof javax.net.ssl.SSLException)return "无法验证服务证书";
        if(e instanceof JSONException)return "音源返回的数据无法识别";
        if(e instanceof UnknownHostException)return "无法连接音源，请检查网络和地址";
        return "连接失败，请检查网络或更换音源";
    }
    static String https(String uri) throws Issue {
        if(uri==null||uri.length()>8192||uri.contains("\\")||uri.indexOf('\n')>=0||uri.indexOf('\r')>=0)throw new Issue("无效的 HTTPS 地址");
        String u=uri.trim().replaceFirst("(?i)^http://","https://");
        try{
            URL test=new URL(u);
            if(!test.getProtocol().equals("https")||test.getUserInfo()!=null||test.getHost().isEmpty())throw new Exception();
            return test.toURI().toASCIIString();
        }catch(Exception ex){throw new Issue("仅支持有效的 HTTPS 地址");}
    }
    static void checkPublic(String host)throws IOException {
        for(InetAddress address:InetAddress.getAllByName(host)){
            byte[] b=address.getAddress();
            if(address.isAnyLocalAddress()||address.isLoopbackAddress()||address.isLinkLocalAddress()||address.isSiteLocalAddress()||
               address.isMulticastAddress()||(b.length==16&&(b[0]&254)==252)||(b.length==4&&((b[0]&255)==0||
               ((b[0]&255)==100&&(b[1]&192)==64))))throw new Issue("脚本不可访问本机或内网地址");
        }
    }
    static byte[] read(InputStream raw,int limit)throws IOException{
        if(raw==null)return new byte[0];
        try(InputStream stream=raw;ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];
            for(int n;(n=stream.read(b))!=-1;){
                if(buf.size()+n>limit)throw new Issue("内容太大，已停止读取");
                buf.write(b,0,n);
            }
            return buf.toByteArray();
        }
    }
    static class Response{
        byte[] bytes;
        int code;
        String address,type;
        final JSONObject headers=new JSONObject();
        String text(){return new String(bytes,StandardCharsets.UTF_8);}
        JSONObject json()throws Exception{return new JSONObject(text());}
    }
    static Response fetch(String url,JSONObject headers,byte[] body,int timeout,int limit,boolean fromPlugin,boolean probe)throws Exception{
        String target=https(url);
        for(int redirects=0;redirects<6;redirects++){
            URL dest=new URL(target);
            if(fromPlugin)checkPublic(dest.getHost());
            HttpsURLConnection c=(HttpsURLConnection)dest.openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);
                c.setConnectTimeout(timeout);c.setReadTimeout(timeout);
                c.setRequestProperty("User-Agent","SPlayerNext/0.3 (Android)");
                if(headers!=null){
                    for(Iterator<String> it=headers.keys();it.hasNext();){
                        String k=it.next(),v=headers.optString(k);
                        if(!k.matches("[a-zA-Z0-9_-]{1,64}")||v.length()>8192||v.contains("\r")||v.contains("\n")||
                            k.matches("(?i)(host|content-length|connection|transfer-encoding|proxy-.*|accept-encoding|range)"))continue;
                        c.setRequestProperty(k,v);
                    }
                }
                if(probe)c.setRequestProperty("Range","bytes=0-1");
                if(body!=null){
                    if(body.length>2*MB)throw new Issue("请求体过大");
                    c.setRequestMethod("POST");c.setDoOutput(true);
                    try(OutputStream out=c.getOutputStream()){out.write(body);}
                }
                int status=c.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){
                    String location=c.getHeaderField("Location");
                    if(location==null)throw new Issue("重定向缺少地址");
                    String next=https(new URL(dest,location).toString());
                    URL n=new URL(next);
                    if(status<=303)body=null;
                    if(!n.getHost().equalsIgnoreCase(dest.getHost())||n.getPort()!=dest.getPort()){
                        if(body!=null)throw new Issue("跨站重定向已终止");
                        headers=null;
                    }
                    target=next;continue;
                }
                if(!fromPlugin&&(status<200||status>=300))throw new Issue("服务返回 HTTP "+status);
                Response response=new Response();response.code=status;response.address=target;response.type=c.getContentType();
                if(probe){
                    String type=response.type==null?"":response.type.toLowerCase(Locale.ROOT);
                    if(status<200||status>=300||type.startsWith("text/")||type.contains("json")||type.contains("image/"))
                        throw new Issue("当前来源未提供可播放音频");
                    return response;
                }
                for(Map.Entry<String,List<String>> h:c.getHeaderFields().entrySet()){
                    if(h.getKey()!=null&&h.getValue()!=null&&!h.getValue().isEmpty()){
                        String lower=h.getKey().toLowerCase(Locale.ROOT);
                        ArrayList<String> vals=new ArrayList<>();
                        for(String v:h.getValue())if(v!=null)vals.add(v);
                        if(!vals.isEmpty())response.headers.put(lower,String.join(lower.equals("set-cookie")?"\n":", ",vals));
                    }
                }
                response.bytes=read(status>=400?c.getErrorStream():c.getInputStream(),limit);
                return response;
            }finally{c.disconnect();}
        }
        throw new Issue("重定向次数过多");
    }
    static JSONObject get(String url,String referer)throws Exception{
        return fetch(url,referer==null?null:obj("Referer",referer),null,10000,4*MB,false,false).json();
    }
    static JSONObject post(String url,JSONObject data,JSONObject headers)throws Exception{
        JSONObject copy=headers==null?new JSONObject():new JSONObject(headers.toString());
        copy.put("Content-Type","application/json; charset=utf-8");
        return fetch(url,copy,data.toString().getBytes(StandardCharsets.UTF_8),11000,4*MB,false,false).json();
    }
}
