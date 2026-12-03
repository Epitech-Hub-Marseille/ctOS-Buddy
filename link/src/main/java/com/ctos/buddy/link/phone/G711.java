package com.ctos.buddy.link.phone;

/** The two telephone codecs every SIP server speaks (ITU-T G.711), one byte per sample at 8 kHz. */
final class G711 {
    static final int PAYLOAD_ULAW = 0;
    static final int PAYLOAD_ALAW = 8;

    private static final int ULAW_BIAS = 0x84;
    private static final int ULAW_CLIP = 32_635;
    private static final int ALAW_INVERSION = 0x55;
    private static final int SIGN = 0x80;
    private static final int SEGMENTS = 8;

    private G711() {
    }

    static byte encode(short sample, int payloadType) {
        return payloadType == PAYLOAD_ALAW ? encodeAlaw(sample) : encodeUlaw(sample);
    }

    static short decode(byte value, int payloadType) {
        return payloadType == PAYLOAD_ALAW ? decodeAlaw(value) : decodeUlaw(value);
    }

    private static byte encodeUlaw(int sample) {
        int sign = sample < 0 ? SIGN : 0;
        int magnitude = Math.min(Math.abs(sample), ULAW_CLIP) + ULAW_BIAS;
        int exponent = 31 - Integer.numberOfLeadingZeros(magnitude) - 7;
        int mantissa = (magnitude >> (exponent + 3)) & 0x0F;
        return (byte) ~(sign | (exponent << 4) | mantissa);
    }

    private static short decodeUlaw(byte value) {
        int bits = ~value & 0xFF;
        int exponent = (bits >> 4) & 0x07;
        int magnitude = (((bits & 0x0F) << 3) + ULAW_BIAS << exponent) - ULAW_BIAS;
        return (short) ((bits & SIGN) != 0 ? -magnitude : magnitude);
    }

    private static byte encodeAlaw(int sample) {
        int sign = sample >= 0 ? SIGN : 0;
        int magnitude = Math.min(sample >= 0 ? sample : -sample - 1, Short.MAX_VALUE);
        int exponent = Math.max(0, Math.min(SEGMENTS - 1, 31 - Integer.numberOfLeadingZeros(magnitude | 1) - 7));
        int mantissa = (magnitude >> (exponent == 0 ? 4 : exponent + 3)) & 0x0F;
        return (byte) ((sign | (exponent << 4) | mantissa) ^ ALAW_INVERSION);
    }

    private static short decodeAlaw(byte value) {
        int bits = (value ^ ALAW_INVERSION) & 0xFF;
        int exponent = (bits >> 4) & 0x07;
        int magnitude = ((bits & 0x0F) << 4) + 8;
        if (exponent > 0) {
            magnitude = (magnitude + 0x100) << (exponent - 1);
        }
        return (short) ((bits & SIGN) != 0 ? magnitude : -magnitude);
    }
}
