package android.util;
// Only the per-byte encoding operations used in tests are simulated.
public final class Base64 {
    public static final int DEFAULT=0,NO_WRAP=2;
    public static byte[] decode(String s,int flags){return java.util.Base64.getDecoder().decode(s);}
    public static String encodeToString(byte[] bytes,int flags){return java.util.Base64.getEncoder().encodeToString(bytes);}
}
