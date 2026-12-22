package app.splayer.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.json.JSONObject;
import static app.splayer.mobile.Net.*;

/**
 * Pure Java Last.fm API v2.0 client (no hardcoded credentials).
 * Mirrors desktop SPlayer-Next v1.2.1 (electron/main/services/lastfm/client.ts).
 */
public final class LastfmClient {
    public static final String API_URL = "https://ws.audioscrobbler.com/2.0/";

    public static final class Session {
        public final String username;
        public final String sessionKey;
        public Session(String username, String sessionKey) {
            this.username = username == null ? "" : username;
            this.sessionKey = sessionKey == null ? "" : sessionKey;
        }
    }

    /** Generates MD5 api_sig per Last.fm spec: sorted key+value (excluding format) + secret -> md5 hex. */
    public static String sign(Map<String, String> params, String apiSecret) throws Exception {
        TreeMap<String, String> sorted = new TreeMap<>(params);
        sorted.remove("format");
        sorted.remove("api_sig");
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : sorted.entrySet()) {
            sb.append(e.getKey()).append(e.getValue() == null ? "" : e.getValue());
        }
        sb.append(apiSecret == null ? "" : apiSecret);
        byte[] digest = MessageDigest.getInstance("MD5").digest(sb.toString().getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder(32);
        for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return hex.toString();
    }

    public static String buildQuery(String apiKey, String apiSecret, String method,
                                    Map<String, String> extra, boolean signed) throws Exception {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("method", method);
        p.put("api_key", apiKey);
        if (extra != null) p.putAll(extra);
        if (signed) p.put("api_sig", sign(p, apiSecret));
        p.put("format", "json");
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, String> e : p.entrySet()) {
            if (qs.length() > 0) qs.append('&');
            qs.append(enc(e.getKey())).append('=').append(enc(e.getValue() == null ? "" : e.getValue()));
        }
        return qs.toString();
    }

    public static String getAuthUrl(String apiKey, String token) throws Exception {
        return "https://www.last.fm/api/auth/?api_key=" + enc(apiKey) + "&token=" + enc(token);
    }

    private static JSONObject get(String apiKey, String apiSecret, String method, Map<String, String> extra) throws Exception {
        String qs = buildQuery(apiKey, apiSecret, method, extra, true);
        JSONObject data = fetch(API_URL + "?" + qs, null, null, 10000, MB, false, false).json();
        if (data.has("error")) {
            throw new Issue("Last.fm " + data.optInt("error") + ": " + data.optString("message", "请求失败"));
        }
        return data;
    }

    private static JSONObject post(String apiKey, String apiSecret, String method, Map<String, String> extra) throws Exception {
        String body = buildQuery(apiKey, apiSecret, method, extra, true);
        JSONObject headers = obj("Content-Type", "application/x-www-form-urlencoded");
        JSONObject data = fetch(API_URL, headers, body.getBytes(StandardCharsets.UTF_8), 10000, MB, false, false).json();
        if (data.has("error")) {
            throw new Issue("Last.fm " + data.optInt("error") + ": " + data.optString("message", "请求失败"));
        }
        return data;
    }

    public static String getToken(String apiKey, String apiSecret) throws Exception {
        String token = get(apiKey, apiSecret, "auth.getToken", null).optString("token", "");
        if (token.isEmpty()) throw new Issue("无法获取 Last.fm token");
        return token;
    }

    public static Session getSession(String apiKey, String apiSecret, String token) throws Exception {
        Map<String, String> p = Collections.singletonMap("token", token);
        JSONObject s = get(apiKey, apiSecret, "auth.getSession", p).optJSONObject("session");
        if (s == null || s.optString("key", "").isEmpty()) throw new Issue("尚未授权");
        return new Session(s.optString("name", ""), s.optString("key", ""));
    }

    public static void updateNowPlaying(String apiKey, String apiSecret, String sessionKey,
                                        String track, String artist, String album, int durationSec) throws Exception {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("sk", sessionKey);
        p.put("track", track);
        p.put("artist", artist);
        if (album != null && !album.isEmpty()) p.put("album", album);
        if (durationSec > 0) p.put("duration", String.valueOf(durationSec));
        post(apiKey, apiSecret, "track.updateNowPlaying", p);
    }

    public static void scrobble(String apiKey, String apiSecret, String sessionKey,
                                String track, String artist, long timestampSec,
                                String album, int durationSec) throws Exception {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("sk", sessionKey);
        p.put("track", track);
        p.put("artist", artist);
        p.put("timestamp", String.valueOf(timestampSec));
        if (album != null && !album.isEmpty()) p.put("album", album);
        if (durationSec > 0) p.put("duration", String.valueOf(durationSec));
        post(apiKey, apiSecret, "track.scrobble", p);
    }

    public static void love(String apiKey, String apiSecret, String sessionKey,
                            String track, String artist, boolean loved) throws Exception {
        LinkedHashMap<String, String> p = new LinkedHashMap<>();
        p.put("sk", sessionKey);
        p.put("track", track);
        p.put("artist", artist);
        post(apiKey, apiSecret, loved ? "track.love" : "track.unlove", p);
    }
}
