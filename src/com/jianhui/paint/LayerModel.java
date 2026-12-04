package com.jianhui.paint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;

/**
 * 单个图层：一张 ARGB_8888 位图 + 名称 + 不透明度(0~100) + 可见性。
 */
public class LayerModel {

    public static final int MAX_OPACITY = 100;
    public static final int MAX_LAYERS = 12;

    private String name;
    private Bitmap bitmap;
    private int opacity = 100;
    private boolean visible = true;

    public LayerModel(String name, int width, int height) {
        this(name, createBitmap(width, height));
    }

    public LayerModel(String name, Bitmap bitmap) {
        this.name = (name == null || name.length() == 0) ? "图层" : name;
        if (bitmap == null || bitmap.isRecycled()) {
            this.bitmap = createBitmap(PaintCanvasView.LOGICAL_WIDTH, PaintCanvasView.LOGICAL_HEIGHT);
        } else {
            this.bitmap = bitmap;
        }
    }

    private static Bitmap createBitmap(int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(
                Math.max(1, width), Math.max(1, height), Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.TRANSPARENT);
        return bitmap;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        if (name != null && name.length() > 0) {
            this.name = name;
        }
    }

    public Bitmap getBitmap() {
        return bitmap;
    }

    public void setBitmap(Bitmap bitmap) {
        if (bitmap != null && !bitmap.isRecycled()) {
            this.bitmap = bitmap;
        }
    }

    public int getWidth() {
        return bitmap == null ? 0 : bitmap.getWidth();
    }

    public int getHeight() {
        return bitmap == null ? 0 : bitmap.getHeight();
    }

    public Canvas createCanvas() {
        if (bitmap == null || bitmap.isRecycled()) {
            return null;
        }
        return new Canvas(bitmap);
    }

    public int getOpacity() {
        return opacity;
    }

    public void setOpacity(int opacity) {
        this.opacity = Math.max(0, Math.min(MAX_OPACITY, opacity));
    }

    public boolean isVisible() {
        return visible;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public int getAlpha255() {
        return opacity * 255 / MAX_OPACITY;
    }
}
