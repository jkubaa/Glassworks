package app.glassworks.extension.tidal.player;

import android.util.Half;

/** Reads Compose's packed {@code Color} longs. */
final class ColorUtil {

    private ColorUtil() {
    }

    /** Alpha, 0 to 1. */
    static float alpha(long color) {
        if ((color & 0x3FL) == 0L) {
            return ((color >>> 56) & 0xFF) / 255f;
        }
        return ((color >>> 6) & 0x3FF) / 1023f;
    }

    /**
     * The color as an ARGB int. sRGB colors (TIDAL's artwork colors) are exact; colors in other
     * color spaces keep their components without conversion, which is close enough for a tint.
     */
    static int argb(long color) {
        if ((color & 0x3FL) == 0L) {
            return (int) (color >>> 32);
        }
        int a = Math.round(alpha(color) * 255f);
        int r = channel(Half.toFloat((short) ((color >>> 48) & 0xFFFF)));
        int g = channel(Half.toFloat((short) ((color >>> 32) & 0xFFFF)));
        int b = channel(Half.toFloat((short) ((color >>> 16) & 0xFFFF)));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int channel(float value) {
        return Math.round(Math.max(0f, Math.min(1f, value)) * 255f);
    }
}
