package com.jianhui.paint;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * 纯 Canvas/Path 自绘图标按钮，不使用任何图片资源或 emoji。
 */
public class IconButton extends View {

    public enum Icon {
        BRUSH, PALETTE, LAYERS, TEXT, UNDO, REDO, SAVE, GALLERY, MORE,
        ERASER, PLUS, TRASH, UP, DOWN, MERGE, EYE, EYE_OFF, CLOSE, CHECK, EDIT, CLEAR
    }

    private Icon icon = Icon.MORE;
    private int tintColor = 0xFF3C4250;
    private boolean active;
    private boolean backgroundVisible;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF arcRect = new RectF();
    private final RectF bgRect = new RectF();

    public IconButton(Context context) {
        super(context);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(0.085f);
        fillPaint.setStyle(Paint.Style.FILL);
        bgPaint.setStyle(Paint.Style.FILL);
        setClickable(true);
        setFocusable(true);
        setBackground(UiKit.ripple(0x224C6FFF));
    }

    public void setIcon(Icon icon) {
        this.icon = icon == null ? Icon.MORE : icon;
        invalidate();
    }

    public Icon getIcon() {
        return icon;
    }

    public void setTintColor(int tintColor) {
        this.tintColor = tintColor;
        invalidate();
    }

    public void setActive(boolean active) {
        this.active = active;
        invalidate();
    }

    public boolean isActive() {
        return active;
    }

    public void setBackgroundVisible(boolean visible) {
        this.backgroundVisible = visible;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int defaultSize = UiKit.dp(getContext(), 40);
        int width = resolveSize(defaultSize, widthMeasureSpec);
        int height = resolveSize(defaultSize, heightMeasureSpec);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        int size = Math.min(width, height);
        if (size <= 0) {
            return;
        }
        if (active || backgroundVisible) {
            float pad = size * 0.06f;
            bgRect.set(pad, pad, width - pad, height - pad);
            bgPaint.setColor(active ? UiKit.COLOR_ACCENT_SOFT : 0x0F4C6FFF);
            canvas.drawRoundRect(bgRect, size * 0.3f, size * 0.3f, bgPaint);
        }
        int color = isEnabled() ? (active ? UiKit.COLOR_ACCENT : tintColor) : UiKit.COLOR_MUTED;
        paint.setColor(color);
        fillPaint.setColor(color);

        int save = canvas.save();
        canvas.translate(width / 2f, height / 2f);
        float scale = size * 0.56f;
        canvas.scale(scale, scale);
        drawIcon(canvas);
        canvas.restoreToCount(save);
    }

    private void drawIcon(Canvas canvas) {
        paint.setStrokeWidth(0.085f);
        switch (icon) {
            case BRUSH:
                drawBrush(canvas);
                break;
            case ERASER:
                drawEraser(canvas);
                break;
            case PALETTE:
                drawPalette(canvas);
                break;
            case LAYERS:
                drawLayers(canvas);
                break;
            case TEXT:
                drawTextIcon(canvas);
                break;
            case UNDO:
                drawCircularArrow(canvas, 160f, 250f, false);
                break;
            case REDO:
                drawCircularArrow(canvas, 160f, 250f, true);
                break;
            case SAVE:
                drawSave(canvas);
                break;
            case GALLERY:
                drawGallery(canvas);
                break;
            case MORE:
                drawMore(canvas);
                break;
            case PLUS:
                canvas.drawLine(0f, -0.34f, 0f, 0.34f, paint);
                canvas.drawLine(-0.34f, 0f, 0.34f, 0f, paint);
                break;
            case TRASH:
                drawTrash(canvas);
                break;
            case UP:
                canvas.drawLine(-0.28f, 0.10f, 0f, -0.18f, paint);
                canvas.drawLine(0f, -0.18f, 0.28f, 0.10f, paint);
                break;
            case DOWN:
                canvas.drawLine(-0.28f, -0.10f, 0f, 0.18f, paint);
                canvas.drawLine(0f, 0.18f, 0.28f, -0.10f, paint);
                break;
            case MERGE:
                drawMerge(canvas);
                break;
            case EYE:
                drawEye(canvas, false);
                break;
            case EYE_OFF:
                drawEye(canvas, true);
                break;
            case CLOSE:
                canvas.drawLine(-0.28f, -0.28f, 0.28f, 0.28f, paint);
                canvas.drawLine(0.28f, -0.28f, -0.28f, 0.28f, paint);
                break;
            case CHECK:
                path.reset();
                path.moveTo(-0.32f, 0.02f);
                path.lineTo(-0.08f, 0.26f);
                path.lineTo(0.32f, -0.24f);
                canvas.drawPath(path, paint);
                break;
            case EDIT:
                drawEdit(canvas);
                break;
            case CLEAR:
                canvas.drawCircle(0f, 0f, 0.34f, paint);
                canvas.drawLine(-0.24f, 0.24f, 0.24f, -0.24f, paint);
                break;
            default:
                drawMore(canvas);
                break;
        }
    }

    private void drawBrush(Canvas canvas) {
        path.reset();
        path.moveTo(-0.15f, -0.44f);
        path.lineTo(0.15f, -0.44f);
        path.lineTo(0.15f, 0.04f);
        path.lineTo(0f, 0.44f);
        path.lineTo(-0.15f, 0.04f);
        path.close();
        canvas.drawPath(path, paint);
        canvas.drawLine(-0.15f, -0.10f, 0.15f, -0.10f, paint);
    }

    private void drawEraser(Canvas canvas) {
        path.reset();
        path.moveTo(-0.36f, 0.20f);
        path.lineTo(-0.10f, -0.32f);
        path.lineTo(0.34f, -0.32f);
        path.lineTo(0.10f, 0.20f);
        path.close();
        canvas.drawPath(path, paint);
        canvas.drawLine(-0.36f, 0.36f, 0.36f, 0.36f, paint);
    }

    private void drawPalette(Canvas canvas) {
        canvas.drawCircle(0f, 0f, 0.36f, paint);
        fillPaint.setColor(paint.getColor());
        canvas.drawCircle(-0.15f, -0.06f, 0.055f, fillPaint);
        canvas.drawCircle(0.01f, -0.19f, 0.055f, fillPaint);
        canvas.drawCircle(0.17f, -0.01f, 0.055f, fillPaint);
    }

    private void drawLayers(Canvas canvas) {
        path.reset();
        path.moveTo(0f, -0.44f);
        path.lineTo(0.40f, -0.18f);
        path.lineTo(0f, 0.08f);
        path.lineTo(-0.40f, -0.18f);
        path.close();
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(-0.40f, -0.02f);
        path.lineTo(0f, 0.24f);
        path.lineTo(0.40f, -0.02f);
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(-0.40f, 0.16f);
        path.lineTo(0f, 0.42f);
        path.lineTo(0.40f, 0.16f);
        canvas.drawPath(path, paint);
    }

    private void drawTextIcon(Canvas canvas) {
        canvas.drawLine(-0.32f, 0.34f, 0f, -0.36f, paint);
        canvas.drawLine(0f, -0.36f, 0.32f, 0.34f, paint);
        canvas.drawLine(-0.18f, 0.10f, 0.18f, 0.10f, paint);
    }

    private void drawCircularArrow(Canvas canvas, float startDegrees, float sweepDegrees, boolean mirror) {
        int save = canvas.save();
        if (mirror) {
            canvas.scale(-1f, 1f);
        }
        arcRect.set(-0.34f, -0.34f, 0.34f, 0.34f);
        canvas.drawArc(arcRect, startDegrees, sweepDegrees, false, paint);

        float angle = startDegrees;
        double radians = Math.toRadians(angle);
        float radius = 0.34f;
        float px = radius * (float) Math.cos(radians);
        float py = radius * (float) Math.sin(radians);
        double tangentRadians = Math.toRadians(angle + (sweepDegrees >= 0f ? 90f : -90f));
        float tx = (float) Math.cos(tangentRadians);
        float ty = (float) Math.sin(tangentRadians);
        float nx = px / radius;
        float ny = py / radius;
        float tipX = px + tx * 0.18f;
        float tipY = py + ty * 0.18f;
        float baseX = px - tx * 0.03f;
        float baseY = py - ty * 0.03f;
        path.reset();
        path.moveTo(tipX, tipY);
        path.lineTo(baseX + nx * 0.12f, baseY + ny * 0.12f);
        path.lineTo(baseX - nx * 0.12f, baseY - ny * 0.12f);
        path.close();
        canvas.drawPath(path, fillPaint);
        canvas.restoreToCount(save);
    }

    private void drawSave(Canvas canvas) {
        bgRect.set(-0.34f, -0.36f, 0.34f, 0.36f);
        canvas.drawRoundRect(bgRect, 0.08f, 0.08f, paint);
        bgRect.set(-0.02f, -0.36f, 0.24f, -0.08f);
        canvas.drawRect(bgRect, paint);
        bgRect.set(-0.22f, 0.06f, 0.22f, 0.36f);
        canvas.drawRect(bgRect, paint);
    }

    private void drawGallery(Canvas canvas) {
        bgRect.set(-0.38f, -0.32f, 0.38f, 0.32f);
        canvas.drawRoundRect(bgRect, 0.07f, 0.07f, paint);
        fillPaint.setColor(paint.getColor());
        canvas.drawCircle(-0.17f, -0.12f, 0.06f, fillPaint);
        path.reset();
        path.moveTo(-0.30f, 0.22f);
        path.lineTo(-0.10f, -0.02f);
        path.lineTo(0.04f, 0.12f);
        path.lineTo(0.16f, 0.0f);
        path.lineTo(0.32f, 0.22f);
        canvas.drawPath(path, paint);
    }

    private void drawMore(Canvas canvas) {
        fillPaint.setColor(paint.getColor());
        canvas.drawCircle(-0.26f, 0f, 0.07f, fillPaint);
        canvas.drawCircle(0f, 0f, 0.07f, fillPaint);
        canvas.drawCircle(0.26f, 0f, 0.07f, fillPaint);
    }

    private void drawTrash(Canvas canvas) {
        canvas.drawLine(-0.34f, -0.26f, 0.34f, -0.26f, paint);
        canvas.drawLine(-0.12f, -0.26f, -0.10f, -0.36f, paint);
        canvas.drawLine(-0.10f, -0.36f, 0.10f, -0.36f, paint);
        canvas.drawLine(0.10f, -0.36f, 0.12f, -0.26f, paint);
        path.reset();
        path.moveTo(-0.24f, -0.26f);
        path.lineTo(-0.19f, 0.34f);
        path.lineTo(0.19f, 0.34f);
        path.lineTo(0.24f, -0.26f);
        canvas.drawPath(path, paint);
        canvas.drawLine(-0.06f, -0.12f, -0.04f, 0.22f, paint);
        canvas.drawLine(0.06f, -0.12f, 0.04f, 0.22f, paint);
    }

    private void drawMerge(Canvas canvas) {
        canvas.drawLine(-0.22f, -0.34f, -0.22f, 0.10f, paint);
        canvas.drawLine(-0.22f, 0.10f, -0.34f, -0.02f, paint);
        canvas.drawLine(-0.22f, 0.10f, -0.10f, -0.02f, paint);
        canvas.drawLine(0.22f, -0.34f, 0.22f, 0.10f, paint);
        canvas.drawLine(0.22f, 0.10f, 0.10f, -0.02f, paint);
        canvas.drawLine(0.22f, 0.10f, 0.34f, -0.02f, paint);
        canvas.drawLine(-0.34f, 0.32f, 0.34f, 0.32f, paint);
    }

    private void drawEye(Canvas canvas, boolean off) {
        path.reset();
        path.moveTo(-0.40f, 0f);
        path.quadTo(0f, -0.34f, 0.40f, 0f);
        path.quadTo(0f, 0.34f, -0.40f, 0f);
        canvas.drawPath(path, paint);
        fillPaint.setColor(paint.getColor());
        canvas.drawCircle(0f, 0f, 0.10f, fillPaint);
        if (off) {
            paint.setStrokeWidth(0.11f);
            canvas.drawLine(-0.38f, 0.34f, 0.38f, -0.34f, paint);
            paint.setStrokeWidth(0.085f);
        }
    }

    private void drawEdit(Canvas canvas) {
        path.reset();
        path.moveTo(-0.36f, 0.36f);
        path.lineTo(-0.28f, 0.10f);
        path.lineTo(0.20f, -0.34f);
        path.lineTo(0.34f, -0.20f);
        path.lineTo(-0.14f, 0.24f);
        path.close();
        canvas.drawPath(path, paint);
        canvas.drawLine(-0.36f, 0.36f, -0.14f, 0.24f, paint);
    }
}
