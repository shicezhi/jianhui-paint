package com.jianhui.paint;

/**
 * 笔刷定义：种类 + 颜色 + 粗细 + 不透明度。
 * 只保存状态，真正的绘制在 {@link BrushEngine}。
 */
public class Brush {

    public static final int TYPE_PENCIL = 0;
    public static final int TYPE_MARKER = 1;
    public static final int TYPE_AIRBRUSH = 2;
    public static final int TYPE_HIGHLIGHTER = 3;
    public static final int TYPE_ERASER = 4;
    public static final int TYPE_COUNT = 5;

    public static final int MIN_SIZE = 1;
    public static final int MAX_SIZE = 100;
    public static final int MIN_ALPHA = 1;
    public static final int MAX_ALPHA = 100;

    private int type;
    private int color;
    private float size;
    private int alpha;

    public Brush() {
        this(TYPE_MARKER);
    }

    public Brush(int type) {
        this.color = 0xFF1B1D21;
        int initial = (type < 0 || type >= TYPE_COUNT) ? TYPE_MARKER : type;
        this.type = initial;
        this.size = defaultSize(initial);
        this.alpha = defaultAlpha(initial);
    }

    /**
     * 只切换笔刷种类。**不重置**粗细与不透明度——用户调好的笔触参数应当跨笔刷保留，
     * 否则每次换笔刷都要重新调一遍（旧版本就是每次 setType 都重置，看起来像"调不了粗细"）。
     */
    public final void setType(int type) {
        if (type < 0 || type >= TYPE_COUNT) {
            type = TYPE_MARKER;
        }
        this.type = type;
        this.size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, this.size));
        this.alpha = Math.max(MIN_ALPHA, Math.min(MAX_ALPHA, this.alpha));
    }

    public int getType() {
        return type;
    }

    public int getColor() {
        return color;
    }

    public void setColor(int color) {
        this.color = color;
    }

    public float getSize() {
        return size;
    }

    public void setSize(float size) {
        if (Float.isNaN(size)) {
            size = defaultSize(type);
        }
        this.size = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));
    }

    public int getAlpha() {
        return alpha;
    }

    public void setAlpha(int alpha) {
        this.alpha = Math.max(MIN_ALPHA, Math.min(MAX_ALPHA, alpha));
    }

    public String getName() {
        return nameOf(type);
    }

    public float getAlphaFraction() {
        return alpha / 100f;
    }

    public static String nameOf(int type) {
        switch (type) {
            case TYPE_PENCIL:
                return "铅笔";
            case TYPE_AIRBRUSH:
                return "喷枪";
            case TYPE_HIGHLIGHTER:
                return "荧光笔";
            case TYPE_ERASER:
                return "橡皮";
            case TYPE_MARKER:
            default:
                return "马克笔";
        }
    }

    public static String descriptionOf(int type) {
        switch (type) {
            case TYPE_PENCIL:
                return "细硬边，适合勾线与细节";
            case TYPE_AIRBRUSH:
                return "颗粒散点，适合阴影与过渡";
            case TYPE_HIGHLIGHTER:
                return "半透明叠加，适合高亮标记";
            case TYPE_ERASER:
                return "擦除当前图层的像素";
            case TYPE_MARKER:
            default:
                return "半透明圆头，适合大面积铺色";
        }
    }

    public static float defaultSize(int type) {
        switch (type) {
            case TYPE_PENCIL:
                return 6f;
            case TYPE_AIRBRUSH:
                return 40f;
            case TYPE_HIGHLIGHTER:
                return 36f;
            case TYPE_ERASER:
                return 28f;
            case TYPE_MARKER:
            default:
                return 24f;
        }
    }

    public static int defaultAlpha(int type) {
        switch (type) {
            case TYPE_MARKER:
                return 70;
            case TYPE_AIRBRUSH:
                return 60;
            case TYPE_HIGHLIGHTER:
                return 45;
            case TYPE_PENCIL:
            case TYPE_ERASER:
            default:
                return 100;
        }
    }
}
