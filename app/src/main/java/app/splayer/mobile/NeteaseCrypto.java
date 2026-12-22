// Pure-Java NetEase weapi/eapi request payload encryption matching desktop SPlayer-Next v1.2.1 core/crypto.ts.
package app.splayer.mobile;

import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

final class NeteaseCrypto {
    private static final String IV = "0102030405060708";
    private static final String PRESET_KEY = "0CoJUm6Qyw8W8jud";
    static final String EAPI_KEY = "e82ckenh8dichen8";
    private static final String BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final String PUBLIC_KEY_B64 =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB";
    private static final SecureRandom RNG = new SecureRandom();
    private static volatile RSAPublicKey cachedPub;

    private NeteaseCrypto() {}

    private static RSAPublicKey rsaKey() throws Exception {
        RSAPublicKey k = cachedPub;
        if (k != null) return k;
        byte[] der = Base64.getDecoder().decode(PUBLIC_KEY_B64);
        k = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        cachedPub = k;
        return k;
    }

    static String randomSecretKey() {
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) sb.append(BASE62.charAt(RNG.nextInt(BASE62.length())));
        return sb.toString();
    }

    static String aesCbcBase64(String text, String key) throws Exception {
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(
            Cipher.ENCRYPT_MODE,
            new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"),
            new IvParameterSpec(IV.getBytes(StandardCharsets.UTF_8))
        );
        return Base64.getEncoder().encodeToString(c.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    }

    static String aesEcbHexUpper(String text, String key) throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"));
        return toHex(c.doFinal(text.getBytes(StandardCharsets.UTF_8))).toUpperCase(java.util.Locale.ROOT);
    }

    static String aesEcbDecryptUtf8(String hex, String key) throws Exception {
        Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "AES"));
        return new String(c.doFinal(fromHex(hex)), StandardCharsets.UTF_8);
    }

    /** Raw textbook RSA (no padding, left zero-padded to 128 bytes) matching node RSA_NO_PADDING. */
    static String rsaNoPadHex(String text) throws Exception {
        RSAPublicKey pub = rsaKey();
        byte[] raw = text.getBytes(StandardCharsets.UTF_8);
        byte[] padded = new byte[128];
        if (raw.length > padded.length) throw new IllegalArgumentException("RSA block too large");
        System.arraycopy(raw, 0, padded, padded.length - raw.length, raw.length);
        BigInteger input = new BigInteger(1, padded);
        BigInteger out = input.modPow(pub.getPublicExponent(), pub.getModulus());
        String hex = out.toString(16);
        StringBuilder sb = new StringBuilder(256);
        for (int i = hex.length(); i < 256; i++) sb.append('0');
        sb.append(hex);
        return sb.toString();
    }

    static Map<String, String> weapi(JSONObject payload, String csrfToken) throws Exception {
        JSONObject body = new JSONObject(payload.toString());
        body.put("csrf_token", csrfToken == null ? "" : csrfToken);
        String secret = randomSecretKey();
        String first = aesCbcBase64(body.toString(), PRESET_KEY);
        String params = aesCbcBase64(first, secret);
        String reversed = new StringBuilder(secret).reverse().toString();
        String encSecKey = rsaNoPadHex(reversed);
        Map<String, String> form = new LinkedHashMap<>();
        form.put("params", params);
        form.put("encSecKey", encSecKey);
        return form;
    }

    static Map<String, String> eapi(String apiPath, JSONObject payload) throws Exception {
        String text = payload.toString();
        String digest = md5Hex("nobody" + apiPath + "use" + text + "md5forencrypt");
        String packed = apiPath + "-36cd479b6b5-" + text + "-36cd479b6b5-" + digest;
        Map<String, String> form = new LinkedHashMap<>();
        form.put("params", aesEcbHexUpper(packed, EAPI_KEY));
        return form;
    }

    static byte[] formBytes(Map<String, String> fields) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(e.getKey(), "UTF-8"))
              .append('=')
              .append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), "UTF-8"));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static String md5Hex(String text) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        return toHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String toHex(byte[] bytes) {
        char[] chars = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = chars[v >>> 4];
            out[i * 2 + 1] = chars[v & 0x0F];
        }
        return new String(out);
    }

    private static byte[] fromHex(String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            out[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                + Character.digit(hex.charAt(i + 1), 16));
        }
        return out;
    }
}
