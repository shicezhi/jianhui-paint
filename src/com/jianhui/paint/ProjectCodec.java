package com.jianhui.paint;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 作品持久化：getFilesDir()/projects/&lt;id&gt;/{project.json, thumb.png, layerN.png}。
 * JSON 部分由 {@link MiniJson} 实现（纯 Java），本类额外负责文件和图片读写。
 * 工程 JSON 中的图层顺序与 LayerStack 一致：索引 0 为最底层。
 */
public final class ProjectCodec {

    public static final int FORMAT_VERSION = 1;
    public static final String JSON_NAME = "project.json";
    public static final String THUMB_NAME = "thumb.png";
    public static final String LAYER_PREFIX = "layer";

    private static final int THUMB_WIDTH = 240;
    private static final int THUMB_HEIGHT = 320;

    private ProjectCodec() {
    }

    /** 工程 JSON 中的单个图层记录（纯 Java 数据）。 */
    public static class LayerRecord {
        public String name = "图层";
        public int opacity = 100;
        public boolean visible = true;
        public String file = "";

        public LayerRecord() {
        }

        public LayerRecord(String name, int opacity, boolean visible, String file) {
            this.name = name;
            this.opacity = opacity;
            this.visible = visible;
            this.file = file;
        }
    }

    /** 工程元数据（纯 Java 数据，可由 JSON 还原）。 */
    public static class ProjectRecord {
        public String id = "";
        public String name = "未命名作品";
        public int width = PaintCanvasView.LOGICAL_WIDTH;
        public int height = PaintCanvasView.LOGICAL_HEIGHT;
        public long created;
        public long updated;
        public String thumb = THUMB_NAME;
        public ArrayList<LayerRecord> layers = new ArrayList<LayerRecord>();
    }

    /** 作品列表条目。 */
    public static class Summary {
        public String id;
        public String name;
        public long updated;
        public int width;
        public int height;
        public File thumbFile;
    }

    /** 读取结果：元数据 + 图层栈。 */
    public static class Loaded {
        public ProjectRecord record;
        public LayerStack stack;
    }

    // ------------------------------------------------------------------
    // JSON（不涉及 android 类型，便于单元测试）
    // ------------------------------------------------------------------

    public static String encode(ProjectRecord record) {
        if (record == null) {
            record = new ProjectRecord();
        }
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("version", Integer.valueOf(FORMAT_VERSION));
        root.put("id", record.id == null ? "" : record.id);
        root.put("name", record.name == null ? "未命名作品" : record.name);
        root.put("width", Integer.valueOf(record.width));
        root.put("height", Integer.valueOf(record.height));
        root.put("created", Long.valueOf(record.created));
        root.put("updated", Long.valueOf(record.updated));
        root.put("thumb", record.thumb == null ? THUMB_NAME : record.thumb);
        List<Object> layerArray = new ArrayList<Object>();
        if (record.layers != null) {
            for (int i = 0; i < record.layers.size(); i++) {
                LayerRecord layer = record.layers.get(i);
                if (layer == null) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("name", layer.name == null ? "图层" : layer.name);
                item.put("opacity", Integer.valueOf(layer.opacity));
                item.put("visible", Boolean.valueOf(layer.visible));
                item.put("file", layer.file == null ? "" : layer.file);
                layerArray.add(item);
            }
        }
        root.put("layers", layerArray);
        return MiniJson.write(root);
    }

    public static ProjectRecord decode(String json) throws MiniJson.ParseException {
        Object parsed = MiniJson.parse(json);
        if (!(parsed instanceof Map)) {
            throw new MiniJson.ParseException("工程文件根节点不是对象");
        }
        Map<String, Object> root = MiniJson.asObject(parsed);
        ProjectRecord record = new ProjectRecord();
        record.id = MiniJson.getString(root, "id", "");
        record.name = MiniJson.getString(root, "name", "未命名作品");
        record.width = MiniJson.getInt(root, "width", PaintCanvasView.LOGICAL_WIDTH);
        record.height = MiniJson.getInt(root, "height", PaintCanvasView.LOGICAL_HEIGHT);
        record.created = MiniJson.getLong(root, "created", 0L);
        record.updated = MiniJson.getLong(root, "updated", 0L);
        record.thumb = MiniJson.getString(root, "thumb", THUMB_NAME);
        if (record.width <= 0) {
            record.width = PaintCanvasView.LOGICAL_WIDTH;
        }
        if (record.height <= 0) {
            record.height = PaintCanvasView.LOGICAL_HEIGHT;
        }
        List<Object> layers = MiniJson.getArray(root, "layers");
        for (int i = 0; i < layers.size(); i++) {
            Object item = layers.get(i);
            if (!(item instanceof Map)) {
                continue;
            }
            Map<String, Object> object = MiniJson.asObject(item);
            LayerRecord layer = new LayerRecord();
            layer.name = MiniJson.getString(object, "name", "图层 " + (i + 1));
            layer.opacity = MiniJson.getInt(object, "opacity", 100);
            layer.opacity = Math.max(0, Math.min(LayerModel.MAX_OPACITY, layer.opacity));
            layer.visible = MiniJson.getBoolean(object, "visible", true);
            layer.file = MiniJson.getString(object, "file", LAYER_PREFIX + i + ".png");
            record.layers.add(layer);
        }
        return record;
    }

    // ------------------------------------------------------------------
    // 目录与文件
    // ------------------------------------------------------------------

    public static File projectsDir(Context context) {
        return new File(context.getFilesDir(), "projects");
    }

    public static File projectDir(Context context, String id) {
        return new File(projectsDir(context), sanitizeId(id));
    }

    public static String newId() {
        long now = System.currentTimeMillis();
        int salt = (int) (Math.random() * 9000) + 1000;
        return "p" + now + "-" + salt;
    }

    private static String sanitizeId(String id) {
        if (id == null || id.trim().length() == 0) {
            return "unknown";
        }
        StringBuilder builder = new StringBuilder(id.length());
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_') {
                builder.append(c);
            } else {
                builder.append('_');
            }
        }
        return builder.toString();
    }

    public static void save(Context context, ProjectRecord record, LayerStack stack) throws IOException {
        if (context == null) {
            throw new IOException("上下文为空");
        }
        if (record == null || stack == null || stack.size() == 0) {
            throw new IOException("没有可保存的图层");
        }
        if (record.id == null || record.id.length() == 0) {
            record.id = newId();
        }
        File directory = projectDir(context, record.id);
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("无法创建作品目录");
        }
        record.width = stack.getWidth();
        record.height = stack.getHeight();
        record.updated = System.currentTimeMillis();
        if (record.created <= 0L) {
            record.created = record.updated;
        }
        record.layers = new ArrayList<LayerRecord>();
        for (int i = 0; i < stack.size(); i++) {
            LayerModel layer = stack.get(i);
            String fileName = LAYER_PREFIX + i + ".png";
            Bitmap bitmap = layer == null ? null : layer.getBitmap();
            if (bitmap == null || bitmap.isRecycled()) {
                bitmap = Bitmap.createBitmap(
                        Math.max(1, record.width), Math.max(1, record.height), Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.TRANSPARENT);
            }
            writePng(new File(directory, fileName), bitmap);
            String name = layer == null ? ("图层 " + (i + 1)) : layer.getName();
            int opacity = layer == null ? 100 : layer.getOpacity();
            boolean visible = layer == null || layer.isVisible();
            record.layers.add(new LayerRecord(name, opacity, visible, fileName));
        }
        record.thumb = THUMB_NAME;
        writeThumbnail(new File(directory, THUMB_NAME), stack);
        writeText(new File(directory, JSON_NAME), encode(record));
    }

    public static Loaded load(Context context, String id) throws IOException {
        File directory = projectDir(context, id);
        File jsonFile = new File(directory, JSON_NAME);
        if (!jsonFile.isFile()) {
            throw new IOException("作品不存在");
        }
        ProjectRecord record;
        try {
            record = decode(readText(jsonFile));
        } catch (MiniJson.ParseException e) {
            throw new IOException("作品数据损坏：" + e.getMessage());
        }
        record.id = sanitizeId(id);
        File thumbFile = new File(directory, record.thumb == null || record.thumb.length() == 0
                ? THUMB_NAME : record.thumb);
        if (!thumbFile.isFile()) {
            record.thumb = THUMB_NAME;
        }
        int width = record.width > 0 ? record.width : PaintCanvasView.LOGICAL_WIDTH;
        int height = record.height > 0 ? record.height : PaintCanvasView.LOGICAL_HEIGHT;
        LayerStack stack = new LayerStack(width, height, false);
        for (int i = 0; i < record.layers.size(); i++) {
            LayerRecord layerRecord = record.layers.get(i);
            String fileName = layerRecord.file == null || layerRecord.file.length() == 0
                    ? (LAYER_PREFIX + i + ".png") : layerRecord.file;
            Bitmap bitmap = null;
            File layerFile = new File(directory, fileName);
            if (layerFile.isFile()) {
                try {
                    // 必须解码为可变位图，否则打开作品后无法在图层上继续绘制
                    BitmapFactory.Options options = new BitmapFactory.Options();
                    options.inMutable = true;
                    options.inPreferredConfig = Bitmap.Config.ARGB_8888;
                    bitmap = BitmapFactory.decodeFile(layerFile.getAbsolutePath(), options);
                } catch (Throwable ignored) {
                    bitmap = null;
                }
            }
            if (bitmap == null) {
                bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                bitmap.eraseColor(Color.TRANSPARENT);
            }
            stack.addLoadedLayer(layerRecord.name, bitmap, layerRecord.opacity, layerRecord.visible);
        }
        if (stack.size() == 0) {
            stack.addLoadedLayer("图层 1", Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888), 100, true);
        }
        stack.setActiveIndex(stack.size() - 1);
        Loaded loaded = new Loaded();
        loaded.record = record;
        loaded.stack = stack;
        return loaded;
    }

    public static ArrayList<Summary> list(Context context) {
        ArrayList<Summary> result = new ArrayList<Summary>();
        if (context == null) {
            return result;
        }
        File root = projectsDir(context);
        File[] children = root.listFiles();
        if (children == null) {
            return result;
        }
        for (int i = 0; i < children.length; i++) {
            File child = children[i];
            if (child == null || !child.isDirectory()) {
                continue;
            }
            File jsonFile = new File(child, JSON_NAME);
            if (!jsonFile.isFile()) {
                continue;
            }
            try {
                ProjectRecord record = decode(readText(jsonFile));
                Summary summary = new Summary();
                summary.id = sanitizeId(child.getName());
                summary.name = (record.name == null || record.name.length() == 0)
                        ? "未命名作品" : record.name;
                summary.updated = record.updated;
                summary.width = record.width;
                summary.height = record.height;
                summary.thumbFile = new File(child,
                        record.thumb == null || record.thumb.length() == 0 ? THUMB_NAME : record.thumb);
                if (!summary.thumbFile.isFile()) {
                    summary.thumbFile = null;
                }
                result.add(summary);
            } catch (Exception ignored) {
                // 损坏的工程跳过，不影响列表
            }
        }
        Collections.sort(result, new Comparator<Summary>() {
            @Override
            public int compare(Summary left, Summary right) {
                long a = left == null ? 0L : left.updated;
                long b = right == null ? 0L : right.updated;
                if (a == b) {
                    return 0;
                }
                return a < b ? 1 : -1;
            }
        });
        return result;
    }

    public static Bitmap loadThumbnail(Summary summary) {
        if (summary == null || summary.thumbFile == null || !summary.thumbFile.isFile()) {
            return null;
        }
        try {
            return BitmapFactory.decodeFile(summary.thumbFile.getAbsolutePath());
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean deleteProject(Context context, String id) {
        if (context == null) {
            return false;
        }
        return deleteRecursive(projectDir(context, id));
    }

    private static boolean deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return false;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (int i = 0; i < children.length; i++) {
                    deleteRecursive(children[i]);
                }
            }
        }
        return file.delete();
    }

    // ------------------------------------------------------------------
    // 私有 IO 辅助
    // ------------------------------------------------------------------

    private static void writeThumbnail(File file, LayerStack stack) {
        Bitmap full = null;
        Bitmap thumb = null;
        try {
            full = stack.composite();
            // 按画布比例生成缩略图：横构图作品不能被压成竖图
            int sw = Math.max(1, stack.getWidth());
            int sh = Math.max(1, stack.getHeight());
            float scale = Math.min(THUMB_WIDTH / (float) sw, THUMB_HEIGHT / (float) sh);
            int tw = Math.max(1, Math.round(sw * scale));
            int th = Math.max(1, Math.round(sh * scale));
            thumb = Bitmap.createScaledBitmap(full, tw, th, true);
            writePng(file, thumb);
        } catch (Throwable ignored) {
            // 缩略图失败不影响工程保存
        } finally {
            if (thumb != null && thumb != full) {
                thumb.recycle();
            }
            if (full != null) {
                full.recycle();
            }
        }
    }

    private static void writePng(File file, Bitmap bitmap) throws IOException {
        if (file == null || bitmap == null || bitmap.isRecycled()) {
            throw new IOException("位图无效");
        }
        FileOutputStream output = null;
        try {
            output = new FileOutputStream(file);
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("PNG 编码失败：" + file.getName());
            }
            output.flush();
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("写入 PNG 失败：" + t.getMessage());
        } finally {
            closeQuietly(output);
        }
    }

    private static void writeText(File file, String text) throws IOException {
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        FileOutputStream output = null;
        try {
            output = new FileOutputStream(temp);
            output.write(text == null ? new byte[0] : text.getBytes("UTF-8"));
            output.flush();
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("写入工程文件失败：" + t.getMessage());
        } finally {
            closeQuietly(output);
        }
        if (file.exists() && !file.delete()) {
            throw new IOException("无法覆盖旧工程文件");
        }
        if (!temp.renameTo(file)) {
            throw new IOException("无法写入工程文件");
        }
    }

    private static String readText(File file) throws IOException {
        FileInputStream input = null;
        try {
            input = new FileInputStream(file);
            ByteArrayOutputStream output = new ByteArrayOutputStream(4096);
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) > 0) {
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), "UTF-8");
        } finally {
            closeQuietly(input);
        }
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
            // 忽略关闭异常
        }
    }
}
