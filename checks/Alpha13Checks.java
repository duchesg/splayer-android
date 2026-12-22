package app.splayer.mobile;

import java.util.*;
import org.json.*;

public final class Alpha13Checks {
    private static int passed = 0;

    private static void ok(boolean cond, String label) {
        if (!cond) throw new AssertionError("FAIL: " + label);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        // 1. NeteaseCrypto.weapi structure and randomness
        JSONObject payload = new JSONObject().put("name", "测试歌单").put("privacy", 0).put("type", "NORMAL");
        Map<String, String> w1 = NeteaseCrypto.weapi(payload, "csrf123");
        Map<String, String> w2 = NeteaseCrypto.weapi(payload, "");
        ok(w1.containsKey("params") && w1.containsKey("encSecKey"), "weapi keys");
        ok(Base64.getDecoder().decode(w1.get("params")).length > 0, "weapi params base64");
        ok(w1.get("encSecKey").matches("[0-9a-f]{256}"), "weapi encSecKey 256 hex");
        ok(!w1.get("encSecKey").equals(w2.get("encSecKey")), "weapi fresh random secret");
        ok(NeteaseCrypto.rsaNoPadHex("0123456789abcdef").equals(NeteaseCrypto.rsaNoPadHex("0123456789abcdef")),
            "rsaNoPadHex deterministic");

        // 2. NeteaseCrypto.eapi round-trip
        JSONObject ePayload = new JSONObject().put("id", "12345").put("name", "新名字");
        Map<String, String> ep = NeteaseCrypto.eapi("/api/playlist/update/name", ePayload);
        String hex = ep.get("params");
        ok(hex != null && hex.matches("[0-9A-F]+"), "eapi uppercase hex");
        String unpacked = NeteaseCrypto.aesEcbDecryptUtf8(hex, NeteaseCrypto.EAPI_KEY);
        String[] parts = unpacked.split("-36cd479b6b5-");
        ok(parts.length == 3, "eapi 3 packed parts");
        ok("/api/playlist/update/name".equals(parts[0]), "eapi path preserved");
        ok("新名字".equals(new JSONObject(parts[1]).getString("name")), "eapi payload preserved");
        ok(NeteaseCrypto.md5Hex("nobody" + parts[0] + "use" + parts[1] + "md5forencrypt").equals(parts[2]), "eapi md5 valid");

        // 3. formBytes encoding
        byte[] form = NeteaseCrypto.formBytes(w1);
        String formStr = new String(form, java.nio.charset.StandardCharsets.UTF_8);
        ok(formStr.startsWith("params=") && formStr.contains("&encSecKey="), "formBytes structure");

        // 4. NeteaseAuth.extractCookieValue
        String rawCookie = "other=1; MUSIC_U=abcdef0123456789xyz; __csrf=deadbeef; NMTID=001";
        ok("abcdef0123456789xyz".equals(NeteaseAuth.extractCookieValue(rawCookie, "MUSIC_U")), "extract MUSIC_U");
        ok("deadbeef".equals(NeteaseAuth.extractCookieValue(rawCookie, "__csrf")), "extract __csrf");
        ok("".equals(NeteaseAuth.extractCookieValue("MUSIC_U=abcdef0123456789xyz", "__csrf")), "missing __csrf empty");
        ok("".equals(NeteaseAuth.extractCookieValue(null, "MUSIC_U")), "null cookie empty");

        // 5. Catalog.wyUserPlaylistEntry badges and fields
        JSONObject likedJson = new JSONObject()
            .put("id", "101").put("name", "我喜欢的音乐").put("trackCount", 42)
            .put("specialType", 5).put("privacy", 0).put("description", JSONObject.NULL)
            .put("coverImgUrl", "http://p1.music.126.net/a.jpg")
            .put("creator", new JSONObject().put("userId", "999"));
        Catalog.BrowseEntry likedEntry = Catalog.wyUserPlaylistEntry(likedJson, "999");
        ok(likedEntry.editable && likedEntry.specialType == 5, "liked playlist editable+specialType");
        ok(likedEntry.subtitle.startsWith("我喜欢 · 42"), "liked subtitle");
        ok("https://p1.music.126.net/a.jpg".equals(likedEntry.cover), "cover upgraded to https");
        ok("".equals(likedEntry.description), "null description stripped");

        JSONObject privJson = new JSONObject()
            .put("id", "102").put("name", "私密").put("trackCount", 3)
            .put("privacy", 10).put("description", "notes")
            .put("creator", new JSONObject().put("userId", "999"));
        Catalog.BrowseEntry privEntry = Catalog.wyUserPlaylistEntry(privJson, "999");
        ok(privEntry.editable && privEntry.privacy == 10 && privEntry.subtitle.startsWith("私密 · 3"), "private subtitle");
        ok("notes".equals(privEntry.description), "description preserved");

        JSONObject subJson = new JSONObject()
            .put("id", "103").put("name", "他人歌单").put("trackCount", 8)
            .put("subscribed", true)
            .put("creator", new JSONObject().put("userId", "888"));
        Catalog.BrowseEntry subEntry = Catalog.wyUserPlaylistEntry(subJson, "999");
        ok(!subEntry.editable && subEntry.subscribed && subEntry.subtitle.startsWith("收藏 · 8"), "subscribed non-editable");

        // 6. Catalog.intelligencePage
        JSONObject intelOk = new JSONObject().put("code", 200).put("data", new JSONArray()
            .put(new JSONObject().put("songInfo", new JSONObject()
                .put("id", 12345).put("name", "Song A").put("dt", 180000)
                .put("ar", new JSONArray().put(new JSONObject().put("name", "Artist A")))
                .put("al", new JSONObject().put("name", "Album A"))))
            .put(new JSONObject().put("songInfo", new JSONObject()
                .put("id", 12345).put("name", "Song A dup").put("dt", 180000)))
            .put(new JSONObject().put("songInfo", new JSONObject()
                .put("id", 67890).put("name", "Song B").put("dt", 210000))));
        Online.Page ip = Catalog.intelligencePage(intelOk);
        ok(ip.items.size() == 2 && ip.note.contains("心动模式"), "intelligencePage dedup and note");
        boolean rejected = false;
        try { Catalog.intelligencePage(new JSONObject().put("code", 301)); } catch (Net.Issue e) { rejected = true; }
        ok(rejected, "intelligencePage rejects 301");
        boolean emptyRejected = false;
        try { Catalog.intelligencePage(new JSONObject().put("code", 200).put("data", new JSONArray())); } catch (Net.Issue e) { emptyRejected = true; }
        ok(emptyRejected, "intelligencePage rejects empty");

        // 7. Mixes description & removeAll
        Library lib = new Library();
        Mixes mixes = new Mixes(lib);
        Song s1 = Song.online("wy", "", "网易云", Net.obj("id", "1", "name", "A", "singer", "X", "durationMs", 1000));
        Song s2 = Song.online("wy", "", "网易云", Net.obj("id", "2", "name", "B", "singer", "Y", "durationMs", 2000));
        Song s3 = Song.online("wy", "", "网易云", Net.obj("id", "3", "name", "C", "singer", "Z", "durationMs", 3000));
        mixes.add("通勤", Arrays.asList(s1, s2, s3));
        mixes.setDescription("通勤", "  早晚听歌  ");
        Mixes reloaded = new Mixes(lib);
        ok("早晚听歌".equals(reloaded.description("通勤")), "mixes description persists trimmed");
        int removed = reloaded.removeAll("通勤", Arrays.asList(s1.id, s3.id));
        ok(removed == 2 && reloaded.names.get("通勤").size() == 1 && reloaded.names.get("通勤").contains(s2.id),
            "mixes removeAll only drops target ids");
        reloaded.setDescription("通勤", "   ");
        ok("".equals(new Mixes(lib).description("通勤")), "mixes description clears when blank");

        System.out.println("Alpha13Checks: " + passed + "/" + passed + " passed");
    }
}
