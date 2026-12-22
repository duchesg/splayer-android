package app.splayer.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class EmbeddedChecks {
    static int n;
    static void ok(boolean b){ if(!b)throw new AssertionError("check "+n);n++; }
    static byte[] size(int x,boolean safe){
        int mask=safe?127:255,shift=safe?7:8;
        byte[] result=new byte[4];
        for(int i=3;i>=0;i--){result[i]=(byte)(x&mask);x>>=shift;}
        return result;
    }
    static byte[] make(int v,int encoding,String text)throws Exception {
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        body.write(encoding);body.write("eng".getBytes(StandardCharsets.US_ASCII));
        body.write(0);if(encoding==1)body.write(0);
        body.write(text.getBytes(encoding==1?StandardCharsets.UTF_16:StandardCharsets.UTF_8));
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(new byte[]{'I','D','3',(byte)v,0,0});
        out.write(size(10+body.size(),true));
        out.write("USLT".getBytes(StandardCharsets.US_ASCII));out.write(size(body.size(),v==4));
        out.write(0);out.write(0);out.write(body.toByteArray());
        return out.toByteArray();
    }
    static Lrc read(byte[] data)throws Exception{
        return EmbeddedLyrics.read(new ByteArrayInputStream(data));
    }
    public static void main(String[] args)throws Exception{
        for(int version:new int[]{3,4})for(int enc:new int[]{1,3}){
            StringBuilder text=new StringBuilder();
            for(int i=0;i<25;i++)text.append("[00:"+i+".20]音符\n");
            byte[] bytes=make(version,enc,text.toString());
            Lrc result=read(bytes);
            ok(result!=null&&result.lines.size()==25);
            ok(result.times.get(8)==8200&&"音符".equals(result.lines.get(8)));
            ok(read(Arrays.copyOf(bytes,bytes.length-2))==null);
            ok(read(make(version,enc,"no timestamps"))==null);
        }
        ok(read(new byte[14])==null);
        ok(read(new byte[]{'I','D','3',4,0,0,0,0,0,20,'U','S','L','T',-1,-1,-1,-1,0,0})==null);
        ByteArrayOutputStream rawBody=new ByteArrayOutputStream();
        rawBody.write(new byte[]{3,'e','n','g',0});
        rawBody.write("[00:03.50]unsync".getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream apic=new ByteArrayOutputStream();
        apic.write(new byte[]{(byte)0xff,0x00,(byte)0xe0,1,2,3});
        ByteArrayOutputStream tagPayload=new ByteArrayOutputStream();
        tagPayload.write("APIC".getBytes(StandardCharsets.US_ASCII));tagPayload.write(size(5,false));tagPayload.write(0);tagPayload.write(0);tagPayload.write(apic.toByteArray());
        tagPayload.write("USLT".getBytes(StandardCharsets.US_ASCII));tagPayload.write(size(rawBody.size(),false));tagPayload.write(0);tagPayload.write(0);tagPayload.write(rawBody.toByteArray());
        ByteArrayOutputStream unsyncTag=new ByteArrayOutputStream();
        unsyncTag.write(new byte[]{'I','D','3',3,0,(byte)0x80});unsyncTag.write(size(tagPayload.size(),true));unsyncTag.write(tagPayload.toByteArray());
        Lrc unsynced=read(unsyncTag.toByteArray());
        ok(unsynced!=null&&unsynced.lines.size()==1&&unsynced.times.get(0)==3500&&"unsync".equals(unsynced.lines.get(0)));
        System.out.println(n+" embedded checks passed.");
        if(args.length>0){
            Lrc parsed=EmbeddedLyrics.read(new FileInputStream(args[0]));
            ok(parsed!=null&&!parsed.lines.isEmpty());
            System.out.println("Timed groups: "+parsed.lines.size()+"; time at 20s: "+parsed.times.get(parsed.at(20322)));
            if(args.length>1){
                Lrc sidecar=Lrc.read(new FileInputStream(args[1]));
                System.out.println("Same timeline: "+sidecar.times.equals(parsed.times)+", same text: "+sidecar.lines.equals(parsed.lines));
            }
        }
    }
}
