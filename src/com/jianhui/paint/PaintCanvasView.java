package com.jianhui.paint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;

/**
 * 画布视图：负责等比缩放显示、手指绘线、图层合成、撤销/重做、文本框操作。
 * 画布逻辑尺寸随作品而定：竖构图 1080x1440、横构图 1440x1080（见 MainActivity.decideCanvasSize）。
 * 屏幕内等比缩放居中。
 */
public class PaintCanvasView extends View {

    /** 竖构图默认尺寸（也是历史作品的尺寸） */
    public static final int LOGICAL_WIDTH = 1080;
    public static final int LOGICAL_HEIGHT = 1440;
    /** 横构图默认尺寸 */
    public static final int LANDSCAPE_WIDTH = 1440;
    public static final int LANDSCAPE_HEIGHT = 1080;

    private static final int MAX_HISTORY = 12;
    // 撤销/重做保存原始像素（不压缩），撤销与重做共享一份字节预算：
    // 全画布一张约 6.2MB，32MB 约可保留 5 步（撤销时快照在两个栈之间迁移，不重复占用）
    private static final int HISTORY_BYTES_LIMIT = 32 * 1024 * 1024;

    public interface Listener {
        void onHistoryChanged(boolean canUndo, boolean canRedo);

        void onPendingTextChanged(boolean hasPendingText);
    }

    private static final class Snapshot {
        final int layerIndex;
        final int width;
        final int height;
        final int[] pixels;

        Snapshot(int layerIndex, int width, int height, int[] pixels) {
            this.layerIndex = layerIndex;
            this.width = width;
            this.height = height;
            this.pixels = pixels;
        }

        int byteSize() {
            return pixels == null ? 0 : pixels.length * 4;
        }
    }

    private LayerStack stack;
    /** 当前作品的画布尺寸（由 LayerStack 决定，横/竖构图不同） */
    private int canvasWidth = LOGICAL_WIDTH;
    private int canvasHeight = LOGICAL_HEIGHT;
    private final BrushEngine engine = new BrushEngine();
    private Brush brush = new Brush(Brush.TYPE_MARKER);

    private final Paint layerPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint pagePaint = new Paint();
    private final Paint pageBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final RectF pageRect = new RectF();
    private final RectF shadowRect = new RectF();
    private float viewScale = 1f;
    private float originX;
    private float originY;

    private boolean drawing;
    private boolean draggingText;
    private float lastTouchX;
    private float lastTouchY;

    private TextObject pendingText;
    private Listener listener;

    private final ArrayList<Snapshot> undoStack = new ArrayList<Snapshot>();
    private final ArrayList<Snapshot> redoStack = new ArrayList<Snapshot>();
    private int undoBytes;
    private int redoBytes;
    private Snapshot pendingSnapshot;

    public PaintCanvasView(Context context) {
        super(context);
        setFocusable(true);
        setClickable(true);
        pagePaint.setColor(Color.WHITE);
        pagePaint.setStyle(Paint.Style.FILL);
        pageBorderPaint.setStyle(Paint.Style.STROKE);
        pageBorderPaint.setStrokeWidth(1f);
        pageBorderPaint.setColor(0xFFE6E8EC);
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0x14000000);
        layerPaint.setFilterBitmap(true);
        engine.setStyle(brush.getType(), brush.getColor(), brush.getSize(), brush.getAlpha());
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public LayerStack getLayerStack() {
        return stack;
    }

    public Brush getBrush() {
        return brush;
    }

    public void setBrush(Brush brush) {
        if (brush == null) {
            return;
        }
        this.brush = brush;
        engine.setStyle(brush.getType(), brush.getColor(), brush.getSize(), brush.getAlpha());
    }

    /** 载入新作品/新画布时调用，清空历史记录。 */
    public void setLayerStack(LayerStack stack) {
        this.stack = stack;
        if (stack != null) {
            canvasWidth = Math.max(1, stack.getWidth());
            canvasHeight = Math.max(1, stack.getHeight());
        }
        pendingText = null;
        draggingText = false;
        drawing = false;
        pendingSnapshot = null;
        undoStack.clear();
        redoStack.clear();
        undoBytes = 0;
        redoBytes = 0;
        LayerModel active = stack == null ? null : stack.getActive();
        engine.setTarget(active == null ? null : active.getBitmap());
        invalidate();
        notifyHistory();
        notifyPendingText();
    }

    public int getCanvasWidth() {
        return canvasWidth;
    }

    public int getCanvasHeight() {
        return canvasHeight;
    }

    /** 图层结构或活动图层变化后刷新显示。 */
    public void onLayerDataChanged() {
        LayerModel active = stack == null ? null : stack.getActive();
        engine.setTarget(active == null ? null : active.getBitmap());
        invalidate();
    }

    public void clearActiveLayer() {
        if (stack == null || stack.getActive() == null) {
            return;
        }
        captureUndo();
        stack.clearActive();
        invalidate();
        notifyHistory();
    }

    /** 图层结构变化（新增/删除/移动/合并）后调用，避免历史快照指向错位的图层。 */
    public void clearHistory() {
        pendingSnapshot = null;
        undoStack.clear();
        redoStack.clear();
        undoBytes = 0;
        redoBytes = 0;
        notifyHistory();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void undo() {
        if (stack == null || undoStack.isEmpty()) {
            return;
        }
        Snapshot snapshot = undoStack.remove(undoStack.size() - 1);
        undoBytes -= snapshot.byteSize();
        Snapshot current = captureSnapshot(stack.get(snapshot.layerIndex), snapshot.layerIndex);
        if (!applySnapshot(snapshot)) {
            notifyHistory();
            return;
        }
        if (current != null) {
            pushRedo(current);
        }
        invalidate();
        notifyHistory();
    }

    public void redo() {
        if (stack == null || redoStack.isEmpty()) {
            return;
        }
        Snapshot snapshot = redoStack.remove(redoStack.size() - 1);
        redoBytes -= snapshot.byteSize();
        Snapshot current = captureSnapshot(stack.get(snapshot.layerIndex), snapshot.layerIndex);
        if (!applySnapshot(snapshot)) {
            notifyHistory();
            return;
        }
        if (current != null) {
            pushUndo(current);
        }
        invalidate();
        notifyHistory();
    }

    private void captureUndo() {
        if (stack == null) {
            return;
        }
        LayerModel active = stack.getActive();
        if (active == null) {
            return;
        }
        Snapshot snapshot = captureSnapshot(active, stack.getActiveIndex());
        if (snapshot == null) {
            return;
        }
        pushUndo(snapshot);
        redoStack.clear();
        redoBytes = 0;
        notifyHistory();
    }

    /** 复制图层原始像素（约 10~20ms），避免 PNG 压缩造成的下笔卡顿。 */
    private Snapshot captureSnapshot(LayerModel layer, int layerIndex) {
        if (layer == null) {
            return null;
        }
        Bitmap bitmap = layer.getBitmap();
        if (bitmap == null || bitmap.isRecycled()) {
            return null;
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= 0 || height <= 0) {
            return null;
        }
        try {
            int[] pixels = new int[width * height];
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
            return new Snapshot(layerIndex, width, height, pixels);
        } catch (Throwable ignored) {
            // 内存不足时放弃这一步撤销记录，不影响绘制
            return null;
        }
    }

    private void pushUndo(Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        undoStack.add(snapshot);
        undoBytes += snapshot.byteSize();
        trimHistory();
    }

    private void pushRedo(Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        redoStack.add(snapshot);
        redoBytes += snapshot.byteSize();
        trimHistory();
    }

    /** 撤销/重做共用 32MB 预算，超出时优先丢弃最旧的撤销记录。 */
    private void trimHistory() {
        while (undoBytes + redoBytes > HISTORY_BYTES_LIMIT) {
            if (undoStack.size() > 1) {
                Snapshot removed = undoStack.remove(0);
                undoBytes -= removed.byteSize();
            } else if (redoStack.size() > 1) {
                Snapshot removed = redoStack.remove(0);
                redoBytes -= removed.byteSize();
            } else {
                break;
            }
        }
        while (undoStack.size() > MAX_HISTORY) {
            Snapshot removed = undoStack.remove(0);
            undoBytes -= removed.byteSize();
        }
        while (redoStack.size() > MAX_HISTORY) {
            Snapshot removed = redoStack.remove(0);
            redoBytes -= removed.byteSize();
        }
    }

    private boolean applySnapshot(Snapshot snapshot) {
        if (snapshot == null || stack == null || snapshot.pixels == null) {
            return false;
        }
        if (snapshot.layerIndex < 0 || snapshot.layerIndex >= stack.size()) {
            return false;
        }
        if (snapshot.width <= 0 || snapshot.height <= 0) {
            return false;
        }
        LayerModel layer = stack.get(snapshot.layerIndex);
        if (layer == null) {
            return false;
        }
        try {
            Bitmap bitmap = Bitmap.createBitmap(snapshot.width, snapshot.height, Bitmap.Config.ARGB_8888);
            bitmap.setPixels(snapshot.pixels, 0, snapshot.width, 0, 0, snapshot.width, snapshot.height);
            layer.setBitmap(bitmap);
        } catch (Throwable ignored) {
            return false;
        }
        stack.setActiveIndex(snapshot.layerIndex);
        engine.setTarget(layer.getBitmap());
        return true;
    }

    /** 导出未缩放的合成位图（白底，包含所有可见图层的不透明度）。 */
    public Bitmap exportBitmap() {
        if (stack == null) {
            return null;
        }
        return stack.composite();
    }

    public TextObject getPendingText() {
        return pendingText;
    }

    public void placeText(String text, float textSize) {
        if (text == null || text.trim().length() == 0) {
            return;
        }
        float size = Math.max(TextObject.MIN_TEXT_SIZE, Math.min(TextObject.MAX_TEXT_SIZE, textSize));
        pendingText = new TextObject(text, canvasWidth * 0.14f, canvasHeight * 0.40f,
                brush.getColor(), size);
        pendingText.setPageWidth(canvasWidth);
        invalidate();
        notifyPendingText();
    }

    public void updatePendingText(String text, float textSize) {
        if (pendingText == null) {
            return;
        }
        pendingText.setText(text);
        pendingText.setTextSize(textSize);
        pendingText.setColor(brush.getColor());
        invalidate();
    }

    public void removePendingText() {
        if (pendingText == null) {
            return;
        }
        pendingText = null;
        draggingText = false;
        invalidate();
        notifyPendingText();
    }

    /** 确认文本：把文字画进当前图层并清除浮动对象。 */
    public boolean commitPendingText() {
        if (pendingText == null || stack == null) {
            return false;
        }
        LayerModel active = stack.getActive();
        if (active == null) {
            return false;
        }
        Canvas canvas = active.createCanvas();
        if (canvas == null) {
            return false;
        }
        if (!pendingText.hasContent()) {
            return false;
        }
        captureUndo();
        pendingText.draw(canvas, textPaint);
        pendingText = null;
        invalidate();
        notifyHistory();
        notifyPendingText();
        return true;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateLayout();
    }

    private void updateLayout() {
        int availableWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        int availableHeight = getHeight() - getPaddingTop() - getPaddingBottom();
        if (availableWidth <= 0 || availableHeight <= 0) {
            viewScale = 1f;
            originX = getPaddingLeft();
            originY = getPaddingTop();
            pageRect.set(originX, originY, originX + canvasWidth, originY + canvasHeight);
            return;
        }
        float scaleX = availableWidth / (float) canvasWidth;
        float scaleY = availableHeight / (float) canvasHeight;
        viewScale = Math.min(scaleX, scaleY);
        if (viewScale <= 0f) {
            viewScale = 0.1f;
        }
        float pageWidth = canvasWidth * viewScale;
        float pageHeight = canvasHeight * viewScale;
        originX = getPaddingLeft() + (availableWidth - pageWidth) / 2f;
        originY = getPaddingTop() + (availableHeight - pageHeight) / 2f;
        pageRect.set(originX, originY, originX + pageWidth, originY + pageHeight);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        updateLayout();

        shadowRect.set(pageRect);
        shadowRect.offset(0f, 4f);
        canvas.drawRect(shadowRect, shadowPaint);
        canvas.drawRect(pageRect, pagePaint);
        canvas.drawRect(pageRect, pageBorderPaint);

        if (stack == null) {
            return;
        }

        int save = canvas.save();
        canvas.translate(originX, originY);
        canvas.scale(viewScale, viewScale);
        canvas.clipRect(0f, 0f, canvasWidth, canvasHeight);
        for (int i = 0; i < stack.size(); i++) {
            LayerModel layer = stack.get(i);
            if (layer == null || !layer.isVisible()) {
                continue;
            }
            Bitmap bitmap = layer.getBitmap();
            if (bitmap == null || bitmap.isRecycled()) {
                continue;
            }
            layerPaint.setAlpha(layer.getAlpha255());
            canvas.drawBitmap(bitmap, 0f, 0f, layerPaint);
        }
        layerPaint.setAlpha(255);
        if (pendingText != null) {
            pendingText.draw(canvas, textPaint);
        }
        canvas.restoreToCount(save);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (stack == null || stack.getActive() == null) {
            return false;
        }
        float x = event.getX();
        float y = event.getY();
        float logicalX = (x - originX) / viewScale;
        float logicalY = (y - originY) / viewScale;

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!pageRect.contains(x, y)) {
                    return false;
                }
                if (pendingText != null && pendingText.contains(logicalX, logicalY)) {
                    draggingText = true;
                    lastTouchX = logicalX;
                    lastTouchY = logicalY;
                    requestParentDisallowIntercept(true);
                    return true;
                }
                startStroke(logicalX, logicalY);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingText && pendingText != null) {
                    pendingText.moveBy(logicalX - lastTouchX, logicalY - lastTouchY);
                    lastTouchX = logicalX;
                    lastTouchY = logicalY;
                    invalidate();
                    return true;
                }
                if (drawing) {
                    engine.moveTo(logicalX, logicalY);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                // 只支持单指绘制/拖动：第二根手指按下时立即结束当前手势
                draggingText = false;
                finishStroke();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                draggingText = false;
                finishStroke();
                return true;
            case MotionEvent.ACTION_UP:
                if (draggingText) {
                    draggingText = false;
                } else {
                    finishStroke();
                }
                requestParentDisallowIntercept(false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                draggingText = false;
                finishStroke();
                requestParentDisallowIntercept(false);
                return true;
            default:
                return true;
        }
    }

    private void requestParentDisallowIntercept(boolean disallow) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(disallow);
        }
    }

    private void startStroke(float logicalX, float logicalY) {
        LayerModel active = stack.getActive();
        if (active == null || active.getBitmap() == null || active.getBitmap().isRecycled()) {
            return;
        }
        pendingSnapshot = captureSnapshot(active, stack.getActiveIndex());
        engine.setTarget(active.getBitmap());
        engine.setStyle(brush.getType(), brush.getColor(), brush.getSize(), brush.getAlpha());
        engine.begin(logicalX, logicalY);
        drawing = true;
        requestParentDisallowIntercept(true);
        invalidate();
    }

    private void commitPendingSnapshot() {
        Snapshot snapshot = pendingSnapshot;
        pendingSnapshot = null;
        if (snapshot == null) {
            return;
        }
        pushUndo(snapshot);
        redoStack.clear();
        redoBytes = 0;
        notifyHistory();
    }

    private void finishStroke() {
        if (!drawing) {
            return;
        }
        engine.end();
        drawing = false;
        requestParentDisallowIntercept(false);
        commitPendingSnapshot();
        invalidate();
        notifyHistory();
    }

    private void notifyHistory() {
        if (listener != null) {
            listener.onHistoryChanged(canUndo(), canRedo());
        }
    }

    private void notifyPendingText() {
        if (listener != null) {
            listener.onPendingTextChanged(pendingText != null);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        pendingSnapshot = null;
    }
}
