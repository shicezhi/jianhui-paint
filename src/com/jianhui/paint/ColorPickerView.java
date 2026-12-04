package com.jianhui.paint;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * 调色板：饱和/明度二维面板 + 色相光谱条 + 最近使用色块。
 * 点的颜色通过 {@link OnColorChangedListener} 即时回调，最终由调用方确认。
 */
public class ColorPickerView extends View {

    public interface OnColorChangedListener {
        void onColorChanged(int color);
    }

    private static final int MAX_RECENT = 6;
    private static final int ZONE_NONE = 0;
    private static final int ZONE_SV = 1;
    private static final int ZONE_HUE = 2;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF svRect = new RectF();
    private final RectF hueRect = new RectF();
    private final RectF swatchRect = new RectF();
    private final RectF tempRect = new RectF();

    private LinearGradient whiteShader;
    private LinearGradient blackShader;
    private LinearGradient hueShader;

    private float hue = 210f;
    private float saturation = 0.72f;
    private float value = 0.92f;
    private int zone = ZONE_NONE;
    private int[] recentColors = new int[0];
    private OnColorChangedListener listener;

    public ColorPickerView(Context context) {
        super(context);
        strokePaint.setStyle(Paint.Style.STROKE);
        setFocusable(true);
        setClickable(true);
    }

    public void setOnColorChangedListener(OnColorChangedListener listener) {
        this.listener = listener;
    }

    public int getColor() {
        return ColorUtil.hsvToColor(hue, saturation, value);
    }

    public float getHue() {
        return hue;
    }

    /** 设置颜色但不触发回调，避免与外部控件互相刷新。 */
    public void setColor(int color) {
        float[] hsv = ColorUtil.rgbToHsv(color);
        if (hsv[1] > 0.0001f) {
            hue = hsv[0];
        }
        saturation = hsv[1];
        value = hsv[2];
        invalidate();
    }

    public void setRecentColors(int[] colors) {
        if (colors == null || colors.length == 0) {
            recentColors = new int[0];
        } else {
            int count = Math.min(MAX_RECENT, colors.length);
            recentColors = new int[count];
            System.arraycopy(colors, 0, recentColors, 0, count);
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        if (width <= 0) {
            width = UiKit.dp(getContext(), 280);
        }
        int svMax = UiKit.dp(getContext(), 320);
        int height = (int) Math.min(width * 0.62f, svMax) + UiKit.dp(getContext(), 86);
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float left = getPaddingLeft() + UiKit.dpf(getContext(), 1);
        float right = w - getPaddingRight() - UiKit.dpf(getContext(), 1);
        if (right <= left) {
            return;
        }
        float top = getPaddingTop() + UiKit.dpf(getContext(), 1);
        float svHeight = Math.min(
                Math.max(UiKit.dpf(getContext(), 90), (right - left) * 0.62f),
                UiKit.dpf(getContext(), 320));
        svRect.set(left, top, right, top + svHeight);
        float hueTop = svRect.bottom + UiKit.dpf(getContext(), 12);
        hueRect.set(left, hueTop, right, hueTop + UiKit.dpf(getContext(), 16));
        float swatchTop = hueRect.bottom + UiKit.dpf(getContext(), 12);
        swatchRect.set(left, swatchTop, right, swatchTop + UiKit.dpf(getContext(), 34));

        whiteShader = new LinearGradient(svRect.left, 0f, svRect.right, 0f,
                0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        blackShader = new LinearGradient(0f, svRect.top, 0f, svRect.bottom,
                0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
        hueShader = new LinearGradient(hueRect.left, 0f, hueRect.right, 0f,
                new int[]{0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF,
                        0xFF0000FF, 0xFFFF00FF, 0xFFFF0000},
                null, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (svRect.width() <= 0f || svRect.height() <= 0f) {
            return;
        }
        float radius = UiKit.dpf(getContext(), 10);

        fillPaint.setShader(null);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(ColorUtil.hsvToColor(hue, 1f, 1f));
        canvas.drawRect(svRect, fillPaint);
        fillPaint.setShader(whiteShader);
        canvas.drawRect(svRect, fillPaint);
        fillPaint.setShader(blackShader);
        canvas.drawRect(svRect, fillPaint);
        fillPaint.setShader(null);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(UiKit.dpf(getContext(), 1));
        strokePaint.setColor(0x33000000);
        canvas.drawRect(svRect, strokePaint);

        float indicatorX = svRect.left + saturation * svRect.width();
        float indicatorY = svRect.top + (1f - value) * svRect.height();
        strokePaint.setStrokeWidth(UiKit.dpf(getContext(), 3));
        strokePaint.setColor(0xFFFFFFFF);
        canvas.drawCircle(indicatorX, indicatorY, UiKit.dpf(getContext(), 8), strokePaint);
        strokePaint.setStrokeWidth(UiKit.dpf(getContext(), 1));
        strokePaint.setColor(0x66000000);
        canvas.drawCircle(indicatorX, indicatorY, UiKit.dpf(getContext(), 9), strokePaint);

        if (hueShader != null) {
            fillPaint.setShader(hueShader);
            canvas.drawRoundRect(hueRect, radius, radius, fillPaint);
            fillPaint.setShader(null);
        }
        float hueX = hueRect.left + (hue / 360f) * hueRect.width();
        strokePaint.setStrokeWidth(UiKit.dpf(getContext(), 3));
        strokePaint.setColor(0xFFFFFFFF);
        canvas.drawLine(hueX, hueRect.top - UiKit.dpf(getContext(), 2),
                hueX, hueRect.bottom + UiKit.dpf(getContext(), 2), strokePaint);
        strokePaint.setStrokeWidth(UiKit.dpf(getContext(), 1));
        strokePaint.setColor(0x55000000);
        canvas.drawLine(hueX, hueRect.top - UiKit.dpf(getContext(), 2),
                hueX, hueRect.bottom + UiKit.dpf(getContext(), 2), strokePaint);

        drawRecent(canvas, radius);
    }

    private void drawRecent(Canvas canvas, float radius) {
        int count = Math.min(MAX_RECENT, recentColors.length);
        if (count <= 0) {
            return;
        }
        float gap = UiKit.dpf(getContext(), 8);
        float cell = Math.min(swatchRect.width() / count - gap, UiKit.dpf(getContext(), 34));
        if (cell <= 0f) {
            return;
        }
        int current = getColor();
        for (int i = 0; i < count; i++) {
            float left = swatchRect.left + i * (cell + gap);
            float top = swatchRect.top;
            tempRect.set(left, top, left + cell, top + cell);
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setShader(null);
            fillPaint.setColor(recentColors[i] | 0xFF000000);
            canvas.drawRoundRect(tempRect, radius, radius, fillPaint);
            boolean selected = (recentColors[i] | 0xFF000000) == current;
            strokePaint.setStrokeWidth(UiKit.dpf(getContext(), selected ? 2 : 1));
            strokePaint.setColor(selected ? UiKit.COLOR_ACCENT : 0x33000000);
            canvas.drawRoundRect(tempRect, radius, radius, strokePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (svRect.contains(x, y)) {
                    zone = ZONE_SV;
                } else if (hueRect.contains(x, y)) {
                    zone = ZONE_HUE;
                } else if (swatchRect.contains(x, y)) {
                    int index = swatchIndexAt(x);
                    if (index >= 0) {
                        setColor(recentColors[index]);
                        notifyChanged();
                    }
                    return true;
                } else {
                    return false;
                }
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                updateFromTouch(x, y);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (zone == ZONE_NONE) {
                    return false;
                }
                updateFromTouch(x, y);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                zone = ZONE_NONE;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            default:
                return true;
        }
    }

    private void updateFromTouch(float x, float y) {
        if (zone == ZONE_SV) {
            float width = svRect.width();
            float height = svRect.height();
            if (width <= 0f || height <= 0f) {
                return;
            }
            saturation = ColorUtil.clamp01((x - svRect.left) / width);
            value = 1f - ColorUtil.clamp01((y - svRect.top) / height);
        } else if (zone == ZONE_HUE) {
            float width = hueRect.width();
            if (width <= 0f) {
                return;
            }
            hue = ColorUtil.clamp01((x - hueRect.left) / width) * 360f;
            if (hue >= 360f) {
                hue = 359.9f;
            }
        } else {
            return;
        }
        invalidate();
        notifyChanged();
    }

    private int swatchIndexAt(float x) {
        int count = Math.min(MAX_RECENT, recentColors.length);
        if (count <= 0) {
            return -1;
        }
        float gap = UiKit.dpf(getContext(), 8);
        float cell = Math.min(swatchRect.width() / count - gap, UiKit.dpf(getContext(), 34));
        if (cell <= 0f) {
            return -1;
        }
        for (int i = 0; i < count; i++) {
            float left = swatchRect.left + i * (cell + gap);
            if (x >= left && x <= left + cell) {
                return i;
            }
        }
        return -1;
    }

    private void notifyChanged() {
        if (listener != null) {
            listener.onColorChanged(getColor());
        }
    }
}
