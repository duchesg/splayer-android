// SPDX-License-Identifier: AGPL-3.0-only
package app.splayer.mobile;

import java.io.*;
import java.nio.charset.*;

// Read timestamped LRC carried by an ID3v2.3/v2.4 USLT frame. Skip images
// without allocating space for them. A malformed tag must not block playback.
final class EmbeddedLyrics {
    private static final int MAX_TAG = 16 * 1024 * 1024;
    private static final int MAX_LYRICS = 1024 * 1024;
    private static int size(byte[] data,int pos,boolean syncSafe) {
        long v=0;
        for(int i=0;i<4;i++){
            int n=data[pos+i]&255;
            if(syncSafe&&n>127)return -1;
            v=(v<<(syncSafe?7:8))|n;
        }
        return v>MAX_TAG?-1:(int)v;
    }
    private static void skip(DataInputStream in,int count)throws IOException {
        while(count>0){
            int n=in.skipBytes(count);
            if(n<=0){in.readByte();n=1;}
            count-=n;
        }
    }
    static final class UnsyncStream extends InputStream {
        private final InputStream in;
        private int remaining;
        private boolean lastFF;
        UnsyncStream(InputStream source,int rawLimit){in=source;remaining=rawLimit;}
        public int read()throws IOException{
            while(remaining>0){
                int b=in.read();
                if(b<0){remaining=0;return -1;}
                remaining--;
                if(lastFF&&b==0){lastFF=false;continue;}
                lastFF=(b==0xff);
                return b;
            }
            return -1;
        }
    }
    static Lrc read(InputStream raw)throws IOException {
        if(raw==null)return null;
        try(InputStream base=new BufferedInputStream(raw,8192)){
            byte[] h=new byte[10];
            DataInputStream headerIn=new DataInputStream(base);
            headerIn.readFully(h);
            final int version=h[3],flags=h[5]&255;
            if(h[0]!='I'||h[1]!='D'||h[2]!='3'||(version!=3&&version!=4))return null;
            int left=size(h,6,true);
            if(left<10)return null;
            boolean globalUnsync=(flags&128)!=0&&version==3;
            DataInputStream in=globalUnsync?new DataInputStream(new UnsyncStream(base,left)):headerIn;
            if((flags&64)!=0){
                in.readFully(h,0,4);
                int n=size(h,0,version==4);
                if(version==4)n-=4;
                if(n<0||n>left-4)return null;
                skip(in,n);left-=4+n;
            }
            for(int index=0;index<2048&&left>=10;index++){
                in.readFully(h);left-=10;
                int n=size(h,4,version==4);
                if(h[0]==0||n<0||n>left)break;
                left-=n;
                boolean uslt=h[0]=='U'&&h[1]=='S'&&h[2]=='L'&&h[3]=='T';
                if(!uslt||n<6||n>MAX_LYRICS||(h[9]&(version==4?0x4c:0xe0))!=0){
                    skip(in,n);continue;
                }
                byte[] payload=new byte[n];in.readFully(payload);
                if(version==4&&((flags&128)!=0||(h[9]&2)!=0)){
                    int written=0;
                    for(int j=0;j<n;j++){
                        payload[written++]=payload[j];
                        if((payload[j]&255)==255&&j+1<n&&payload[j+1]==0)j++;
                    }
                    n=written;
                }
                Lrc result=decode(payload,version==4&&(h[9]&1)!=0?4:0,n);
                if(result!=null&&!result.lines.isEmpty())return result;
            }
        }catch(EOFException truncated){return null;}
        return null;
    }
    private static Lrc decode(byte[] data,int start,int end){
        if(start+5>end)return null;
        int encoding=data[start]&255;
        if(encoding>3)return null;
        int unit=encoding==1||encoding==2?2:1;
        int desc=start+4,pos=desc;
        while(pos+unit<=end){
            if(data[pos]==0&&(unit==1||data[pos+1]==0))break;
            pos+=unit;
        }
        pos+=unit;
        if(pos>=end)return null;
        Charset cs=encoding==0?StandardCharsets.ISO_8859_1:encoding==3?StandardCharsets.UTF_8:StandardCharsets.UTF_16BE;
        if(encoding==1){
            boolean little=data[desc]==-1&&data[desc+1]==-2;
            if(pos+1<end){
                if(data[pos]==-1&&data[pos+1]==-2)little=true;
                if(data[pos]==-2&&data[pos+1]==-1)little=false;
            }
            cs=little?StandardCharsets.UTF_16LE:StandardCharsets.UTF_16BE;
        }
        String text=new String(data,pos,end-pos,cs).replace("\u0000","").replace("\uFEFF","");
        return Lrc.parse(text);
    }
}
