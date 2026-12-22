package app.splayer.mobile;
import java.io.*;
import java.nio.charset.*;
import java.util.*;

public class LocalChecks {
    static int pass;
    static void eq(Object a,Object b){
        if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);
        pass++;
    }
    public static void main(String[] args)throws Exception {
        Loop loop=new Loop();
        loop.setB(2500);eq(loop.enabled,false);
        loop.setA(1700);eq(loop.due(2499),false);eq(loop.due(2500),true);eq(loop.due(2900),true);
        loop.setA(3000);eq(loop.enabled,false);
        loop.clear();eq(loop.a,-1);eq(loop.b,-1);eq(loop.enabled,false);
        eq(Loop.cue(0,3),0);eq(Loop.cue(999,10),0);eq(Loop.cue(80042,3),77042);
        eq(Loop.cue(80042,-2),80042);eq(Loop.cue(14000,50),4000);
        eq(Loop.time(-1),"00:00");eq(Loop.time(300000),"05:00");eq(Loop.time(59999),"00:59");
        eq(Loop.time(6000322),"100:00");
        Lrc l=Lrc.parse("[ar:S]\n[00:20.04][00:15.00]A\n[00:02.1]B\n[00:02.100]译文\n[00:11.090]C\n[offset:100]");
        eq(l.times,Arrays.asList(2000,10990,14900,19940));eq(l.lines.get(0),"B\n译文");
        eq(l.at(0),-1);eq(l.at(2000),0);eq(l.at(10989),0);eq(l.at(14900),2);eq(l.at(40000),3);
        eq(Lrc.parse("").at(0),-1);
        eq(Lrc.parse("[00:00]ALPHA\n[00:02.03]BETA").lines.get(1),"BETA");
        eq(Lrc.parse("[00:00.002]Hi\n[offset:10]").times.get(0),0);
        for(String enc:new String[]{"UTF-8","UTF-16","GB18030"}){
            Lrc test=Lrc.read(new ByteArrayInputStream("[00:01.333]风从山谷来".getBytes(Charset.forName(enc))));
            eq(test.lines.get(0),"风从山谷来");eq(test.times.get(0),1333);
        }
        String longLine=String.join("",Collections.nCopies(600,"a"));
        Lrc merged=Lrc.parse("[00:05.00]"+longLine+"\n[00:05.00]译文行");
        eq(merged.lines.get(0),longLine+"\n译文行");
        try { Lrc.read(new ByteArrayInputStream(new byte[1024*1024+1])); throw new AssertionError(); }
        catch(IOException expected) { pass++; }
        System.out.println(pass+" checks passed.");
    }
}
