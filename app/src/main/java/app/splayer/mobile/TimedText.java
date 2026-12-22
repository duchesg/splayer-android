package app.splayer.mobile;

import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;
import javax.xml.parsers.SAXParserFactory;
import java.io.StringReader;
import java.util.*;
import java.util.regex.*;

/** Plain-text subtitle inputs. Never resolve a TTML DTD, external entity or remote resource. */
final class TimedText extends DefaultHandler {
    private static final Pattern CLOCK=Pattern.compile("(?:(\\d{1,3}):)?(\\d{1,4}):(\\d{1,2})(?:[.,](\\d{1,9}))?");
    static int ms(String raw){
        if(raw==null||raw.length()>32)return -1;
        String s=raw.trim();
        try{
            if(s.endsWith("s")){
                boolean milli=s.endsWith("ms");
                double t=Double.parseDouble(s.substring(0,s.length()-(milli?2:1)))*(milli?1:1000);
                return t>=0&&t<1000000000?(int)Math.round(t):-1;
            }
            Matcher m=CLOCK.matcher(s);
            if(!m.matches())return -1;
            int h=m.group(1)==null?0:Integer.parseInt(m.group(1));
            int f=m.group(4)==null?0:Integer.parseInt((m.group(4)+"000").substring(0,3));
            long v=3600000L*h+(60000L*Integer.parseInt(m.group(2)))+1000*Integer.parseInt(m.group(3))+f;
            return v<1000000000?(int)v:-1;
        }catch(Exception ignore){return -1;}
    }
    static Lrc ttml(String text){
        if(text.contains("<!DOCTYPE")||text.contains("<!ENTITY"))return new Lrc();
        try{
            TimedText handler=new TimedText();
            SAXParserFactory factory=SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setValidating(false);
            factory.newSAXParser().parse(new InputSource(new StringReader(text)),handler);
            handler.b.format="TTML";
            return handler.b.finish(0);
        }catch(Exception e){return new Lrc();}
    }
    @Override public InputSource resolveEntity(String publicId,String systemId)throws SAXException{
        throw new SAXException("External entities are disabled");
    }
    private final Lrc.Builder b=new Lrc.Builder();
    private final Map<String,String> translations=new HashMap<>(),romanizations=new HashMap<>();
    private final StringBuilder main=new StringBuilder(),trans=new StringBuilder(),roma=new StringBuilder(),extra=new StringBuilder();
    private final ArrayDeque<Span> stack=new ArrayDeque<>();
    private Lrc.Draft line;
    private int depth,subDepth,romanDepth;
    private String key="",ref="";
    private static final class Span {
        final int start,end,from,kind,depth;
        boolean child;
        Span(int a,int z,int f,int k,int d){start=a;end=z;from=f;kind=k;depth=d;}
    }
    private static String get(Attributes at,String name){
        for(int i=0;i<at.getLength();i++)if(name.equals(at.getLocalName(i)))return at.getValue(i);
        return "";
    }
    private int kind(){return stack.isEmpty()?0:stack.peek().kind;}
    private static int end(Attributes at,int start){
        int e=ms(get(at,"end")),d=ms(get(at,"dur"));
        return e>start?e:start>=0&&d>0?start+d:-1;
    }
    @Override public void startElement(String uri,String name,String q,Attributes a)throws SAXException{
        if(++depth>72)throw new SAXException("TTML depth");
        if(name.equals("romanizations")||name.equals("romanization"))romanDepth=depth;
        if(name.equals("text")&&!get(a,"for").isEmpty()){
            ref=get(a,"for");extra.setLength(0);subDepth=depth;
        }
        if(name.equals("p")&&line==null&&subDepth==0){
            int start=ms(get(a,"begin"));
            line=new Lrc.Draft(start,end(a,start),"");key=get(a,"key");
            if(key.isEmpty())key=get(a,"id");
            main.setLength(0);trans.setLength(0);roma.setLength(0);stack.clear();
        }else if(line!=null&&name.equals("span")){
            String role=get(a,"role").toLowerCase(Locale.ROOT);
            int k=kind();
            if(role.contains("translat"))k=1;
            if(role.contains("roman")||role.contains("translit"))k=2;
            int start=ms(get(a,"begin"));
            if(start>=0&&k==0){
                if(line.start<0)line.start=start;
                if(!stack.isEmpty())stack.peek().child=true;
            }
            stack.push(new Span(start,end(a,start),main.length(),k,depth));
        }else if(line!=null&&name.equals("br"))main.append(' ');
    }
    @Override public void characters(char[] s,int off,int n){
        if(subDepth>0){extra.append(s,off,n);return;}
        if(line==null)return;
        String part=new String(s,off,n);
        if(part.trim().isEmpty()&&(part.contains("\n")||part.contains("\r")))return;
        (kind()==1?trans:kind()==2?roma:main).append(part);
    }
    @Override public void endElement(String uri,String name,String q){
        if(depth==subDepth){
            (romanDepth>0?romanizations:translations).put(ref,extra.toString().trim());subDepth=0;
        }
        if(depth==romanDepth)romanDepth=0;
        if(name.equals("span")&&!stack.isEmpty()&&stack.peek().depth==depth){
            Span span=stack.pop();
            if(!span.child&&span.kind==0&&span.start>=0&&main.length()>span.from){
                line.words.add(new Lrc.Word(span.from,main.length(),span.start,span.end));
            }
        }
        if(name.equals("p")&&line!=null){
            line.text=main.toString();
            if(line.start>=0){
                line.sub(trans.length()>0?trans.toString():translations.getOrDefault(key,""),false);
                line.sub(roma.length()>0?roma.toString():romanizations.getOrDefault(key,""),true);
                b.add(line);
            }
            line=null;stack.clear();
        }
        depth--;
    }

    static Lrc srt(String text){
        Lrc.Builder b=new Lrc.Builder();b.format="SRT";
        for(String block:text.replace("\r","").split("\\n[ \\t]*\\n")){
            String[] lines=block.trim().split("\\n");
            int idx=lines.length>0&&lines[0].contains("-->")?0:1;
            if(lines.length<=idx+1)continue;
            String[] clocks=lines[idx].split("\\s*-->\\s*",2);
            if(clocks.length!=2)continue;
            int t=ms(clocks[0]),end=ms(clocks[1].split(" ",2)[0]);
            if(t<0||end<=t)continue;
            Lrc.Draft d=new Lrc.Draft(t,end,plain(lines[idx+1]));
            for(int j=idx+2;j<lines.length;j++)d.sub(plain(lines[j]),false);
            b.add(d);
        }
        return b.finish(0);
    }
    private static String plain(String s){return s.replaceAll("<[^>]{1,120}>","").trim();}
    private static final Pattern EFFECT=Pattern.compile("\\{[^}]{0,300}\\}");
    private static final Pattern KARAOKE=Pattern.compile("\\\\[kK][fo]?(\\d{1,6})");
    static Lrc ass(String text){
        Lrc.Builder b=new Lrc.Builder();b.format="ASS";
        for(String line:text.split("[\\r\\n]+")){
            if(!line.startsWith("Dialogue:"))continue;
            String[] fields=line.split(",",10);
            if(fields.length<10)continue;
            int t=ms(fields[1]),end=ms(fields[2]);
            if(t<0||end<=t)continue;
            String[] parts=fields[9].split("\\\\[nN]",2);
            Matcher m=EFFECT.matcher(parts[0]);int pos=0,cursor=t,dur=0;
            StringBuilder body=new StringBuilder();Lrc.Draft d=new Lrc.Draft(t,end,"");
            do{
                boolean tag=m.find();
                int x=tag?m.start():parts[0].length();
                if(x>pos){
                    int from=body.length();body.append(parts[0],pos,x);
                    if(dur>0)d.words.add(new Lrc.Word(from,body.length(),cursor,cursor+dur));
                    cursor+=dur;dur=0;
                }
                if(!tag)break;
                Matcher k=KARAOKE.matcher(m.group());
                if(k.find())dur=Math.min(end-cursor,Integer.parseInt(k.group(1))*10);
                pos=m.end();
            }while(pos<parts[0].length());
            d.text=body.toString();
            if(parts.length>1)d.sub(EFFECT.matcher(parts[1]).replaceAll(""),false);
            b.add(d);
        }
        return b.finish(0);
    }
}
