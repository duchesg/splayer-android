package app.splayer.mobile;

import java.util.*;
import java.util.regex.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.text.BreakIterator;

/** Normalized absolute millisecond timestamps and UTF-16 ranges, shared by file, tag and network readers. */
public final class Lrc {
    static final int LIMIT=1024*1024, MAX_LINES=5000;
    private static final Pattern STAMP=Pattern.compile("\\[(\\d{1,4}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern INLINE=Pattern.compile("<(\\d{1,4}):(\\d{1,2})(?:[.:](\\d{1,3}))?>");
    private static final Pattern OFFSET=Pattern.compile("(?i)\\[offset:\\s*([+-]?\\d{1,9})\\s*\\]");
    private static final Pattern LINE=Pattern.compile("^\\[\\s*(\\d{1,9})\\s*,\\s*(\\d{1,9})\\s*\\](.*)$");
    private static final Pattern YRC=Pattern.compile("\\((\\d{1,9}),(\\d{1,9}),-?\\d{1,9}\\)");
    private static final Pattern KRC=Pattern.compile("<\\s*(\\d{1,9})\\s*,\\s*(\\d{1,9})\\s*,\\s*-?\\d{1,9}\\s*>");
    private static final Pattern QRC=Pattern.compile("\\(\\s*(\\d{1,9})\\s*,\\s*(\\d{1,9})\\s*\\)");
    private static final Pattern LYRIC_ATTRIBUTE=Pattern.compile("\\bLyricContent\\s*=\\s*([\"'])");
    private static final Pattern XML_ENTITY=Pattern.compile("&(amp|lt|gt|quot|apos|#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6});");
    private static final Pattern LYS=Pattern.compile("^\\[\\d{1,2}\\](.+)$");
    private static final Pattern LATIN=Pattern.compile("[\\p{IsLatin}\\p{M}\\p{P}\\p{Z}\\d]+");
    private static final Pattern ASIAN=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\p{IsHangul}]");
    private static final Pattern TT=Pattern.compile("(?i)<(?:[a-z0-9_-]+:)?tt(?:\\s|>)");

    public static final class Word {
        public final int from,to,start,end;
        Word(int from,int to,int start,int end){this.from=from;this.to=to;this.start=start;this.end=end;}
        public float progress(int ms){
            if(ms>=end)return 1f;
            return ms<=start?0f:(float)(ms-start)/(end-start);
        }
    }
    public static final class Line {
        public final int start,end;
        public final String text,translation,romanization;
        public final List<Word> words;
        Line(int start,int end,String text,String translation,String romanization,List<Word> words){
            this.start=start;this.end=end;this.text=text;this.translation=translation;
            this.romanization=romanization;this.words=Collections.unmodifiableList(words);
        }
        public List<Word> estimated(int duration){return highlightWords(duration,true);}
        /** Resolve the active line for display only. Export and source selection keep the original words. */
        public List<Word> highlightWords(int duration,boolean generate){
            int until=end>start?end:Integer.MAX_VALUE;
            if(duration>start)until=Math.min(until,duration);
            int pos=0,time=start;
            ArrayList<Word> result=new ArrayList<>();
            for(Word w:words){
                // Some providers attach a zero-length tag to every character of a line.
                if(w.end<=w.start||w.start>=until||w.from<pos)continue;
                if(generate&&pos<w.from)fill(result,pos,w.from,time,w.start);
                result.add(w);
                pos=w.to;
                time=Math.max(time,w.end);
            }
            if(generate&&pos<text.length()){
                if(until==Integer.MAX_VALUE)until=time+4500;
                fill(result,pos,text.length(),time,until);
            }
            return result;
        }
        private void fill(List<Word> result,int from,int to,int begin,int until){
            String part=text.substring(from,to);
            if(part.trim().isEmpty())return;
            // Adjacent real cues leave no time for an untimed punctuation mark.
            if(until<=begin){
                result.add(new Word(from,to,begin,begin));
                return;
            }
            // As in the desktop player, divide the available time by grapheme, not UTF-16 unit.
            BreakIterator it=BreakIterator.getCharacterInstance(Locale.ROOT);
            it.setText(part);
            ArrayList<Integer> cuts=new ArrayList<>();cuts.add(from);
            for(int x=it.next();x!=BreakIterator.DONE;x=it.next()){
                if(x<part.length()){
                    int c=part.codePointAt(x),p=part.codePointBefore(x);
                    if(c==0x200d||p==0x200d||c==0xfe0f||c>=0x1f3fb&&c<=0x1f3ff)continue;
                }
                cuts.add(from+x);
            }
            int n=cuts.size()-1;
            for(int i=0;i<n;i++){
                int a=begin+(int)Math.round((until-begin)*(double)i/n);
                int b=begin+(int)Math.round((until-begin)*(double)(i+1)/n);
                result.add(new Word(cuts.get(i),cuts.get(i+1),a,b));
            }
        }
    }
    static final class Draft {
        int start,end;
        String text,trans="",roma="";
        final List<Word> words=new ArrayList<>();
        Draft(int a,int b,String s){start=a;end=b;text=s;}
        void sub(String value,boolean roman){
            String s=value.trim();
            if(s.isEmpty()||s.equals("//")||s.equals(text)||s.equals(trans)||s.equals(roma))return;
            if(roman)roma=s;
            else if(trans.isEmpty())trans=s;
            else if(trans.length()+s.length()<2048)trans+="\n"+s;
        }
        void clean(){
            int leading=0;
            while(leading<text.length()&&text.charAt(leading)<=' ')leading++;
            text=text.trim();
            if(text.length()>4096)text="";
            if(leading==0&&words.isEmpty())return;
            int last=-1,kept=0;
            for(int i=0;i<words.size();i++){
                Word w=words.get(i);
                int from=Math.max(0,w.from-leading),to=Math.min(text.length(),w.to-leading);
                // A stray backwards timestamp should not discard the other anchors in this line.
                if(from>=to||w.start<last)continue;
                if(w.end!=w.start)last=w.start;
                words.set(kept++,new Word(from,to,w.start,w.end));
            }
            words.subList(kept,words.size()).clear();
        }
    }
    static final class Builder {
        final TreeMap<Integer,Draft> drafts=new TreeMap<>();
        final TreeSet<Integer> breaks=new TreeSet<>();
        String format="LRC";
        int volume;
        void add(Draft d){
            if(d==null||d.text==null||drafts.size()>=MAX_LINES||volume>=LIMIT)return;
            d.clean();
            if(d.text.isEmpty())return;
            volume+=d.text.length();
            Draft old=drafts.get(d.start);
            if(old==null){drafts.put(d.start,d);return;}
            if(old.words.isEmpty()&&!d.words.isEmpty()){
                drafts.put(d.start,d);
                d.sub(old.text,false);d.sub(old.trans,false);d.sub(old.roma,true);
            }else{
                boolean roman=LATIN.matcher(d.text).matches()&&ASIAN.matcher(old.text).find()&&
                    (!old.trans.isEmpty()||d.text.indexOf(' ')>=0);
                old.sub(d.text,roman);
                old.sub(d.trans,false);old.sub(d.roma,true);
            }
        }
        Lrc finish(int offset){
            Lrc out=new Lrc();
            out.format=format;
            List<Draft> all=new ArrayList<>(drafts.values());
            for(int i=0;i<all.size();i++){
                Draft d=all.get(i);
                int start=Math.max(0,d.start-offset);
                int next=i+1<all.size()?all.get(i+1).start:-1;
                int end=d.end>d.start?d.end:next;
                // An empty LRC cue ends the preceding line before a long instrumental break.
                Integer pause=breaks.higher(d.start);
                if(d.end<=d.start&&d.words.isEmpty()&&pause!=null&&(end<0||pause<end))end=pause;
                if(next>d.start&&end>next)end=next;
                List<Word> words=new ArrayList<>(d.words.size());
                for(int j=0;j<d.words.size();j++){
                    Word w=d.words.get(j);
                    int until=w.end;
                    if(until<0)until=j+1<d.words.size()?d.words.get(j+1).start:
                        (end>w.start?end:w.start+750);
                    if(end>d.start)until=Math.min(until,end);
                    int a=Math.max(start,w.start-offset), b=Math.max(start,until-offset);
                    if(b>=a&&b>0)words.add(new Word(w.from,w.to,a,b));
                }
                if(end>=0&&end-offset<=0&&i+1<all.size()&&all.get(i+1).start<=offset)continue;
                out.push(new Line(start,end<0?-1:Math.max(start,end-offset),d.text,d.trans,d.roma,words));
            }
            return out;
        }
    }
    final ArrayList<Integer> times=new ArrayList<>();
    final ArrayList<String> lines=new ArrayList<>();
    final ArrayList<Line> rows=new ArrayList<>();
    String format="LRC",source="",rawText="";
    boolean wordTimed;
    private void push(Line line){
        rows.add(line);times.add(line.start);
        lines.add(line.text+(line.translation.isEmpty()?"":"\n"+line.translation)+
            (line.romanization.isEmpty()?"":"\n"+line.romanization));
        if(!wordTimed)for(Word w:line.words)if(w.end>w.start){wordTimed=true;break;}
    }
    static Lrc read(InputStream input)throws IOException{
        if(input==null)throw new IOException();
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        try(InputStream in=input){
            byte[] buf=new byte[8192];
            for(int n;(n=in.read(buf))!=-1;){
                if(data.size()+n>LIMIT)throw new IOException("文件过大");
                data.write(buf,0,n);
            }
        }
        byte[] bytes=data.toByteArray();
        String text;
        if(bytes.length>=2&&((bytes[0]==-1&&bytes[1]==-2)||(bytes[0]==-2&&bytes[1]==-1)))
            text=new String(bytes,StandardCharsets.UTF_16);
        else try{text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();}
        catch(CharacterCodingException ex){text=new String(bytes,Charset.forName("GB18030"));}
        return parse(text);
    }
    static int stamp(Matcher m){
        String ms=m.group(3);
        return (Integer.parseInt(m.group(1))*60+Integer.parseInt(m.group(2)))*1000+
            (ms==null?0:Integer.parseInt((ms+"00").substring(0,3)));
    }
    /** Prefix timing. Consecutive delimiters encode a silent gap rather than a stretched word. */
    private static Draft prefix(String text,Pattern tags,int start,int end,int delta){
        Matcher m=tags.matcher(text);
        StringBuilder body=new StringBuilder();
        Draft d=new Draft(start,end,"");
        int pos=0,prev=start,until=-1;
        while(m.find()){
            int t=(tags==INLINE?stamp(m):Integer.parseInt(m.group(1)))+delta;
            if(m.start()>pos){
                int from=body.length();body.append(text,pos,m.start());
                d.words.add(new Word(from,body.length(),prev,until<0?t:until));
            }
            prev=t;
            until=tags==INLINE?-1:t+Integer.parseInt(m.group(2));
            pos=m.end();
        }
        if(pos<text.length()){
            int from=body.length();body.append(text,pos,text.length());
            // A lone duplicate of the line timestamp supplies no word boundaries.
            if(pos>0&&!(tags==INLINE&&from==0&&prev==start))d.words.add(new Word(from,body.length(),prev,until));
        }else if(tags==INLINE&&prev>start)d.end=prev;
        d.text=body.toString();
        return d;
    }
    private static Draft suffix(String text,int start,int end){
        Matcher m=QRC.matcher(text);
        StringBuilder body=new StringBuilder();
        Draft d=new Draft(start,end,"");
        int pos=0;
        while(m.find()){
            int t=Integer.parseInt(m.group(1)),until=t+Integer.parseInt(m.group(2));
            if(start<0){d.start=t;start=t;}
            if(end<0)d.end=until;
            int from=body.length();body.append(text,pos,m.start());
            if(body.length()>from)d.words.add(new Word(from,body.length(),t,until));
            pos=m.end();
        }
        if(pos==0)return null;
        d.text=body.append(text.substring(pos)).toString();
        return d;
    }
    // Extract just the plain lyric attribute. Preserve literal line breaks and expand entities once.
    private static String lyricAttribute(String text){
        Matcher attr=LYRIC_ATTRIBUTE.matcher(text);
        if(!attr.find())return text;
        int start=attr.end(),end=text.indexOf(attr.group(1),start);
        if(end<0)return "";
        String value=text.substring(start,end);
        Matcher m=XML_ENTITY.matcher(value);
        StringBuilder out=new StringBuilder(value.length());
        int pos=0;
        while(m.find()){
            out.append(value,pos,m.start());
            String name=m.group(1);
            switch(name){
                case "amp":out.append('&');break;
                case "lt":out.append('<');break;
                case "gt":out.append('>');break;
                case "quot":out.append('"');break;
                case "apos":out.append('\'');break;
                default:
                    boolean hex=name.charAt(1)=='x'||name.charAt(1)=='X';
                    int cp=Integer.parseInt(name.substring(hex?2:1),hex?16:10);
                    if(Character.isValidCodePoint(cp)&&(cp<0xd800||cp>0xdfff)&&cp!=0)out.appendCodePoint(cp);
                    else out.append(m.group());
            }
            pos=m.end();
        }
        return out.append(value,pos,value.length()).toString();
    }
    static Lrc parse(String raw){
        if(raw==null||raw.isEmpty()||raw.length()>LIMIT)return new Lrc();
        String text=raw.replace("\uFEFF","").replace("\u0000","");
        if(TT.matcher(text).find()){
            Lrc ttml=TimedText.ttml(text);
            ttml.rawText=text;
            return ttml;
        }
        if(text.contains("Dialogue:")&&text.contains("[Events]"))return TimedText.ass(text);
        if(text.contains(" --> ")&&text.matches("(?s)^\\s*(?:[0-9]+\\s+)?[0-9]{1,3}:[0-9]{2}:[0-9]{2}[.,][0-9]+\\s+-->.*"))return TimedText.srt(text);
        Builder b=new Builder();
        if(text.contains("LyricContent")&&(text.trim().startsWith("<")||text.trim().startsWith("LyricContent")))
            text=lyricAttribute(text);
        Matcher off=OFFSET.matcher(text);
        int offset=off.find()?Integer.parseInt(off.group(1)):0;
        for(String value:text.split("[\\r\\n\\u2028\\u2029]+")){
            String line=value.trim();
            if(line.isEmpty()||line.length()>65536||line.startsWith("{"))continue;
            if(b.drafts.size()>=MAX_LINES||b.volume>=LIMIT)break;
            Matcher m=LINE.matcher(line);
            if(m.matches()){
                int t=Integer.parseInt(m.group(1)),end=t+Integer.parseInt(m.group(2));
                String body=m.group(3);
                if(YRC.matcher(body).find()){
                    b.format="YRC";b.add(prefix(body,YRC,t,end,0));
                }else if(KRC.matcher(body).find()){
                    b.format="KRC";b.add(prefix(body,KRC,t,end,t));
                }else if(QRC.matcher(body).find()){
                    b.format="QRC";b.add(suffix(body,t,end));
                }else b.add(new Draft(t,end,body));
                continue;
            }
            Matcher lys=LYS.matcher(line);
            if(lys.matches()&&QRC.matcher(lys.group(1)).find()){
                b.format="LYS";b.add(suffix(lys.group(1),-1,-1));continue;
            }
            Matcher stamp=STAMP.matcher(line);
            List<Integer> starts=new ArrayList<>();
            int last=0;
            while(stamp.find()&&starts.size()<64){
                starts.add(stamp(stamp));last=stamp.end();
            }
            if(starts.isEmpty())continue;
            String body=line.substring(last);
            if(body.isEmpty()){
                for(int t:starts)if(b.breaks.size()<MAX_LINES)b.breaks.add(t);
                continue;
            }
            boolean inline=INLINE.matcher(body).find();
            if(inline)b.format="增强 LRC";
            for(int t:starts)b.add(inline?prefix(body,INLINE,t,-1,t-starts.get(0)):new Draft(t,-1,body));
        }
        Lrc built=b.finish(offset);
        built.rawText=text;
        return built;
    }
    int at(int ms){
        int i=Collections.binarySearch(times,ms);
        return i>=0?i:-i-2;
    }
    /** Paired translations never become extra lines of the primary timeline. */
    Lrc pair(String translation,String romanization){
        if(rows.isEmpty())return this;
        String[] tr=new String[rows.size()],ro=new String[rows.size()];
        align(translation,tr);align(romanization,ro);
        Lrc out=new Lrc();out.format=format;out.source=source;out.rawText=rawText;
        for(int i=0;i<rows.size();i++){
            Line r=rows.get(i);
            String a=tr[i]==null||r.text.equals(tr[i])?r.translation:tr[i];
            String b=ro[i]==null||r.text.equals(ro[i])?r.romanization:ro[i];
            out.push(new Line(r.start,r.end,r.text,a,b.equals(a)?"":b,r.words));
        }
        return out;
    }
    private void align(String text,String[] result){
        if(text==null||text.trim().isEmpty())return;
        Lrc sub=parse(text);
        int[] distance=new int[result.length];Arrays.fill(distance,801);
        for(Line p:sub.rows){
            int i=at(p.start);
            if(i<0||i+1<times.size()&&times.get(i+1)-p.start<p.start-times.get(i))i++;
            if(p.text.equals("//"))continue;
            int diff=Math.abs(times.get(i)-p.start);
            if(diff<distance[i]){distance[i]=diff;result[i]=p.text;}
        }
    }
    Lrc clip(int start,int duration){
        if(start<0||duration<=0)return this;
        Lrc out=new Lrc();out.format=format;out.source=source;out.rawText="";
        for(Line r:rows){
            if(r.start<start||r.start-start>=duration)continue;
            List<Word> words=new ArrayList<>();
            for(Word w:r.words)words.add(new Word(w.from,w.to,Math.max(0,Math.min(duration,w.start-start)),
                    Math.max(0,Math.min(duration,w.end-start))));
            out.push(new Line(r.start-start,r.end<0?-1:Math.min(duration,r.end-start),r.text,r.translation,r.romanization,words));
        }
        return out;
    }
}
