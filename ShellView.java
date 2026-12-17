package com.sim.android17;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * Todo el "Android 17" simulado se dibuja en UN solo View (layout plano, cero anidamiento).
 * Sin bitmaps: iconos, paneles y "frosted glass" son rectángulos redondeados semitransparentes.
 * Solo se redibuja mientras hay interacción o animación; en reposo el consumo es nulo.
 */
public class ShellView extends View {

    private static final String[] NAMES = {
        "Teléfono", "Mensajes", "Cámara", "Ajustes", "Reloj", "Calculadora",
        "Archivos", "Navegador", "Galería", "Música", "Mapas", "Tienda"};
    private static final int[] COLORS = {
        0xFF34A853, 0xFF4285F4, 0xFF9C27B0, 0xFF607D8B, 0xFFFF9800, 0xFF00ACC1,
        0xFFFFB300, 0xFF1A73E8, 0xFFE91E63, 0xFFF4511E, 0xFF0F9D58, 0xFF7E57C2};
    private static final int SETTINGS = 3;
    private static final int ACCENT = 0xFF4285F4;

    private static final String[] TILE_NAMES = {
        "Wi-Fi", "Bluetooth", "Linterna", "Rotación", "Modo oscuro", "Avión"};

    // modos de arrastre
    private static final int D_NONE = 0, D_UNDECIDED = 1, D_SHADE_OPEN = 2, D_SHADE_CLOSE = 3,
        D_DRAWER_OPEN = 4, D_DRAWER_CLOSE = 5, D_APP_HOME = 6, D_SLIDER = 7;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF r2 = new RectF();
    private final RectF from = new RectF();
    private final RectF hit = new RectF();

    private float w, h, d;
    private int slop;
    private boolean dark;
    private int cText, cSub, cPanel, cCard, cWin, cBorder;
    private Shader wall, blob1, blob2;
    private Typeface light;

    private String timeStr = "", dateStr = "", batStr = "100%";
    private int battery = 100;
    private AudioManager am;
    private float brightness = 0.8f;

    // estado de la interfaz
    private float sP, sT, dP, dT, aP, aT;     // progreso actual / objetivo: panel, cajón, app
    private int shadeMode = 0;                // 0 notificaciones, 1 ajustes rápidos
    private int app = -1;
    private int page = 0;                     // subpágina en Ajustes
    private final boolean[] tiles = {true, true, false, false, false, false};
    private final boolean[] stopped = new boolean[12];
    private final ArrayList<String[]> notifs = new ArrayList<String[]>();
    private String[][] aboutRows;
    private long volUntil = 0;

    // gestos
    private int drag = D_NONE, slider = 0;
    private float downX, downY, lastY, lastDy;
    private boolean moved;
    private long lastNs = 0;

    private final Runnable repaint = new Runnable() {
        public void run() { invalidate(); }
    };

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                int lv = i.getIntExtra("level", 100), sc = i.getIntExtra("scale", 100);
                battery = sc > 0 ? lv * 100 / sc : 100;
                batStr = battery + "%";
            }
            updateTime();
            invalidate();
        }
    };

    public ShellView(Context c) { super(c); init(c); }
    public ShellView(Context c, AttributeSet a) { super(c, a); init(c); }

    private void init(Context c) {
        d = c.getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        light = Typeface.create("sans-serif-light", Typeface.NORMAL);
        notifs.add(new String[]{"Mensajes", "Ana: ¿Nos vemos esta tarde?"});
        notifs.add(new String[]{"Reloj", "Alarma: 07:30 mañana"});
        notifs.add(new String[]{"Sistema", "Android 17 simulado activo"});
        aboutRows = new String[][]{
            {"Dispositivo", Build.MANUFACTURER + " " + Build.MODEL},
            {"Versión de Android (simulada)", "Android 17"},
            {"Nivel de API (simulado)", "37"},
            {"Runtime real", "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"},
            {"Memoria máx. de la app", (Runtime.getRuntime().maxMemory() / 1048576L) + " MB"},
            {"Compilación (simulada)", "CP1A.261205.017"}};
        setDark(false);
        updateTime();
    }

    // ------------------------------------------------------------------ ciclo de vida
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        getContext().registerReceiver(rx, f);
        updateTime();
    }

    @Override
    protected void onDetachedFromWindow() {
        try { getContext().unregisterReceiver(rx); } catch (Exception ignored) { }
        removeCallbacks(repaint);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int nw, int nh, int ow, int oh) {
        w = nw; h = nh;
        buildWall();
    }

    private void updateTime() {
        Date now = new Date();
        boolean h24 = android.text.format.DateFormat.is24HourFormat(getContext());
        timeStr = new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault()).format(now);
        dateStr = new SimpleDateFormat("EEEE, d 'de' MMMM", Locale.getDefault()).format(now);
    }

    // ------------------------------------------------------------------ tema
    private void setDark(boolean v) {
        dark = v;
        tiles[4] = v;
        if (v) {
            cText = 0xFFEDEDF2; cSub = 0xFF9A9AA8; cPanel = 0xD01C1C24;
            cCard = 0xFF2A2A34; cWin = 0xFF121216; cBorder = 0x33FFFFFF;
        } else {
            cText = 0xFF1B1B20; cSub = 0xFF6B6B78; cPanel = 0xD0F4F4F9;
            cCard = 0xFFFFFFFF; cWin = 0xFFF1F1F6; cBorder = 0x33000000;
        }
        buildWall();
        invalidate();
    }

    private void buildWall() {
        if (h <= 0) return;
        int[] cols = dark
            ? new int[]{0xFF0B1026, 0xFF1B1646, 0xFF3A1A4F}
            : new int[]{0xFF5B8DEF, 0xFF8E6CEF, 0xFFEF7BA5};
        wall = new LinearGradient(0, 0, 0, h, cols, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        int a = dark ? 0x33 : 0x55;
        blob1 = new RadialGradient(w * 0.2f, h * 0.25f, w * 0.8f, (a << 24) | 0xFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        blob2 = new RadialGradient(w * 0.85f, h * 0.75f, w * 0.9f, (a << 24) | 0xFFC0E0, 0x00FFC0E0, Shader.TileMode.CLAMP);
    }

    // ------------------------------------------------------------------ utilidades
    private float dp(float v) { return v * d; }
    private static float clamp(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    private void text(Canvas c, String s, float x, float y, float sizeDp, int color, Paint.Align a, boolean bold) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(color);
        p.setTextSize(dp(sizeDp));
        p.setTextAlign(a);
        p.setFakeBoldText(bold);
        c.drawText(s, x, y, p);
    }

    private void fill(Canvas c, RectF rc, float rad, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(color);
        c.drawRoundRect(rc, rad, rad, p);
    }

    /** "Frosted glass" barato: relleno semitransparente + borde fino. */
    private void glass(Canvas c, RectF rc, float rad) {
        fill(c, rc, rad, cPanel);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1));
        p.setColor(cBorder);
        c.drawRoundRect(rc, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    private boolean in(RectF rc, float x, float y) { return x >= rc.left && x <= rc.right && y >= rc.top && y <= rc.bottom; }

    private float shadeH() { return Math.min(h * 0.9f, dp(440)); }

    // ------------------------------------------------------------------ geometría
    private float cellW() { return w / 4f; }
    private float iconSize() { return Math.min(cellW() * 0.64f, dp(60)); }
    private float dockTop() { return h - dp(28 + 8 + 84); }

    private void homeIcon(int i, RectF o) {
        float s = iconSize(), cx, cy;
        if (i < 4) { cx = (i + 0.5f) * cellW(); cy = dockTop() + dp(42); }
        else { int j = i - 4; cx = (j % 4 + 0.5f) * cellW(); cy = h * 0.40f + (j / 4) * (s + dp(46)); }
        o.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
    }

    private void drawerIcon(int i, RectF o) {
        float s = iconSize(), cx = (i % 4 + 0.5f) * cellW(), cy = dp(130) + (i / 4) * dp(112) + s / 2;
        o.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2);
    }

    private boolean hitIcon(RectF ic, float x, float y) {
        return x >= ic.left - dp(8) && x <= ic.right + dp(8) && y >= ic.top - dp(8) && y <= ic.bottom + dp(22);
    }

    private void chipRect(int k, RectF o) {
        float cw = (w - dp(40)) / 2, l = dp(16) + k * (cw + dp(8));
        o.set(l, dp(88), l + cw, dp(124));
    }
    private void cardRect(int i, RectF o) { float t = dp(140) + i * dp(80); o.set(dp(16), t, w - dp(16), t + dp(72)); }
    private void tileRect(int i, RectF o) {
        float tw = (w - dp(32) - 2 * dp(8)) / 3, l = dp(16) + (i % 3) * (tw + dp(8)), t = dp(140) + (i / 3) * dp(88);
        o.set(l, t, l + tw, t + dp(80));
    }
    private void briTrack(RectF o) { o.set(dp(24), dp(364), w - dp(24), dp(372)); }
    private void clearRect(RectF o) { float ph = shadeH(); o.set(w / 2 - dp(70), ph - dp(52), w / 2 + dp(70), ph - dp(16)); }

    private float t0() { return dp(76); }
    private void rowRect(int i, RectF o) { float t = t0() + i * dp(72); o.set(dp(16), t, w - dp(16), t + dp(64)); }
    private void themeRect(int k, RectF o) {
        float cw = (w - dp(40)) / 2, l = dp(16) + k * (cw + dp(8));
        o.set(l, t0() + dp(8), l + cw, t0() + dp(158));
    }
    private void volTrack(RectF o) { o.set(dp(24), t0() + dp(90), w - dp(24), t0() + dp(98)); }
    private void appRow(int i, RectF o) { float t = t0() + i * dp(42); o.set(dp(12), t, w - dp(12), t + dp(36)); }

    // ------------------------------------------------------------------ animación
    private float ease(float a, float t, float k) {
        float v = a + (t - a) * k;
        return Math.abs(t - v) < 0.003f ? t : v;
    }

    private boolean step() {
        long now = System.nanoTime();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.05f, (now - lastNs) / 1e9f);
        lastNs = now;
        float k = Math.min(1f, dt * 12f);
        sP = ease(sP, sT, k);
        dP = ease(dP, dT, k);
        aP = ease(aP, aT, k);
        if (app >= 0 && aT == 0 && aP <= 0) { app = -1; page = 0; }
        return sP != sT || dP != dT || aP != aT;
    }

    // ------------------------------------------------------------------ dibujo
    @Override
    protected void onDraw(Canvas c) {
        boolean busy = step();

        p.setStyle(Paint.Style.FILL);
        p.setShader(wall);
        c.drawRect(0, 0, w, h, p);
        p.setShader(blob1); c.drawRect(0, 0, w, h, p);
        p.setShader(blob2); c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        if (app < 0 || aP < 1f) drawHome(c);
        if (dP > 0f) drawDrawer(c);
        if (app >= 0) drawApp(c);
        drawStatus(c);
        if (sP > 0f) drawShade(c);
        drawVolume(c);
        drawNav(c);

        if (busy) postInvalidateOnAnimation(); else lastNs = 0;
    }

    private void drawIcon(Canvas c, RectF rc, int idx, boolean label, int labelColor, int alpha, float offY) {
        r2.set(rc.left, rc.top + offY, rc.right, rc.bottom + offY);
        float s = rc.width(), rad = s * 0.32f;
        fill(c, r2, rad, (COLORS[idx] & 0xFFFFFF) | (alpha << 24));
        text(c, NAMES[idx].substring(0, 1), r2.centerX(), r2.centerY() + s * 0.17f, s * 0.5f / d,
            (0xFFFFFF) | (alpha << 24), Paint.Align.CENTER, true);
        if (label) {
            text(c, NAMES[idx], r2.centerX(), r2.bottom + dp(16), 11,
                (labelColor & 0xFFFFFF) | (alpha << 24), Paint.Align.CENTER, false);
        }
    }

    private void drawHome(Canvas c) {
        // reloj
        p.setTypeface(light);
        text(c, timeStr, w / 2, h * 0.15f, 76, Color.WHITE, Paint.Align.CENTER, false);
        p.setTypeface(null);
        text(c, dateStr, w / 2, h * 0.15f + dp(26), 15, 0xE6FFFFFF, Paint.Align.CENTER, false);
        r.set(w / 2 - dp(85), h * 0.15f + dp(42), w / 2 + dp(85), h * 0.15f + dp(76));
        fill(c, r, dp(17), 0x33FFFFFF);
        text(c, "Soleado · 24°C", w / 2, h * 0.15f + dp(64), 13, Color.WHITE, Paint.Align.CENTER, false);

        // cuadrícula
        for (int i = 4; i < 12; i++) {
            homeIcon(i, r);
            drawIcon(c, r, i, true, Color.WHITE, 255, 0);
        }
        // barra de búsqueda
        float dt = dockTop();
        r.set(dp(16), dt - dp(58), w - dp(16), dt - dp(14));
        glass(c, r, dp(22));
        text(c, "Buscar o escribir", dp(36), dt - dp(31), 14, cSub, Paint.Align.LEFT, false);
        // dock
        r.set(dp(10), dt, w - dp(10), dt + dp(84));
        glass(c, r, dp(30));
        for (int i = 0; i < 4; i++) {
            homeIcon(i, r);
            drawIcon(c, r, i, false, 0, 255, 0);
        }
    }

    private void drawDrawer(Canvas c) {
        int a = (int) (dP * 255);
        c.drawColor(dark ? Color.argb((int) (dP * 215), 16, 16, 22) : Color.argb((int) (dP * 215), 240, 240, 247));
        float oy = (1 - dP) * dp(90);
        r.set(w / 2 - dp(20), dp(32) + oy, w / 2 + dp(20), dp(36) + oy);
        fill(c, r, dp(2), (cSub & 0xFFFFFF) | (a << 24));
        r.set(dp(16), dp(48) + oy, w - dp(16), dp(92) + oy);
        fill(c, r, dp(22), (cCard & 0xFFFFFF) | (a << 24));
        text(c, "Buscar apps", dp(36), dp(76) + oy, 14, (cSub & 0xFFFFFF) | (a << 24), Paint.Align.LEFT, false);
        for (int i = 0; i < 12; i++) {
            drawerIcon(i, r);
            drawIcon(c, r, i, true, cText, a, oy);
        }
    }

    private void drawApp(Canvas c) {
        float t = aP;
        float rad = from.width() * 0.32f * (1 - t);
        r.set(from.left * (1 - t), from.top * (1 - t),
            from.right + (w - from.right) * t, from.bottom + (h - from.bottom) * t);
        fill(c, r, rad, t < 0.45f ? COLORS[app] : cWin);
        if (t < 0.9f) return;

        // barra de título
        text(c, page == 0 ? NAMES[app] : pageTitle(), dp(64), dp(46), 20, cText, Paint.Align.LEFT, true);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2.5f));
        p.setColor(cText);
        c.drawLine(dp(26), dp(30), dp(17), dp(40), p);
        c.drawLine(dp(17), dp(40), dp(26), dp(50), p);
        p.setStyle(Paint.Style.FILL);

        if (app != SETTINGS) {
            float s = dp(88);
            r2.set(w / 2 - s / 2, h * 0.30f, w / 2 + s / 2, h * 0.30f + s);
            fill(c, r2, s * 0.32f, COLORS[app]);
            text(c, NAMES[app].substring(0, 1), w / 2, h * 0.30f + s * 0.66f, 44, Color.WHITE, Paint.Align.CENTER, true);
            text(c, NAMES[app], w / 2, h * 0.30f + s + dp(36), 20, cText, Paint.Align.CENTER, true);
            text(c, "Aplicación simulada", w / 2, h * 0.30f + s + dp(60), 14, cSub, Paint.Align.CENTER, false);
            return;
        }
        switch (page) {
            case 0: drawSettingsList(c); break;
            case 1: drawTheme(c); break;
            case 2: drawSound(c); break;
            case 3: drawAppManager(c); break;
            default: drawAbout(c); break;
        }
    }

    private String pageTitle() {
        switch (page) {
            case 1: return "Pantalla y tema";
            case 2: return "Sonido y volumen";
            case 3: return "Aplicaciones";
            default: return "Acerca del teléfono";
        }
    }

    private void drawSettingsList(Canvas c) {
        String[] t = {"Pantalla y tema", "Sonido y volumen", "Aplicaciones", "Acerca del teléfono"};
        String[] s = {dark ? "Tema oscuro" : "Tema claro",
            "Multimedia " + am.getStreamVolume(AudioManager.STREAM_MUSIC) + "/" + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            "12 apps simuladas", "Android 17"};
        for (int i = 0; i < 4; i++) {
            rowRect(i, r);
            fill(c, r, dp(18), cCard);
            text(c, t[i], r.left + dp(20), r.top + dp(28), 16, cText, Paint.Align.LEFT, true);
            text(c, s[i], r.left + dp(20), r.top + dp(49), 13, cSub, Paint.Align.LEFT, false);
        }
    }

    private void drawTheme(Canvas c) {
        for (int k = 0; k < 2; k++) {
            themeRect(k, r);
            boolean sel = (k == 1) == dark;
            fill(c, r, dp(18), k == 0 ? 0xFFF1F1F6 : 0xFF121216);
            if (sel) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(3)); p.setColor(ACCENT);
                c.drawRoundRect(r, dp(18), dp(18), p);
                p.setStyle(Paint.Style.FILL);
            }
            r2.set(r.left + dp(14), r.top + dp(14), r.right - dp(14), r.top + dp(70));
            fill(c, r2, dp(12), k == 0 ? 0xFFFFFFFF : 0xFF2A2A34);
            text(c, k == 0 ? "Claro" : "Oscuro", r.centerX(), r.bottom - dp(22), 16,
                k == 0 ? 0xFF1B1B20 : 0xFFEDEDF2, Paint.Align.CENTER, true);
        }
    }

    private void drawSound(Canvas c) {
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), v = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        text(c, "Volumen multimedia", dp(24), t0() + dp(50), 16, cText, Paint.Align.LEFT, true);
        volTrack(r);
        drawSlider(c, r, max > 0 ? (float) v / max : 0);
        text(c, v + " / " + max, w / 2, t0() + dp(140), 14, cSub, Paint.Align.CENTER, false);
    }

    private void drawSlider(Canvas c, RectF tr, float f) {
        fill(c, tr, dp(4), dark ? 0xFF3A3A46 : 0xFFD0D0DC);
        r2.set(tr.left, tr.top, tr.left + tr.width() * f, tr.bottom);
        fill(c, r2, dp(4), ACCENT);
        p.setColor(Color.WHITE);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(tr.left + tr.width() * f, tr.centerY(), dp(11), p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2)); p.setColor(ACCENT);
        c.drawCircle(tr.left + tr.width() * f, tr.centerY(), dp(11), p);
        p.setStyle(Paint.Style.FILL);
    }

    private void drawAppManager(Canvas c) {
        for (int i = 0; i < 12; i++) {
            appRow(i, r);
            fill(c, r, dp(12), cCard);
            r2.set(r.left + dp(8), r.top + dp(5), r.left + dp(34), r.top + dp(31));
            fill(c, r2, dp(8), COLORS[i]);
            text(c, NAMES[i], r.left + dp(46), r.top + dp(23), 14, cText, Paint.Align.LEFT, false);
            text(c, stopped[i] ? "Detenida" : (23 + i * 17) + " MB", r.right - dp(14), r.top + dp(23), 13,
                stopped[i] ? 0xFFE53935 : cSub, Paint.Align.RIGHT, false);
        }
    }

    private void drawAbout(Canvas c) {
        float cy = t0() + dp(56);
        p.setStyle(Paint.Style.FILL); p.setColor(ACCENT);
        c.drawCircle(w / 2, cy, dp(44), p);
        text(c, "17", w / 2, cy + dp(15), 40, Color.WHITE, Paint.Align.CENTER, true);
        for (int i = 0; i < aboutRows.length; i++) {
            float y = t0() + dp(130) + i * dp(52);
            text(c, aboutRows[i][0], dp(24), y, 12, cSub, Paint.Align.LEFT, false);
            text(c, aboutRows[i][1], dp(24), y + dp(20), 15, cText, Paint.Align.LEFT, false);
        }
    }

    private void drawStatus(Canvas c) {
        boolean onLight = (app >= 0 && aP > 0.6f) || dP > 0.6f;
        int col = onLight ? cText : Color.WHITE;
        text(c, timeStr, dp(14), dp(17), 12, col, Paint.Align.LEFT, true);
        float bx = w - dp(14) - dp(22), by = dp(7);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(1)); p.setColor(col);
        r.set(bx, by, bx + dp(22), by + dp(11));
        c.drawRoundRect(r, dp(2), dp(2), p);
        p.setStyle(Paint.Style.FILL);
        r.set(bx + dp(2), by + dp(2), bx + dp(2) + dp(18) * battery / 100f, by + dp(9));
        c.drawRect(r, p);
        text(c, batStr, bx - dp(6), dp(17), 11, col, Paint.Align.RIGHT, false);
        float sx = bx - dp(52);
        p.setStyle(Paint.Style.FILL); p.setColor(col);
        for (int i = 0; i < 4; i++) {
            float bh = dp(3 + i * 2);
            c.drawRect(sx + i * dp(5), dp(18) - bh, sx + i * dp(5) + dp(3), dp(18), p);
        }
    }

    private void drawShade(Canvas c) {
        c.drawColor(Color.argb((int) (110 * sP), 0, 0, 0));
        float ph = shadeH();
        c.save();
        c.translate(0, -(1 - sP) * ph);
        r.set(-dp(2), -dp(40), w + dp(2), ph);
        glass(c, r, dp(28));

        text(c, timeStr, dp(20), dp(52), 28, cText, Paint.Align.LEFT, true);
        text(c, dateStr, dp(20), dp(72), 13, cSub, Paint.Align.LEFT, false);
        for (int k = 0; k < 2; k++) {
            chipRect(k, r);
            boolean sel = shadeMode == k;
            fill(c, r, dp(18), sel ? ACCENT : cCard);
            text(c, k == 0 ? "Notificaciones" : "Ajustes rápidos", r.centerX(), r.centerY() + dp(5), 13,
                sel ? Color.WHITE : cText, Paint.Align.CENTER, true);
        }

        if (shadeMode == 0) {
            if (notifs.isEmpty()) {
                text(c, "Sin notificaciones", w / 2, dp(200), 15, cSub, Paint.Align.CENTER, false);
            }
            for (int i = 0; i < notifs.size(); i++) {
                cardRect(i, r);
                fill(c, r, dp(18), cCard);
                text(c, notifs.get(i)[0], r.left + dp(18), r.top + dp(28), 13, ACCENT, Paint.Align.LEFT, true);
                text(c, notifs.get(i)[1], r.left + dp(18), r.top + dp(52), 15, cText, Paint.Align.LEFT, false);
            }
            if (!notifs.isEmpty()) {
                clearRect(r);
                fill(c, r, dp(18), cCard);
                text(c, "Borrar todo", r.centerX(), r.centerY() + dp(5), 13, cText, Paint.Align.CENTER, true);
            }
        } else {
            for (int i = 0; i < 6; i++) {
                tileRect(i, r);
                fill(c, r, dp(22), tiles[i] ? ACCENT : cCard);
                int fg = tiles[i] ? Color.WHITE : cText;
                p.setStyle(Paint.Style.FILL);
                p.setColor(tiles[i] ? 0x44FFFFFF : (dark ? 0xFF3A3A46 : 0xFFE4E4EC));
                c.drawCircle(r.left + dp(30), r.top + dp(30), dp(18), p);
                text(c, TILE_NAMES[i].substring(0, 1), r.left + dp(30), r.top + dp(36), 16, fg, Paint.Align.CENTER, true);
                text(c, TILE_NAMES[i], r.left + dp(14), r.bottom - dp(12), 12, fg, Paint.Align.LEFT, false);
            }
            text(c, "Brillo", dp(24), dp(346), 13, cSub, Paint.Align.LEFT, false);
            briTrack(r);
            drawSlider(c, r, brightness);
        }
        r.set(w / 2 - dp(20), ph - dp(10), w / 2 + dp(20), ph - dp(6));
        fill(c, r, dp(2), cSub);
        c.restore();
    }

    private void drawVolume(Canvas c) {
        if (SystemClock.uptimeMillis() >= volUntil) return;
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), v = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        float pw = dp(52), ph = dp(200), x = w - dp(14) - pw, y = h / 2 - ph / 2;
        r.set(x, y, x + pw, y + ph);
        glass(c, r, dp(26));
        float f = max > 0 ? (float) v / max : 0;
        r2.set(x + dp(14), y + dp(14), x + pw - dp(14), y + ph - dp(14));
        fill(c, r2, dp(12), dark ? 0xFF3A3A46 : 0xFFD0D0DC);
        r2.set(r2.left, r2.bottom - r2.height() * f, r2.right, r2.bottom);
        fill(c, r2, dp(12), ACCENT);
    }

    private void drawNav(Canvas c) {
        boolean onLight = (app >= 0 && aP > 0.5f) || dP > 0.5f;
        r.set(w / 2 - dp(55), h - dp(12), w / 2 + dp(55), h - dp(8));
        fill(c, r, dp(2), onLight ? cText : Color.WHITE);
    }

    // ------------------------------------------------------------------ API pública
    public void changeVolume(int dir) {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
            dir > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        volUntil = SystemClock.uptimeMillis() + 1800;
        removeCallbacks(repaint);
        postDelayed(repaint, 1900);
        invalidate();
    }

    public boolean onBack() {
        if (sT > 0.5f) { sT = 0; invalidate(); return true; }
        if (dT > 0.5f) { dT = 0; invalidate(); return true; }
        if (app >= 0 && aT > 0.5f) {
            if (app == SETTINGS && page != 0) page = 0; else aT = 0;
            invalidate();
            return true;
        }
        return false;
    }

    private void goHome() { sT = 0; dT = 0; if (app >= 0) aT = 0; invalidate(); }

    private void openApp(int i, RectF fromRect, float offY) {
        app = i; page = 0;
        from.set(fromRect.left, fromRect.top + offY, fromRect.right, fromRect.bottom + offY);
        aP = 0; aT = 1; dT = 0; stopped[i] = false;
        invalidate();
    }

    // ------------------------------------------------------------------ táctil
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: onDown(x, y); return true;
            case MotionEvent.ACTION_MOVE: onMove(x, y); return true;
            case MotionEvent.ACTION_UP: onUp(x, y, false); return true;
            case MotionEvent.ACTION_CANCEL: onUp(x, y, true); return true;
        }
        return true;
    }

    private void onDown(float x, float y) {
        downX = x; downY = y; lastY = y; lastDy = 0; moved = false; drag = D_NONE; slider = 0;
        boolean shadeOpen = sT > 0.5f, drawerOpen = dT > 0.5f, appOpen = app >= 0 && aT > 0.5f;
        if (shadeOpen) {
            briTrack(hit); hit.inset(-dp(10), -dp(20));
            if (shadeMode == 1 && in(hit, x, y)) { drag = D_SLIDER; slider = 2; setSlider(x); }
            else drag = D_UNDECIDED;
            return;
        }
        if (y < dp(24)) { drag = D_SHADE_OPEN; shadeMode = x < w / 2 ? 0 : 1; return; }
        if (y > h - dp(32)) {
            drag = appOpen ? D_APP_HOME : (drawerOpen ? D_DRAWER_CLOSE : D_DRAWER_OPEN);
            return;
        }
        if (appOpen) {
            if (app == SETTINGS && page == 2) {
                volTrack(hit); hit.inset(-dp(10), -dp(20));
                if (in(hit, x, y)) { drag = D_SLIDER; slider = 1; setSlider(x); }
            }
            return;
        }
        if (drawerOpen || y > dockTop()) drag = D_UNDECIDED;
    }

    private void setSlider(float x) {
        if (slider == 1) {
            volTrack(hit);
            float f = clamp((x - hit.left) / hit.width());
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(f * max), 0);
        } else if (slider == 2) {
            briTrack(hit);
            brightness = Math.max(0.05f, clamp((x - hit.left) / hit.width()));
            if (getContext() instanceof Activity) {
                Activity a = (Activity) getContext();
                WindowManager.LayoutParams lp = a.getWindow().getAttributes();
                lp.screenBrightness = brightness;
                a.getWindow().setAttributes(lp);
            }
        }
        invalidate();
    }

    private void onMove(float x, float y) {
        float dy = y - downY;
        lastDy = y - lastY; lastY = y;
        if (Math.abs(dy) > slop || Math.abs(x - downX) > slop) moved = true;

        if (drag == D_SLIDER) { setSlider(x); return; }
        if (drag == D_UNDECIDED) {
            if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(x - downX)) {
                if (sT > 0.5f) { if (dy < 0) drag = D_SHADE_CLOSE; else drag = D_NONE; }
                else if (dT > 0.5f) { if (dy > 0) drag = D_DRAWER_CLOSE; else drag = D_NONE; }
                else { if (dy < 0) drag = D_DRAWER_OPEN; else drag = D_NONE; }
                downY = y;
            }
            return;
        }
        switch (drag) {
            case D_SHADE_OPEN: sP = sT = clamp(dy / shadeH()); break;
            case D_SHADE_CLOSE: sP = sT = clamp(1 + dy / shadeH()); break;
            case D_DRAWER_OPEN: dP = dT = clamp(-dy / (h * 0.55f)); break;
            case D_DRAWER_CLOSE: dP = dT = clamp(1 - dy / (h * 0.55f)); break;
            case D_APP_HOME: aP = aT = clamp(1 + dy / (h * 0.5f)); break;
            default: return;
        }
        invalidate();
    }

    /** Decide el destino al soltar: respeta flicks rápidos y si no, el 50%. */
    private float snap(float pr, float dir) {
        float f = dp(4);
        if (dir > f) return pr > 0.08f ? 1 : 0;
        if (dir < -f) return pr < 0.92f ? 0 : 1;
        return pr > 0.5f ? 1 : 0;
    }

    private void onUp(float x, float y, boolean cancel) {
        switch (drag) {
            case D_SHADE_OPEN: case D_SHADE_CLOSE: sT = snap(sP, lastDy); break;
            case D_DRAWER_OPEN: case D_DRAWER_CLOSE: dT = snap(dP, -lastDy); break;
            case D_APP_HOME: aT = snap(aP, lastDy); break;
            default: break;
        }
        if (drag == D_SLIDER || cancel) { drag = D_NONE; invalidate(); return; }
        boolean wasNav = downY > h - dp(32);
        int mode = drag;
        drag = D_NONE;
        if (!moved) {
            if (wasNav) goHome();
            else if (mode == D_NONE || mode == D_UNDECIDED) onTap(x, y);
        }
        invalidate();
    }

    private void onTap(float x, float y) {
        if (sT > 0.5f) { shadeTap(x, y); return; }
        if (dT > 0.5f) {
            for (int i = 0; i < 12; i++) {
                drawerIcon(i, r);
                if (hitIcon(r, x, y)) { openApp(i, r, 0); return; }
            }
            dT = 0;
            return;
        }
        if (app >= 0 && aT > 0.5f) { appTap(x, y); return; }
        for (int i = 0; i < 12; i++) {
            homeIcon(i, r);
            if (hitIcon(r, x, y)) { openApp(i, r, 0); return; }
        }
        float dt = dockTop();
        if (y > dt - dp(58) && y < dt - dp(14)) dT = 1; // barra de búsqueda abre el cajón
    }

    private void shadeTap(float x, float y) {
        float ph = shadeH();
        if (y > ph) { sT = 0; return; }
        for (int k = 0; k < 2; k++) { chipRect(k, r); if (in(r, x, y)) { shadeMode = k; return; } }
        if (shadeMode == 0) {
            clearRect(r);
            if (!notifs.isEmpty() && in(r, x, y)) { notifs.clear(); return; }
            for (int i = 0; i < notifs.size(); i++) {
                cardRect(i, r);
                if (in(r, x, y)) { notifs.remove(i); return; }
            }
        } else {
            for (int i = 0; i < 6; i++) {
                tileRect(i, r);
                if (in(r, x, y)) {
                    tiles[i] = !tiles[i];
                    if (i == 4) setDark(tiles[4]);
                    return;
                }
            }
        }
    }

    private void appTap(float x, float y) {
        if (x < dp(64) && y < dp(64)) { onBack(); return; }
        if (app != SETTINGS) return;
        if (page == 0) {
            for (int i = 0; i < 4; i++) { rowRect(i, r); if (in(r, x, y)) { page = i + 1; return; } }
        } else if (page == 1) {
            for (int k = 0; k < 2; k++) { themeRect(k, r); if (in(r, x, y)) { setDark(k == 1); return; } }
        } else if (page == 3) {
            for (int i = 0; i < 12; i++) { appRow(i, r); if (in(r, x, y)) { stopped[i] = !stopped[i]; return; } }
        }
    }
}
