package com.jianhui.paint;

/**
 * 纯 Java 颜色工具类，不依赖任何 android 类，便于单元测试。
 * 颜色统一使用 ARGB int；HSV 中 hue 为 0~360 度，sat/val 为 0~1。
 */
public final class ColorUtil {

    private ColorUtil() {
    }

    public static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    public static float clamp01(float value) {
        if (value < 0f) {
            return 0f;
        }
        if (value > 1f) {
            return 1f;
        }
        return value;
    }

    public static int argb(int alpha, int red, int green, int blue) {
        return (clamp(alpha, 0, 255) << 24)
                | (clamp(red, 0, 255) << 16)
                | (clamp(green, 0, 255) << 8)
                | clamp(blue, 0, 255);
    }

    public static int rgb(int red, int green, int blue) {
        return argb(255, red, green, blue);
    }

    public static int alpha(int color) {
        return (color >>> 24) & 0xFF;
    }

    public static int red(int color) {
        return (color >>> 16) & 0xFF;
    }

    public static int green(int color) {
        return (color >>> 8) & 0xFF;
    }

    public static int blue(int color) {
        return color & 0xFF;
    }

    public static int withAlpha(int color, int alpha) {
        return (clamp(alpha, 0, 255) << 24) | (color & 0x00FFFFFF);
    }

    /** 返回 {hue(0~360), saturation(0~1), value(0~1)}。 */
    public static float[] rgbToHsv(int color) {
        float r = red(color) / 255f;
        float g = green(color) / 255f;
        float b = blue(color) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float hue = 0f;
        if (delta > 0.000001f) {
            if (max == r) {
                hue = 60f * (((g - b) / delta) % 6f);
            } else if (max == g) {
                hue = 60f * (((b - r) / delta) + 2f);
            } else {
                hue = 60f * (((r - g) / delta) + 4f);
            }
        }
        if (hue < 0f) {
            hue += 360f;
        }
        float sat = max <= 0.000001f ? 0f : delta / max;
        return new float[]{hue, sat, max};
    }

    public static int hsvToColor(float hue, float sat, float val) {
        return hsvToColor(hue, sat, val, 255);
    }

    public static int hsvToColor(float hue, float sat, float val, int alpha) {
        float h = hue % 360f;
        if (h < 0f) {
            h += 360f;
        }
        float s = clamp01(sat);
        float v = clamp01(val);
        float c = v * s;
        float hp = h / 60f;
        float x = c * (1f - Math.abs((hp % 2f) - 1f));
        float r = 0f;
        float g = 0f;
        float b = 0f;
        int sector = (int) Math.floor(hp);
        if (sector < 0) {
            sector += 6;
        }
        if (sector > 5) {
            sector = 5;
        }
        switch (sector) {
            case 0:
                r = c;
                g = x;
                break;
            case 1:
                r = x;
                g = c;
                break;
            case 2:
                g = c;
                b = x;
                break;
            case 3:
                g = x;
                b = c;
                break;
            case 4:
                r = x;
                b = c;
                break;
            default:
                r = c;
                b = x;
                break;
        }
        float m = v - c;
        return argb(alpha,
                Math.round((r + m) * 255f),
                Math.round((g + m) * 255f),
                Math.round((b + m) * 255f));
    }

    /** 返回 "#RRGGBB"（不含 alpha，大写）。 */
    public static String toHex(int color) {
        int r = red(color);
        int g = green(color);
        int b = blue(color);
        String rs = Integer.toHexString(r).toUpperCase(java.util.Locale.US);
        String gs = Integer.toHexString(g).toUpperCase(java.util.Locale.US);
        String bs = Integer.toHexString(b).toUpperCase(java.util.Locale.US);
        if (rs.length() < 2) {
            rs = "0" + rs;
        }
        if (gs.length() < 2) {
            gs = "0" + gs;
        }
        if (bs.length() < 2) {
            bs = "0" + bs;
        }
        return "#" + rs + gs + bs;
    }

    /** 解析 #RRGGBB / RRGGBB / #RGB / RGB，返回不透明颜色；非法返回 -1。 */
    public static int fromHex(String text) {
        if (text == null) {
            return -1;
        }
        String value = text.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        if (value.length() == 3) {
            value = new StringBuilder()
                    .append(value.charAt(0)).append(value.charAt(0))
                    .append(value.charAt(1)).append(value.charAt(1))
                    .append(value.charAt(2)).append(value.charAt(2))
                    .toString();
        }
        if (value.length() != 6) {
            return -1;
        }
        try {
            int rgb = Integer.parseInt(value, 16);
            return 0xFF000000 | rgb;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** 把半透明颜色按公式混合到不透明底色上，用于预览。 */
    public static int blendOver(int top, int bottom) {
        int a = alpha(top);
        if (a >= 255) {
            return 0xFF000000 | (top & 0x00FFFFFF);
        }
        float af = a / 255f;
        int r = Math.round(red(top) * af + red(bottom) * (1f - af));
        int g = Math.round(green(top) * af + green(bottom) * (1f - af));
        int b = Math.round(blue(top) * af + blue(bottom) * (1f - af));
        return rgb(r, g, b);
    }

    public static int darken(int color, float factor) {
        float f = clamp01(factor);
        return argb(alpha(color),
                Math.round(red(color) * f),
                Math.round(green(color) * f),
                Math.round(blue(color) * f));
    }
}
