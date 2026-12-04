package com.jianhui.paint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;

import java.util.Random;

/**
 * 笔迹绘制引擎：把一条手指轨迹平滑地画到目标位图上。
 * 使用二次贝塞尔（相邻点中点为端点）平滑；喷枪用随机散点。
 * 所有绘制都发生在离屏 Bitmap 的软件 Canvas 上，不依赖硬件加速特性。
 */
public class BrushEngine {

    private static final float MIN_STEP = 0.6f;

    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Random random = new Random(20261204L);

    private Canvas canvas;
    private int type = Brush.TYPE_MARKER;
    private int color = 0xFF1B1D21;
    private float size = 24f;
    private int alpha = 100;

    private boolean started;
    private float lastX;
    private float lastY;
    private float midX;
    private float midY;
    private float strokeWidth = 24f;

    public BrushEngine() {
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        dotPaint.setStyle(Paint.Style.FILL);
    }

    /** 指定本次笔迹要画到哪一张图层位图上。 */
    public void setTarget(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            canvas = null;
        } else {
            canvas = new Canvas(bitmap);
        }
    }

    public void setStyle(int type, int color, float size, int alphaPercent) {
        this.type = type;
        this.color = color;
        this.size = Math.max(Brush.MIN_SIZE, Math.min(Brush.MAX_SIZE, size));
        this.alpha = Math.max(Brush.MIN_ALPHA, Math.min(Brush.MAX_ALPHA, alphaPercent));
        configurePaints();
    }

    private void configurePaints() {
        strokePaint.reset();
        strokePaint.setAntiAlias(type != Brush.TYPE_PENCIL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        strokePaint.setXfermode(null);
        strokePaint.setAlpha(255);

        dotPaint.reset();
        dotPaint.setAntiAlias(true);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(color);

        int baseAlpha = alpha * 255 / 100;
        switch (type) {
            case Brush.TYPE_PENCIL:
                strokeWidth = Math.max(1f, size);
                strokePaint.setColor(color);
                strokePaint.setAlpha(255);
                break;
            case Brush.TYPE_AIRBRUSH:
                strokeWidth = Math.max(1f, size);
                dotPaint.setColor(color);
                dotPaint.setAlpha(Math.max(6, baseAlpha / 7));
                break;
            case Brush.TYPE_HIGHLIGHTER:
                strokeWidth = Math.max(1f, size * 1.6f);
                strokePaint.setColor(color);
                strokePaint.setAlpha(Math.max(8, (int) (baseAlpha * 0.38f)));
                break;
            case Brush.TYPE_ERASER:
                strokeWidth = Math.max(1f, size);
                strokePaint.setColor(0xFFFFFFFF);
                strokePaint.setAlpha(255);
                strokePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
                break;
            case Brush.TYPE_MARKER:
            default:
                strokeWidth = Math.max(1f, size);
                strokePaint.setColor(color);
                strokePaint.setAlpha(Math.max(8, (int) (baseAlpha * 0.62f)));
                break;
        }
    }

    public float getStrokeWidth() {
        return strokeWidth;
    }

    public void begin(float x, float y) {
        if (canvas == null) {
            return;
        }
        lastX = x;
        lastY = y;
        midX = x;
        midY = y;
        started = true;
        if (type == Brush.TYPE_AIRBRUSH) {
            spray(x, y);
        } else {
            canvas.drawPoint(x, y, strokePaint);
        }
    }

    public void moveTo(float x, float y) {
        if (canvas == null) {
            return;
        }
        if (!started) {
            begin(x, y);
            return;
        }
        float dx = x - lastX;
        float dy = y - lastY;
        if (dx * dx + dy * dy < MIN_STEP * MIN_STEP) {
            return;
        }
        if (type == Brush.TYPE_AIRBRUSH) {
            spraySegment(lastX, lastY, x, y);
        } else if (type == Brush.TYPE_ERASER) {
            // 橡皮使用直线分段，避免 CLEAR 与抗锯齿路径叠加产生残留边缘
            canvas.drawLine(lastX, lastY, x, y, strokePaint);
        } else {
            float nextMidX = (lastX + x) / 2f;
            float nextMidY = (lastY + y) / 2f;
            path.reset();
            path.moveTo(midX, midY);
            path.quadTo(lastX, lastY, nextMidX, nextMidY);
            canvas.drawPath(path, strokePaint);
            midX = nextMidX;
            midY = nextMidY;
        }
        lastX = x;
        lastY = y;
    }

    public void end() {
        if (canvas == null) {
            started = false;
            return;
        }
        if (started && type != Brush.TYPE_AIRBRUSH) {
            canvas.drawLine(midX, midY, lastX, lastY, strokePaint);
        }
        started = false;
    }

    private void spray(float x, float y) {
        float radius = Math.max(2f, size * 0.5f);
        float dotRadius = Math.max(0.8f, size * 0.075f);
        int count = (int) Math.max(4f, Math.min(60f, size * 0.6f));
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double distance = Math.sqrt(random.nextDouble()) * radius;
            float px = x + (float) (Math.cos(angle) * distance);
            float py = y + (float) (Math.sin(angle) * distance);
            canvas.drawCircle(px, py, dotRadius, dotPaint);
        }
    }

    private void spraySegment(float x0, float y0, float x1, float y1) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        float spacing = Math.max(1.6f, size * 0.16f);
        int steps = Math.max(1, (int) (distance / spacing));
        for (int i = 1; i <= steps; i++) {
            float t = i / (float) steps;
            spray(x0 + dx * t, y0 + dy * t);
        }
    }
}
