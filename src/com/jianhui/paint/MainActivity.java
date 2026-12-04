package com.jianhui.paint;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * 「简绘」主界面：顶部状态栏 + 画布 + 底部胶囊工具栏 + 各类弹出面板。
 * 所有界面与图标均由代码构建，不使用任何资源文件。
 */
public class MainActivity extends Activity implements PaintCanvasView.Listener {

    private static final String STATE_PROJECT_ID = "state_project_id";
    private static final String PREFS = "jianhui";
    private static final String PREF_CANVAS_ORIENT = "canvas_orientation";
    static final String ORIENT_AUTO = "auto";
    static final String ORIENT_PORTRAIT = "portrait";
    static final String ORIENT_LANDSCAPE = "landscape";
    private static final String[] CHANNEL_NAMES = new String[]{"R", "G", "B"};
    private static final int MAX_RECENT_COLORS = 6;

    private FrameLayout root;
    private PaintCanvasView canvasView;
    private View topBarView;
    private View bottomBarView;
    /** 顶/底栏的尺寸系数：平板、桌面窗口放大一档。 */
    private float chromeScale = 1f;
    private TextView titleView;
    private IconButton undoButton;
    private IconButton redoButton;
    private LinearLayout textActionBar;
    private TextView brushLabel;
    private View brushSwatch;

    private final Brush brush = new Brush(Brush.TYPE_MARKER);
    private String projectId;
    private String projectName = "未命名作品";
    private long projectCreated;
    private int[] recentColors = new int[]{
            0xFF1B1D21, 0xFF4C6FFF, 0xFFE5484D, 0xFFF5A623, 0xFF2FBF71, 0xFF8E5CF7
    };

    private interface ValueListener {
        void onValueChanged(int value);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(savedInstanceState);
        configureWindow();
        buildUi();

        String restoreId = savedInstanceState == null ? null : savedInstanceState.getString(STATE_PROJECT_ID);
        if (restoreId != null && restoreId.length() > 0 && openProject(restoreId, false)) {
            return;
        }
        ArrayList<ProjectCodec.Summary> projects = ProjectCodec.list(this);
        if (!projects.isEmpty() && openProject(projects.get(0).id, false)) {
            return;
        }
        startNewProject();
    }

    private void configureWindow() {
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(UiKit.COLOR_BG_SECONDARY));
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(UiKit.COLOR_BG);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            window.setNavigationBarColor(UiKit.COLOR_BG);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                    | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            // API 24~25 没有浅色导航栏图标，深色底避免图标不可见
            window.setNavigationBarColor(0xFF1B1D21);
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (projectId != null) {
            outState.putString(STATE_PROJECT_ID, projectId);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveProject(false);
    }

    // ------------------------------------------------------------------
    // 界面搭建
    // ------------------------------------------------------------------

    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(UiKit.COLOR_BG_SECONDARY);

        canvasView = new PaintCanvasView(this);
        canvasView.setListener(this);
        root.addView(canvasView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        installChrome();
        refreshBrushUi();
    }

    /**
     * 安装/重建顶栏、底部工具栏与浮动文本栏。
     * 可反复调用：窗口尺寸变化（旋转、平板分屏、桌面窗口拖动）时只重建镶边，
     * 画布 View 实例保持不变，撤销历史与正在绘制的状态都不会丢。
     */
    private void installChrome() {
        if (root == null) {
            return;
        }
        if (topBarView != null) {
            root.removeView(topBarView);
            topBarView = null;
        }
        if (bottomBarView != null) {
            root.removeView(bottomBarView);
            bottomBarView = null;
        }
        if (textActionBar != null) {
            root.removeView(textActionBar);
            textActionBar = null;
        }

        chromeScale = UiKit.uiScale(this);
        boolean shortWindow = UiKit.isShortWindow(this);
        int sideMargin = dp(12 * chromeScale);
        int topMargin = dp((shortWindow ? 8 : 12) * chromeScale);
        int topBarHeight = dp(52 * chromeScale);
        int bottomMargin = dp((shortWindow ? 10 : 20) * chromeScale);
        int bottomBarHeight = dp(64 * chromeScale);
        int gap = dp(8 * chromeScale);

        // 画布四边留白跟着镶边高度走，保证大屏/横屏时画布始终居中且不被遮挡
        canvasView.setPadding(sideMargin, topMargin + topBarHeight + gap,
                sideMargin, bottomMargin + bottomBarHeight + gap);

        // 大屏上顶栏别拉成一条横贯全屏的宽带，居中并限宽更好看
        // 用 Configuration 的窗口宽度（多窗口/自由窗口下它是窗口尺寸，而不是整块屏幕）
        Configuration cfg = getResources().getConfiguration();
        int screenWidth = cfg.screenWidthDp > 0
                ? dp(cfg.screenWidthDp)
                : getResources().getDisplayMetrics().widthPixels;
        int topBarWidth = ViewGroup.LayoutParams.MATCH_PARENT;
        if (UiKit.isLarge(this)) {
            topBarWidth = Math.min(screenWidth - sideMargin * 2, dp(900 * chromeScale));
        }
        FrameLayout.LayoutParams topParams = new FrameLayout.LayoutParams(
                topBarWidth, topBarHeight, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        topParams.setMargins(sideMargin, topMargin, sideMargin, 0);
        topBarView = buildTopBar();
        root.addView(topBarView, topParams);

        FrameLayout.LayoutParams textParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        textParams.bottomMargin = bottomMargin + bottomBarHeight + dp(10 * chromeScale);
        buildTextActionBar();
        textActionBar.setVisibility(hasPendingText() ? View.VISIBLE : View.GONE);
        root.addView(textActionBar, textParams);

        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, bottomBarHeight,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bottomParams.bottomMargin = bottomMargin;
        bottomBarView = buildBottomBar();
        root.addView(bottomBarView, bottomParams);

        updateTitle();
        onHistoryChanged(canvasView.canUndo(), canvasView.canRedo());
        canvasView.requestLayout();
    }

    private boolean hasPendingText() {
        return canvasView != null && canvasView.getPendingText() != null;
    }

    /** 旋转 / 分屏 / 拖动窗口尺寸时不重建 Activity，只重排镶边，避免丢撤销历史与反复落盘。 */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        installChrome();
        refreshBrushUi();
        canvasView.invalidate();
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14 * chromeScale), 0, dp(6 * chromeScale), 0);
        bar.setBackground(UiKit.roundRect(UiKit.COLOR_BG, UiKit.COLOR_STROKE, dp(14)));
        bar.setElevation(dp(3));

        titleView = UiKit.text(this, projectName, 15f * chromeScale, UiKit.COLOR_TEXT, true);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showRenameDialog();
            }
        });
        bar.addView(titleView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        undoButton = addBarIcon(bar, IconButton.Icon.UNDO, "撤销", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                canvasView.undo();
            }
        });
        redoButton = addBarIcon(bar, IconButton.Icon.REDO, "重做", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                canvasView.redo();
            }
        });
        addBarIcon(bar, IconButton.Icon.SAVE, "保存作品", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mergePendingTextForPersistence()) {
                    saveProject(true);
                }
            }
        });
        addBarIcon(bar, IconButton.Icon.GALLERY, "打开作品", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showGalleryDialog();
            }
        });
        addBarIcon(bar, IconButton.Icon.MORE, "更多", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showMoreDialog();
            }
        });
        return bar;
    }

    private IconButton addBarIcon(LinearLayout parent, IconButton.Icon icon,
                                  String description, View.OnClickListener listener) {
        IconButton button = createIconButton(icon, description, listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(40 * chromeScale), dp(40 * chromeScale));
        params.leftMargin = dp(1 * chromeScale);
        parent.addView(button, params);
        return button;
    }

    private View buildBottomBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8 * chromeScale), dp(8 * chromeScale), dp(8 * chromeScale), dp(8 * chromeScale));
        bar.setBackground(UiKit.roundRect(UiKit.COLOR_BG, UiKit.COLOR_STROKE, dp(32 * chromeScale)));
        bar.setElevation(dp(4));

        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(dp(8 * chromeScale), dp(6 * chromeScale),
                dp(10 * chromeScale), dp(6 * chromeScale));
        preview.setBackground(UiKit.ripple(0x1A4C6FFF));
        preview.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showBrushDialog();
            }
        });

        brushSwatch = new View(this);
        brushSwatch.setBackground(UiKit.circle(brush.getColor(), 0x33000000));
        preview.addView(brushSwatch, new LinearLayout.LayoutParams(
                dp(24 * chromeScale), dp(24 * chromeScale)));

        brushLabel = UiKit.text(this, brush.getName(), 12f * chromeScale,
                UiKit.COLOR_TEXT_SECONDARY, true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.leftMargin = dp(6 * chromeScale);
        preview.addView(brushLabel, labelParams);
        bar.addView(preview);

        addToolIcon(bar, IconButton.Icon.BRUSH, "笔刷", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showBrushDialog();
            }
        });
        addToolIcon(bar, IconButton.Icon.PALETTE, "颜色", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showColorDialog();
            }
        });
        addToolIcon(bar, IconButton.Icon.LAYERS, "图层", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showLayersDialog();
            }
        });
        addToolIcon(bar, IconButton.Icon.TEXT, "文本", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTextDialog();
            }
        });
        return bar;
    }

    private void addToolIcon(LinearLayout parent, IconButton.Icon icon,
                             String description, View.OnClickListener listener) {
        IconButton button = createIconButton(icon, description, listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(48 * chromeScale), dp(48 * chromeScale));
        params.leftMargin = dp(2 * chromeScale);
        parent.addView(button, params);
    }

    private View buildTextActionBar() {
        textActionBar = new LinearLayout(this);
        textActionBar.setOrientation(LinearLayout.HORIZONTAL);
        textActionBar.setGravity(Gravity.CENTER_VERTICAL);
        textActionBar.setPadding(dp(6 * chromeScale), dp(6 * chromeScale),
                dp(6 * chromeScale), dp(6 * chromeScale));
        textActionBar.setBackground(UiKit.roundRect(UiKit.COLOR_BG, UiKit.COLOR_STROKE, dp(24 * chromeScale)));
        textActionBar.setElevation(dp(3));

        TextView edit = textAction("编辑文字", UiKit.COLOR_ACCENT, UiKit.COLOR_ACCENT_SOFT,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showTextDialog();
                    }
                });
        textActionBar.addView(edit);

        TextView merge = textAction("合并到图层", UiKit.COLOR_BG, UiKit.COLOR_ACCENT,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        commitText();
                    }
                });
        LinearLayout.LayoutParams mergeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mergeParams.leftMargin = dp(6);
        textActionBar.addView(merge, mergeParams);

        TextView delete = textAction("删除文字", UiKit.COLOR_DANGER, 0xFFFFF1F1,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        canvasView.removePendingText();
                        toast("已删除浮动文字");
                    }
                });
        LinearLayout.LayoutParams deleteParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        deleteParams.leftMargin = dp(6);
        textActionBar.addView(delete, deleteParams);

        textActionBar.setVisibility(View.GONE);
        return textActionBar;
    }

    private TextView textAction(String label, int textColor, int backgroundColor,
                                View.OnClickListener listener) {
        TextView view = UiKit.text(this, label, 13f * chromeScale, textColor, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(12 * chromeScale), dp(8 * chromeScale),
                dp(12 * chromeScale), dp(8 * chromeScale));
        view.setBackground(UiKit.roundRect(backgroundColor, 0, dp(16 * chromeScale)));
        view.setOnClickListener(listener);
        return view;
    }

    private IconButton createIconButton(final IconButton.Icon icon, String description,
                                        View.OnClickListener listener) {
        IconButton button = new IconButton(this);
        button.setIcon(icon);
        button.setContentDescription(description);
        button.setOnClickListener(listener);
        return button;
    }

    // ------------------------------------------------------------------
    // 画布回调
    // ------------------------------------------------------------------

    @Override
    public void onHistoryChanged(boolean canUndo, boolean canRedo) {
        if (undoButton != null) {
            undoButton.setEnabled(canUndo);
        }
        if (redoButton != null) {
            redoButton.setEnabled(canRedo);
        }
    }

    @Override
    public void onPendingTextChanged(boolean hasPendingText) {
        if (textActionBar != null) {
            textActionBar.setVisibility(hasPendingText ? View.VISIBLE : View.GONE);
        }
    }

    // ------------------------------------------------------------------
    // 作品管理
    // ------------------------------------------------------------------

    private void startNewProject() {
        projectId = ProjectCodec.newId();
        projectName = "未命名作品";
        projectCreated = System.currentTimeMillis();
        int[] size = decideCanvasSize();
        LayerStack stack = new LayerStack(size[0], size[1], true);
        canvasView.setLayerStack(stack);
        canvasView.setBrush(brush);
        updateTitle();
        refreshBrushUi();
    }

    /** 画布方向设置：auto（跟随窗口）/ portrait / landscape。 */
    private String canvasOrientationSetting() {
        String value = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_CANVAS_ORIENT, ORIENT_AUTO);
        return value == null ? ORIENT_AUTO : value;
    }

    private void setCanvasOrientationSetting(String value) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PREF_CANVAS_ORIENT, value).apply();
    }

    /**
     * 新画布的尺寸：
     * - 用户显式设置优先；
     * - 否则「横屏窗口」或「大屏（平板/桌面窗口）」默认横构图，其余默认竖构图。
     */
    private int[] decideCanvasSize() {
        String pref = canvasOrientationSetting();
        boolean landscape;
        if (ORIENT_LANDSCAPE.equals(pref)) {
            landscape = true;
        } else if (ORIENT_PORTRAIT.equals(pref)) {
            landscape = false;
        } else {
            Configuration config = getResources().getConfiguration();
            boolean landscapeWindow = config.screenWidthDp > config.screenHeightDp;
            landscape = landscapeWindow || UiKit.isLarge(this);
        }
        return landscape
                ? new int[]{PaintCanvasView.LANDSCAPE_WIDTH, PaintCanvasView.LANDSCAPE_HEIGHT}
                : new int[]{PaintCanvasView.LOGICAL_WIDTH, PaintCanvasView.LOGICAL_HEIGHT};
    }

    private boolean openProject(String id, boolean announce) {
        if (id == null || id.length() == 0) {
            return false;
        }
        try {
            ProjectCodec.Loaded loaded = ProjectCodec.load(this, id);
            projectId = loaded.record.id;
            projectName = (loaded.record.name == null || loaded.record.name.length() == 0)
                    ? "未命名作品" : loaded.record.name;
            projectCreated = loaded.record.created;
            canvasView.setLayerStack(loaded.stack);
            canvasView.setBrush(brush);
            updateTitle();
            refreshBrushUi();
            if (announce) {
                toast("已打开「" + projectName + "」");
            }
            return true;
        } catch (Throwable e) {
            if (announce) {
                toast("打开失败：" + describe(e));
            }
            return false;
        }
    }

    private ProjectCodec.ProjectRecord buildRecord() {
        ProjectCodec.ProjectRecord record = new ProjectCodec.ProjectRecord();
        record.id = projectId;
        record.name = projectName;
        record.created = projectCreated;
        LayerStack stack = canvasView.getLayerStack();
        record.width = stack == null ? PaintCanvasView.LOGICAL_WIDTH : stack.getWidth();
        record.height = stack == null ? PaintCanvasView.LOGICAL_HEIGHT : stack.getHeight();
        return record;
    }

    private boolean saveProject(boolean announce) {
        LayerStack stack = canvasView.getLayerStack();
        if (projectId == null || stack == null) {
            if (announce) {
                toast("暂无可保存的画布");
            }
            return false;
        }
        try {
            ProjectCodec.save(this, buildRecord(), stack);
            updateTitle();
            if (announce) {
                toast("作品已保存");
            }
            return true;
        } catch (Throwable e) {
            if (announce) {
                toast("保存失败：" + describe(e));
            }
            return false;
        }
    }

    /**
     * 保存作品 / 导出 PNG / 新建或打开作品前，先把浮动文本合并进当前图层，
     * 避免用户看到画布上有字、保存结果里却没有。空内容视为无需合并。
     * 注意：onPause() 的自动保存刻意不调用本方法（不打断正在摆放的文字）。
     */
    private boolean mergePendingTextForPersistence() {
        TextObject pending = canvasView.getPendingText();
        if (pending == null || !pending.hasContent()) {
            return true;
        }
        if (canvasView.commitPendingText()) {
            return true;
        }
        toast("文字合并失败，请重试");
        return false;
    }

    private void updateTitle() {
        if (titleView != null) {
            titleView.setText(projectName == null || projectName.length() == 0 ? "未命名作品" : projectName);
        }
    }

    private void showRenameDialog() {
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle("重命名作品"));

        final EditText input = UiKit.editText(this, "作品名称");
        input.setSingleLine(true);
        input.setText(projectName == null ? "" : projectName);
        panel.addView(input);
        panel.addView(gap(12));

        LinearLayout actions = UiKit.horizontal(this);
        TextView cancel = UiKit.secondaryButton(this, "取消");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView confirm = UiKit.primaryButton(this, "确定");
        confirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String name = input.getText().toString().trim();
                if (name.length() == 0) {
                    toast("名称不能为空");
                    return;
                }
                projectName = name;
                updateTitle();
                saveProject(false);
                dialog.dismiss();
                toast("已重命名");
            }
        });
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        confirmParams.leftMargin = dp(8);
        actions.addView(confirm, confirmParams);
        panel.addView(actions);
        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.86f);
    }

    private void showGalleryDialog() {
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle("作品"));

        ArrayList<ProjectCodec.Summary> summaries = ProjectCodec.list(this);
        if (summaries.isEmpty()) {
            TextView empty = UiKit.label(this, "还没有保存的作品。\n画完点右上角保存按钮即可。");
            empty.setPadding(0, dp(6), 0, dp(14));
            panel.addView(empty);
        } else {
            for (int i = 0; i < summaries.size(); i++) {
                final ProjectCodec.Summary summary = summaries.get(i);
                panel.addView(buildGalleryRow(dialog, summary));
            }
        }
        panel.addView(gap(6));

        LinearLayout actions = UiKit.horizontal(this);
        TextView create = UiKit.primaryButton(this, "新建空白画布");
        create.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!mergePendingTextForPersistence()) {
                    return;
                }
                saveProject(false);
                startNewProject();
                dialog.dismiss();
                toast("已新建空白画布");
            }
        });
        actions.addView(create, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView close = UiKit.secondaryButton(this, "关闭");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        closeParams.leftMargin = dp(8);
        actions.addView(close, closeParams);
        panel.addView(actions);

        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.92f);
    }

    private View buildGalleryRow(final Dialog galleryDialog, final ProjectCodec.Summary summary) {
        LinearLayout row = UiKit.horizontal(this);
        row.setPadding(dp(8), dp(8), dp(8), dp(8));
        row.setBackground(UiKit.roundRect(UiKit.COLOR_BG_SECONDARY, 0, dp(12)));
        row.setClickable(true);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!mergePendingTextForPersistence()) {
                    return;
                }
                saveProject(false);
                if (openProject(summary.id, true)) {
                    galleryDialog.dismiss();
                }
            }
        });

        ImageView thumb = new ImageView(this);
        Bitmap bitmap = ProjectCodec.loadThumbnail(summary);
        if (bitmap != null) {
            thumb.setImageBitmap(bitmap);
        }
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        thumb.setBackground(UiKit.roundRect(UiKit.COLOR_BG, UiKit.COLOR_STROKE, dp(6)));
        row.addView(thumb, new LinearLayout.LayoutParams(dp(48), dp(64)));

        LinearLayout info = UiKit.vertical(this);
        TextView name = UiKit.text(this, summary.name, 14f, UiKit.COLOR_TEXT, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        String time = UiKit.formatTime(summary.updated);
        TextView meta = UiKit.text(this, time, 12f, UiKit.COLOR_TEXT_SECONDARY, false);
        info.addView(name);
        info.addView(meta);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoParams.leftMargin = dp(10);
        row.addView(info, infoParams);

        IconButton delete = createIconButton(IconButton.Icon.TRASH, "删除作品",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmDeleteProject(galleryDialog, summary);
                    }
                });
        delete.setTintColor(UiKit.COLOR_TEXT_SECONDARY);
        row.addView(delete, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.bottomMargin = dp(6);
        row.setLayoutParams(rowParams);
        return row;
    }

    private void confirmDeleteProject(final Dialog galleryDialog, final ProjectCodec.Summary summary) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("删除作品");
        builder.setMessage("确定删除「" + summary.name + "」吗？删除后无法恢复。");
        builder.setNegativeButton("取消", null);
        builder.setPositiveButton("删除", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                boolean deleted = ProjectCodec.deleteProject(MainActivity.this, summary.id);
                if (!deleted) {
                    toast("删除失败");
                    return;
                }
                toast("已删除");
                if (summary.id.equals(projectId)) {
                    startNewProject();
                }
                galleryDialog.dismiss();
                showGalleryDialog();
            }
        });
        builder.show();
    }

    private void showMoreDialog() {
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle("更多"));

        panel.addView(menuButton("导出 PNG 到相册", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                exportPng();
            }
        }));
        panel.addView(menuButton("保存当前作品", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mergePendingTextForPersistence()) {
                    saveProject(true);
                }
            }
        }));
        panel.addView(menuButton("重命名作品", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showRenameDialog();
            }
        }));
        panel.addView(menuButton("清空当前图层", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                confirmClearLayer();
            }
        }));
        panel.addView(menuButton("画布方向…", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showCanvasOrientationDialog();
            }
        }));
        panel.addView(menuButton("查看所有作品", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                showGalleryDialog();
            }
        }));
        panel.addView(gap(4));

        TextView close = UiKit.secondaryButton(this, "关闭");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        panel.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.9f);
    }

    private void showCanvasOrientationDialog() {
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle("画布方向"));
        panel.addView(UiKit.label(this,
                "默认跟随屏幕：横屏或大屏时新建的画布是横构图。"
                + "\n这里的选择对「之后新建的画布」生效，已有作品保持原尺寸。"));

        String current = canvasOrientationSetting();
        final String[] values = {ORIENT_AUTO, ORIENT_PORTRAIT, ORIENT_LANDSCAPE};
        final String[] labels = {"跟随屏幕（推荐）", "始终竖构图", "始终横构图"};
        final TextView[] rows = new TextView[values.length];
        for (int i = 0; i < values.length; i++) {
            final String value = values[i];
            boolean selected = value.equals(current);
            TextView row = UiKit.text(this, labels[i], 15f,
                    selected ? UiKit.COLOR_ACCENT : UiKit.COLOR_TEXT, selected);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(14), dp(16), dp(14));
            row.setBackground(UiKit.roundRect(
                    selected ? UiKit.COLOR_ACCENT_SOFT : UiKit.COLOR_BG_SECONDARY, 0, dp(12)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(8);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setCanvasOrientationSetting(value);
                    dialog.dismiss();
                    toast("已设置，新建画布时生效");
                }
            });
            rows[i] = row;
            panel.addView(row, params);
        }
        panel.addView(gap(4));

        TextView create = UiKit.primaryButton(this, "按此设置新建画布");
        create.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!mergePendingTextForPersistence()) {
                    return;
                }
                saveProject(false);
                startNewProject();
                dialog.dismiss();
                toast("已新建画布");
            }
        });
        panel.addView(create, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView close = UiKit.secondaryButton(this, "关闭");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeParams.topMargin = dp(8);
        panel.addView(close, closeParams);

        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.86f);
    }

    private void confirmClearLayer() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("清空当前图层");
        builder.setMessage("确定清空当前图层的全部内容吗？");
        builder.setNegativeButton("取消", null);
        builder.setPositiveButton("清空", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                canvasView.clearActiveLayer();
                toast("已清空当前图层");
            }
        });
        builder.show();
    }

    // ------------------------------------------------------------------
    // 笔刷面板
    // ------------------------------------------------------------------

    private void showBrushDialog() {
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle("笔刷"));

        final TextView[] rows = new TextView[Brush.TYPE_COUNT];
        for (int i = 0; i < Brush.TYPE_COUNT; i++) {
            final int type = i;
            TextView row = new TextView(this);
            row.setText(Brush.nameOf(type) + "\n" + Brush.descriptionOf(type));
            row.setTextSize(13f);
            row.setTextColor(UiKit.COLOR_TEXT);
            row.setLineSpacing(dp(2), 1f);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setBackground(UiKit.roundRect(UiKit.COLOR_BG_SECONDARY, 0, dp(12)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = dp(6);
            rows[i] = row;
            panel.addView(row, params);
        }
        updateBrushRows(rows);
        panel.addView(gap(4));

        final SeekBar[] sizeBar = new SeekBar[1];
        sizeBar[0] = addSlider(panel, "粗细", Brush.MIN_SIZE, Brush.MAX_SIZE,
                Math.round(brush.getSize()), " px", new ValueListener() {
                    @Override
                    public void onValueChanged(int value) {
                        brush.setSize(value);
                        canvasView.setBrush(brush);
                        refreshBrushUi();
                    }
                });
        final SeekBar[] alphaBar = new SeekBar[1];
        alphaBar[0] = addSlider(panel, "不透明度", Brush.MIN_ALPHA, Brush.MAX_ALPHA,
                brush.getAlpha(), "%", new ValueListener() {
                    @Override
                    public void onValueChanged(int value) {
                        brush.setAlpha(value);
                        canvasView.setBrush(brush);
                        refreshBrushUi();
                    }
                });

        final SeekBar finalSizeBar = sizeBar[0];
        final SeekBar finalAlphaBar = alphaBar[0];
        for (int i = 0; i < rows.length; i++) {
            final int type = i;
            rows[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    brush.setType(type);
                    canvasView.setBrush(brush);
                    updateBrushRows(rows);
                    refreshBrushUi();
                    finalSizeBar.setProgress(Math.max(0, Math.round(brush.getSize()) - Brush.MIN_SIZE));
                    finalAlphaBar.setProgress(Math.max(0, brush.getAlpha() - Brush.MIN_ALPHA));
                }
            });
        }

        panel.addView(gap(4));
        TextView done = UiKit.primaryButton(this, "完成");
        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        panel.addView(done, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        canvasView.setBrush(brush);
        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.9f);
    }

    private void updateBrushRows(TextView[] rows) {
        if (rows == null) {
            return;
        }
        for (int i = 0; i < rows.length; i++) {
            if (rows[i] == null) {
                continue;
            }
            boolean selected = brush.getType() == i;
            rows[i].setTextColor(selected ? UiKit.COLOR_ACCENT : UiKit.COLOR_TEXT);
            rows[i].setBackground(UiKit.roundRect(
                    selected ? UiKit.COLOR_ACCENT_SOFT : UiKit.COLOR_BG_SECONDARY, 0, dp(12)));
        }
    }

    private void refreshBrushUi() {
        if (brushLabel != null) {
            brushLabel.setText(brush.getName());
        }
        if (brushSwatch != null) {
            int color = brush.getType() == Brush.TYPE_ERASER ? 0xFFD9DEE7 : brush.getColor();
            brushSwatch.setBackground(UiKit.circle(color, 0x33000000));
        }
    }

    // ------------------------------------------------------------------
    // 颜色面板
    // ------------------------------------------------------------------

    private void showColorDialog() {
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle("颜色"));

        final int startColor = brush.getColor();
        final ColorPickerView picker = new ColorPickerView(this);
        picker.setColor(startColor);
        picker.setRecentColors(recentColors);
        picker.setContentDescription("颜色选择器，包含饱和度和明度面板、色相条与最近使用颜色");
        panel.addView(picker, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout previewRow = UiKit.horizontal(this);
        previewRow.setPadding(0, dp(12), 0, dp(2));
        final View preview = new View(this);
        preview.setBackground(UiKit.roundRect(startColor, UiKit.COLOR_STROKE, dp(10)));
        previewRow.addView(preview, new LinearLayout.LayoutParams(dp(44), dp(44)));
        final TextView previewLabel = UiKit.text(this, ColorUtil.toHex(startColor), 13f,
                UiKit.COLOR_TEXT, true);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.leftMargin = dp(10);
        previewRow.addView(previewLabel, labelParams);
        panel.addView(previewRow);
        panel.addView(UiKit.label(this, "在二维面板选饱和度与明度，或直接调 RGB / 十六进制"));

        final SeekBar[] bars = new SeekBar[3];
        final TextView[] barLabels = new TextView[3];
        int[] channels = new int[]{
                ColorUtil.red(startColor), ColorUtil.green(startColor), ColorUtil.blue(startColor)};
        for (int i = 0; i < 3; i++) {
            barLabels[i] = UiKit.label(this, CHANNEL_NAMES[i] + " " + channels[i]);
            panel.addView(barLabels[i]);
            bars[i] = UiKit.seekBar(this);
            bars[i].setMax(255);
            bars[i].setProgress(channels[i]);
            panel.addView(bars[i], new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        final EditText hexInput = UiKit.editText(this, "#RRGGBB");
        hexInput.setText(ColorUtil.toHex(startColor));
        hexInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        hexInput.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        panel.addView(hexInput);

        final ColorSync sync = new ColorSync(picker, preview, previewLabel, bars, barLabels, hexInput);
        sync.apply(startColor, true, false);

        picker.setOnColorChangedListener(new ColorPickerView.OnColorChangedListener() {
            @Override
            public void onColorChanged(int color) {
                sync.apply(color, true, true);
            }
        });
        for (int i = 0; i < 3; i++) {
            bars[i].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser) {
                        return;
                    }
                    int color = ColorUtil.rgb(bars[0].getProgress(),
                            bars[1].getProgress(), bars[2].getProgress());
                    sync.apply(color, false, true);
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
        }
        hexInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                int color = ColorUtil.fromHex(s == null ? null : s.toString());
                if (color == -1) {
                    return;
                }
                sync.apply(color, false, false);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        panel.addView(gap(10));
        LinearLayout actions = UiKit.horizontal(this);
        TextView cancel = UiKit.secondaryButton(this, "取消");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView confirm = UiKit.primaryButton(this, "确定");
        confirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int color = picker.getColor();
                brush.setColor(color);
                pushRecentColor(color);
                canvasView.setBrush(brush);
                refreshBrushUi();
                dialog.dismiss();
            }
        });
        LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        confirmParams.leftMargin = dp(8);
        actions.addView(confirm, confirmParams);
        panel.addView(actions);

        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.92f);
    }

    private class ColorSync {
        private final ColorPickerView picker;
        private final View preview;
        private final TextView previewLabel;
        private final SeekBar[] bars;
        private final TextView[] barLabels;
        private final EditText hexInput;
        private boolean lock;

        ColorSync(ColorPickerView picker, View preview, TextView previewLabel,
                  SeekBar[] bars, TextView[] barLabels, EditText hexInput) {
            this.picker = picker;
            this.preview = preview;
            this.previewLabel = previewLabel;
            this.bars = bars;
            this.barLabels = barLabels;
            this.hexInput = hexInput;
        }

        void apply(int color, boolean fromPicker, boolean updateHex) {
            if (lock) {
                return;
            }
            lock = true;
            try {
                int opaque = color | 0xFF000000;
                if (!fromPicker) {
                    picker.setColor(opaque);
                }
                preview.setBackground(UiKit.roundRect(opaque, UiKit.COLOR_STROKE, dp(10)));
                previewLabel.setText(ColorUtil.toHex(opaque));
                int[] channels = new int[]{ColorUtil.red(opaque), ColorUtil.green(opaque), ColorUtil.blue(opaque)};
                for (int i = 0; i < 3; i++) {
                    bars[i].setProgress(channels[i]);
                    barLabels[i].setText(CHANNEL_NAMES[i] + " " + channels[i]);
                }
                if (updateHex) {
                    String hex = ColorUtil.toHex(opaque);
                    if (!hex.equals(hexInput.getText().toString())) {
                        hexInput.setText(hex);
                    }
                }
            } finally {
                lock = false;
            }
        }
    }

    private void pushRecentColor(int color) {
        int opaque = color | 0xFF000000;
        ArrayList<Integer> colors = new ArrayList<Integer>();
        colors.add(Integer.valueOf(opaque));
        for (int i = 0; i < recentColors.length && colors.size() < MAX_RECENT_COLORS; i++) {
            int existing = recentColors[i] | 0xFF000000;
            if (existing != opaque) {
                colors.add(Integer.valueOf(existing));
            }
        }
        recentColors = new int[colors.size()];
        for (int i = 0; i < colors.size(); i++) {
            recentColors[i] = colors.get(i).intValue();
        }
    }

    // ------------------------------------------------------------------
    // 图层面板
    // ------------------------------------------------------------------

    private void showLayersDialog() {
        Dialog dialog = UiKit.dialog(this);
        LayersPanel panel = new LayersPanel(dialog);
        panel.show();
    }

    private class LayersPanel {
        private final Dialog dialog;
        private final LinearLayout listBox;
        private final SeekBar opacityBar;
        private final TextView opacityLabel;

        LayersPanel(Dialog dialog) {
            this.dialog = dialog;
            this.listBox = new LinearLayout(MainActivity.this);
            this.listBox.setOrientation(LinearLayout.VERTICAL);
            this.opacityLabel = UiKit.label(MainActivity.this, "不透明度 100%");
            this.opacityBar = UiKit.seekBar(MainActivity.this);
            this.opacityBar.setMax(100);
        }

        void show() {
            LinearLayout panel = UiKit.panel(MainActivity.this);
            panel.addView(dialogTitle("图层"));
            panel.addView(UiKit.label(MainActivity.this, "列表顶部为最上层；最多 12 个图层"));
            panel.addView(listBox, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(gap(6));
            panel.addView(opacityLabel);
            panel.addView(opacityBar, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            opacityBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (!fromUser) {
                        return;
                    }
                    LayerStack stack = canvasView.getLayerStack();
                    LayerModel active = stack == null ? null : stack.getActive();
                    if (active == null) {
                        return;
                    }
                    active.setOpacity(progress);
                    opacityLabel.setText("不透明度 " + progress + "%");
                    canvasView.onLayerDataChanged();
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    refresh();
                }
            });

            LinearLayout rowOne = UiKit.horizontal(MainActivity.this);
            rowOne.addView(actionChip("新建图层", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    LayerStack stack = canvasView.getLayerStack();
                    if (stack == null) {
                        return;
                    }
                    if (stack.addLayer() == null) {
                        toast("最多 12 个图层");
                        return;
                    }
                    canvasView.clearHistory();
                    canvasView.onLayerDataChanged();
                    refresh();
                }
            }), weightParams(6));
            rowOne.addView(actionChip("删除图层", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    LayerStack stack = canvasView.getLayerStack();
                    if (stack == null) {
                        return;
                    }
                    if (!stack.removeActive()) {
                        toast("至少保留一个图层");
                        return;
                    }
                    canvasView.clearHistory();
                    canvasView.onLayerDataChanged();
                    refresh();
                }
            }), weightParams(0));
            panel.addView(rowOne);

            LinearLayout rowTwo = UiKit.horizontal(MainActivity.this);
            rowTwo.addView(actionChip("上移", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    LayerStack stack = canvasView.getLayerStack();
                    if (stack == null) {
                        return;
                    }
                    if (!stack.moveActiveUp()) {
                        toast("已经是最上层");
                        return;
                    }
                    canvasView.clearHistory();
                    canvasView.onLayerDataChanged();
                    refresh();
                }
            }), weightParams(6));
            rowTwo.addView(actionChip("下移", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    LayerStack stack = canvasView.getLayerStack();
                    if (stack == null) {
                        return;
                    }
                    if (!stack.moveActiveDown()) {
                        toast("已经是最底层");
                        return;
                    }
                    canvasView.clearHistory();
                    canvasView.onLayerDataChanged();
                    refresh();
                }
            }), weightParams(6));
            rowTwo.addView(actionChip("向下合并", false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    LayerStack stack = canvasView.getLayerStack();
                    if (stack == null) {
                        return;
                    }
                    if (!stack.mergeDown()) {
                        toast("当前图层下方没有图层");
                        return;
                    }
                    canvasView.clearHistory();
                    canvasView.onLayerDataChanged();
                    refresh();
                    toast("已向下合并");
                }
            }), weightParams(0));
            panel.addView(rowTwo);
            panel.addView(gap(8));

            TextView done = UiKit.primaryButton(MainActivity.this, "完成");
            done.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                }
            });
            panel.addView(done, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            refresh();
            UiKit.showDialog(dialog, UiKit.scroll(MainActivity.this, panel), 0.92f);
        }

        private LinearLayout.LayoutParams weightParams(int rightMarginDp) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (rightMarginDp > 0) {
                params.rightMargin = dp(rightMarginDp);
            }
            return params;
        }

        private TextView actionChip(String label, boolean danger, View.OnClickListener listener) {
            TextView view = UiKit.text(MainActivity.this, label, 13f,
                    danger ? UiKit.COLOR_DANGER : UiKit.COLOR_TEXT, false);
            view.setGravity(Gravity.CENTER);
            view.setPadding(dp(6), dp(9), dp(6), dp(9));
            view.setBackground(UiKit.roundRect(danger ? 0xFFFFF1F1 : UiKit.COLOR_BG_SECONDARY,
                    UiKit.COLOR_STROKE, dp(10)));
            view.setOnClickListener(listener);
            return view;
        }

        void refresh() {
            listBox.removeAllViews();
            LayerStack stack = canvasView.getLayerStack();
            if (stack == null) {
                return;
            }
            int activeIndex = stack.getActiveIndex();
            for (int i = stack.size() - 1; i >= 0; i--) {
                LayerModel layer = stack.get(i);
                if (layer == null) {
                    continue;
                }
                listBox.addView(buildRow(i, layer, i == activeIndex));
            }
            LayerModel active = stack.getActive();
            int opacity = active == null ? 100 : active.getOpacity();
            opacityBar.setProgress(opacity);
            opacityLabel.setText("不透明度 " + opacity + "%");
        }

        private View buildRow(final int index, LayerModel layer, boolean selected) {
            LinearLayout row = UiKit.horizontal(MainActivity.this);
            row.setPadding(dp(8), dp(8), dp(8), dp(8));
            row.setBackground(UiKit.roundRect(
                    selected ? UiKit.COLOR_ACCENT_SOFT : UiKit.COLOR_BG_SECONDARY, 0, dp(12)));
            row.setClickable(true);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    LayerStack stack = canvasView.getLayerStack();
                    if (stack == null) {
                        return;
                    }
                    stack.setActiveIndex(index);
                    canvasView.onLayerDataChanged();
                    refresh();
                }
            });

            ImageView thumb = new ImageView(MainActivity.this);
            Bitmap thumbnail = makeLayerThumbnail(layer);
            if (thumbnail != null) {
                thumb.setImageBitmap(thumbnail);
            }
            thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
            thumb.setBackground(UiKit.roundRect(UiKit.COLOR_BG, UiKit.COLOR_STROKE, dp(6)));
            row.addView(thumb, new LinearLayout.LayoutParams(dp(42), dp(56)));

            LinearLayout info = UiKit.vertical(MainActivity.this);
            TextView name = UiKit.text(MainActivity.this, layer.getName(), 14f,
                    selected ? UiKit.COLOR_ACCENT : UiKit.COLOR_TEXT, selected);
            name.setSingleLine(true);
            TextView meta = UiKit.text(MainActivity.this, "不透明度 " + layer.getOpacity() + "%",
                    12f, UiKit.COLOR_TEXT_SECONDARY, false);
            info.addView(name);
            info.addView(meta);
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            infoParams.leftMargin = dp(10);
            row.addView(info, infoParams);

            IconButton eye = createIconButton(
                    layer.isVisible() ? IconButton.Icon.EYE : IconButton.Icon.EYE_OFF,
                    layer.isVisible() ? "隐藏图层" : "显示图层",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            LayerStack stack = canvasView.getLayerStack();
                            LayerModel target = stack == null ? null : stack.get(index);
                            if (target == null) {
                                return;
                            }
                            target.setVisible(!target.isVisible());
                            canvasView.onLayerDataChanged();
                            refresh();
                        }
                    });
            eye.setTintColor(layer.isVisible() ? UiKit.COLOR_TEXT_SECONDARY : UiKit.COLOR_MUTED);
            row.addView(eye, new LinearLayout.LayoutParams(dp(36), dp(36)));

            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.bottomMargin = dp(6);
            row.setLayoutParams(rowParams);
            return row;
        }
    }

    private Bitmap makeLayerThumbnail(LayerModel layer) {
        if (layer == null) {
            return null;
        }
        Bitmap source = layer.getBitmap();
        if (source == null || source.isRecycled()) {
            return null;
        }
        try {
            // 保持比例缩放后居中放进小方框，横构图的图层缩略图不会被压扁
            int boxW = Math.max(1, dp(42));
            int boxH = Math.max(1, dp(56));
            float scale = Math.min(boxW / (float) source.getWidth(), boxH / (float) source.getHeight());
            int width = Math.max(1, Math.round(source.getWidth() * scale));
            int height = Math.max(1, Math.round(source.getHeight() * scale));
            Bitmap scaled = Bitmap.createScaledBitmap(source, width, height, true);
            Bitmap output = Bitmap.createBitmap(boxW, boxH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(scaled, (boxW - width) / 2f, (boxH - height) / 2f, null);
            if (scaled != source) {
                scaled.recycle();
            }
            return output;
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 文本
    // ------------------------------------------------------------------

    private void showTextDialog() {
        final TextObject pending = canvasView.getPendingText();
        final Dialog dialog = UiKit.dialog(this);
        LinearLayout panel = UiKit.panel(this);
        panel.addView(dialogTitle(pending == null ? "添加文本" : "编辑文本"));

        final EditText input = UiKit.editText(this, "输入要放置的文字…");
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if (pending != null) {
            input.setText(pending.getText());
        }
        panel.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        panel.addView(UiKit.label(this, "颜色跟随当前色 " + ColorUtil.toHex(brush.getColor())));

        final int[] textSize = new int[]{pending == null ? 48 : Math.round(pending.getTextSize())};
        addSlider(panel, "字号", Math.round(TextObject.MIN_TEXT_SIZE),
                Math.round(TextObject.MAX_TEXT_SIZE), textSize[0], " px", new ValueListener() {
                    @Override
                    public void onValueChanged(int value) {
                        textSize[0] = value;
                        if (canvasView.getPendingText() != null) {
                            canvasView.updatePendingText(input.getText().toString(), value);
                        }
                    }
                });

        panel.addView(gap(8));
        if (pending == null) {
            TextView place = UiKit.primaryButton(this, "放置到画布");
            place.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String text = input.getText().toString();
                    if (text.trim().length() == 0) {
                        toast("请先输入文字");
                        return;
                    }
                    canvasView.placeText(text, textSize[0]);
                    dialog.dismiss();
                    toast("拖动文字调整位置；点底部「文本」可编辑或合并");
                }
            });
            panel.addView(place, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(gap(8));
            TextView cancel = UiKit.secondaryButton(this, "取消");
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                }
            });
            panel.addView(cancel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            TextView update = UiKit.primaryButton(this, "更新文字");
            update.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String text = input.getText().toString();
                    if (text.trim().length() == 0) {
                        toast("文字不能为空");
                        return;
                    }
                    canvasView.updatePendingText(text, textSize[0]);
                    dialog.dismiss();
                }
            });
            panel.addView(update, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(gap(8));

            TextView merge = UiKit.secondaryButton(this, "合并到当前图层");
            merge.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String text = input.getText().toString();
                    if (text.trim().length() == 0) {
                        toast("文字不能为空");
                        return;
                    }
                    canvasView.updatePendingText(text, textSize[0]);
                    if (canvasView.commitPendingText()) {
                        dialog.dismiss();
                        toast("文字已合并到当前图层");
                    } else {
                        toast("合并失败");
                    }
                }
            });
            panel.addView(merge, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(gap(8));

            TextView remove = UiKit.dangerButton(this, "删除文字");
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    canvasView.removePendingText();
                    dialog.dismiss();
                    toast("已删除浮动文字");
                }
            });
            panel.addView(remove, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        UiKit.showDialog(dialog, UiKit.scroll(this, panel), 0.92f);
    }

    private void commitText() {
        if (canvasView.getPendingText() == null) {
            toast("没有待合并的文字");
            return;
        }
        if (canvasView.commitPendingText()) {
            toast("文字已合并到当前图层");
        } else {
            toast("合并失败：文字为空");
        }
    }

    // ------------------------------------------------------------------
    // 导出 PNG
    // ------------------------------------------------------------------

    private void exportPng() {
        if (!mergePendingTextForPersistence()) {
            return;
        }
        Bitmap bitmap = null;
        try {
            bitmap = canvasView.exportBitmap();
            if (bitmap == null) {
                toast("导出失败：没有可导出的画布");
                return;
            }
            String fileName = "简绘_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                    .format(new Date()) + ".png";
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveToMediaStore(bitmap, fileName);
            } else {
                saveToAppPictures(bitmap, fileName);
            }
        } catch (Exception e) {
            toast("保存失败：" + describe(e));
        } finally {
            if (bitmap != null) {
                bitmap.recycle();
            }
        }
    }

    private void saveToMediaStore(Bitmap bitmap, String fileName) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        values.put(MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/简绘");
        values.put(MediaStore.Images.Media.IS_PENDING, Integer.valueOf(1));

        Uri uri;
        try {
            uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        } catch (Exception e) {
            throw new IOException("无法创建相册条目：" + describe(e));
        }
        if (uri == null) {
            throw new IOException("无法创建相册条目");
        }

        OutputStream output = null;
        try {
            output = getContentResolver().openOutputStream(uri);
            if (output == null) {
                throw new IOException("无法打开相册写入流");
            }
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("PNG 编码失败");
            }
            output.flush();
        } catch (IOException e) {
            try {
                getContentResolver().delete(uri, null, null);
            } catch (Throwable ignored) {
            }
            throw e;
        } finally {
            closeQuietly(output);
        }

        ContentValues finished = new ContentValues();
        finished.put(MediaStore.Images.Media.IS_PENDING, Integer.valueOf(0));
        try {
            getContentResolver().update(uri, finished, null, null);
        } catch (Throwable ignored) {
        }
        toast("已保存到相册 Pictures/简绘/" + fileName);
    }

    private void saveToAppPictures(Bitmap bitmap, String fileName) throws IOException {
        File base = getExternalFilesDir(Environment.DIRECTORY_PICTURES);
        if (base == null) {
            base = getFilesDir();
        }
        File directory = new File(base, "简绘");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("无法创建保存目录");
        }
        File file = new File(directory, fileName);
        FileOutputStream output = null;
        try {
            output = new FileOutputStream(file);
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw new IOException("PNG 编码失败");
            }
            output.flush();
        } finally {
            closeQuietly(output);
        }
        try {
            MediaScannerConnection.scanFile(this,
                    new String[]{file.getAbsolutePath()},
                    new String[]{"image/png"}, null);
        } catch (Throwable ignored) {
        }
        toast("已保存：" + file.getAbsolutePath());
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException ignored) {
        }
    }

    // ------------------------------------------------------------------
    // 通用小部件
    // ------------------------------------------------------------------

    private SeekBar addSlider(LinearLayout parent, final String title, final int min,
                              final int max, int initial, final String suffix,
                              final ValueListener listener) {
        int value = Math.max(min, Math.min(max, initial));
        final TextView label = UiKit.label(this, title + " " + value + suffix);
        parent.addView(label);
        SeekBar bar = UiKit.seekBar(this);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int current = min + progress;
                label.setText(title + " " + current + suffix);
                if (listener != null) {
                    listener.onValueChanged(current);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        parent.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    private TextView dialogTitle(String text) {
        TextView view = UiKit.text(this, text, 16f, UiKit.COLOR_TEXT, true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        view.setLayoutParams(params);
        return view;
    }

    private View gap(int heightDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return view;
    }

    private TextView menuButton(String label, View.OnClickListener listener) {
        TextView view = UiKit.text(this, label, 14f, UiKit.COLOR_TEXT, false);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(14), dp(12), dp(14), dp(12));
        view.setBackground(UiKit.roundRect(UiKit.COLOR_BG_SECONDARY, 0, dp(12)));
        view.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        view.setLayoutParams(params);
        return view;
    }

    private int dp(float value) {
        return UiKit.dp(this, value);
    }

    private void toast(String message) {
        UiKit.toast(this, message);
    }

    private static String describe(Throwable e) {
        if (e == null) {
            return "未知错误";
        }
        String message = e.getMessage();
        if (message == null || message.length() == 0) {
            return e.getClass().getSimpleName();
        }
        return message;
    }
}
