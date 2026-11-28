package com.store.service;

import org.springframework.stereotype.Service;

import javax.sound.sampled.*;
import java.io.*;

@Service
public class AudioNoiseReductionService {

    private static final float LOW_CUT_HZ = 150f;
    private static final float HIGH_CUT_HZ = 3500f;
    private static final double NOISE_GATE_THRESHOLD = 0.02;
    private static final double NOISE_GATE_ATTACK_MS = 5.0;
    private static final double NOISE_GATE_RELEASE_MS = 50.0;

    public byte[] reduceNoise(byte[] inputWav) throws IOException, UnsupportedAudioFileException {
        AudioInputStream audioIn = AudioSystem.getAudioInputStream(new ByteArrayInputStream(inputWav));
        AudioFormat srcFormat = audioIn.getFormat();

        AudioFormat workFormat = new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                srcFormat.getSampleRate(),
                16,
                1,
                2,
                srcFormat.getSampleRate(),
                false
        );

        AudioInputStream mono16;
        if (!srcFormat.matches(workFormat)) {
            if (srcFormat.getEncoding() != AudioFormat.Encoding.PCM_SIGNED
                    && srcFormat.getEncoding() != AudioFormat.Encoding.PCM_UNSIGNED
                    && srcFormat.getEncoding() != AudioFormat.Encoding.PCM_FLOAT) {
                AudioFormat pcmFormat = new AudioFormat(
                        AudioFormat.Encoding.PCM_SIGNED,
                        srcFormat.getSampleRate(),
                        16,
                        srcFormat.getChannels(),
                        srcFormat.getChannels() * 2,
                        srcFormat.getSampleRate(),
                        false
                );
                audioIn = AudioSystem.getAudioInputStream(pcmFormat, audioIn);
                srcFormat = pcmFormat;
            }
            if (srcFormat.getChannels() > 1 || srcFormat.getSampleSizeInBits() != 16) {
                mono16 = AudioSystem.getAudioInputStream(workFormat, audioIn);
            } else {
                mono16 = audioIn;
            }
        } else {
            mono16 = audioIn;
        }

        byte[] pcmBytes = mono16.readAllBytes();
        float sampleRate = workFormat.getSampleRate();
        int sampleCount = pcmBytes.length / 2;
        double[] samples = new double[sampleCount];

        for (int i = 0; i < sampleCount; i++) {
            int lo = pcmBytes[i * 2] & 0xFF;
            int hi = pcmBytes[i * 2 + 1];
            short s = (short) (lo | (hi << 8));
            samples[i] = s / 32768.0;
        }

        applyBandpassFilter(samples, sampleRate, LOW_CUT_HZ, HIGH_CUT_HZ);
        applyNoiseGate(samples, sampleRate, NOISE_GATE_THRESHOLD, NOISE_GATE_ATTACK_MS, NOISE_GATE_RELEASE_MS);
        normalize(samples, 0.95);

        byte[] outPcm = new byte[sampleCount * 2];
        for (int i = 0; i < sampleCount; i++) {
            double clamped = Math.max(-1.0, Math.min(1.0, samples[i]));
            short s = (short) (clamped * 32767);
            outPcm[i * 2] = (byte) (s & 0xFF);
            outPcm[i * 2 + 1] = (byte) ((s >> 8) & 0xFF);
        }

        ByteArrayOutputStream wavOut = new ByteArrayOutputStream();
        ByteArrayInputStream pcmIn = new ByteArrayInputStream(outPcm);
        AudioInputStream outStream = new AudioInputStream(pcmIn, workFormat, sampleCount);
        AudioSystem.write(outStream, AudioFileFormat.Type.WAVE, wavOut);

        return wavOut.toByteArray();
    }

    private void applyBandpassFilter(double[] samples, float sampleRate, float lowHz, float highHz) {
        applyBiquadHighPass(samples, sampleRate, lowHz);
        applyBiquadLowPass(samples, sampleRate, highHz);
    }

    private void applyBiquadHighPass(double[] samples, float fs, float fc) {
        double w0 = 2.0 * Math.PI * fc / fs;
        double alpha = Math.sin(w0) / (2.0 * 0.707);
        double cosW0 = Math.cos(w0);

        double b0 = (1.0 + cosW0) / 2.0;
        double b1 = -(1.0 + cosW0);
        double b2 = (1.0 + cosW0) / 2.0;
        double a0 = 1.0 + alpha;
        double a1 = -2.0 * cosW0;
        double a2 = 1.0 - alpha;

        applyBiquad(samples, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0);
    }

    private void applyBiquadLowPass(double[] samples, float fs, float fc) {
        double w0 = 2.0 * Math.PI * fc / fs;
        double alpha = Math.sin(w0) / (2.0 * 0.707);
        double cosW0 = Math.cos(w0);

        double b0 = (1.0 - cosW0) / 2.0;
        double b1 = 1.0 - cosW0;
        double b2 = (1.0 - cosW0) / 2.0;
        double a0 = 1.0 + alpha;
        double a1 = -2.0 * cosW0;
        double a2 = 1.0 - alpha;

        applyBiquad(samples, b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0);
    }

    private void applyBiquad(double[] samples, double b0, double b1, double b2, double a1, double a2) {
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < samples.length; i++) {
            double x0 = samples[i];
            double y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            samples[i] = y0;
            x2 = x1;
            x1 = x0;
            y2 = y1;
            y1 = y0;
        }
    }

    private void applyNoiseGate(double[] samples, float sampleRate, double threshold,
                                double attackMs, double releaseMs) {
        double attackCoeff = Math.exp(-1.0 / (sampleRate * attackMs / 1000.0));
        double releaseCoeff = Math.exp(-1.0 / (sampleRate * releaseMs / 1000.0));
        double envelope = 0;
        double gain = 0;

        for (int i = 0; i < samples.length; i++) {
            double abs = Math.abs(samples[i]);
            if (abs > envelope) {
                envelope = attackCoeff * envelope + (1.0 - attackCoeff) * abs;
            } else {
                envelope = releaseCoeff * envelope + (1.0 - releaseCoeff) * abs;
            }

            double targetGain = envelope > threshold ? 1.0 : envelope / threshold;
            double smoothing = targetGain > gain ? (1.0 - attackCoeff) : (1.0 - releaseCoeff);
            gain += smoothing * (targetGain - gain);

            samples[i] *= gain;
        }
    }

    private void normalize(double[] samples, double targetPeak) {
        double max = 0;
        for (double s : samples) {
            double abs = Math.abs(s);
            if (abs > max) max = abs;
        }
        if (max > 0.001) {
            double scale = targetPeak / max;
            for (int i = 0; i < samples.length; i++) {
                samples[i] *= scale;
            }
        }
    }
}
