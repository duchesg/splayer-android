package app.splayer.mobile;

import java.util.*;

/** Offline JVM unit checks for LyricStripper. */
public final class LyricStripperChecks {
    static int count;

    static void eq(Object a, Object b, String label) {
        if (!Objects.equals(a, b)) throw new AssertionError(label + ": " + a + " != " + b);
        count++;
    }

    public static void main(String[] args) {
        String raw = "[00:00.00]赤と青 - ROTH BART BARON\n"
            + "[00:01.00]词：ROTH BART BARON\n"
            + "[00:02.00]曲：ROTH BART BARON\n"
            + "[00:03.00]夜の世界がとても雄弁ですから\n"
            + "[00:13.00]少しだけそこらを歩きませんか？\n"
            + "[00:23.00]制作人：Test Studio\n"
            + "[00:24.00]Mixed by: Someone\n";
        Lrc parsed = Lrc.parse(raw);
        List<Lrc.Line> stripped = LyricStripper.strip(parsed.rows, "赤と青", "ROTH BART BARON", "");
        eq(stripped.size(), 2, "strips leading and trailing credits");
        eq(stripped.get(0).text, "夜の世界がとても雄弁ですから", "first real lyric");
        eq(stripped.get(1).text, "少しだけそこらを歩きませんか？", "last real lyric");

        // Custom user keyword
        List<Lrc.Line> custom = LyricStripper.strip(
            Lrc.parse("[00:00.00]特别鸣谢某乐队\n[00:05.00]Line one\n[00:10.00]Line two\n").rows,
            "Demo", "Artist", "特别鸣谢, 版权所有"
        );
        eq(custom.size(), 2, "strips custom keyword");
        eq(custom.get(0).text, "Line one", "keeps real lyric after custom keyword");

        // Keeps pure music placeholder
        eq(LyricStripper.isCreditLine("纯音乐，请欣赏", "A", "B", Collections.emptyList()), false, "keeps pure music text");
        eq(LyricStripper.isCreditLine("OP: Sony Music", "A", "B", Collections.emptyList()), true, "detects OP credit");
        eq(LyricStripper.isCreditLine("Arranger - John", "A", "B", Collections.emptyList()), true, "detects English credit");
        eq(LyricStripper.isCreditLine("词：Alice", "A", "B", Collections.emptyList()), true, "detects Chinese credit");
        eq(LyricStripper.isCreditLine("I walked home alone", "A", "B", Collections.emptyList()), false, "keeps normal lyric");

        // Does not drop everything when only <= 2 lines
        List<Lrc.Line> tiny = Lrc.parse("[00:00.00]词：A\n[00:01.00]曲：B\n").rows;
        eq(LyricStripper.strip(tiny, "S", "A", "").size(), 2, "tiny list untouched");

        System.out.println(count + " lyric stripper checks passed.");
    }
}
