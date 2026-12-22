// Single-file CUE model adapted from SPlayer-Next electron/main/services/cue.ts (AGPL-3.0).
package app.splayer.mobile;

import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;

final class CueSheet {
    private static final Pattern COMMAND=Pattern.compile("^\\s*(\\w+)\\s+(.+?)\\s*$");
    private static final Pattern INDEX=Pattern.compile("01\\s+(\\d{1,4}):(\\d\\d):(\\d\\d)");
    private static final Pattern TRACK=Pattern.compile("(\\d{1,3})\\s+AUDIO",Pattern.CASE_INSENSITIVE);
    String file="",title="",performer="";
    static final class Part {
        int number,start=-1;
        String title="",performer="";
    }
    final List<Part> parts=new ArrayList<>();
    static String value(String raw){
        if(raw.startsWith("\"") && raw.lastIndexOf('"')>0)return raw.substring(1,raw.lastIndexOf('"')).trim();
        return raw;
    }
    static CueSheet parse(byte[] bytes) {
        String s=new String(bytes,StandardCharsets.UTF_8);
        if(bytes.length>1&&((bytes[0]==-1&&bytes[1]==-2)||(bytes[0]==-2&&bytes[1]==-1)))
            s=new String(bytes,StandardCharsets.UTF_16);
        else if(s.indexOf('\uFFFD')!=-1) s=new String(bytes,Charset.forName("GB18030"));
        CueSheet cue=new CueSheet();
        Part current=null;
        Set<Integer> used=new HashSet<>();
        for(String line:s.replace("\uFEFF","").split("\\r?\\n")){
            Matcher c=COMMAND.matcher(line);if(!c.matches())continue;
            String raw=c.group(2);
            switch(c.group(1).toUpperCase(Locale.ROOT)){
                case "FILE":
                    if(!cue.file.isEmpty())return null;
                    cue.file=value(raw).replaceFirst("(?i)\\s+(WAVE|MP3|AIFF|BINARY)$","");
                    if(cue.file.contains("/")||cue.file.contains("\\")||cue.file.isEmpty())return null;
                    break;
                case "TRACK":
                    Matcher t=TRACK.matcher(raw);
                    if(!t.matches()||cue.file.isEmpty())return null;
                    current=new Part();
                    current.number=Integer.parseInt(t.group(1));
                    if(current.number==0||!used.add(current.number))return null;
                    cue.parts.add(current);break;
                case "TITLE":
                    if(current==null)cue.title=value(raw);else current.title=value(raw);
                    break;
                case "PERFORMER":
                    if(current==null)cue.performer=value(raw);else current.performer=value(raw);
                    break;
                case "INDEX":
                    Matcher m=INDEX.matcher(raw);
                    if(current==null||!m.matches())break;
                    int min=Integer.parseInt(m.group(1)),sec=Integer.parseInt(m.group(2)),frame=Integer.parseInt(m.group(3));
                    if(sec>=60||frame>=75)return null;
                    current.start=(min*60+sec)*1000+Math.round(frame*1000f/75f);break;
            }
        }
        int last=-1;
        for(Part part:cue.parts){
            if(part.start<=last)return null;
            last=part.start;
        }
        return cue.parts.isEmpty()?null:cue;
    }
    List<Song> split(Song container) {
        if(container.duration<=parts.get(parts.size()-1).start)return Collections.singletonList(container);
        List<Song> tracks=new ArrayList<>();
        for(int i=0;i<parts.size();i++){
            Part p=parts.get(i);
            int end=i+1<parts.size()?parts.get(i+1).start:container.duration;
            String author=p.performer.isEmpty()?(performer.isEmpty()?container.artist:performer):p.performer;
            Song song=new Song("cue:"+container.id+"#track="+p.number,container.uri,
                p.title.isEmpty()?container.title+" #"+p.number:p.title,author,
                title.isEmpty()?container.album:title,end-p.start,container.art,container.lyric);
            song.cueStartMs=p.start;
            song.trackNo=p.number;
            song.discNo=container.discNo;
            song.albumArtist=performer.isEmpty()?container.albumArtist:performer;
            tracks.add(song);
        }
        return tracks;
    }
}
