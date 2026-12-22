package app.splayer.mobile;

public final class Alpha11Checks {
    private static int count;
    private static void check(String actual, String expected) {
        if (!expected.equals(actual)) throw new AssertionError(actual + " != " + expected);
        count++;
    }
    public static void main(String[] args) {
        check(CjkConvert.convert("审", CjkConvert.MODE_S2T), "審");
        check(CjkConvert.convert("審", CjkConvert.MODE_T2S), "审");
        check(ReleaseNotes.plain("## [1.2.2](https://example.org/release)\n- **播放器** [#7](https://example.org/pr/7)"),
                "1.2.2\n• 播放器 #7");
        check(ReleaseNotes.plain("[甲](https://a/b_(c))、[乙](c)"), "甲、乙");
        check(ReleaseNotes.plain("![封面](https://x/a.jpg) [原样]"), "封面 [原样]");
        check(ReleaseNotes.plain("[broken](url\n[ok](u)"), "[broken](url\nok");
        check(ReleaseNotes.plain("调整 \u0060offset\u0060 和 [a](https://x/"+"b".repeat(2100)+")"), "调整 offset 和 a");
        check(ReleaseNotes.plain("a".repeat(1798)+"🎵xyz"), "a".repeat(1798)+"…");
        check(ReleaseNotes.plain(""), "");
        check(LyricExport.mimeType(LyricExport.FORMAT_LRC), "text/x-lrc");
        check(LyricExport.mimeType(LyricExport.FORMAT_ENHANCED_LRC), "text/x-lrc");
        check(LyricExport.mimeType(LyricExport.FORMAT_TTML), "application/ttml+xml");
        System.out.println(count+" alpha.11 checks passed.");
    }
}
