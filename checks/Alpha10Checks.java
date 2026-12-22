package app.splayer.mobile;

import java.util.*;

/** Offline JVM unit checks for CjkConvert and LastfmClient signing. */
public final class Alpha10Checks {
    static int count;

    static void eq(Object a, Object b, String label) {
        if (!Objects.equals(a, b)) throw new AssertionError(label + ": " + a + " != " + b);
        count++;
    }

    static void ok(boolean cond, String label) {
        if (!cond) throw new AssertionError("Expected true: " + label);
        count++;
    }

    public static void main(String[] args) throws Exception {
        // 1. CjkConvert round-trip & mode handling
        eq(CjkConvert.convert("這是測試歌詞與音樂世界", CjkConvert.MODE_T2S), "这是测试歌词与音乐世界", "t2s conversion");
        eq(CjkConvert.convert("这是测试歌词与音乐世界", CjkConvert.MODE_S2T), "這是測試歌詞與音樂世界", "s2t conversion");
        eq(CjkConvert.convert("保持不变的繁體字", CjkConvert.MODE_NONE), "保持不变的繁體字", "none leaves unchanged");
        eq(CjkConvert.convert("愛と夢の時間", CjkConvert.MODE_T2S), "爱と梦の时间", "japanese kanji t2s");
        eq(CjkConvert.label(CjkConvert.MODE_T2S), "繁 → 简", "t2s label");
        eq(CjkConvert.label(CjkConvert.MODE_S2T), "简 → 繁", "s2t label");
        eq(CjkConvert.label(CjkConvert.MODE_NONE), "不转换", "none label");

        // 2. LastfmClient MD5 api_sig spec verification (sorted key+value + secret, excludes format & api_sig)
        Map<String, String> params = new HashMap<>();
        params.put("method", "auth.getSession");
        params.put("api_key", "abc123");
        params.put("token", "tok456");
        params.put("format", "json");
        params.put("api_sig", "IGNORED");
        // Expected preimage: "api_keyabc123methodauth.getSessiontokentok456mysecret"
        String sig1 = LastfmClient.sign(params, "mysecret");
        params.remove("format");
        params.remove("api_sig");
        String sig2 = LastfmClient.sign(params, "mysecret");
        eq(sig1, sig2, "format and api_sig excluded from MD5 signature");
        eq(sig1.length(), 32, "MD5 hex length 32");
        ok(sig1.matches("[0-9a-f]{32}"), "MD5 lowercase hex");

        String authUrl = LastfmClient.getAuthUrl("key1", "tok 2");
        ok(authUrl.startsWith("https://www.last.fm/api/auth/?api_key=key1&token="), "Last.fm auth URL format");

        System.out.println(count + " alpha.10 checks passed.");
    }
}
