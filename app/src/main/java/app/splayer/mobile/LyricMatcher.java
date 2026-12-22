package app.splayer.mobile;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Cross-platform lyric candidate normalization, scoring, tagging, and version verification.
 * Mirrors desktop SPlayer-Next v1.2.1 (electron/main/apis/common/lyric/utils.ts & verify.ts).
 */
public final class LyricMatcher {
    private static final Pattern STRIP = Pattern.compile("[、&;，,/|()（）\\[\\]【】·・\\s\\-_'\"‘’“”`~!?？！.。:：]+");
    private static final Pattern SPLIT_ARTIST = Pattern.compile("[、&;，,/|·・]+");
    private static final double NAME_CONTAIN_MIN_RATIO = 0.34;
    private static final int DURATION_CLOSE_MS = 5000;
    private static final int DURATION_FAR_MS = 20000;
    private static final int DURATION_BUCKET_MS = 5000;
    public static final int MAX_AUTO_SHIFT_MS = 10000;

    public static final class Candidate {
        public final String platform;
        public final String id;
        public final String name;
        public final String artist;
        public final String album;
        public final int durationMs;
        public final List<String> tags;
        public final boolean best;
        public final boolean autoMatched;

        public Candidate(String platform, String id, String name, String artist, String album, int durationMs) {
            this(platform, id, name, artist, album, durationMs, Collections.emptyList(), false, false);
        }

        public Candidate(String platform, String id, String name, String artist, String album,
                         int durationMs, List<String> tags, boolean best, boolean autoMatched) {
            this.platform = platform == null ? "" : platform;
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.artist = artist == null ? "" : artist;
            this.album = album == null ? "" : album;
            this.durationMs = Math.max(0, durationMs);
            this.tags = tags == null ? Collections.emptyList() : Collections.unmodifiableList(tags);
            this.best = best;
            this.autoMatched = autoMatched;
        }

        public Candidate withMeta(List<String> newTags, boolean isBest, boolean isAutoMatched) {
            return new Candidate(platform, id, name, artist, album, durationMs, newTags, isBest, isAutoMatched);
        }
    }

    public enum Verdict { SAME, SHIFTED, DIFFERENT, UNKNOWN }

    public static final class Verification {
        public final Verdict verdict;
        /** Offset to apply to candidate timestamps (ms) to align with baseline. */
        public final int shiftMs;
        public final int matchedLines;

        public Verification(Verdict verdict, int shiftMs, int matchedLines) {
            this.verdict = verdict;
            this.shiftMs = shiftMs;
            this.matchedLines = matchedLines;
        }
    }

    public static String normalize(String text) {
        if (text == null || text.isEmpty()) return "";
        return STRIP.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("");
    }

    private static boolean bothContains(String left, String right) {
        return !left.isEmpty() && !right.isEmpty() && (left.contains(right) || right.contains(left));
    }

    public static List<String> splitArtists(String text) {
        if (text == null || text.isEmpty()) return Collections.emptyList();
        ArrayList<String> out = new ArrayList<>();
        for (String part : SPLIT_ARTIST.split(text)) {
            String n = normalize(part);
            if (!n.isEmpty()) out.add(n);
        }
        return out;
    }

    public static String buildSearchKeyword(String title, String artist) {
        String t = title == null ? "" : title.trim();
        String a = artist == null ? "" : artist.trim().replace(" / ", " ");
        if (t.isEmpty()) return a;
        if (a.isEmpty()) return t;
        return t + " " + a;
    }

    /** AMLL TTML search handles bare title more reliably than title + multiple artists. */
    public static String getTtmlSearchText(String keyword, String title, String artist) {
        String kw = keyword == null ? "" : keyword.trim();
        String def = buildSearchKeyword(title, artist);
        if (!title.isEmpty() && normalize(kw).equals(normalize(def))) return title.trim();
        return kw;
    }

    /** Matches desktop lyricMatchCache.buildTrackIdentity (5s duration bucket). */
    public static String buildTrackIdentity(String title, String artist, int durationMs) {
        String t = normalize(title);
        StringBuilder a = new StringBuilder();
        for (String part : splitArtists(artist)) a.append(part);
        long bucket = durationMs > 0 ? Math.round((double) durationMs / DURATION_BUCKET_MS) : 0;
        return t + "|" + a + "|" + bucket;
    }

    private static int artistScore(String candidateArtist, List<String> trackArtists) {
        if (trackArtists.isEmpty()) return 0;
        String candFull = normalize(candidateArtist);
        if (candFull.isEmpty()) return 0;
        List<String> candParts = splitArtists(candidateArtist);
        for (String artist : trackArtists) {
            if (candFull.equals(artist)) return 2;
            for (String part : candParts) if (part.equals(artist)) return 2;
        }
        for (String artist : trackArtists) {
            if (artist.length() < 2) continue;
            if (bothContains(candFull, artist)) return 1;
            for (String part : candParts) if (bothContains(part, artist)) return 1;
        }
        return 0;
    }

    private static boolean durationClose(int leftMs, int rightMs) {
        return leftMs > 0 && rightMs > 0 && Math.abs(leftMs - rightMs) <= DURATION_CLOSE_MS;
    }

    private static boolean durationFar(int leftMs, int rightMs) {
        return leftMs > 0 && rightMs > 0 && Math.abs(leftMs - rightMs) > DURATION_FAR_MS;
    }

    public static String durationDiffLabel(int candidateMs, int trackMs) {
        if (candidateMs <= 0 || trackMs <= 0) return "";
        int diff = candidateMs - trackMs;
        if (Math.abs(diff) < 500) return "";
        int sec = Math.round(diff / 1000f);
        return sec > 0 ? "+" + sec + "s" : sec + "s";
    }

    public static List<String> getCandidateTags(Candidate cand, String title, String artist, int durationMs) {
        ArrayList<String> tags = new ArrayList<>(3);
        String candName = normalize(cand.name);
        String trackName = normalize(title);
        if (!candName.isEmpty() && candName.equals(trackName)) tags.add("name");
        if (artistScore(cand.artist, splitArtists(artist)) > 0) tags.add("artist");
        if (durationClose(cand.durationMs, durationMs)) tags.add("duration");
        return tags;
    }

    public static Candidate pickBestCandidate(List<Candidate> candidates, String title, String artist, String album, int durationMs) {
        if (candidates == null || candidates.isEmpty()) return null;
        String trackName = normalize(title);
        if (trackName.isEmpty()) return null;
        List<String> trackArtists = splitArtists(artist);
        String trackAlbum = normalize(album);

        Candidate best = null;
        int bestScore = 0;

        for (Candidate c : candidates) {
            String candName = normalize(c.name);
            boolean nameExact = !candName.isEmpty() && candName.equals(trackName);
            if (!nameExact) {
                if (!bothContains(candName, trackName)) continue;
                int longer = Math.max(candName.length(), trackName.length());
                int shorter = Math.min(candName.length(), trackName.length());
                if ((double) shorter / longer < NAME_CONTAIN_MIN_RATIO) continue;
            }
            if (durationFar(c.durationMs, durationMs)) continue;
            int aScore = artistScore(c.artist, trackArtists);
            if (!trackArtists.isEmpty() && aScore == 0) continue;
            if (!nameExact && aScore == 0 && !durationClose(c.durationMs, durationMs)) continue;

            int score = nameExact ? 10 : 4;
            if (aScore == 2) score += 5;
            else if (aScore == 1) score += 2;
            String candAlbum = normalize(c.album);
            if (!trackAlbum.isEmpty() && trackAlbum.equals(candAlbum)) score += 2;
            if (durationClose(c.durationMs, durationMs)) score += 3;

            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    /** Annotate candidate list with tags, best flag, and whether it matches known auto IDs. */
    public static List<Candidate> annotate(List<Candidate> raw, String title, String artist, String album,
                                           int durationMs, Set<String> autoIds) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        Candidate best = pickBestCandidate(raw, title, artist, album, durationMs);
        ArrayList<Candidate> out = new ArrayList<>(raw.size());
        for (Candidate c : raw) {
            List<String> tags = getCandidateTags(c, title, artist, durationMs);
            boolean isBest = c == best;
            boolean isAuto = autoIds != null && autoIds.contains(c.id);
            out.add(c.withMeta(tags, isBest, isAuto));
        }
        return out;
    }

    /**
     * Lightweight lyric version verifier mirroring verify.ts:
     * matches normalized non-empty lyric lines and computes median timestamp delta.
     */
    public static Verification verifyVersion(List<Lrc.Line> baseline, List<Lrc.Line> candidate) {
        if (baseline == null || candidate == null || baseline.size() < 3 || candidate.size() < 3) {
            return new Verification(Verdict.UNKNOWN, 0, 0);
        }
        Map<String, List<Integer>> baseTimes = new HashMap<>();
        int baseCount = 0;
        for (Lrc.Line l : baseline) {
            String key = normalize(l.text);
            if (key.length() < 2) continue;
            baseCount++;
            baseTimes.computeIfAbsent(key, k -> new ArrayList<>()).add(l.start);
        }
        int candCount = 0;
        ArrayList<Integer> deltas = new ArrayList<>();
        for (Lrc.Line l : candidate) {
            String key = normalize(l.text);
            if (key.length() < 2) continue;
            candCount++;
            List<Integer> starts = baseTimes.get(key);
            if (starts == null || starts.isEmpty()) continue;
            int closest = starts.get(0);
            int minDiff = Math.abs(l.start - closest);
            for (int i = 1; i < starts.size(); i++) {
                int d = Math.abs(l.start - starts.get(i));
                if (d < minDiff) {
                    minDiff = d;
                    closest = starts.get(i);
                }
            }
            deltas.add(closest - l.start);
        }
        if (baseCount < 3 || candCount < 3) return new Verification(Verdict.UNKNOWN, 0, deltas.size());
        double ratio = (double) deltas.size() / Math.min(baseCount, candCount);
        if (ratio < 0.35 || deltas.size() < 3) {
            return new Verification(Verdict.DIFFERENT, 0, deltas.size());
        }
        Collections.sort(deltas);
        int medianShift = deltas.get(deltas.size() / 2);
        if (Math.abs(medianShift) <= 600) {
            return new Verification(Verdict.SAME, 0, deltas.size());
        }
        if (Math.abs(medianShift) <= MAX_AUTO_SHIFT_MS) {
            return new Verification(Verdict.SHIFTED, medianShift, deltas.size());
        }
        return new Verification(Verdict.DIFFERENT, medianShift, deltas.size());
    }
}
