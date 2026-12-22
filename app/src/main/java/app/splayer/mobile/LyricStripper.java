package app.splayer.mobile;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Strips leading/trailing metadata credit lines (e.g. "词：", "曲：", "Title - Artist").
 * Mirrors desktop SPlayer-Next v1.2.1 (src/utils/lyric/lyricStripper.ts).
 * Applied only at display time so raw lyric content and exports remain lossless.
 */
public final class LyricStripper {
    private static final Pattern CREDIT_PREFIX = Pattern.compile(
        "(?i)^\\s*(?:"
            + "作?词|作?曲|编曲|词曲|词\\s*[/&]\\s*曲|监制|制作人|制作|统筹|策划|企划|出品|发行|版权|"
            + "混音|母带|录音|配唱|和声|和音|人声|演唱|主唱|吉他|木吉他|电吉他|贝斯|鼓手?|键盘|钢琴|弦乐|小提琴|大提琴|笛子|二胡|古筝|琵琶|箫|萨克斯|小号|"
            + "谱曲|填词|文案|封面|海报|视觉|设计|后期|剪辑|调音|缩混|母带处理|混音工程师|录音师|制作团队|鸣谢|赞助|"
            + "op|sp|lyrics?|lyricist|composer|arranger|arrangement|producer|produced\\s+by|mixed\\s+by|mixing|mastered\\s+by|mastering|"
            + "recording|recorded\\s+by|vocal|vocals|backing\\s+vocal|guitar|bass|drums?|keyboard|piano|strings|chorus|written\\s+by|"
            + "translated\\s+by|romanized\\s+by|music\\s+by|words\\s+by"
            + ")\\s*[:：\\-—=]"
    );

    private static final Pattern CREDIT_ONLY = Pattern.compile(
        "(?i)^\\s*(?:pure\\s+music|纯音乐|此歌曲为没有填词的纯音乐|没有填词|暂无歌词)\\s*[。.!！~～]*\\s*$"
    );

    private static final int MAX_EDGE_SCAN = 10;

    public static List<String> parseKeywords(String raw) {
        if (raw == null || raw.trim().isEmpty()) return Collections.emptyList();
        ArrayList<String> out = new ArrayList<>();
        for (String part : raw.split("[,，\\r\\n]+")) {
            String k = part.trim().toLowerCase(Locale.ROOT);
            if (!k.isEmpty()) out.add(k);
        }
        return out;
    }

    public static boolean isCreditLine(String text, String title, String artist, List<String> userKeywords) {
        if (text == null) return false;
        String t = text.trim();
        if (t.isEmpty()) return true;
        if (CREDIT_ONLY.matcher(t).matches()) return false;
        if (CREDIT_PREFIX.matcher(t).find()) return true;
        String lower = t.toLowerCase(Locale.ROOT);
        if (userKeywords != null) {
            for (String kw : userKeywords) {
                if (!kw.isEmpty() && lower.contains(kw)) return true;
            }
        }
        // Leading/trailing "Title - Artist" or "(Artist)" credit header
        String nt = LyricMatcher.normalize(title);
        String na = LyricMatcher.normalize(artist);
        String nl = LyricMatcher.normalize(t);
        if (!nt.isEmpty() && !na.isEmpty() && (t.contains("-") || t.contains("—") || t.contains("·"))) {
            if (nl.equals(nt + na) || nl.equals(na + nt)) return true;
        }
        return false;
    }

    public static List<Lrc.Line> strip(List<Lrc.Line> rows, String title, String artist, String userKeywordsRaw) {
        if (rows == null || rows.size() <= 2) return rows == null ? Collections.emptyList() : rows;
        List<String> keywords = parseKeywords(userKeywordsRaw);
        int start = 0;
        int end = rows.size();
        int maxStart = Math.min(MAX_EDGE_SCAN, rows.size() - 1);
        while (start < maxStart && isCreditLine(rows.get(start).text, title, artist, keywords)) {
            start++;
        }
        int minEnd = Math.max(start + 1, rows.size() - MAX_EDGE_SCAN);
        while (end > minEnd && isCreditLine(rows.get(end - 1).text, title, artist, keywords)) {
            end--;
        }
        if (start == 0 && end == rows.size()) return rows;
        return new ArrayList<>(rows.subList(start, end));
    }
}
