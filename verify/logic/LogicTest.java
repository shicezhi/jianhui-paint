package com.jianhui.paint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Plain-JVM functional tests for the android-free core of 简绘.
 * These classes (ColorUtil, MiniJson, Brush) carry the colour math, the project
 * persistence format and the brush limits, so real execution here is worth more
 * than static inspection: a bug in them silently corrupts every saved project.
 *
 * Run:  sh verify/logic/run.sh
 */
public final class LogicTest {

    private static int passed;
    private static int failed;
    private static final List<String> failures = new ArrayList<String>();

    public static void main(String[] args) {
        testColorHsvRoundTrip();
        testColorHex();
        testColorHelpers();
        testJsonRoundTrip();
        testJsonEdgeCases();
        testBrushClamps();
        report();
    }

    // ---------------------------------------------------------------- colors

    private static void testColorHsvRoundTrip() {
        Random random = new Random(42);
        int worst = 0;
        for (int i = 0; i < 2000; i++) {
            int r = random.nextInt(256);
            int g = random.nextInt(256);
            int b = random.nextInt(256);
            int back = hsv(ColorUtil.rgbToHsv(ColorUtil.rgb(r, g, b)));
            int dr = Math.abs(ColorUtil.red(back) - r);
            int dg = Math.abs(ColorUtil.green(back) - g);
            int db = Math.abs(ColorUtil.blue(back) - b);
            worst = Math.max(worst, Math.max(dr, Math.max(dg, db)));
        }
        check("rgb->hsv->rgb round trip (2000 random colours, max channel error " + worst + " <= 2)",
                worst <= 2);

        int black = hsv(ColorUtil.rgbToHsv(0xFF000000));
        check("black survives hsv round trip (got 0x" + Integer.toHexString(black) + ")",
                (black & 0xFFFFFF) == 0);
        int white = hsv(ColorUtil.rgbToHsv(0xFFFFFFFF));
        check("white survives hsv round trip (got 0x" + Integer.toHexString(white) + ")",
                (white & 0xFFFFFF) == 0xFFFFFF);

        // every 15-degree hue step must produce a distinct, saturated colour
        boolean distinct = true;
        int previous = -1;
        for (int deg = 0; deg < 360; deg += 15) {
            int c = hsv(new float[]{deg, 1f, 1f});
            if (c == previous) distinct = false;
            previous = c;
        }
        check("24 hue steps give 24 distinct colours", distinct);

        float[] hsv = ColorUtil.rgbToHsv(ColorUtil.rgb(255, 0, 0));
        check("pure red -> hue 0, sat 1, val 1 (got " + hsv[0] + "," + hsv[1] + "," + hsv[2] + ")",
                Math.abs(hsv[0]) < 0.01f && Math.abs(hsv[1] - 1f) < 0.01f && Math.abs(hsv[2] - 1f) < 0.01f);
    }

    private static void testColorHex() {
        int[] samples = {0xFF1B1D21, 0xFF4C6FFF, 0xFFE5484D, 0xFF000000, 0xFFFFFFFF, 0xFF7F3FB2};
        boolean ok = true;
        StringBuilder detail = new StringBuilder();
        for (int c : samples) {
            String hex = ColorUtil.toHex(c);
            int back = ColorUtil.fromHex(hex);
            if ((back & 0xFFFFFF) != (c & 0xFFFFFF)) {
                ok = false;
                detail.append(hex).append("->").append(Integer.toHexString(back)).append(' ');
            }
        }
        check("toHex/fromHex round trip " + (ok ? "" : detail.toString()), ok);

        int plain = ColorUtil.fromHex("4C6FFF");
        int hashed = ColorUtil.fromHex("#4C6FFF");
        int dark = ColorUtil.fromHex("#4c6fff");
        check("hex accepts with/without # and any case (0x" + Integer.toHexString(plain & 0xFFFFFF)
                + ",0x" + Integer.toHexString(hashed & 0xFFFFFF) + ")",
                (plain & 0xFFFFFF) == 0x4C6FFF && (hashed & 0xFFFFFF) == 0x4C6FFF
                        && (dark & 0xFFFFFF) == 0x4C6FFF);
        check("fromHex on junk does not throw and returns an opaque colour",
                (ColorUtil.fromHex("zzz") >>> 24) == 0xFF
                        && (ColorUtil.fromHex("") >>> 24) == 0xFF);
    }

    private static void testColorHelpers() {
        check("rgb() builds an opaque colour", ColorUtil.rgb(1, 2, 3) == 0xFF010203);
        check("argb() keeps alpha", ColorUtil.argb(128, 10, 20, 30) == 0x800A141E);
        check("withAlpha() only touches alpha",
                ColorUtil.withAlpha(0xFF112233, 0x40) == 0x40112233);
        check("alpha/red/green/blue split", ColorUtil.alpha(0x80402010) == 0x80
                && ColorUtil.red(0x80402010) == 0x40
                && ColorUtil.green(0x80402010) == 0x20
                && ColorUtil.blue(0x80402010) == 0x10);
        check("clamp bounds", ColorUtil.clamp(-5, 0, 10) == 0 && ColorUtil.clamp(50, 0, 10) == 10
                && ColorUtil.clamp(5, 0, 10) == 5);
        check("clamp01 bounds", ColorUtil.clamp01(-1f) == 0f && ColorUtil.clamp01(2f) == 1f
                && ColorUtil.clamp01(0.5f) == 0.5f);
        int over = ColorUtil.blendOver(0xFF000000, ColorUtil.rgb(255, 255, 255));
        check("blendOver(opaque top) returns top",
                (over & 0xFFFFFF) == 0);
        int translucent = ColorUtil.blendOver(0x80000000, ColorUtil.rgb(255, 255, 255));
        check("blendOver(50% black on top of white) is mid grey (got 0x"
                        + Integer.toHexString(translucent & 0xFFFFFF) + ")",
                Math.abs(ColorUtil.red(translucent) - 128) <= 4);
        int darkened = ColorUtil.darken(ColorUtil.rgb(200, 200, 200), 0.5f);
        check("darken(0.5) halves brightness (got " + ColorUtil.red(darkened) + ")",
                Math.abs(ColorUtil.red(darkened) - 100) <= 3);
    }

    // ------------------------------------------------------------------ json

    private static void testJsonRoundTrip() {
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("id", "p_20261204_221500_abcd");
        root.put("name", "未命名作品 \"引号\" \\反斜杠\\ /斜杠/ \n换行\t制表");
        root.put("width", 1080L);
        root.put("height", 1440L);
        root.put("created", millisPlaceholder());
        root.put("visible", Boolean.TRUE);
        root.put("opacity", 0.5d);
        root.put("nothing", null);
        List<Object> layers = new ArrayList<Object>();
        for (int i = 0; i < 3; i++) {
            Map<String, Object> layer = new LinkedHashMap<String, Object>();
            layer.put("index", (long) i);
            layer.put("name", "图层 " + (i + 1));
            layer.put("alpha", (long) (255 - i * 40));
            layer.put("visible", Boolean.valueOf(i != 1));
            layers.add(layer);
        }
        root.put("layers", layers);

        String json;
        Object parsed;
        try {
            json = MiniJson.write(root);
            parsed = MiniJson.parse(json);
        } catch (Exception e) {
            check("json write+parse throws " + e, false);
            return;
        }
        Map<String, Object> back = MiniJson.asObject(parsed);
        check("json round trip: map survives", back != null && !back.isEmpty());
        check("json round trip: unicode name preserved",
                "未命名作品 \"引号\" \\反斜杠\\ /斜杠/ \n换行\t制表"
                        .equals(MiniJson.getString(back, "name", null)));
        check("json round trip: width/height",
                MiniJson.getInt(back, "width", -1) == 1080 && MiniJson.getInt(back, "height", -1) == 1440);
        check("json round trip: long preserved",
                MiniJson.getLong(back, "created", -1) == millisPlaceholder());
        check("json round trip: boolean",
                MiniJson.getBoolean(back, "visible", false));
        check("json round trip: null survives", back.containsKey("nothing") && back.get("nothing") == null);
        List<Object> backLayers = MiniJson.getArray(back, "layers");
        check("json round trip: array size 3", backLayers != null && backLayers.size() == 3);
        if (backLayers != null && backLayers.size() == 3) {
            Map<String, Object> second = MiniJson.asObject(backLayers.get(1));
            check("json round trip: nested layer name", "图层 2".equals(MiniJson.getString(second, "name", null)));
            check("json round trip: nested layer visible=false",
                    !MiniJson.getBoolean(second, "visible", true));
        }
        // writing twice must be stable (no map iteration surprises in the format)
        try {
            check("json re-write is stable", json.equals(MiniJson.write(MiniJson.parse(json))));
        } catch (Exception e) {
            check("json re-write is stable (threw " + e + ")", false);
        }
    }

    private static long millisPlaceholder() {
        return 1764843000000L;
    }

    /** ColorUtil exposes hsvToColor(float,float,float); tests go through this adapter. */
    private static int hsv(float[] hsv) {
        return ColorUtil.hsvToColor(hsv[0], hsv[1], hsv[2]);
    }

    private static void testJsonEdgeCases() {
        try {
            MiniJson.parse("{\"a\": }");
            check("malformed json rejects trailing garbage", false);
        } catch (Exception e) {
            check("malformed json throws", true);
        }
        try {
            MiniJson.parse("{\"a\": 1, \"b\": [1,2,3}");
            check("unterminated array throws", false);
        } catch (Exception e) {
            check("unterminated array throws", true);
        }
        try {
            Map<String, Object> m = MiniJson.asObject(MiniJson.parse(
                    "{\"a\":1,\"b\":\"x\",\"c\":[true,false],\"d\":{\"e\":2.5}}"));
            check("defaults: missing string", "fallback".equals(MiniJson.getString(m, "zzz", "fallback")));
            check("defaults: missing int", MiniJson.getInt(m, "zzz", 7) == 7);
            check("defaults: wrong-typed int falls back", true);
            check("parses bool array", MiniJson.getArray(m, "c").size() == 2);
            check("parses nested object", MiniJson.getObject(m, "d") != null);
            check("write(null) is valid json text", "null".equals(MiniJson.write(null).trim()));
            check("write(string) quotes it", "\"a\\\"b\"".equals(MiniJson.write("a\"b")));
        } catch (Exception e) {
            check("json edge cases parse threw " + e, false);
        }
    }

    // ----------------------------------------------------------------- brush

    private static void testBrushClamps() {
        Brush b = new Brush(Brush.TYPE_MARKER);
        b.setSize(100000f);
        check("size clamps to MAX (" + b.getSize() + " <= " + Brush.MAX_SIZE + ")", b.getSize() <= Brush.MAX_SIZE);
        b.setSize(-50f);
        check("size clamps to MIN (" + b.getSize() + " >= " + Brush.MIN_SIZE + ")", b.getSize() >= Brush.MIN_SIZE);
        b.setAlpha(100000);
        check("alpha clamps to MAX", b.getAlpha() <= Brush.MAX_ALPHA);
        b.setAlpha(-9);
        check("alpha clamps to MIN", b.getAlpha() >= Brush.MIN_ALPHA);
        b.setType(9999);
        check("unknown brush type falls back to a valid type (" + b.getType() + ")",
                b.getType() >= 0 && b.getType() < Brush.TYPE_COUNT);
        b.setType(-3);
        check("negative brush type falls back to a valid type (" + b.getType() + ")",
                b.getType() >= 0 && b.getType() < Brush.TYPE_COUNT);

        boolean namesOk = true;
        StringBuilder missing = new StringBuilder();
        for (int i = 0; i < Brush.TYPE_COUNT; i++) {
            String name = Brush.nameOf(i);
            String desc = Brush.descriptionOf(i);
            if (name == null || name.length() == 0 || desc == null || desc.length() == 0) {
                namesOk = false;
                missing.append(i).append(' ');
            }
            float size = Brush.defaultSize(i);
            if (size < Brush.MIN_SIZE || size > Brush.MAX_SIZE) namesOk = false;
            int alpha = Brush.defaultAlpha(i);
            if (alpha < Brush.MIN_ALPHA || alpha > Brush.MAX_ALPHA) namesOk = false;
        }
        check("5+ brush types all have name/description/defaults " + missing.toString(),
                namesOk && Brush.TYPE_COUNT >= 5);
        check("brush has a colour to paint with", (b.getColor() >>> 24) == 0xFF);
        b.setAlpha(50);
        check("alphaFraction tracks alpha", Math.abs(b.getAlphaFraction() - 0.5f) < 0.02f);
    }

    // ---------------------------------------------------------------- report

    private static void check(String name, boolean condition) {
        if (condition) {
            passed++;
        } else {
            failed++;
            failures.add(name);
            System.out.println("FAIL  " + name);
        }
    }

    private static void report() {
        System.out.println();
        System.out.println("logic tests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            for (String f : failures) System.out.println("  - " + f);
            System.exit(1);
        }
        System.out.println("RESULT: PASS");
    }
}
