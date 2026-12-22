package com.ctos.buddy.link.sound;

import java.util.Random;

/**
 * A small synthesizer for the designed sounds of the robot: filtered noise, pitch sweeps, frequency
 * modulation and decaying envelopes, mixed into one buffer. Everything is made from plain maths, so there
 * are no sound files to ship, and from a fixed seed, so a sound is the same every time.
 * Modern interface sound is mostly texture (noise, clicks, thuds, sweeps) and little melody, so that is what is here.
 */
final class Synth {
    private final int rate;
    private final float[] mix;
    private final Random random;

    Synth(int rate, int milliseconds, long seed) {
        this.rate = rate;
        this.mix = new float[rate * milliseconds / 1_000];
        this.random = new Random(seed);
    }

    private int at(int milliseconds) {
        return Math.min(mix.length, rate * milliseconds / 1_000);
    }

    /** A sine that glides from one pitch to another (exponentially) with a fast attack and an exponential decay. */
    Synth sweep(int fromHz, int toHz, int startMs, int lengthMs, double amplitude, double decayMs) {
        int start = at(startMs);
        int samples = Math.min(rate * lengthMs / 1_000, mix.length - start);
        double phase = 0;
        for (int index = 0; index < samples; index++) {
            double progress = index / (double) samples;
            double hertz = fromHz * Math.pow(toHz / (double) fromHz, progress);
            phase += 2 * Math.PI * hertz / rate;
            mix[start + index] += (float) (amplitude * envelope(index, samples, decayMs) * Math.sin(phase));
        }
        return this;
    }

    /**
     * Two operator frequency modulation. A ratio that is not whole and a decaying index give the hard,
     * glassy, slightly metallic hit that is the base of most interface sounds of the last years.
     */
    Synth fm(double carrierHz, double ratio, double index, int startMs, int lengthMs, double amplitude, double decayMs) {
        int start = at(startMs);
        int samples = Math.min(rate * lengthMs / 1_000, mix.length - start);
        for (int sample = 0; sample < samples; sample++) {
            double time = sample / (double) rate;
            double decay = Math.exp(-sample * 1_000.0 / rate / decayMs);
            double modulator = Math.sin(2 * Math.PI * carrierHz * ratio * time) * index * decay;
            mix[start + sample] += (float) (amplitude * envelope(sample, samples, decayMs)
                    * Math.sin(2 * Math.PI * carrierHz * time + modulator));
        }
        return this;
    }

    /** Noise through a band pass whose centre glides, e.g. a scan, a breath or a whoosh. */
    Synth noise(int fromHz, int toHz, double quality, int startMs, int lengthMs, double amplitude, double decayMs) {
        int start = at(startMs);
        int samples = Math.min(rate * lengthMs / 1_000, mix.length - start);
        double low = 0;
        double band = 0;
        for (int index = 0; index < samples; index++) {
            double progress = index / (double) samples;
            double centre = fromHz * Math.pow(toHz / (double) fromHz, progress);
            double f = 2 * Math.sin(Math.PI * Math.min(centre, rate / 6.0) / rate);
            double input = random.nextDouble() * 2 - 1;
            low += f * band;
            double high = input - low - band / quality;
            band += f * high;
            mix[start + index] += (float) (amplitude * quality * 0.35 * band
                    * envelope(index, samples, decayMs) * 0.5);
        }
        return this;
    }

    /** A click: a few milliseconds of high passed noise, the "tick" of a switch. */
    Synth tick(int startMs, double amplitude, int lengthMs) {
        int start = at(startMs);
        int samples = Math.min(rate * lengthMs / 1_000, mix.length - start);
        double previous = 0;
        for (int index = 0; index < samples; index++) {
            double input = random.nextDouble() * 2 - 1;
            double high = input - previous;
            previous = input;
            mix[start + index] += (float) (amplitude * 0.5 * high * Math.exp(-index * 5.0 / samples));
        }
        return this;
    }

    /** A thud: a sine that falls fast in pitch, like a relay or a heavy bolt. */
    Synth thud(int fromHz, int toHz, int startMs, int lengthMs, double amplitude) {
        return sweep(fromHz, toHz, startMs, lengthMs, amplitude, lengthMs / 3.0);
    }

    /** Square-ish buzz (odd harmonics) for refusals and alarms: rough, not musical. */
    Synth buzz(double hertz, int startMs, int lengthMs, double amplitude) {
        int start = at(startMs);
        int samples = Math.min(rate * lengthMs / 1_000, mix.length - start);
        for (int index = 0; index < samples; index++) {
            double angle = 2 * Math.PI * hertz * index / rate;
            double wave = Math.sin(angle) + Math.sin(3 * angle) / 3 + Math.sin(5 * angle) / 5 + Math.sin(7 * angle) / 7;
            mix[start + index] += (float) (amplitude * 0.8 * wave * envelope(index, samples, lengthMs * 4.0));
        }
        return this;
    }

    /**
     * A harsh tone: a pulse wave with its harmonics, ring-modulated so that it growls. The pitch is meant to
     * sit where a small speaker is loud (above 150 Hz): the harmonics carry it.
     */
    Synth rough(double hertz, int startMs, int lengthMs, double amplitude, double growlHz, double growlDepth) {
        int start = at(startMs);
        int samples = Math.min(rate * lengthMs / 1_000, mix.length - start);
        for (int index = 0; index < samples; index++) {
            double angle = 2 * Math.PI * hertz * index / rate;
            double wave = 0;
            for (int harmonic = 1; harmonic <= 15; harmonic += 2) {
                wave += Math.sin(harmonic * angle) / Math.sqrt(harmonic);
            }
            double growl = 1 - growlDepth * (0.5 + 0.5 * Math.sin(2 * Math.PI * growlHz * index / rate));
            double edge = Math.min(1, Math.min(index, samples - 1 - index) / (rate * 0.002));
            mix[start + index] += (float) (amplitude * 0.5 * wave * growl * edge);
        }
        return this;
    }

    /** A sampled-and-held, bit-reduced version of itself: digital grit. */
    Synth crush(int holdSamples, int levels) {
        for (int index = 0; index < mix.length; index += holdSamples) {
            float held = Math.round(mix[index] * levels) / (float) levels;
            for (int hold = 0; hold < holdSamples && index + hold < mix.length; hold++) {
                mix[index + hold] = held;
            }
        }
        return this;
    }

    /** Feedback echoes that die away: the room of the sound. Cheap and enough for the short sounds. */
    Synth echo(int delayMs, double feedback, int repeats) {
        int delay = at(delayMs);
        for (int repeat = 1; repeat <= repeats; repeat++) {
            double gain = Math.pow(feedback, repeat);
            for (int index = mix.length - 1; index >= delay * repeat; index--) {
                mix[index] += (float) (mix[index - delay * repeat] * gain * 0.6);
            }
        }
        return this;
    }

    /** Mixes in a loop of another synth at the given time. */
    Synth add(Synth other, int startMs) {
        int start = at(startMs);
        for (int index = 0; index < other.mix.length && start + index < mix.length; index++) {
            mix[start + index] += other.mix[index];
        }
        return this;
    }

    /** Slow volume wobble of the whole buffer, from 1 down to 1 - depth. */
    Synth tremolo(double hertz, double depth) {
        for (int index = 0; index < mix.length; index++) {
            double wave = 0.5 + 0.5 * Math.sin(2 * Math.PI * hertz * index / rate);
            mix[index] *= (float) (1 - depth * (1 - wave));
        }
        return this;
    }

    /** 16 bit little endian PCM scaled so that the loudest sample reaches peak, with a short fade at both ends. */
    byte[] pcm(int peak) {
        float loudest = 0;
        for (float value : mix) {
            loudest = Math.max(loudest, Math.abs(value));
        }
        double scale = loudest == 0 ? 0 : peak / (double) loudest;
        int fade = Math.max(1, rate / 400);
        byte[] pcm = new byte[mix.length * 2];
        for (int index = 0; index < mix.length; index++) {
            double edge = Math.min(1, Math.min(index, mix.length - 1 - index) / (double) fade);
            int value = (int) Math.round(mix[index] * scale * edge);
            pcm[index * 2] = (byte) value;
            pcm[index * 2 + 1] = (byte) (value >> 8);
        }
        return pcm;
    }

    /** Attack of 1.5 ms, then an exponential decay, then a short release so that a sound never ends on a step. */
    private double envelope(int index, int samples, double decayMs) {
        double attack = Math.min(1, index / (rate * 0.0015));
        double decay = Math.exp(-index * 1_000.0 / rate / decayMs);
        double release = Math.min(1, (samples - 1 - index) / (rate * 0.004));
        return attack * decay * release;
    }
}
