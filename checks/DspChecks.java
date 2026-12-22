package app.splayer.mobile.player;

import java.util.*;

/**
 * Pure JVM verification for SPlayerAudioEngine (biquad EQ, ReplayGain, limiter, loudness, FFT).
 * Compiles and runs directly against Gradle's Kotlin release classes with zero extra test dependencies.
 */
public final class DspChecks {
    static int checks;
    static void ok(boolean cond, String msg) {
        if (!cond) throw new AssertionError("FAIL: " + msg);
        checks++;
    }
    static float rms(float[] x) {
        double s = 0;
        for (float v : x) s += (double) v * v;
        return (float) Math.sqrt(s / x.length);
    }
    public static void main(String[] args) {
        // 1. ReplayGain parsing & peak protection
        ReplayGainInfo rg1 = ReplayGainParser.INSTANCE.fromTags(Map.of(
            "replaygain_track_gain", "-6.25 dB",
            "replaygain_track_peak", "0.95"
        ));
        ok(rg1 != null && Math.abs(rg1.getGainDb() + 6.25f) < 0.01f, "track gain parse");
        ok(Math.abs(rg1.getPeak() - 0.95f) < 0.01f, "track peak parse");
        float linNeg = ReplayGainParser.INSTANCE.linearGain(-6.02f, 1f);
        ok(Math.abs(linNeg - 0.5f) < 0.02f, "-6dB ~ 0.5 linear");
        float linClamped = ReplayGainParser.INSTANCE.linearGain(10f, 0.9f);
        ok(linClamped * 0.9f <= 0.991f, "peak headroom guard");
        Float r128 = ReplayGainParser.INSTANCE.parseR128GainDb("-1280"); // -5 + 5 = 0 dB
        ok(r128 != null && Math.abs(r128) < 0.01f, "R128 Q7.8 parse");
        ok(ReplayGainParser.INSTANCE.fromTags(Map.of("title", "abc")) == null, "missing RG -> null");

        // 2. PeakingBiquad boosts 1 kHz sine when set to +6 dB
        int sr = 48000;
        float[] dry = new float[2048];
        float[] wet = new float[2048];
        PeakingBiquad eq = new PeakingBiquad(2);
        eq.configure(1000f, sr, 6f, 1.41f);
        for (int i = 0; i < dry.length; i++) {
            dry[i] = 0.25f * (float) Math.sin(2.0 * Math.PI * 1000.0 * i / sr);
            wet[i] = eq.process(dry[i], 0);
        }
        float dryRms = rms(Arrays.copyOfRange(dry, 512, dry.length));
        float wetRms = rms(Arrays.copyOfRange(wet, 512, wet.length));
        ok(wetRms > dryRms * 1.7f && wetRms < dryRms * 2.2f, "1kHz +6dB boost ratio=" + (wetRms / dryRms));

        // 3. SoftLimiter keeps loud peaks strictly under 1.0
        ok(SoftLimiter.INSTANCE.process(0.5f) == 0.5f, "limiter transparent below threshold");
        ok(SoftLimiter.INSTANCE.process(4.0f) < 1.0f && SoftLimiter.INSTANCE.process(4.0f) > 0.9f, "limiter caps +pos");
        ok(SoftLimiter.INSTANCE.process(-4.0f) > -1.0f && SoftLimiter.INSTANCE.process(-4.0f) < -0.9f, "limiter caps -neg");

        // 4. LoudnessNormalizer boosts quiet signal toward target
        LoudnessNormalizer norm = new LoudnessNormalizer(sr);
        float g = 1f;
        for (int i = 0; i < sr; i++) g = norm.nextGain(0.02f * 0.02f);
        ok(g > 1.2f && g <= 2.01f, "normalizer boosts quiet signal g=" + g);

        // 5. SpectrumAnalyzer detects strong 1 kHz energy in mid bars over edges
        SpectrumAnalyzer spec = new SpectrumAnalyzer(32, 512);
        spec.setSampleRate(sr);
        for (int i = 0; i < 4096; i++) {
            spec.pushMono(0.6f * (float) Math.sin(2.0 * Math.PI * 1000.0 * i / sr));
        }
        float[] bars = new float[32];
        spec.copyBars(bars);
        int peakIdx = 0;
        for (int i = 1; i < bars.length; i++) if (bars[i] > bars[peakIdx]) peakIdx = i;
        ok(bars[peakIdx] > 0.4f && peakIdx >= 10 && peakIdx <= 22, "1kHz FFT peak bar=" + peakIdx + " val=" + bars[peakIdx]);
        ok(bars[0] < bars[peakIdx] * 0.6f && bars[31] < bars[peakIdx] * 0.6f, "FFT rejects far bands");

        // 6. Full DspPipeline with EQ + ReplayGain + Spectrum runs cleanly without NaN/clipping
        DspPipeline pipe = new DspPipeline();
        pipe.configureFormat(sr, 2);
        float[] bands = new float[10];
        bands[0] = 8f; bands[5] = 6f; bands[9] = 6f;
        pipe.updateConfig(new DspConfig(true, 3f, bands, SPlayerAudioEngineKt.NORM_AUTO, 0f, 1f, false, true));
        float[] pcm = new float[2048];
        for (int i = 0; i < 1024; i++) {
            float v = 0.5f * (float) Math.sin(2.0 * Math.PI * 220.0 * i / sr);
            pcm[i * 2] = v; pcm[i * 2 + 1] = v;
        }
        pipe.processInterleaved(pcm, 1024, 2);
        for (float v : pcm) ok(Float.isFinite(v) && Math.abs(v) <= 1.0f, "pipeline bounded finite");
        checks -= 2047; // count loop assertion once
        ok(EqPresets.INSTANCE.getALL().size() == 8, "8 EQ presets");
        System.out.println(checks + " DSP engine checks passed.");
    }
}
