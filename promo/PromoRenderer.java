import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Random;

/**
 * 简绘 宣传片渲染器：纯 Java2D 逐帧绘制，输出 raw BGR24 到 stdout 交给 ffmpeg 编码。
 * 单帧调试：java PromoRenderer --frame <n> <out.png>
 */
public final class PromoRenderer {

    static final int W = 1920, H = 1080, FPS = 30, TOTAL_FRAMES = 40 * FPS;

    // 配色（与 App 一致）
    static final Color BG_A = new Color(0xF7, 0xF8, 0xFC);
    static final Color BG_B = new Color(0xEC, 0xEF, 0xF7);
    static final Color INK = new Color(0x14, 0x16, 0x1C);
    static final Color INK_2 = new Color(0x6B, 0x72, 0x80);
    static final Color INK_3 = new Color(0x9C, 0xA4, 0xB2);
    static final Color ACCENT = new Color(0x4C, 0x6F, 0xFF);
    static final Color ACCENT_2 = new Color(0x8B, 0x5C, 0xF6);
    static final Color PAPER = Color.WHITE;
    static final Color LINE = new Color(0xE6, 0xE8, 0xEC);
    static final Color SOFT = new Color(0xF2, 0xF4, 0xF9);
    static final Color AMBER = new Color(0xFF, 0xC4, 0x4D);

    static Font F_ROUND_B, F_ROUND_R, F_ROUND_L, F_SANS, F_SANS_B;

    static BufferedImage ICON;

    public static void main(String[] args) throws Exception {
        loadFonts();
        ICON = ImageIO.read(new File(args.length > 2 && args[0].equals("--frame") ? args[2] : "icon.png"));
        if (args.length >= 2 && args[0].equals("--frame")) {
            int n = Integer.parseInt(args[1]);
            BufferedImage img = newFrame();
            Graphics2D g = img.createGraphics();
            setup(g);
            renderFrame(g, n);
            g.dispose();
            ImageIO.write(img, "png", new File(args[3]));
            System.out.println("wrote " + args[3] + " frame=" + n);
            return;
        }
        // 流式输出
        BufferedImage img = newFrame();
        Graphics2D g = img.createGraphics();
        int[] rgb = ((java.awt.image.DataBufferInt) img.getRaster().getDataBuffer()).getData();
        int limit = TOTAL_FRAMES;
        String envLimit = System.getenv("PROMO_FRAMES");
        if (envLimit != null && envLimit.length() > 0) {
            limit = Math.min(limit, Integer.parseInt(envLimit));
        }
        BufferedOutputStream out = new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 1 << 20);
        byte[] row = new byte[W * 3];
        for (int f = 0; f < limit; f++) {
            setup(g);
            renderFrame(g, f);
            for (int y = 0; y < H; y++) {
                int off = y * W;
                for (int x = 0; x < W; x++) {
                    int c = rgb[off + x];
                    row[x * 3] = (byte) (c & 0xFF);
                    row[x * 3 + 1] = (byte) ((c >> 8) & 0xFF);
                    row[x * 3 + 2] = (byte) ((c >> 16) & 0xFF);
                }
                out.write(row);
            }
        }
        out.flush();
    }

    static BufferedImage newFrame() {
        return new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    }

    static void setup(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setComposite(AlphaComposite.SrcOver);
    }

    static void loadFonts() {
        F_ROUND_B = load("/system/fonts/FZYuanT-SC-Bold.ttf", "SansSerif", Font.BOLD);
        F_ROUND_R = load("/system/fonts/FZYuanT-SC-Regular.ttf", "SansSerif", Font.PLAIN);
        F_ROUND_L = load("/system/fonts/FZYuanT-SC-Light.ttf", "SansSerif", Font.PLAIN);
        F_SANS = load("/system/fonts/HarmonyOS_Sans_SC.ttf", "SansSerif", Font.PLAIN);
        F_SANS_B = load("/system/fonts/HarmonyOS_Sans_SC.ttf", "SansSerif", Font.BOLD);
    }

    static Font load(String path, String fallback, int style) {
        try {
            return Font.createFont(Font.TRUETYPE_FONT, new File(path));
        } catch (Exception e) {
            System.err.println("font fallback: " + path + " (" + e.getMessage() + ")");
            return new Font(fallback, style, 40);
        }
    }

    // ---------------------------------------------------------------- 时间线
    static final double S1 = 0.0, S2 = 4.6, S3 = 11.2, S4 = 17.2, S5 = 23.2, S6 = 28.2, S7 = 33.2, S8 = 36.6;

    static void renderFrame(Graphics2D g, int frame) {
        double t = frame / (double) FPS;
        background(g, t);
        if (t < S2) scene1(g, t - S1);
        else if (t < S3) scene2(g, t - S2);
        else if (t < S4) scene3(g, t - S3);
        else if (t < S5) scene4(g, t - S4);
        else if (t < S6) scene5(g, t - S5);
        else if (t < S7) scene6(g, t - S6);
        else if (t < S8) scene7(g, t - S7);
        else scene8(g, t - S8);
    }

    // ---------------------------------------------------------------- 通用辅助
    static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    static double seg(double t, double a, double b) { return clamp01((t - a) / (b - a)); }
    static double easeOut(double x) { double p = clamp01(x); return 1 - Math.pow(1 - p, 3); }
    static double easeIn(double x) { double p = clamp01(x); return p * p * p; }
    static double easeInOut(double x) {
        double p = clamp01(x);
        return p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2;
    }
    static double easeBack(double x) {
        double p = clamp01(x);
        double c = 1.70158;
        return 1 + (c + 1) * Math.pow(p - 1, 3) + c * Math.pow(p - 1, 2);
    }
    static double lerp(double a, double b, double k) { return a + (b - a) * k; }
    static int alpha(double a) { return (int) Math.round(clamp01(a) * 255); }
    static Color withAlpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha(a));
    }

    static void background(Graphics2D g, double t) {
        GradientPaint p = new GradientPaint(0, 0, BG_A, 0, H, BG_B);
        g.setPaint(p);
        g.fillRect(0, 0, W, H);
        // 柔和光斑
        double drift = Math.sin(t * 0.35) * 60;
        radial(g, W * 0.22 + drift, H * 0.18, 900, withAlpha(ACCENT, 0.10), new Color(0, 0, 0, 0));
        radial(g, W * 0.82 - drift, H * 0.86, 820, withAlpha(ACCENT_2, 0.10), new Color(0, 0, 0, 0));
    }

    static void radial(Graphics2D g, double cx, double cy, double r, Color inner, Color outer) {
        float[] frac = {0f, 1f};
        Color[] cols = {inner, outer};
        RadialGradientPaint rg = new RadialGradientPaint(
                new Point2Dd(cx, cy), (float) r, frac, cols);
        g.setPaint(rg);
        g.fill(new java.awt.geom.Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
    }

    /** java.awt 的 Point2D.Double 别名，避免重复 import */
    static final class Point2Dd extends java.awt.geom.Point2D.Double {
        Point2Dd(double x, double y) { super(x, y); }
    }

    static void roundRect(Graphics2D g, double x, double y, double w, double h, double r,
                          Color fill, Color stroke, double strokeW) {
        java.awt.geom.RoundRectangle2D.Double s =
                new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2);
        if (fill != null) {
            g.setColor(fill);
            g.fill(s);
        }
        if (stroke != null && strokeW > 0) {
            g.setColor(stroke);
            g.setStroke(new BasicStroke((float) strokeW));
            g.draw(s);
        }
    }

    /** 多层外扩模拟柔和阴影（比 blur 便宜） */
    static void shadow(Graphics2D g, double x, double y, double w, double h, double r, double spread, double a) {
        int steps = 10;
        for (int i = steps; i >= 1; i--) {
            double k = i / (double) steps;
            double grow = spread * k;
            double aa = a / steps * (1.05 - k * 0.55);
            roundRect(g, x - grow, y - grow * 0.75 + spread * 0.35, w + grow * 2, h + grow * 1.6,
                    r + grow, new Color(0x14, 0x1C, 0x2E, alpha(aa)), null, 0);
        }
    }

    static void text(Graphics2D g, String s, Font f, double size, Color c, double x, double y) {
        g.setFont(f.deriveFont((float) size));
        g.setColor(c);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (float) x, (float) (y + (fm.getAscent() - fm.getDescent()) / 2.0));
    }

    static void textWidthCenter(Graphics2D g, String s, Font f, double size, Color c, double cx, double cy) {
        g.setFont(f.deriveFont((float) size));
        g.setColor(c);
        FontMetrics fm = g.getFontMetrics();
        float w = fm.stringWidth(s);
        g.drawString(s, (float) (cx - w / 2.0), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
    }

    static double textWidth(Graphics2D g, String s, Font f, double size) {
        g.setFont(f.deriveFont((float) size));
        return g.getFontMetrics().stringWidth(s);
    }

    /** 用二次贝塞尔采样出一条折线，progress 控制画到哪 */
    static java.awt.geom.Path2D poly(double x0, double y0, double x1, double y1, double x2, double y2,
                                     int n, double progress) {
        java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
        int cnt = Math.max(2, (int) (n * clamp01(progress)));
        for (int i = 0; i < cnt; i++) {
            double k = i / (double) (n - 1);
            double mt = 1 - k;
            double x = mt * mt * x0 + 2 * mt * k * x1 + k * k * x2;
            double y = mt * mt * y0 + 2 * mt * k * y1 + k * k * y2;
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        return p;
    }

    static void stroke(Graphics2D g, Shape s, Color c, double w) {
        g.setColor(c);
        g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(s);
    }

    static void dot(Graphics2D g, double x, double y, double r, Color c) {
        g.setColor(c);
        g.fill(new java.awt.geom.Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
    }

    static void icon(Graphics2D g, double cx, double cy, double size, double rot, double alpha) {
        Graphics2D ga = (Graphics2D) g.create();
        ga.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) clamp01(alpha)));
        ga.translate(cx, cy);
        ga.rotate(rot);
        ga.drawImage(ICON, (int) (-size / 2), (int) (-size / 2), (int) size, (int) size, null);
        ga.dispose();
    }

    /** 光标/标记：白色描边 + 深色填充的小圆点 */
    static void markerDot(Graphics2D g, double x, double y, double r) {
        dot(g, x, y, r + 3, Color.WHITE);
        dot(g, x, y, r, INK);
    }

    // ---------------------------------------------------------------- 场景 1：开场
    static void scene1(Graphics2D g, double t) {
        double iconIn = easeBack(seg(t, 0.15, 1.15));
        double titleIn = easeOut(seg(t, 0.75, 1.65));
        double subIn = easeOut(seg(t, 1.05, 1.95));
        double out = 1 - easeIn(seg(t, 3.95, 4.6));

        double iconSize = 260 * (0.72 + 0.28 * iconIn);
        double iconY = 358 - 18 * (1 - titleIn);
        icon(g, W / 2.0, iconY, iconSize, Math.toRadians(-8 + 8 * iconIn), iconIn * out);

        g.setFont(F_ROUND_B.deriveFont(150f));
        String title = "简绘";
        double tw = textWidth(g, title, F_ROUND_B, 150);
        graphicsTranslate(g, 0, 26 * (1 - titleIn));
        textWidthCenter(g, title, F_ROUND_B, 150, withAlpha(INK, titleIn * out), W / 2.0, 638);
        graphicsTranslate(g, 0, -26 * (1 - titleIn));

        textWidthCenter(g, "一个画起来很舒服的安卓画板", F_ROUND_R, 46,
                withAlpha(INK_2, subIn * out), W / 2.0, 742);

        // 底部小标签
        double tagIn = easeOut(seg(t, 1.5, 2.2));
        String tag = "光谱调色 · 5 种笔刷 · 图层 · 导出 PNG";
        g.setFont(F_SANS.deriveFont(30f));
        double tagW = g.getFontMetrics().stringWidth(tag) + 68;
        double tx = W / 2.0 - tagW / 2, ty = 812;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (tagIn * out)));
        roundRect(g, tx, ty, tagW, 62, 31, withAlpha(Color.WHITE, 0.9), withAlpha(LINE, 1), 2);
        textWidthCenter(g, tag, F_SANS, 30, INK_2, W / 2.0, ty + 31);
        g.setComposite(AlphaComposite.SrcOver);
    }

    static void graphicsTranslate(Graphics2D g, double dx, double dy) {
        g.translate(dx, dy);
    }

    // ---------------------------------------------------------------- 场景 2：画布与笔刷
    // 纸张内容画在独立 ARGB 图层上，橡皮擦用 AlphaComposite.Clear 擦除（和 App 的图层模型一致）
    static BufferedImage paperContent(double[] p) {
        BufferedImage img = new BufferedImage(620, 800, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        // 铅笔
        if (p[0] > 0) {
            stroke(g, poly(90, 150, 300, 60, 520, 200, 200, p[0]), new Color(0x1B, 0x1D, 0x21), 3.2);
        }
        // 马克笔
        if (p[1] > 0) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
            g.setColor(ACCENT);
            g.setStroke(new BasicStroke(30, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(poly(80, 330, 300, 270, 540, 360, 200, p[1]));
            g.setComposite(AlphaComposite.SrcOver);
        }
        // 喷枪（散点）
        if (p[2] > 0) {
            Random rnd = new Random(20261204L);
            int n = (int) (900 * p[2]);
            for (int i = 0; i < n; i++) {
                double k = rnd.nextDouble();
                double mt = 1 - k;
                double cx = mt * mt * 90 + 2 * mt * k * 320 + k * k * 540;
                double cy = mt * mt * 500 + 2 * mt * k * 400 + k * k * 470;
                double ang = rnd.nextDouble() * Math.PI * 2;
                double rad = Math.sqrt(rnd.nextDouble()) * 42;
                g.setColor(new Color(0x8B, 0x5C, 0xF6, 46));
                double rr = 2.4;
                g.fill(new java.awt.geom.Ellipse2D.Double(
                        cx + Math.cos(ang) * rad - rr, cy + Math.sin(ang) * rad - rr, rr * 2, rr * 2));
            }
        }
        // 荧光笔
        if (p[3] > 0) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
            g.setColor(AMBER);
            g.setStroke(new BasicStroke(46, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
            g.draw(poly(70, 640, 300, 620, 545, 660, 160, p[3]));
            g.setComposite(AlphaComposite.SrcOver);
        }
        // 橡皮：擦掉马克笔中段
        if (p[4] > 0) {
            g.setComposite(AlphaComposite.Clear);
            double k = clamp01(p[4]);
            g.setStroke(new BasicStroke(46, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(poly(250, 300, 330, 300, 420, 340, 120, k));
            g.setComposite(AlphaComposite.SrcOver);
        }
        g.dispose();
        return img;
    }

    static void scene2(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.0, 0.7));
        double out = 1 - easeIn(seg(t, 6.0, 6.6));

        // 纸张
        double[] p = {
                seg(t, 0.55, 1.45),   // 铅笔
                seg(t, 1.55, 2.35),   // 马克笔
                seg(t, 2.45, 3.25),   // 喷枪
                seg(t, 3.35, 4.05),   // 荧光笔
                seg(t, 4.15, 5.05)    // 橡皮
        };
        double pw = 620, ph = 800;
        double px = 200 - 40 * (1 - in);
        double py = 140;
        Graphics2D gs = (Graphics2D) g.create();
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));
        gs.translate(px + pw / 2, py + ph / 2);
        gs.rotate(Math.toRadians(-1.2));
        gs.translate(-(px + pw / 2), -(py + ph / 2));
        shadow(gs, px, py, pw, ph, 26, 42, 0.30);
        roundRect(gs, px, py, pw, ph, 26, PAPER, null, 0);
        gs.drawImage(paperContent(p), (int) px, (int) py, null);
        roundRect(gs, px, py, pw, ph, 26, null, withAlpha(LINE, 0.9), 2);
        gs.dispose();

        // 右侧标题
        double titleIn = easeOut(seg(t, 0.3, 1.0));
        text(g, "5 种笔刷", F_ROUND_B, 62, withAlpha(INK, titleIn * out), 960, 250);
        text(g, "铅笔 / 马克笔 / 喷枪 / 荧光笔 / 橡皮", F_SANS, 30, withAlpha(INK_2, titleIn * out), 960, 312);

        String[] names = {"铅笔", "马克笔", "喷枪", "荧光笔", "橡皮"};
        String[] descs = {"硬边细线，勾线用", "半透明圆头，铺色用", "颗粒散点，做质感", "叠加变亮，做标记", "像橡皮一样擦除"};
        double[] starts = {0.55, 1.55, 2.45, 3.35, 4.15};
        double[] ends = {1.45, 2.35, 3.25, 4.05, 5.05};

        for (int i = 0; i < 5; i++) {
            double rowIn = easeOut(seg(t, 0.45 + i * 0.09, 0.95 + i * 0.09));
            double active = 1 - clamp01(Math.min(
                    Math.abs(t - (starts[i] + ends[i]) / 2) / 0.9, 1));
            double y = 400 + i * 118;
            double slide = 24 * (1 - rowIn);

            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                    (float) (rowIn * out)));
            if (active > 0.01) {
                roundRect(g, 936 + slide - 18, y - 52, 820, 104, 26,
                        withAlpha(ACCENT, 0.10 * active), null, 0);
            }
            // 序号圆点
            dot(g, 972 + slide, y, 17, active > 0.5 ? ACCENT : withAlpha(LINE, 1));
            textWidthCenter(g, String.valueOf(i + 1), F_SANS_B, 20,
                    active > 0.5 ? Color.WHITE : INK_2, 972 + slide, y + 1);
            text(g, names[i], F_ROUND_B, 40, INK, 1010 + slide, y - 12);
            text(g, descs[i], F_SANS, 25, INK_3, 1010 + slide, y + 24);

            // 行内笔迹预览
            double k = seg(t, starts[i], ends[i]);
            drawPreviewStroke(g, 1400 + slide, y, i, k, rowIn * out);
            g.setComposite(AlphaComposite.SrcOver);
        }
    }

    static void drawPreviewStroke(Graphics2D g, double x, double y, int type, double k, double alpha) {
        if (k <= 0) return;
        Shape s = poly(x - 80, y + 6, x - 10, y - 30, x + 90, y + 4, 80, k);
        switch (type) {
            case 0:
                stroke(g, s, withAlpha(new Color(0x1B, 0x1D, 0x21), alpha), 3);
                break;
            case 1: {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                        (float) (0.55 * alpha)));
                stroke(g2, s, ACCENT, 24);
                g2.dispose();
                break;
            }
            case 2: {
                Random rnd = new Random(7 + type);
                int n = (int) (260 * k);
                for (int i = 0; i < n; i++) {
                    double kk = rnd.nextDouble();
                    double mt = 1 - kk;
                    double cx = mt * mt * (x - 80) + 2 * mt * kk * (x - 10) + kk * kk * (x + 90);
                    double cy = mt * mt * (y + 6) + 2 * mt * kk * (y - 30) + kk * kk * (y + 4);
                    double ang = rnd.nextDouble() * Math.PI * 2;
                    double rad = Math.sqrt(rnd.nextDouble()) * 16;
                    dot(g, cx + Math.cos(ang) * rad, cy + Math.sin(ang) * rad, 2.2,
                            withAlpha(ACCENT_2, 0.4 * alpha));
                }
                break;
            }
            case 3: {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                        (float) (0.35 * alpha)));
                stroke(g2, s, AMBER, 30);
                g2.dispose();
                break;
            }
            default: {
                stroke(g, s, withAlpha(INK_3, alpha * 0.9), 10);
                // 虚线擦除提示
                g.setColor(withAlpha(Color.WHITE, alpha));
                g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(s);
                break;
            }
        }
    }

    // ---------------------------------------------------------------- 场景 3：调色
    static void svPanel(Graphics2D g, double x, double y, double w, double h, double radius,
                        float hue, double alpha) {
        Graphics2D gc = (Graphics2D) g.create();
        gc.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        java.awt.geom.RoundRectangle2D.Double clip =
                new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, radius * 2, radius * 2);
        gc.clip(clip);
        gc.setColor(Color.getHSBColor(hue, 1f, 1f));
        gc.fill(clip);
        gc.setPaint(new GradientPaint((float) x, 0, new Color(255, 255, 255, 255),
                (float) (x + w), 0, new Color(255, 255, 255, 0)));
        gc.fill(clip);
        gc.setPaint(new GradientPaint(0, (float) y, new Color(0, 0, 0, 0),
                0, (float) (y + h), new Color(0, 0, 0, 255)));
        gc.fill(clip);
        gc.dispose();
    }

    static void hueStrip(Graphics2D g, double x, double y, double w, double h, double alpha) {
        Graphics2D gc = (Graphics2D) g.create();
        gc.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        java.awt.geom.RoundRectangle2D.Double clip =
                new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, h, h);
        gc.clip(clip);
        for (int i = 0; i < 360; i++) {
            gc.setColor(Color.getHSBColor(i / 360f, 1f, 1f));
            gc.fillRect((int) (x + w * i / 360.0), (int) y, (int) (w / 360.0) + 2, (int) h);
        }
        gc.dispose();
    }

    static void slider(Graphics2D g, double x, double y, double w, double v, Color fill, String label,
                       String value, double alpha) {
        Composite prev = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        text(g, label, F_SANS_B, 24, INK_2, x, y - 22);
        text(g, value, F_SANS, 22, INK_3, x + w - 10 - textWidth(g, value, F_SANS, 22), y - 22);
        roundRect(g, x, y, w, 12, 6, new Color(0xE9, 0xEC, 0xF3), null, 0);
        roundRect(g, x, y, Math.max(12, w * v), 12, 6, fill, null, 0);
        dot(g, x + Math.max(12, w * v), y + 6, 11, Color.WHITE);
        dot(g, x + Math.max(12, w * v), y + 6, 8, fill);
        g.setComposite(prev);
    }

    static void scene3(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.0, 0.75));
        double out = 1 - easeIn(seg(t, 5.35, 5.95));

        // 纸张放左
        double pw = 500, ph = 660, px = 150, py = 200;
        Graphics2D gs = (Graphics2D) g.create();
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));
        shadow(gs, px, py, pw, ph, 24, 36, 0.26);
        roundRect(gs, px, py, pw, ph, 24, PAPER, null, 0);
        gs.drawImage(scaleArt((int) pw, (int) ph), (int) px, (int) py, null);
        roundRect(gs, px, py, pw, ph, 24, null, withAlpha(LINE, 0.9), 2);
        gs.dispose();

        // 面板
        double pIn = easeOut(seg(t, 0.12, 0.95));
        double panX = 760 + 60 * (1 - pIn);
        double panY = 90, panW = 1000, panH = 900;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (pIn * out)));
        shadow(g, panX, panY, panW, panH, 30, 44, 0.22);
        roundRect(g, panX, panY, panW, panH, 30, PAPER, null, 0);
        text(g, "颜色", F_ROUND_B, 52, INK, panX + 56, panY + 76);
        text(g, "光谱选色 · RGB 滑块 · 十六进制色号", F_SANS, 26, INK_3, panX + 56, panY + 130);

        // 面板内容：SV 面板 / 色相条 / 色块+色号 / RGB 滑块 / 最近使用
        double svX = panX + 56, svW = panW - 112;
        double svY = panY + 176, svH = 280;
        double hue = 0.62f;
        double hueK = easeInOut(seg(t, 0.8, 2.1));
        hue = lerp(0.58, 0.66, hueK);
        double svK = easeInOut(seg(t, 0.9, 2.3));
        double sat = lerp(0.35, 0.70, svK), bri = lerp(0.55, 0.98, svK);

        svPanel(g, svX, svY, svW, svH, 18, (float) hue, pIn * out);
        double mDotX = svX + svW * sat;
        double mDotY = svY + svH * (1 - bri);
        dot(g, mDotX, mDotY, 15, Color.WHITE);
        dot(g, mDotX, mDotY, 11, Color.getHSBColor((float) hue, (float) sat, (float) bri));

        double hueY = svY + svH + 44;
        hueStrip(g, svX, hueY, svW, 30, pIn * out);
        double hueMarkerX = svX + svW * hue;
        dot(g, hueMarkerX, hueY + 15, 21, Color.WHITE);
        dot(g, hueMarkerX, hueY + 15, 16, Color.getHSBColor((float) hue, 1f, 1f));

        // 色块 + 十六进制色号
        Color cur = Color.getHSBColor((float) hue, (float) sat, (float) bri);
        double swY = hueY + 70;
        roundRect(g, svX, swY, 96, 96, 22, cur, withAlpha(LINE, 1), 2);
        String hex = String.format("#%02X%02X%02X", cur.getRed(), cur.getGreen(), cur.getBlue());
        int typed = (int) Math.floor(clamp01(seg(t, 2.3, 3.4)) * hex.length());
        String shown = hex.substring(0, Math.max(0, Math.min(hex.length(), typed)));
        text(g, shown, F_SANS_B, 44, INK, svX + 128, swY + 38);
        text(g, "十六进制色号可直接输入", F_SANS, 22, INK_3, svX + 128, swY + 76);

        // RGB 滑块（左半区）
        double rgbK = easeInOut(seg(t, 2.5, 4.0));
        double barW = svW * 0.52;
        slider(g, svX, swY + 150, barW, cur.getRed() / 255.0 * rgbK,
                new Color(0xE5, 0x48, 0x4D), "R", String.valueOf((int) Math.round(cur.getRed() * rgbK)), pIn * out);
        slider(g, svX, swY + 200, barW, cur.getGreen() / 255.0 * rgbK,
                new Color(0x2F, 0xBF, 0x71), "G", String.valueOf((int) Math.round(cur.getGreen() * rgbK)), pIn * out);
        slider(g, svX, swY + 250, barW, cur.getBlue() / 255.0 * rgbK,
                new Color(0x4C, 0x6F, 0xFF), "B", String.valueOf((int) Math.round(cur.getBlue() * rgbK)), pIn * out);

        // 最近使用（右半区，与滑块错开）
        double swCol = svX + svW * 0.63;
        text(g, "最近使用", F_SANS_B, 24, INK_2, swCol, swY + 30);
        int[] recent = {0x1B1D21, 0x4C6FFF, 0xE5484D, 0xF5A623, 0x2FBF71, 0x8E5CF7};
        for (int i = 0; i < recent.length; i++) {
            double cx = swCol + (i % 3) * 96;
            double cy = swY + 66 + (i / 3) * 88;
            roundRect(g, cx, cy, 74, 74, 22, new Color(recent[i]), null, 0);
        }
        g.setComposite(AlphaComposite.SrcOver);

        // 纸上用新颜色再画一笔
        double strokeK = seg(t, 3.2, 5.0);
        if (strokeK > 0) {
            Graphics2D gp = (Graphics2D) g.create();
            gp.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out * 0.75)));
            gp.setClip(new java.awt.geom.Rectangle2D.Double(px, py, pw, ph));
            gp.setColor(cur);
            gp.setStroke(new BasicStroke(34, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            gp.draw(poly(px + 60, py + 520, px + 230, py + 560, px + pw - 60, py + 470, 160, strokeK));
            gp.dispose();
        }
    }

    static BufferedImage artCache;

    static BufferedImage scaleArt(int w, int h) {
        if (artCache == null) {
            artCache = paperContent(new double[]{1, 1, 1, 1, 1});
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(artCache, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    // ---------------------------------------------------------------- 场景 4：图层
    static void eye(Graphics2D g, double x, double y, double s, double alpha, boolean visible) {
        Composite prev = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        g.setColor(visible ? INK_2 : withAlpha(INK_3, 0.6));
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        java.awt.geom.Path2D.Double p = new java.awt.geom.Path2D.Double();
        p.moveTo(x - s, y);
        p.quadTo(x, y - s * 0.78, x + s, y);
        p.quadTo(x, y + s * 0.78, x - s, y);
        g.draw(p);
        if (visible) dot(g, x, y, s * 0.30, INK_2);
        g.setComposite(prev);
    }

    static void layerRow(Graphics2D g, double x, double y, double w, double h, String name,
                         BufferedImage thumb, double opacity, boolean visible, double alpha,
                         boolean active) {
        Composite prev = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        roundRect(g, x, y, w, h, 22, active ? new Color(0xEF, 0xF2, 0xFF) : SOFT,
                active ? withAlpha(ACCENT, 0.35) : withAlpha(LINE, 1), active ? 2.5 : 1.5);
        // 缩略图
        roundRect(g, x + 14, y + 14, h - 28, h - 28, 12, PAPER, withAlpha(LINE, 1), 1.2);
        Graphics2D gt = (Graphics2D) g.create();
        gt.setClip(new java.awt.geom.RoundRectangle2D.Double(x + 14, y + 14, h - 28, h - 28, 24, 24));
        gt.drawImage(thumb, (int) (x + 14), (int) (y + 14), (int) (h - 28), (int) (h - 28), null);
        gt.dispose();

        text(g, name, F_SANS_B, 30, INK, x + h + 8, y + h * 0.38);
        // 不透明度
        double bx = x + h + 10, by = y + h * 0.70, bw = 210;
        roundRect(g, bx, by, bw, 9, 4.5, new Color(0xE2, 0xE6, 0xEF), null, 0);
        roundRect(g, bx, by, Math.max(9, bw * opacity), 9, 4.5, ACCENT, null, 0);
        text(g, Math.round(opacity * 100) + "%", F_SANS, 20, INK_3, bx + bw + 12, by + 4);
        eye(g, x + w - 46, y + h / 2.0, 20, alpha, visible);
        g.setComposite(prev);
    }

    static void scene4(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.0, 0.7));
        double out = 1 - easeIn(seg(t, 5.4, 6.0));

        // 纸张
        double pw = 470, ph = 620, px = 170, py = 220;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));
        shadow(g, px, py, pw, ph, 24, 36, 0.26);
        roundRect(g, px, py, pw, ph, 24, PAPER, null, 0);
        g.drawImage(scaleArt((int) pw, (int) ph), (int) px, (int) py, null);
        roundRect(g, px, py, pw, ph, 24, null, withAlpha(LINE, 0.9), 2);
        g.setComposite(AlphaComposite.SrcOver);

        // 面板
        double panX = 760, panY = 110, panW = 1000, panH = 860;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));
        shadow(g, panX, panY, panW, panH, 30, 44, 0.22);
        roundRect(g, panX, panY, panW, panH, 30, PAPER, null, 0);
        text(g, "图层", F_ROUND_B, 52, INK, panX + 56, panY + 74);
        text(g, "新建 · 排序 · 合并 · 透明度", F_SANS, 26, INK_3, panX + 56, panY + 126);

        BufferedImage t1 = scaleArt(120, 120);
        BufferedImage t2 = tintedThumb(new Color(0x4C, 0x6F, 0xFF), 0.35, 120);
        BufferedImage t3 = tintedThumb(new Color(0xF5, 0xA6, 0x23), 0.30, 120);

        double rowX = panX + 56, rowW = panW - 112, rowH = 116;
        double y1 = panY + 190, y2 = panY + 320, y3 = panY + 450;

        // 排序动画：第 3 层升到第 2 层
        double swap = easeInOut(seg(t, 0.7, 1.6));
        double yA = lerp(y3, y2, swap);   // 第 3 层
        double yB = lerp(y2, y3, swap);   // 第 2 层

        // 合并动画
        double mergeK = easeInOut(seg(t, 3.1, 4.0));
        double fade2 = 1 - easeIn(seg(t, 3.5, 4.0));
        double mergeGlow = Math.sin(Math.PI * clamp01(seg(t, 3.3, 4.3)));

        double o2 = easeOut(seg(t, 0.25, 0.6)), o3 = easeOut(seg(t, 0.35, 0.7));
        double op = 0.55 + 0.45 * easeInOut(seg(t, 2.0, 2.9));

        layerRow(g, rowX, y1, rowW, rowH, "轮廓", t1, 1.0, true, in * out, true);
        layerRow(g, rowX, yB + mergeK * 40, rowW, rowH, "颜色",
                t2, op, true, o2 * fade2 * in * out, false);
        layerRow(g, rowX, yA + mergeK * 96, rowW, rowH, "高光",
                t3, 0.85, true, o3 * fade2 * in * out, false);

        if (mergeGlow > 0.01) {
            roundRect(g, rowX, y2 - 10, rowW, rowH + mergeK * 120, 26,
                    withAlpha(ACCENT, 0.18 * mergeGlow), null, 0);
        }
        // 合并后的结果行
        double merged = easeOut(seg(t, 4.0, 4.5));
        if (merged > 0.01) {
            layerRow(g, rowX, y2 + 30, rowW, rowH, "合并后的图层", t1, 1.0, true,
                    merged * in * out, false);
        }
        // 底部操作区
        double bottomIn = easeOut(seg(t, 1.0, 1.6));
        pill(g, rowX, panY + panH - 150, 300, 76, "＋ 新建图层", new Color(0xEF, 0xF2, 0xFF),
                ACCENT, bottomIn * in * out, 1.0);
        text(g, "最多 12 层 · 每层可单独调不透明度与显隐", F_SANS, 24,
                withAlpha(INK_3, bottomIn * in * out), rowX, panY + panH - 46);
        g.setComposite(AlphaComposite.SrcOver);
    }

    static BufferedImage tintedThumb(Color c, double a, int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha(a)));
        g.fillRoundRect(10, 42, size - 20, size - 62, 16, 16);
        g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha(a * 1.6)));
        g.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(22, size - 40, size - 26, size - 54);
        g.dispose();
        return img;
    }

    // ---------------------------------------------------------------- 场景 5：导出 PNG
    static void pill(Graphics2D g, double x, double y, double w, double h, String label,
                     Color bg, Color fg, double alpha, double scale) {
        Graphics2D gs = (Graphics2D) g.create();
        Composite base = g.getComposite();
        if (base instanceof AlphaComposite) {
            alpha *= ((AlphaComposite) base).getAlpha();
        }
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        double cx = x + w / 2, cy = y + h / 2;
        gs.translate(cx, cy);
        gs.scale(scale, scale);
        gs.translate(-cx, -cy);
        roundRect(gs, x, y, w, h, h / 2, bg, null, 0);
        textWidthCenter(gs, label, F_SANS_B, h * 0.38, fg, cx, cy);
        gs.dispose();
    }

    static void scene5(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.0, 0.65));
        double out = 1 - easeIn(seg(t, 4.45, 5.0));

        double pw = 470, ph = 620, px = 210, py = 200;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));
        shadow(g, px, py, pw, ph, 24, 36, 0.26);
        roundRect(g, px, py, pw, ph, 24, PAPER, null, 0);
        g.drawImage(scaleArt((int) pw, (int) ph), (int) px, (int) py, null);
        roundRect(g, px, py, pw, ph, 24, null, withAlpha(LINE, 0.9), 2);
        g.setComposite(AlphaComposite.SrcOver);

        // 导出按钮
        double press = 1 - 0.10 * Math.sin(Math.PI * clamp01(seg(t, 0.9, 1.5)));
        pill(g, px + 130, py + ph + 46, 260, 84, "导出 PNG", ACCENT, Color.WHITE,
                easeOut(seg(t, 0.4, 1.0)) * out, press);

        // 从画布里“飞出”的文件卡：起点在纸中央、小尺寸，落到右侧
        double fly = easeInOut(seg(t, 1.45, 2.45));
        if (fly > 0.01) {
            double fx = lerp(px + pw / 2 - 165, 1060, fly);
            double fy = lerp(py + ph / 2 - 200, 250, fly);
            double fa = easeOut(seg(t, 1.45, 1.85)) * out;
            double sc = lerp(0.35, 1.0, easeOut(fly));
            Graphics2D gf = (Graphics2D) g.create();
            gf.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) fa));
            gf.translate(fx, fy);
            gf.scale(sc, sc);
            shadow(gf, 0, 0, 330, 400, 26, 40, 0.30);
            roundRect(gf, 0, 0, 330, 400, 26, PAPER, null, 0);
            gf.setClip(new java.awt.geom.RoundRectangle2D.Double(0, 0, 330, 400, 52, 52));
            gf.drawImage(scaleArt(330, 300), 0, 0, 330, 300, 0, 0, 620, 563, null);
            gf.setClip(null);
            roundRect(gf, 0, 300, 330, 100, 0, new Color(0x1B, 0x1D, 0x21, 235), null, 0);
            text(gf, "简绘_20261204.png", F_SANS_B, 24, Color.WHITE, 22, 332);
            text(gf, "1080 × 1440 · PNG", F_SANS, 19, new Color(0xC8, 0xCD, 0xDA), 22, 364);
            gf.dispose();
        }

        // 提示文字
        double hintIn = easeOut(seg(t, 2.3, 2.9));
        text(g, "已保存到相册", F_ROUND_B, 44, withAlpha(INK, hintIn * out), 1060, 700);
        text(g, "Pictures / 简绘", F_SANS, 26, withAlpha(INK_3, hintIn * out), 1060, 748);

        // 作品列表
        double listIn = easeOut(seg(t, 3.2, 3.9));
        if (listIn > 0.01) {
            text(g, "作品 · 随时接着画", F_SANS_B, 26, withAlpha(INK_2, listIn * out), 1060, 830);
            for (int i = 0; i < 3; i++) {
                double s = easeBack(seg(t, 3.2 + i * 0.1, 3.8 + i * 0.1));
                double cx = 1060 + i * 150 - 20 * (1 - s);
                double cy = 860;
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER,
                        (float) (listIn * out)));
                roundRect(g, cx, cy, 124, 156, 16, PAPER, withAlpha(LINE, 1), 1.5);
                g.drawImage(scaleArt(124, 156), (int) cx, (int) cy, null);
                g.setComposite(AlphaComposite.SrcOver);
            }
        }
    }

    // ---------------------------------------------------------------- 场景 6：文本框
    static void scene6(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.0, 0.65));
        double out = 1 - easeIn(seg(t, 4.45, 5.0));

        double pw = 520, ph = 700, px = 300, py = 180;
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));
        shadow(g, px, py, pw, ph, 24, 36, 0.26);
        roundRect(g, px, py, pw, ph, 24, PAPER, null, 0);
        g.drawImage(scaleArt((int) pw, (int) ph), (int) px, (int) py, null);
        roundRect(g, px, py, pw, ph, 24, null, withAlpha(LINE, 0.9), 2);
        g.setComposite(AlphaComposite.SrcOver);

        // 打字
        String full = "今天也要开心画";
        int typed = (int) Math.floor(clamp01(seg(t, 0.55, 1.5)) * full.length());
        String shown = full.substring(0, Math.max(0, Math.min(full.length(), typed)));

        // 拖动位置
        double drag = easeInOut(seg(t, 1.75, 2.6));
        double tx = lerp(px + 90, px + 70, drag);
        double ty = lerp(py + 470, py + 300, drag);
        double merged = easeOut(seg(t, 3.15, 3.75));

        // 合并后文字直接画在纸上
        if (merged > 0.01) {
            text(g, full, F_ROUND_B, 54 * 0.9, withAlpha(INK, merged * in * out), tx, ty);
        }
        // 浮动文本框（合并前）
        double boxAlpha = easeOut(seg(t, 0.35, 0.9)) * (1 - merged) * in * out;
        if (boxAlpha > 0.01) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) boxAlpha));
            double bw = Math.max(220, textWidth(g, shown, F_ROUND_B, 54 * 0.9) + 48);
            roundRect(g, tx - 18, ty - 44, bw, 88, 16, withAlpha(Color.WHITE, 0.55),
                    withAlpha(ACCENT, 0.85), 2.2);
            // 拖动把手
            roundRect(g, tx - 46, ty - 8, 16, 16, 6, ACCENT, null, 0);
            text(g, shown, F_ROUND_B, 54 * 0.9, INK, tx, ty);
            if (typed >= full.length() && Math.floor(t * 2.5) % 2 == 0) {
                g.setColor(ACCENT);
                g.fillRect((int) (tx + textWidth(g, shown, F_ROUND_B, 54 * 0.9) + 6),
                        (int) ty - 30, 4, 60);
            }
            g.setComposite(AlphaComposite.SrcOver);
        }

        // 拖动光点
        if (t > 1.6 && t < 2.75) {
            double a = 1 - Math.abs((t - 2.15) / 0.6);
            markerDot(g, tx + 40, ty + 20, 12 * clamp01(a + 0.3));
        }

        // 合并按钮
        double btnIn = easeOut(seg(t, 2.7, 3.1));
        double press = 1 - 0.10 * Math.sin(Math.PI * clamp01(seg(t, 3.05, 3.45)));
        pill(g, px + 120, py + ph + 46, 280, 84, "合并到图层", ACCENT, Color.WHITE,
                btnIn * out, press);
        double capIn = easeOut(seg(t, 0.8, 1.4));
        text(g, "文本框", F_ROUND_B, 62, withAlpha(INK, capIn * out), 1010, 330);
        text(g, "写标题、写备注，摆好位置再合并进图层", F_SANS, 28,
                withAlpha(INK_3, capIn * out), 1010, 392);
        String[] feats = {"拖动摆位置", "随时改文字", "一键合并进图层"};
        for (int i = 0; i < feats.length; i++) {
            double fa = easeOut(seg(t, 1.0 + i * 0.18, 1.5 + i * 0.18));
            double fy = 470 + i * 84;
            dot(g, 1032, fy, 15, withAlpha(ACCENT, (0.16 + 0.84 * fa) * out));
            textWidthCenter(g, "✓", F_SANS_B, 20, withAlpha(Color.WHITE, fa * out), 1032, fy);
            text(g, feats[i], F_SANS_B, 32, withAlpha(INK, fa * out), 1066, fy);
        }
    }

    // ---------------------------------------------------------------- 场景 7：大屏
    static void miniApp(Graphics2D g, double x, double y, double w, double h, double k) {
        roundRect(g, x, y, w, h, 22 * k, PAPER, withAlpha(LINE, 1), 2);
        double pad = 12 * k;
        // 顶栏
        roundRect(g, x + pad, y + pad, w - pad * 2, 26 * k, 13 * k, SOFT, null, 0);
        dot(g, x + pad + 16 * k, y + pad + 13 * k, 4 * k, ACCENT);
        // 画布页：窗口宽就用横构图，窗口窄就用竖构图（和 App 的默认行为一致）
        double pageY = y + pad + 34 * k;
        double pageH = h - pad * 2 - 34 * k - 44 * k;
        double areaW = w - pad * 2;
        double pageW = (areaW / pageH > 1.0)
                ? Math.min(areaW, pageH * 1.333)
                : Math.min(areaW, pageH * 0.75);
        double px = x + (w - pageW) / 2;
        roundRect(g, px, pageY, pageW, pageH, 8 * k, Color.WHITE, withAlpha(LINE, 1), 1.2);
        g.setClip(new java.awt.geom.RoundRectangle2D.Double(px, pageY, pageW, pageH, 16, 16));
        g.drawImage(scaleArt((int) pageW, (int) pageH), (int) px, (int) pageY, null);
        g.setClip(null);
        // 底栏胶囊
        double bw = Math.min(w - pad * 2, 150 * k);
        roundRect(g, x + (w - bw) / 2, y + h - pad - 30 * k, bw, 30 * k, 15 * k, WHITE_95,
                withAlpha(LINE, 1), 1.2);
        for (int i = 0; i < 4; i++) {
            dot(g, x + (w - bw) / 2 + 22 * k + i * ((bw - 44 * k) / 3.0), y + h - pad - 15 * k,
                    5 * k, i == 0 ? ACCENT : INK_3);
        }
    }

    static final Color WHITE_95 = new Color(255, 255, 255, 242);

    static void scene7(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.0, 0.6));
        double out = 1 - easeIn(seg(t, 3.0, 3.4));

        textWidthCenter(g, "手机 · 平板 都能用", F_ROUND_B, 56,
                withAlpha(INK, in * out), W / 2.0, 150);
        textWidthCenter(g, "横屏或大屏会自动用横构图，工具栏和对话框跟着窗口适配", F_SANS, 28,
                withAlpha(INK_3, easeOut(seg(t, 0.2, 0.9)) * out), W / 2.0, 214);

        double k1 = easeBack(seg(t, 0.35, 1.0));
        double k2 = easeBack(seg(t, 0.55, 1.2));

        Graphics2D gs = (Graphics2D) g.create();
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (in * out)));

        // 手机（竖构图）
        double a1 = clamp01(k1);
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (a1 * in * out)));
        miniApp(gs, 330, 350, 300, 470, 0.70);
        textWidthCenter(g, "手机竖屏 · 竖构图", F_SANS_B, 28, withAlpha(INK_2, a1 * in * out), 480, 880);

        // 平板（横构图）
        double a2 = clamp01(k2);
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (a2 * in * out)));
        miniApp(gs, 760, 400, 620, 420, 0.92);
        textWidthCenter(g, "平板横屏 · 横构图", F_SANS_B, 28, withAlpha(INK_2, a2 * in * out), 1070, 880);

        // 手机横屏（自动横构图）
        double a3 = clamp01(easeBack(seg(t, 0.75, 1.4)));
        gs.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (a3 * in * out)));
        miniApp(gs, 1450, 520, 330, 200, 0.52);
        textWidthCenter(g, "手机横屏 · 横构图", F_SANS_B, 26, withAlpha(INK_2, a3 * in * out), 1615, 780);
        gs.dispose();
    }

    // ---------------------------------------------------------------- 场景 8：结尾
    static void scene8(Graphics2D g, double t) {
        double in = easeOut(seg(t, 0.05, 0.7));
        double fade = 1 - easeIn(seg(t, 2.7, 3.35));
        double a = in * fade;

        icon(g, W / 2.0, 330 + 14 * (1 - in), 190, Math.toRadians(-6 + 6 * in), a);
        textWidthCenter(g, "简绘", F_ROUND_B, 108, withAlpha(INK, a), W / 2.0, 490);

        double c1 = easeOut(seg(t, 0.45, 1.1));
        textWidthCenter(g, "由大肥鱼辅助开发", F_ROUND_R, 46,
                withAlpha(ACCENT, c1 * a), W / 2.0, 596);

        double c2 = easeOut(seg(t, 0.8, 1.5));
        textWidthCenter(g, "Android 7.0+ · 支持大屏 · 无广告 · 无需联网", F_SANS, 30,
                withAlpha(INK_2, c2 * a), W / 2.0, 676);

        double c3 = easeOut(seg(t, 1.2, 1.9));
        String tag = "APK 已就绪";
        g.setFont(F_SANS_B.deriveFont(26f));
        double tw = g.getFontMetrics().stringWidth(tag) + 60;
        roundRect(g, W / 2.0 - tw / 2, 730, tw, 58, 29,
                withAlpha(ACCENT, 0.10 * c3 * a), withAlpha(ACCENT, 0.35 * c3 * a), 1.6);
        textWidthCenter(g, tag, F_SANS_B, 26, withAlpha(ACCENT, c3 * a), W / 2.0, 759);
    }
}
