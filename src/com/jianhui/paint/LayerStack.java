package com.jianhui.paint;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.List;

/**
 * 图层栈：索引 0 为最底层，末尾为最上层。所有操作都保证至少剩一个图层。
 */
public class LayerStack {

    public static final int MAX_LAYERS = 12;

    private final ArrayList<LayerModel> layers = new ArrayList<LayerModel>();
    private final int width;
    private final int height;
    private int activeIndex;
    private int nameCounter;

    public LayerStack(int width, int height) {
        this(width, height, true);
    }

    public LayerStack(int width, int height, boolean withDefaultLayer) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.activeIndex = -1;
        if (withDefaultLayer) {
            addLayer();
        }
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int size() {
        return layers.size();
    }

    public boolean isEmpty() {
        return layers.isEmpty();
    }

    public List<LayerModel> getLayers() {
        return layers;
    }

    public LayerModel get(int index) {
        if (index < 0 || index >= layers.size()) {
            return null;
        }
        return layers.get(index);
    }

    public int getActiveIndex() {
        if (layers.isEmpty()) {
            return -1;
        }
        if (activeIndex < 0 || activeIndex >= layers.size()) {
            activeIndex = layers.size() - 1;
        }
        return activeIndex;
    }

    public void setActiveIndex(int index) {
        if (layers.isEmpty()) {
            activeIndex = -1;
            return;
        }
        activeIndex = Math.max(0, Math.min(layers.size() - 1, index));
    }

    public LayerModel getActive() {
        return get(getActiveIndex());
    }

    public boolean canAddLayer() {
        return layers.size() < MAX_LAYERS;
    }

    /** 在当前图层上方插入新图层；达到上限返回 null。 */
    public LayerModel addLayer() {
        if (layers.size() >= MAX_LAYERS) {
            return null;
        }
        LayerModel layer = new LayerModel(nextName(), width, height);
        int insert = Math.min(layers.size(), getActiveIndex() + 1);
        if (insert < 0) {
            insert = layers.size();
        }
        layers.add(insert, layer);
        activeIndex = insert;
        return layer;
    }

    /** 供读取工程使用：按记录顺序追加图层，不改变名称计数器。 */
    public LayerModel addLoadedLayer(String name, Bitmap bitmap, int opacity, boolean visible) {
        if (layers.size() >= MAX_LAYERS) {
            return null;
        }
        LayerModel layer = new LayerModel(name, bitmap);
        layer.setOpacity(opacity);
        layer.setVisible(visible);
        layers.add(layer);
        activeIndex = layers.size() - 1;
        nameCounter = Math.max(nameCounter, layers.size());
        return layer;
    }

    public boolean removeActive() {
        if (layers.size() <= 1) {
            return false;
        }
        int index = getActiveIndex();
        layers.remove(index);
        if (activeIndex >= layers.size()) {
            activeIndex = layers.size() - 1;
        }
        return true;
    }

    /** 当前图层上移一层（更靠上）。 */
    public boolean moveActiveUp() {
        int index = getActiveIndex();
        if (index < 0 || index >= layers.size() - 1) {
            return false;
        }
        LayerModel layer = layers.remove(index);
        layers.add(index + 1, layer);
        activeIndex = index + 1;
        return true;
    }

    /** 当前图层下移一层（更靠下）。 */
    public boolean moveActiveDown() {
        int index = getActiveIndex();
        if (index <= 0) {
            return false;
        }
        LayerModel layer = layers.remove(index);
        layers.add(index - 1, layer);
        activeIndex = index - 1;
        return true;
    }

    /** 向下合并：把当前图层按不透明度画到下一层，然后删除当前图层。 */
    public boolean mergeDown() {
        int index = getActiveIndex();
        if (index <= 0) {
            return false;
        }
        LayerModel upper = layers.get(index);
        LayerModel lower = layers.get(index - 1);
        if (upper == null || lower == null) {
            return false;
        }
        Canvas canvas = lower.createCanvas();
        if (canvas == null) {
            return false;
        }
        Bitmap source = upper.getBitmap();
        if (upper.isVisible() && source != null && !source.isRecycled()) {
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            paint.setAlpha(upper.getAlpha255());
            canvas.drawBitmap(source, 0f, 0f, paint);
        }
        layers.remove(index);
        activeIndex = index - 1;
        return true;
    }

    public void clearActive() {
        LayerModel layer = getActive();
        if (layer == null) {
            return;
        }
        Bitmap bitmap = layer.getBitmap();
        if (bitmap != null && !bitmap.isRecycled()) {
            bitmap.eraseColor(Color.TRANSPARENT);
        }
    }

    /** 合成所有可见图层，白底不透明位图。 */
    public Bitmap composite() {
        Bitmap output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < layers.size(); i++) {
            LayerModel layer = layers.get(i);
            if (layer == null || !layer.isVisible()) {
                continue;
            }
            Bitmap bitmap = layer.getBitmap();
            if (bitmap == null || bitmap.isRecycled()) {
                continue;
            }
            paint.setAlpha(layer.getAlpha255());
            canvas.drawBitmap(bitmap, 0f, 0f, paint);
        }
        return output;
    }

    public int visibleCount() {
        int count = 0;
        for (int i = 0; i < layers.size(); i++) {
            if (layers.get(i).isVisible()) {
                count++;
            }
        }
        return count;
    }

    private String nextName() {
        nameCounter++;
        return "图层 " + nameCounter;
    }
}
