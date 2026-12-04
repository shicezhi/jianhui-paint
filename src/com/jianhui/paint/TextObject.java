package com.jianhui.paint;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;

/**
 * 浮在画布上的文本对象：可拖动、可编辑、可删除，确认后合并进当前图层。
 * 坐标为画布逻辑坐标，x 为左边，y 为首行基线。
 */
public class TextObject {

    public static final float MIN_TEXT_SIZE = 12f;
    public static final float MAX_TEXT_SIZE = 160f;
    private static final float LINE_SPACING = 1.28f;
    private static final float HIT_PADDING = 18f;

    private String text;
    private float x;
    private float y;
    private int color;
    private float textSize;
    /** 自动换行用的页面宽度（逻辑像素），随作品画布尺寸变化 */
    private float pageWidth = PaintCanvasView.LOGICAL_WIDTH;

    private final RectF bounds = new RectF();
    private String[] lines = new String[]{""};

    public TextObject(String text, float x, float y, int color, float textSize) {
        this.text = text == null ? "" : text;
        this.x = x;
        this.y = y;
        this.color = color;
        setTextSize(textSize);
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text == null ? "" : text;
    }

    public float getX() {
        return x;
    }

    public float getY() {
        return y;
    }

    public void setPosition(float x, float y) {
        this.x = x;
        this.y = y;
    }

    public void moveBy(float dx, float dy) {
        this.x += dx;
        this.y += dy;
    }

    public int getColor() {
        return color;
    }

    public void setColor(int color) {
        this.color = color;
    }

    public float getTextSize() {
        return textSize;
    }

    public void setPageWidth(float width) {
        if (width > 0) {
            this.pageWidth = width;
        }
    }

    public void setTextSize(float textSize) {
        if (Float.isNaN(textSize)) {
            textSize = 48f;
        }
        this.textSize = Math.max(MIN_TEXT_SIZE, Math.min(MAX_TEXT_SIZE, textSize));
    }

    public RectF getBounds() {
        return new RectF(bounds);
    }

    public boolean hasContent() {
        return text != null && text.trim().length() > 0;
    }

    /** 用给定画笔把文字画到画布上（同时更新包围盒）。 */
    public void draw(Canvas canvas, Paint paint) {
        if (canvas == null || paint == null) {
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setAntiAlias(true);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(textSize);
        paint.setColor(color);
        paint.setAlpha(255);

        layoutLines(paint);
        float lineHeight = textSize * LINE_SPACING;
        float maxWidth = 0f;
        for (int i = 0; i < lines.length; i++) {
            maxWidth = Math.max(maxWidth, paint.measureText(lines[i]));
        }
        float top = y + paint.ascent();
        float bottom = y + paint.descent() + (lines.length - 1) * lineHeight;
        bounds.set(x, top, x + maxWidth, bottom);
        for (int i = 0; i < lines.length; i++) {
            canvas.drawText(lines[i], x, y + i * lineHeight, paint);
        }
    }

    public boolean contains(float px, float py) {
        return px >= bounds.left - HIT_PADDING
                && px <= bounds.right + HIT_PADDING
                && py >= bounds.top - HIT_PADDING
                && py <= bounds.bottom + HIT_PADDING;
    }

    /** 按画布宽度做逐字换行，保留用户输入的显式换行。 */
    private void layoutLines(Paint paint) {
        String content = text == null ? "" : text;
        ArrayList<String> output = new ArrayList<String>();
        String[] paragraphs = content.split("\n", -1);
        float maxWidth = Math.max(160f, pageWidth - 120f);
        for (int p = 0; p < paragraphs.length; p++) {
            String paragraph = paragraphs[p];
            if (paragraph.length() == 0) {
                output.add("");
                continue;
            }
            StringBuilder builder = new StringBuilder(paragraph.length());
            float lineWidth = 0f;
            for (int i = 0; i < paragraph.length(); i++) {
                char c = paragraph.charAt(i);
                float charWidth = paint.measureText(String.valueOf(c));
                if (lineWidth + charWidth > maxWidth && builder.length() > 0) {
                    output.add(builder.toString());
                    builder.setLength(0);
                    lineWidth = 0f;
                }
                builder.append(c);
                lineWidth += charWidth;
            }
            if (builder.length() > 0) {
                output.add(builder.toString());
            }
        }
        if (output.isEmpty()) {
            output.add("");
        }
        lines = output.toArray(new String[output.size()]);
    }
}
