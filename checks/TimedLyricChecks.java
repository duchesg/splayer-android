package app.splayer.mobile;
import java.util.*;
import java.io.*;

public class TimedLyricChecks {
    private static int count;
    static void eq(Object a,Object b){
        if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);
        count++;
    }
    static void word(Lrc.Line r,int n,String text,int t,int until){
        Lrc.Word w=r.words.get(n);
        eq(r.text.substring(w.from,w.to),text);eq(w.start,t);eq(w.end,until);
    }
    static void sweepChecks(){
        // A single song may mix timed, plain and placeholder lines. Generation is per line.
        Lrc l=Lrc.parse("[0,1000](0,250,0)风(500,350,0)吹\n[00:01]月光\n"+
                "[3000,2000](3000,0,0)夜(3000,0,0)色\n[00:05]尾声");
        Lrc.Line real=l.rows.get(0),plain=l.rows.get(1),zero=l.rows.get(2),last=l.rows.get(3);
        eq(real.highlightWords(7000,true),real.words);
        eq(real.highlightWords(7000,false),real.words);
        eq(plain.highlightWords(7000,false).isEmpty(),true);
        eq(plain.estimated(7000).get(0).progress(1500),0.5f);
        eq(plain.estimated(7000).get(1).progress(2500),0.5f);
        eq(zero.words.size(),2);eq(zero.highlightWords(7000,false).isEmpty(),true);
        eq(zero.estimated(7000).get(0).end,4000);eq(zero.estimated(7000).get(1).end,5000);
        eq(zero.words.get(0).end,3000);eq(plain.words.isEmpty(),true);
        eq(last.estimated(7000).get(1).end,7000);eq(last.estimated(0).get(1).end,9500);
        eq(plain.estimated(2200).get(1).end,2200);

        // Preserve genuine anchors while estimating only the missing prefix, middle and suffix.
        l=Lrc.parse("<tt><p begin=\"1s\" end=\"6s\">一<span begin=\"2s\" end=\"3s\">二</span>"+
                "三<span begin=\"4s\" end=\"5s\">四</span>五</p></tt>");
        Lrc.Line partial=l.rows.get(0);
        List<Lrc.Word> filled=partial.estimated(9000);
        eq(filled.size(),5);eq(filled.get(1),partial.words.get(0));eq(filled.get(3),partial.words.get(1));
        for(int i=0;i<5;i++){
            Lrc.Word w=filled.get(i);
            eq(w.from,i);eq(w.to,i+1);eq(w.start,1000+i*1000);eq(w.end,2000+i*1000);
        }
        eq(partial.highlightWords(9000,false),partial.words);
        eq(partial.words.size(),2);
        // A placeholder timestamp can go backwards without invalidating the neighbouring anchors.
        partial=Lrc.parse("[5000,2000](5000,300,0)风(0,0,0)吹(6000,700,0)过").rows.get(0);
        filled=partial.estimated(9000);
        eq(filled.size(),3);eq(filled.get(0).end,5300);eq(filled.get(1).start,5300);
        eq(filled.get(1).end,6000);eq(filled.get(2).end,6700);
        l=Lrc.parse("[offset:200]\n[00:01]<00:01>山河\n[00:03]\n[00:15]归来\n[00:18]");
        eq(l.rows.size(),2);eq(l.wordTimed,false);eq(l.rows.get(0).end,2800);
        eq(l.rows.get(0).estimated(30000).get(1).start,1800);
        eq(l.rows.get(1).estimated(30000).get(1).end,17800);
    }
    public static void main(String[] args)throws Exception{
        sweepChecks();
        Lrc l=Lrc.parse("[offset:100]\n[00:01.00]<00:01.00>风<00:01.40><00:01.70>吹<00:02.00>\n[00:01.00]译文\n[00:01.00]feng chui\n[00:02.10]下句");
        eq(Lrc.parse("[00:00]Moon\n[00:00]//").rows.get(0).translation,"");
        eq(Lrc.parse("[00:00]Moon").pair("[00:00]//","").rows.get(0).translation,"");
        Lrc.Line r=l.rows.get(0);
        eq(l.format,"增强 LRC");eq(l.wordTimed,true);eq(r.text,"风吹");eq(r.translation,"译文");eq(r.romanization,"feng chui");
        word(r,0,"风",900,1300);word(r,1,"吹",1600,1900);
        eq(r.words.get(0).progress(1100),0.5f);eq(r.words.get(1).progress(1400),0f);eq(r.words.get(0).progress(1400),1f);
        eq(r.estimated(3000),r.words);
        l=Lrc.parse("[00:01.50]one <00:02.10>two\n[00:03.00]end");
        word(l.rows.get(0),0,"one ",1500,2100);word(l.rows.get(0),1,"two",2100,3000);
        l=Lrc.parse("[5000,2000](5000,450,0)风(6000,300,0)吹\n[7123,111](7123,111,0)Z");
        eq(l.format,"YRC");word(l.rows.get(0),1,"吹",6000,6300);
        Lrc crop=l.clip(5000,2000);
        eq(crop.rows.size(),1);eq(crop.times.get(0),0);word(crop.rows.get(0),1,"吹",1000,1300);
        l=l.pair("[00:05.01]Wind\n[00:05.03]later\n[00:20.00]unmatched","[00:05.00]feng");
        eq(l.rows.size(),2);eq(l.rows.get(0).translation,"Wind");eq(l.rows.get(0).romanization,"feng");
        eq(l.rows.get(1).translation,"");
        l=Lrc.parse("[5000,2200]<0,420,0>青<700,610,0>草");
        eq(l.format,"KRC");word(l.rows.get(0),1,"草",5700,6310);
        l=Lrc.parse("[5000,2200]青(5000,420)草(5700,610)");
        eq(l.format,"QRC");word(l.rows.get(0),1,"草",5700,6310);
        // Plain text only. Exercise the same stream and string paths as SAF and online previews.
        String krc="[offset:100]\r\n[ 5000, 2000 ]<0, 400, -1>风< 800, 1500,0 >🌙\u2028[6400,300]<0,300,0>夜";
        l=Lrc.read(new ByteArrayInputStream(krc.getBytes("UTF-16")));
        eq(l.format,"KRC");eq(l.rows.size(),2);eq(l.rows.get(0).text,"风🌙");
        word(l.rows.get(0),0,"风",4900,5300);word(l.rows.get(0),1,"🌙",5700,6300);
        word(l.rows.get(1),0,"夜",6300,6600);
        String qrc="<QrcInfos><Lyric_1 LyricContent = '[offset:200]&#xD;&#10;[1000,900]&lt;&amp;&gt;(1000, 200)&#x1F319;(1300,300)&#13;&#10;[2000,900]&apos;&quot;&amp;lt;(2000,700)'/></QrcInfos>";
        l=Lrc.read(new ByteArrayInputStream(qrc.getBytes("UTF-8")));
        eq(l.format,"QRC");eq(l.rows.size(),2);eq(l.rows.get(0).text,"<&>🌙");
        word(l.rows.get(0),0,"<&>",800,1000);word(l.rows.get(0),1,"🌙",1100,1400);
        word(l.rows.get(1),0,"'\"&lt;",1800,2500);
        eq(Lrc.parse(l.rawText).rows.get(1).text,l.rows.get(1).text);
        eq(Lrc.parse("<Lyric_1 LyricContent=\"[0,800]X(0,800)\n[800,800]Y(800,800)\"/>").rows.size(),2);
        eq(Lrc.parse("<Lyric_1 LyricContent=\"[0,800]X(0,800)").rows.size(),0);
        eq(Lrc.parse("[00:01]LyricContent=\"a\"").rows.get(0).text,"LyricContent=\"a\"");
        eq(Lrc.parse("[700,500]<50,350,0>树").pair("[00:00.70]Tree","").rows.get(0).translation,"Tree");
        l=Lrc.parse("[0]青(5000,420)草(5700,610)");
        eq(l.format,"LYS");eq(l.times.get(0),5000);word(l.rows.get(0),0,"青",5000,5420);
        l=Lrc.parse("<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"><body><div>"+
            "<p begin=\"00:00:02.000\" end=\"00:05.50\"><span begin=\"2s\" dur=\"300ms\">风</span>"+
            "<span begin=\"00:02.400\" end=\"3s\">吹</span><span ttm:role=\"x-translation\">Wind</span>"+
            "<span ttm:role=\"x-roman\">feng chui</span></p></div></body></tt>");
        eq(l.format,"TTML");eq(l.rows.size(),1);r=l.rows.get(0);eq(r.text,"风吹");eq(r.end,5500);
        word(r,0,"风",2000,2300);word(r,1,"吹",2400,3000);eq(r.translation,"Wind");eq(r.romanization,"feng chui");
        eq(Lrc.parse("<!DOCTYPE tt><tt><p begin=\"1s\">untrusted</p></tt>").rows.size(),0);
        l=Lrc.parse("1\n00:00:01,500 --> 00:00:02,100\n<i>风</i>\nWind\n");
        eq(l.format,"SRT");eq(l.rows.get(0).translation,"Wind");eq(l.rows.get(0).start,1500);
        l=Lrc.parse("[Events]\nDialogue: 0,0:00:02.00,0:00:04.00,Default,,0,0,0,,{\\k50}风{\\kf80}吹\\NWind");
        eq(l.format,"ASS");word(l.rows.get(0),1,"吹",2500,3300);eq(l.rows.get(0).translation,"Wind");
        l=Lrc.parse("[00:01]e\u0301👩‍🎤月\n[00:04]x");r=l.rows.get(0);
        eq(r.words.isEmpty(),true);eq(l.wordTimed,false);eq(r.estimated(0).size(),3);eq(r.estimated(0).get(1).start,2000);
        eq(r.estimated(0).get(2).end,4000);eq(r.words.isEmpty(),true);
        eq(Lrc.parse("[00:00.000]<00:00.000>简<00:01.000>短<00:02.000>").rows.get(0).words.size(),2);
        System.out.println(count+" timed lyric checks passed.");
        if(args.length>0){
            Lrc file=EmbeddedLyrics.read(new FileInputStream(args[0]));
            if(file==null||!file.wordTimed)throw new AssertionError("No timed lyrics");
            int words=0,paired=0,roma=0;
            for(Lrc.Line row:file.rows){
                words+=row.words.size();
                if(!row.translation.isEmpty())paired++;
                if(!row.romanization.isEmpty())roma++;
                for(Lrc.Word w:row.words)if(w.from<0||w.to>row.text.length()||w.end<w.start||w.start<row.start)throw new AssertionError();
                System.out.print(row.start+"/"+row.end+"="+row.words.size()+" ");
            }
            System.out.println("\n"+file.format+" rows="+file.rows.size()+" words="+words+" translations="+paired+" romanizations="+roma);
        }
    }
}
