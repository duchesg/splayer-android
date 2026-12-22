package app.splayer.mobile;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Compact, non-interactive release notes. The sheet has its own link to the release page. */
final class ReleaseNotes {
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\[\\]\\r\\n]{0,512})\\]\\(");
    private static final int DISPLAY_LIMIT = 1800;

    static String plain(String markdown) {
        if (markdown == null || markdown.isEmpty()) return "";
        StringBuilder text = new StringBuilder();
        Matcher links = LINK.matcher(markdown);
        int from = 0;
        while (from < markdown.length() && text.length() < DISPLAY_LIMIT && links.find(from)) {
            text.append(markdown, from, links.start());
            int depth = 1, end = links.end();
            while (end < markdown.length() && depth > 0) {
                char ch = markdown.charAt(end++);
                if (ch == '\n' || ch == '\r') break;
                if (ch == '\\' && end < markdown.length()) end++;
                else if (ch == '(') depth++;
                else if (ch == ')') depth--;
            }
            if (depth == 0) {
                text.append(links.group(1));
                from = end;
            } else {
                text.append(markdown, links.start(), links.end());
                from = links.end();
            }
        }
        text.append(markdown, from, Math.min(markdown.length(), from + DISPLAY_LIMIT + 1));
        String value = text.toString()
                .replaceAll("(?m)^#{1,6}[ \\t]+", "")
                .replaceAll("(?m)^[*-][ \\t]+", "• ")
                .replace("**", "").replace("`", "").trim();
        if (value.length() <= DISPLAY_LIMIT) return value;
        int end = DISPLAY_LIMIT - 1;
        if (Character.isHighSurrogate(value.charAt(end-1))) end--;
        return value.substring(0, end) + "…";
    }
}
