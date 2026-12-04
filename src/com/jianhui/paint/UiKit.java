package com.jianhui.paint;

import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * UI 工具：颜色、dp/sp 换算、圆角背景、对话框、输入框、滑块等。
 * 全部用代码构建，不依赖任何资源文件。
 */
public final class UiKit {

    public static final int COLOR_BG = 0xFFFFFFFF;
    public static final int COLOR_BG_SECONDARY = 0xFFF5F6F8;
    public static final int COLOR_ACCENT = 0xFF4C6FFF;
    public static final int COLOR_ACCENT_SOFT = 0xFFEFF2FF;
    public static final int COLOR_STROKE = 0xFFE6E8EC;
    public static final int COLOR_TEXT = 0xFF1B1D21;
    public static final int COLOR_TEXT_SECONDARY = 0xFF7A828C;
    public static final int COLOR_DANGER = 0xFFE5484D;
    public static final int COLOR_MUTED = 0xFFB8BEC8;

    private UiKit() {
    }

    public static int dp(Context context, float value) {
        if (context == null) {
            return (int) value;
        }
        return (int) (context.getResources().getDisplayMetrics().density * value + 0.5f);
    }

    public static float dpf(Context context, float value) {
        if (context == null) {
            return value;
        }
        return context.getResources().getDisplayMetrics().density * value;
    }

    // ------------------------------------------------------------------
    // 大屏适配度量
    // ------------------------------------------------------------------

    /** 当前窗口「短边」的 dp 值（手机横屏仍算手机、平板/桌面窗口算大屏）。 */
    public static int windowSmallestDp(Context context) {
        if (context == null) {
            return 360;
        }
        Configuration config = context.getResources().getConfiguration();
        int w = config.screenWidthDp;
        int h = config.screenHeightDp;
        if (w <= 0 || h <= 0) {
            return 360;
        }
        return Math.min(w, h);
    }

    /** 平板 / 桌面窗口（短边 >= 600dp）。 */
    public static boolean isLarge(Context context) {
        return windowSmallestDp(context) >= 600;
    }

    /** 更宽的大屏（短边 >= 840dp），用于再放宽尺寸。 */
    public static boolean isExtraLarge(Context context) {
        return windowSmallestDp(context) >= 840;
    }

    /** 大屏上整体放大一档的系数：1.0 / 1.12 / 1.22。 */
    public static float uiScale(Context context) {
        if (isExtraLarge(context)) {
            return 1.22f;
        }
        if (isLarge(context)) {
            return 1.12f;
        }
        return 1.0f;
    }

    /** 窗口高度很矮时（例如手机横屏），把顶部/底部的留白收紧，保证画布有空间。 */
    public static boolean isShortWindow(Context context) {
        if (context == null) {
            return false;
        }
        int h = context.getResources().getConfiguration().screenHeightDp;
        return h > 0 && h < 520;
    }

    /** 对话框最大宽度：手机上按比例，大屏上封顶而不是拉满。 */
    public static int maxDialogWidthPx(Context context) {
        if (isExtraLarge(context)) {
            return dp(context, 680);
        }
        if (isLarge(context)) {
            return dp(context, 600);
        }
        return dp(context, 520);
    }

    public static int sp(Context context, float value) {
        if (context == null) {
            return (int) value;
        }
        return (int) (context.getResources().getDisplayMetrics().scaledDensity * value + 0.5f);
    }

    public static GradientDrawable roundRect(int fillColor, int strokeColor, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(fillColor);
        drawable.setCornerRadius(Math.max(0f, radiusPx));
        if (strokeColor != 0) {
            drawable.setStroke(1, strokeColor);
        }
        return drawable;
    }

    public static GradientDrawable circle(int fillColor, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(fillColor);
        if (strokeColor != 0) {
            drawable.setStroke(1, strokeColor);
        }
        return drawable;
    }

    public static RippleDrawable ripple(int color) {
        return new RippleDrawable(ColorStateList.valueOf(color), null, null);
    }

    public static TextView text(Context context, String content, float sizeSp, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(content == null ? "" : content);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setIncludeFontPadding(false);
        return view;
    }

    public static TextView title(Context context, String content) {
        return text(context, content, 16f, COLOR_TEXT, true);
    }

    public static TextView label(Context context, String content) {
        return text(context, content, 13f, COLOR_TEXT_SECONDARY, false);
    }

    public static TextView secondaryButton(Context context, String content) {
        float scale = uiScale(context);
        TextView view = text(context, content, 14f * scale, COLOR_TEXT, false);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 14 * scale), dp(context, 9 * scale),
                dp(context, 14 * scale), dp(context, 9 * scale));
        view.setBackground(roundRect(COLOR_BG_SECONDARY, COLOR_STROKE, dp(context, 12 * scale)));
        view.setClickable(true);
        return view;
    }

    public static TextView primaryButton(Context context, String content) {
        TextView view = text(context, content, 14f, Color.WHITE, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10));
        view.setBackground(roundRect(COLOR_ACCENT, 0, dp(context, 12)));
        view.setClickable(true);
        return view;
    }

    public static TextView dangerButton(Context context, String content) {
        TextView view = text(context, content, 14f, COLOR_DANGER, false);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(context, 14), dp(context, 9), dp(context, 14), dp(context, 9));
        view.setBackground(roundRect(0xFFFFF1F1, 0, dp(context, 12)));
        view.setClickable(true);
        return view;
    }

    public static LinearLayout vertical(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    public static LinearLayout horizontal(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    public static LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width, height);
    }

    public static LinearLayout.LayoutParams weighted(int width, int height, float weight) {
        return new LinearLayout.LayoutParams(width, height, weight);
    }

    public static FrameLayout.LayoutParams frameLp(int width, int height, int gravity) {
        return new FrameLayout.LayoutParams(width, height, gravity);
    }

    public static void margins(View view, int leftDp, int topDp, int rightDp, int bottomDp) {
        if (view == null) {
            return;
        }
        ViewGroup.LayoutParams params = view.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            margins.setMargins(dp(view.getContext(), leftDp), dp(view.getContext(), topDp),
                    dp(view.getContext(), rightDp), dp(view.getContext(), bottomDp));
            view.setLayoutParams(margins);
        }
    }

    public static View spacer(Context context, int heightDp) {
        View view = new View(context);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(context, heightDp)));
        return view;
    }

    public static View divider(Context context) {
        View view = new View(context);
        view.setBackgroundColor(COLOR_STROKE);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 1)));
        view.setLayoutParams(params);
        return view;
    }

    public static EditText editText(Context context, String hint) {
        EditText edit = new EditText(context);
        edit.setTextSize(14f);
        edit.setTextColor(COLOR_TEXT);
        edit.setHint(hint == null ? "" : hint);
        edit.setHintTextColor(COLOR_TEXT_SECONDARY);
        edit.setBackground(roundRect(COLOR_BG_SECONDARY, COLOR_STROKE, dp(context, 10)));
        edit.setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10));
        edit.setSingleLine(true);
        return edit;
    }

    public static SeekBar seekBar(Context context) {
        SeekBar bar = new SeekBar(context);
        ColorStateList accent = ColorStateList.valueOf(COLOR_ACCENT);
        bar.setProgressTintList(accent);
        bar.setThumbTintList(accent);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(COLOR_STROKE));
        return bar;
    }

    public static Dialog dialog(Context context) {
        Dialog dialog = new Dialog(context, android.R.style.Theme_Material_Light_Dialog_NoActionBar);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.dimAmount = 0.35f;
            window.setAttributes(attributes);
        }
        return dialog;
    }

    public static LinearLayout panel(Context context) {
        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        float pad = 18 * uiScale(context);
        panel.setPadding(dp(context, pad), dp(context, pad), dp(context, pad), dp(context, pad));
        panel.setBackground(roundRect(COLOR_BG, 0, dp(context, 16 * uiScale(context))));
        return panel;
    }

    public static ScrollView scroll(Context context, View content) {
        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        scrollView.setClipToPadding(false);
        scrollView.setVerticalScrollBarEnabled(true);
        scrollView.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scrollView;
    }

    public static void showDialog(Dialog dialog, View content, float widthRatio) {
        if (dialog == null || content == null) {
            return;
        }
        dialog.setContentView(content);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            Context context = dialog.getContext();
            DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            int width = Math.min((int) (metrics.widthPixels * widthRatio), maxDialogWidthPx(context));
            window.setLayout(Math.max(dp(dialog.getContext(), 240), width),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    public static int screenWidth(Context context) {
        if (context == null) {
            return 1080;
        }
        return context.getResources().getDisplayMetrics().widthPixels;
    }

    public static void toast(Context context, String message) {
        if (context == null || TextUtils.isEmpty(message)) {
            return;
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }

    public static String formatTime(long timeMillis) {
        if (timeMillis <= 0L) {
            return "";
        }
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
            return format.format(new Date(timeMillis));
        } catch (Throwable ignored) {
            return "";
        }
    }
}
