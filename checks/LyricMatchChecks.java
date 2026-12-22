package app.splayer.mobile;

import java.util.*;

/** Offline JVM unit checks for LyricMatcher and LyricExport. */
public final class LyricMatchChecks {
    static int count;

    static void eq(Object a, Object b, String label) {
        if (!Objects.equals(a, b)) throw new AssertionError(label + ": " + a + " != " + b);
        count++;
    }

    static void ok(boolean cond, String label) {
        if (!cond) throw new AssertionError("Expected true: " + label);
        count++;
    }

    public static void main(String[] args) {
        // 1. Normalization & keyword helpers
        eq(LyricMatcher.normalize("Blue Sky (Live)!"), "blueskylive", "normalize punctuation");
        eq(LyricMatcher.buildSearchKeyword("赤と青", "ROTH BART BARON"), "赤と青 ROTH BART BARON", "keyword");
        eq(LyricMatcher.getTtmlSearchText("赤と青 ROTH BART BARON", "赤と青", "ROTH BART BARON"), "赤と青", "ttml default keyword strips artist");
        eq(LyricMatcher.getTtmlSearchText("custom query", "赤と青", "ROTH BART BARON"), "custom query", "ttml custom keyword preserved");

        // 2. Track identity (5s bucket matching desktop lyricMatchCache.ts)
        String id1 = LyricMatcher.buildTrackIdentity("My Song", "Artist A / Artist B", 181000);
        String id2 = LyricMatcher.buildTrackIdentity("my song!", "Artist A、Artist B", 182000);
        String id3 = LyricMatcher.buildTrackIdentity("My Song", "Artist A / Artist B", 190000);
        eq(id1, id2, "5s bucket matches across punctuation");
        ok(!id1.equals(id3), "different duration bucket differs");

        // 3. Candidate scoring & hard filters
        LyricMatcher.Candidate wrongArtist = new LyricMatcher.Candidate("wy", "1", "赤と青", "Someone Else", "Alb", 193000);
        LyricMatcher.Candidate farDuration = new LyricMatcher.Candidate("wy", "2", "赤と青", "ROTH BART BARON", "Alb", 250000);
        LyricMatcher.Candidate closeAlbum = new LyricMatcher.Candidate("wy", "3", "赤と青", "ROTH BART BARON", "赤と青", 193200);
        LyricMatcher.Candidate diffAlbum = new LyricMatcher.Candidate("wy", "4", "赤と青", "ROTH BART BARON", "Best Of", 198000);
        LyricMatcher.Candidate best = LyricMatcher.pickBestCandidate(
            Arrays.asList(wrongArtist, farDuration, diffAlbum, closeAlbum),
            "赤と青", "ROTH BART BARON", "赤と青", 193000
        );
        ok(best == closeAlbum, "picks exact name+artist+album+duration");
        ok(LyricMatcher.pickBestCandidate(Collections.singletonList(wrongArtist), "赤と青", "ROTH BART BARON", "", 193000) == null,
            "rejects wrong artist");
        ok(LyricMatcher.pickBestCandidate(Collections.singletonList(farDuration), "赤と青", "ROTH BART BARON", "", 193000) == null,
            "rejects >20s duration diff");

        // Substring confidence floor
        LyricMatcher.Candidate shortSub = new LyricMatcher.Candidate("wy", "5", "A very long unrelated track title here", "ROTH BART BARON", "", 193000);
        ok(LyricMatcher.pickBestCandidate(Collections.singletonList(shortSub), "Red", "ROTH BART BARON", "", 193000) == null,
            "rejects non-matching short title");

        // Tags & duration diff
        List<LyricMatcher.Candidate> annotated = LyricMatcher.annotate(
            Arrays.asList(wrongArtist, closeAlbum),
            "赤と青", "ROTH BART BARON", "赤と青", 193000, Collections.singleton("3")
        );
        eq(annotated.get(1).tags, Arrays.asList("name", "artist", "duration"), "all three tags");
        ok(annotated.get(1).best && annotated.get(1).autoMatched, "best and autoMatched flags");
        eq(LyricMatcher.durationDiffLabel(193200, 193000), "", "<500ms diff hidden");
        eq(LyricMatcher.durationDiffLabel(196000, 193000), "+3s", "+3s diff");
        eq(LyricMatcher.durationDiffLabel(190000, 193000), "-3s", "-3s diff");

        // 4. Version verification (same, shifted, different)
        Lrc baseLrc = Lrc.parse("[00:10.00]Hello world\n[00:15.00]Second lyric line\n[00:20.00]Third lyric line\n[00:25.00]Fourth line here");
        Lrc sameLrc = Lrc.parse("[00:10.20]Hello world!\n[00:15.10]Second lyric line\n[00:20.30]Third lyric line\n[00:25.00]Fourth line here");
        Lrc shiftedLrc = Lrc.parse("[00:13.00]Hello world\n[00:18.00]Second lyric line\n[00:23.00]Third lyric line\n[00:28.00]Fourth line here");
        Lrc farShiftLrc = Lrc.parse("[00:25.00]Hello world\n[00:30.00]Second lyric line\n[00:35.00]Third lyric line\n[00:40.00]Fourth line here");
        Lrc otherLrc = Lrc.parse("[00:10.00]Completely different\n[00:15.00]Not matching text\n[00:20.00]Random words here\n[00:25.00]Another song");
        eq(LyricMatcher.verifyVersion(baseLrc.rows, sameLrc.rows).verdict, LyricMatcher.Verdict.SAME, "same verdict");
        LyricMatcher.Verification sh = LyricMatcher.verifyVersion(baseLrc.rows, shiftedLrc.rows);
        eq(sh.verdict, LyricMatcher.Verdict.SHIFTED, "shifted verdict");
        eq(sh.shiftMs, -3000, "median shift -3000ms");
        eq(LyricMatcher.verifyVersion(baseLrc.rows, farShiftLrc.rows).verdict, LyricMatcher.Verdict.DIFFERENT, ">10s shift rejected");
        eq(LyricMatcher.verifyVersion(baseLrc.rows, otherLrc.rows).verdict, LyricMatcher.Verdict.DIFFERENT, "different text rejected");

        // 5. LyricExport round-trips & filename sanitization
        eq(LyricExport.safeFilename("A/B:C", "Song*?<1>", LyricExport.FORMAT_TTML), "A_B_C - Song___1_.ttml", "sanitize filename");
        String enhRaw = "[00:01.00]<00:01.00>Blue <00:02.00>sky<00:03.50>\n[00:01.00]蓝天\n[00:05.00]<00:05.00>Hello & <World><00:06.50>\n";
        Lrc enhParsed = Lrc.parse(enhRaw);
        ok(enhParsed.wordTimed, "enhanced input is word-timed");

        // Export to LRC with offset +500ms and without translation
        String expLrc = LyricExport.build(enhParsed.rows, enhParsed.format, enhParsed.rawText, LyricExport.FORMAT_LRC, false, false, 500);
        ok(expLrc != null && !expLrc.contains("蓝天"), "trans excluded");
        Lrc reLrc = Lrc.parse(expLrc);
        eq(reLrc.rows.size(), 2, "lrc roundtrip rows");
        eq(reLrc.rows.get(0).start, 1500, "offset +500ms applied");

        // Export to Enhanced LRC with translation and round-trip word timing
        String expEnh = LyricExport.build(enhParsed.rows, enhParsed.format, enhParsed.rawText, LyricExport.FORMAT_ENHANCED_LRC, true, false, 0);
        Lrc reEnh = Lrc.parse(expEnh);
        ok(reEnh.wordTimed && reEnh.rows.get(0).words.size() == 2, "enhanced lrc roundtrip preserves words");
        eq(reEnh.rows.get(0).translation, "蓝天", "enhanced lrc roundtrip preserves translation");

        // Export to TTML (XML escaping + word spans + roundtrip)
        String expTtml = LyricExport.build(enhParsed.rows, enhParsed.format, enhParsed.rawText, LyricExport.FORMAT_TTML, true, false, 0);
        ok(expTtml != null && expTtml.contains("&amp;") && expTtml.contains("&lt;World&gt;"), "ttml xml escaping");
        Lrc reTtml = Lrc.parse(expTtml);
        eq(reTtml.format, "TTML", "ttml format detected");
        ok(reTtml.wordTimed && reTtml.rows.size() == 2, "ttml roundtrip word-timed rows");
        eq(reTtml.rows.get(0).translation, "蓝天", "ttml roundtrip translation");

        // Verbatim TTML preservation when offset==0 and rawContent is TTML
        String rawTtml = "<tt xmlns=\"http://www.w3.org/ns/ttml\" custom=\"keep\"><body><div><p begin=\"0s\" end=\"2s\">Hi</p></div></body></tt>";
        String kept = LyricExport.build(Lrc.parse(rawTtml).rows, "TTML", rawTtml, LyricExport.FORMAT_TTML, true, true, 0);
        eq(kept, rawTtml, "verbatim TTML preserved");

        System.out.println(count + " lyric match & export checks passed.");
    }
}
