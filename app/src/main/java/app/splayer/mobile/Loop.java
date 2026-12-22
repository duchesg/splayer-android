// Adapted from SPlayer-Next v1.2.1 src/services/abLoop.ts, imsyy and contributors.
// Android port. SPDX-License-Identifier: AGPL-3.0-only
package app.splayer.mobile;

final class Loop {
    int a = -1, b = -1;
    boolean enabled;

    void setA(int ms) { a = Math.max(0,ms); enabled = b > a; }
    void setB(int ms) { b = Math.max(0,ms); enabled = a >= 0 && b > a; }
    void clear() { a = b = -1; enabled = false; }
    boolean due(int ms) { return enabled && a >= 0 && b > a && ms >= b; }
    static int cue(int bookmark,int seconds) {
        return Math.max(0, bookmark - Math.min(10, Math.max(0,seconds))*1000);
    }
    static String time(int ms) {
        int s = Math.max(ms,0)/1000;
        return String.format(java.util.Locale.ROOT,"%02d:%02d",s/60,s%60);
    }
}
