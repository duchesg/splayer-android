package app.splayer.mobile;

import java.util.List;
import java.util.Locale;

/**
 * Serializes parsed lyrics into LRC, Enhanced LRC, or TTML for SAF export.
 * Mirrors desktop SPlayer-Next v1.2.1 (src/utils/lyric/serialize.ts).
 */
public final class LyricExport {
    public static final String FORMAT_LRC = "lrc";
    public static final String FORMAT_ENHANCED_LRC = "enhanced-lrc";
    public static final String FORMAT_TTML = "ttml";

    public static String extension(String targetFormat) {
        return FORMAT_TTML.equals(targetFormat) ? "ttml" : "lrc";
    }

    public static String mimeType(String targetFormat) {
        // Generic XML and text MIME types cause Android SAF to append .xml or .txt.
        return FORMAT_TTML.equals(targetFormat) ? "application/ttml+xml" : "text/x-lrc";
    }

    public static String safeFilename(String artist, String title, String targetFormat) {
        String a = artist == null ? "" : artist.trim();
        String t = title == null ? "" : title.trim();
        String base = a.isEmpty() ? (t.isEmpty() ? "SPlayer-lyric" : t) : (t.isEmpty() ? a : a + " - " + t);
        StringBuilder clean = new StringBuilder(Math.min(72, base.length()));
        for (int i = 0; i < base.length() && clean.length() < 72; i++) {
            char c = base.charAt(i);
            clean.append("/\\:*?<>|\"".indexOf(c) >= 0 || c < 32 ? '_' : c);
        }
        String out = clean.toString().trim();
        if (out.isEmpty()) out = "SPlayer-lyric";
        return out + "." + extension(targetFormat);
    }

    private static String lrcStamp(int ms) {
        int clamped = Math.max(0, ms);
        int min = clamped / 60000;
        int sec = (clamped / 1000) % 60;
        int cs = (clamped % 1000) / 10;
        return String.format(Locale.ROOT, "%02d:%02d.%02d", min, sec, cs);
    }

    private static String ttmlStamp(int ms) {
        int clamped = Math.max(0, ms);
        int h = clamped / 3600000;
        int m = (clamped / 60000) % 60;
        int s = (clamped / 1000) % 60;
        int milli = clamped % 1000;
        if (h > 0) return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", h, m, s, milli);
        return String.format(Locale.ROOT, "%02d:%02d.%03d", m, s, milli);
    }

    private static String xmlEscape(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String build(
        List<Lrc.Line> rows,
        String sourceFormat,
        String rawContent,
        String targetFormat,
        boolean includeTrans,
        boolean includeRoma,
        int offsetMs
    ) {
        if (rows == null || rows.isEmpty()) return null;
        if (FORMAT_TTML.equals(targetFormat)) {
            if ("TTML".equalsIgnoreCase(sourceFormat) && offsetMs == 0 && includeTrans && includeRoma
                && rawContent != null && !rawContent.trim().isEmpty()
                && !rawContent.contains("<!DOCTYPE") && !rawContent.contains("<!ENTITY")) {
                return rawContent.trim();
            }
            return toTtml(rows, includeTrans, includeRoma, offsetMs);
        }
        if (FORMAT_ENHANCED_LRC.equals(targetFormat)) {
            return toEnhancedLrc(rows, includeTrans, includeRoma, offsetMs);
        }
        return toLrc(rows, includeTrans, includeRoma, offsetMs);
    }

    private static String toLrc(List<Lrc.Line> rows, boolean includeTrans, boolean includeRoma, int offsetMs) {
        StringBuilder sb = new StringBuilder();
        for (Lrc.Line r : rows) {
            if (r.text == null || r.text.isEmpty()) continue;
            String stamp = "[" + lrcStamp(r.start + offsetMs) + "]";
            sb.append(stamp).append(r.text).append('\n');
            if (includeTrans && r.translation != null && !r.translation.trim().isEmpty()) {
                for (String t : r.translation.split("\\r?\\n")) {
                    if (!t.trim().isEmpty()) sb.append(stamp).append(t.trim()).append('\n');
                }
            }
            if (includeRoma && r.romanization != null && !r.romanization.trim().isEmpty()) {
                sb.append(stamp).append(r.romanization.trim()).append('\n');
            }
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? null : out + "\n";
    }

    private static String toEnhancedLrc(List<Lrc.Line> rows, boolean includeTrans, boolean includeRoma, int offsetMs) {
        StringBuilder sb = new StringBuilder();
        for (Lrc.Line r : rows) {
            if (r.text == null || r.text.isEmpty()) continue;
            String stamp = "[" + lrcStamp(r.start + offsetMs) + "]";
            if (r.words == null || r.words.isEmpty()) {
                sb.append(stamp).append(r.text).append('\n');
            } else {
                sb.append(stamp);
                int cursor = 0;
                int lastEnd = r.start;
                for (Lrc.Word w : r.words) {
                    int from = Math.max(0, Math.min(r.text.length(), w.from));
                    int to = Math.max(from, Math.min(r.text.length(), w.to));
                    if (from > cursor) {
                        sb.append(r.text, cursor, from);
                    }
                    sb.append('<').append(lrcStamp(w.start + offsetMs)).append('>');
                    sb.append(r.text, from, to);
                    cursor = to;
                    lastEnd = Math.max(lastEnd, w.end);
                }
                if (cursor < r.text.length()) {
                    sb.append(r.text, cursor, r.text.length());
                }
                if (lastEnd > r.start) {
                    sb.append('<').append(lrcStamp(lastEnd + offsetMs)).append('>');
                }
                sb.append('\n');
            }
            if (includeTrans && r.translation != null && !r.translation.trim().isEmpty()) {
                for (String t : r.translation.split("\\r?\\n")) {
                    if (!t.trim().isEmpty()) sb.append(stamp).append(t.trim()).append('\n');
                }
            }
            if (includeRoma && r.romanization != null && !r.romanization.trim().isEmpty()) {
                sb.append(stamp).append(r.romanization.trim()).append('\n');
            }
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? null : out + "\n";
    }

    private static String toTtml(List<Lrc.Line> rows, boolean includeTrans, boolean includeRoma, int offsetMs) {
        StringBuilder sb = new StringBuilder();
        sb.append("<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\">\n");
        sb.append("  <body>\n    <div>\n");
        for (int i = 0; i < rows.size(); i++) {
            Lrc.Line r = rows.get(i);
            if (r.text == null || r.text.isEmpty()) continue;
            int start = Math.max(0, r.start + offsetMs);
            int nextStart = i + 1 < rows.size() ? Math.max(start + 1, rows.get(i + 1).start + offsetMs) : start + 4500;
            int end = r.end > r.start ? Math.max(start + 1, r.end + offsetMs) : nextStart;
            sb.append("      <p begin=\"").append(ttmlStamp(start)).append("\" end=\"").append(ttmlStamp(end)).append("\">");
            if (r.words == null || r.words.isEmpty()) {
                sb.append(xmlEscape(r.text));
            } else {
                int cursor = 0;
                for (Lrc.Word w : r.words) {
                    int from = Math.max(0, Math.min(r.text.length(), w.from));
                    int to = Math.max(from, Math.min(r.text.length(), w.to));
                    if (from > cursor) sb.append(xmlEscape(r.text.substring(cursor, from)));
                    int ws = Math.max(start, w.start + offsetMs);
                    int we = Math.max(ws, Math.min(end, w.end + offsetMs));
                    sb.append("<span begin=\"").append(ttmlStamp(ws)).append("\" end=\"").append(ttmlStamp(we)).append("\">")
                        .append(xmlEscape(r.text.substring(from, to))).append("</span>");
                    cursor = to;
                }
                if (cursor < r.text.length()) sb.append(xmlEscape(r.text.substring(cursor)));
            }
            if (includeTrans && r.translation != null && !r.translation.trim().isEmpty()) {
                sb.append("<span ttm:role=\"x-translation\">").append(xmlEscape(r.translation.trim().replace('\n', ' '))).append("</span>");
            }
            if (includeRoma && r.romanization != null && !r.romanization.trim().isEmpty()) {
                sb.append("<span ttm:role=\"x-roman\">").append(xmlEscape(r.romanization.trim())).append("</span>");
            }
            sb.append("</p>\n");
        }
        sb.append("    </div>\n  </body>\n</tt>\n");
        return sb.toString();
    }
}
