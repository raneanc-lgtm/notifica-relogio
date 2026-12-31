package com.slimcreative.relogio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Editor da foto do fundo do relogio: mover/aproximar (recorte), filtros e texto.
 * Mostra o circulo que vai aparecer no relogio e manda o resultado direto pro relogio.
 */
public class EditorActivity extends Activity {
    /** Ultima imagem enviada (redonda), pra tela principal mostrar a previa. */
    static Bitmap lastPreview;

    private static final int BG = Color.parseColor("#0E1116");
    private static final int CARD = Color.parseColor("#181D26");
    private static final int FIELD = Color.parseColor("#232A36");
    private static final int ACCENT = Color.parseColor("#3DDC97");
    private static final int TEXT = Color.parseColor("#F2F4F7");
    private static final int MUTED = Color.parseColor("#9AA4B2");

    private static final String[] FILTER_NAMES = {"Original", "P&B", "Sépia", "Vivo", "Frio", "Quente", "Dramático", "Suave"};
    private static final String[] MODE_NAMES = {"Ajustar", "Filtros", "Texto"};
    private static final int[] TEXT_COLORS = {0xFFFFFFFF, 0xFF000000, 0xFFFFEB3B, 0xFFFF9800, 0xFFF44336, 0xFFE91E63, 0xFF2196F3, 0xFF4CAF50};

    private final Handler h = new Handler(Looper.getMainLooper());
    private EditorView ev;
    private final View[] panels = new View[3];
    private final TextView[] modeBtns = new TextView[3];
    private final List<TextView> filterChips = new ArrayList<>();
    private final List<View> colorDots = new ArrayList<>();
    private LinearLayout selBox;
    private SeekBar sizeBar;
    private boolean updating;
    private TextView sendBtn;

    private static class Txt {
        String s;
        float x = 0.5f, y = 0.5f; // centro, em fracao do tamanho da imagem
        float size = 0.12f;       // altura do texto, em fracao do tamanho da imagem
        int color = Color.WHITE;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(20));
        scroll.addView(root);

        TextView title = text("Ajustar foto", 22, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);
        root.addView(text("A parte clara é o que aparece no relógio.", 13, MUTED));

        ev = new EditorView(this);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(12);
        root.addView(ev, elp);

        // abas Ajustar | Filtros | Texto
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.setBackground(round(FIELD, 14));
        modes.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = text(MODE_NAMES[i], 15, TEXT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setOnClickListener(v -> setMode(idx));
            modeBtns[i] = t;
            modes.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(14);
        root.addView(modes, mlp);

        panels[0] = buildAdjustPanel();
        panels[1] = buildFilterPanel();
        panels[2] = buildTextPanel();
        for (View p : panels) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.topMargin = dp(12);
            root.addView(p, plp);
        }

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = button("Cancelar", false, v -> finish());
        sendBtn = button("Enviar pro relógio", true, v -> send());
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        c1.rightMargin = dp(8);
        bottom.addView(cancel, c1);
        bottom.addView(sendBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.6f));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(18);
        root.addView(bottom, blp);

        setContentView(scroll);
        setMode(0);
        paintFilters();

        final Uri uri = getIntent().getData();
        if (uri == null) { finish(); return; }
        new Thread(() -> {
            try {
                Bitmap photo = loadScaled(uri, 1080);
                if (photo == null) throw new Exception("não consegui abrir essa foto");
                h.post(() -> ev.setPhoto(photo));
            } catch (Exception e) {
                h.post(() -> { toast("Erro: " + e.getMessage()); finish(); });
            }
        }).start();
    }

    // ---------- paineis ----------

    private View buildAdjustPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.addView(text("Arraste a foto pra mover. Use dois dedos pra aproximar ou afastar.", 14, MUTED));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView rot = button("Girar 90°", false, v -> ev.rotate());
        TextView reset = button("Centralizar", false, v -> ev.resetView());
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        a.rightMargin = dp(8);
        row.addView(rot, a);
        row.addView(reset, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        p.addView(row, rlp);
        return p;
    }

    private View buildFilterPanel() {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < FILTER_NAMES.length; i++) {
            final int idx = i;
            TextView c = text(FILTER_NAMES[i], 15, TEXT);
            c.setGravity(Gravity.CENTER);
            c.setPadding(dp(18), dp(11), dp(18), dp(11));
            c.setOnClickListener(v -> { ev.setFilter(idx); paintFilters(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            filterChips.add(c);
            row.addView(c, lp);
        }
        hs.addView(row);
        return hs;
    }

    private View buildTextPanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.addView(button("Adicionar texto", true, v -> askText(null)));
        p.addView(text("Toque num texto pra escolher e arraste pra mover.", 13, MUTED));

        selBox = new LinearLayout(this);
        selBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(10);

        selBox.addView(text("Cor do texto", 14, MUTED));
        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < TEXT_COLORS.length; i++) {
            final int col = TEXT_COLORS[i];
            View d = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
            lp.rightMargin = i == TEXT_COLORS.length - 1 ? 0 : dp(6);
            lp.topMargin = dp(6);
            d.setLayoutParams(lp);
            d.setOnClickListener(v -> ev.setSelColor(col));
            colorDots.add(d);
            dots.addView(d);
        }
        selBox.addView(dots);

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(12);
        selBox.addView(text("Tamanho", 14, MUTED), tlp);
        sizeBar = new SeekBar(this);
        sizeBar.setMax(100);
        sizeBar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        sizeBar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user && !updating) ev.setSelSize(0.05f + v / 100f * 0.25f);
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        selBox.addView(sizeBar);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        TextView edit = button("Editar texto", false, v -> askText(ev.selected()));
        TextView del = button("Apagar", false, v -> ev.deleteSelected());
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        a.rightMargin = dp(8);
        row.addView(edit, a);
        row.addView(del, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(10);
        selBox.addView(row, rlp);

        p.addView(selBox, slp);
        selBox.setVisibility(View.GONE);
        return p;
    }

    private void setMode(int m) {
        ev.setMode(m);
        for (int i = 0; i < 3; i++) {
            panels[i].setVisibility(i == m ? View.VISIBLE : View.GONE);
            modeBtns[i].setBackground(i == m ? round(ACCENT, 11) : null);
            modeBtns[i].setTextColor(i == m ? BG : TEXT);
            modeBtns[i].setTypeface(i == m ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void paintFilters() {
        for (int i = 0; i < filterChips.size(); i++) {
            boolean sel = i == ev.filter;
            filterChips.get(i).setBackground(round(sel ? ACCENT : FIELD, 20));
            filterChips.get(i).setTextColor(sel ? BG : TEXT);
        }
    }

    /** Chamado pela imagem quando o texto escolhido muda. */
    private void selectionChanged(Txt t) {
        selBox.setVisibility(t == null ? View.GONE : View.VISIBLE);
        if (t == null) return;
        updating = true;
        sizeBar.setProgress(Math.max(0, Math.min(100, Math.round((t.size - 0.05f) / 0.25f * 100))));
        updating = false;
        for (int i = 0; i < colorDots.size(); i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(TEXT_COLORS[i]);
            g.setStroke(dp(t.color == TEXT_COLORS[i] ? 3 : 1), t.color == TEXT_COLORS[i] ? ACCENT : MUTED);
            colorDots.get(i).setBackground(g);
        }
    }

    private void askText(Txt edit) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setSingleLine(true);
        et.setHint("Digite o texto");
        if (edit != null) et.setText(edit.s);
        FrameLayoutPad box = new FrameLayoutPad(this, et);
        new AlertDialog.Builder(this)
                .setTitle(edit == null ? "Novo texto" : "Editar texto")
                .setView(box)
                .setPositiveButton("Pronto", (d, w) -> {
                    String s = et.getText().toString().trim();
                    if (s.isEmpty()) return;
                    if (edit == null) ev.addText(s); else ev.setSelText(s);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Caixa com margem pro campo de texto do dialogo. */
    private static class FrameLayoutPad extends LinearLayout {
        FrameLayoutPad(Context c, View child) {
            super(c);
            int p = (int) (20 * c.getResources().getDisplayMetrics().density);
            setPadding(p, p / 2, p, 0);
            addView(child, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    // ---------- envio ----------

    private void send() {
        if (!ev.hasPhoto()) { toast("A foto ainda está abrindo"); return; }
        if (WatchLink.get(this).isSendingDial()) { toast("Espera terminar o envio atual"); return; }
        sendBtn.setEnabled(false);
        sendBtn.setText("Preparando…");
        final Bitmap out = ev.render(720);
        final int color = Prefs.dialColor(this), pos = Prefs.dialPosition(this);
        new Thread(() -> {
            try {
                byte[] file = Dial.build(out, color, pos);
                Bitmap shown = Dial.round(out, Dial.SIZE);
                out.recycle();
                h.post(() -> {
                    String err = WatchLink.get(this).startDial(file);
                    if (err != null) {
                        toast(err);
                        sendBtn.setEnabled(true);
                        sendBtn.setText("Enviar pro relógio");
                    } else {
                        lastPreview = shown;
                        finish();
                    }
                });
            } catch (Exception e) {
                h.post(() -> {
                    toast("Erro: " + e.getMessage());
                    sendBtn.setEnabled(true);
                    sendBtn.setText("Enviar pro relógio");
                });
            }
        }).start();
    }

    // ---------- a imagem ----------

    private class EditorView extends View {
        private Bitmap photo;
        private float zoom = 1f, tx, ty;      // tx, ty em fracao do tamanho da imagem
        int filter;
        private int mode;
        private final List<Txt> texts = new ArrayList<>();
        private Txt sel;
        private boolean dragging;
        private float lastX, lastY;
        private final ScaleGestureDetector sgd;
        private final Paint dim = new Paint();
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint selPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        EditorView(Context c) {
            super(c);
            sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    zoom = Math.max(0.4f, Math.min(6f, zoom * d.getScaleFactor()));
                    invalidate();
                    return true;
                }
            });
            dim.setColor(0xB3000000);
            dim.setStyle(Paint.Style.FILL);
            ring.setColor(ACCENT);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(2));
            guide.setColor(0x66FFFFFF);
            guide.setStyle(Paint.Style.FILL);
            selPaint.setColor(ACCENT);
            selPaint.setStyle(Paint.Style.STROKE);
            selPaint.setStrokeWidth(dp(2));
            selPaint.setPathEffect(new DashPathEffect(new float[]{dp(6), dp(5)}, 0));
            fill.setTextAlign(Paint.Align.CENTER);
            fill.setTypeface(Typeface.DEFAULT_BOLD);
            stroke.setTextAlign(Paint.Align.CENTER);
            stroke.setTypeface(Typeface.DEFAULT_BOLD);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setColor(0xCC000000);
            stroke.setStrokeJoin(Paint.Join.ROUND);
        }

        boolean hasPhoto() { return photo != null; }

        void setPhoto(Bitmap b) { photo = b; resetView(); }

        void resetView() { zoom = 1f; tx = 0f; ty = 0f; invalidate(); }

        void rotate() {
            if (photo == null) return;
            Matrix m = new Matrix();
            m.postRotate(90);
            Bitmap r = Bitmap.createBitmap(photo, 0, 0, photo.getWidth(), photo.getHeight(), m, true);
            if (r != photo) photo.recycle();
            photo = r;
            resetView();
        }

        void setMode(int m) { mode = m; invalidate(); }

        void setFilter(int f) { filter = f; invalidate(); }

        Txt selected() { return sel; }

        void addText(String s) {
            Txt t = new Txt();
            t.s = s;
            texts.add(t);
            select(t);
        }

        void setSelText(String s) { if (sel != null) { sel.s = s; invalidate(); } }

        void setSelColor(int c) { if (sel != null) { sel.color = c; selectionChanged(sel); invalidate(); } }

        void setSelSize(float s) { if (sel != null) { sel.size = s; invalidate(); } }

        void deleteSelected() {
            if (sel == null) return;
            texts.remove(sel);
            select(null);
        }

        private void select(Txt t) {
            sel = t;
            selectionChanged(t);
            invalidate();
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            setMeasuredDimension(w, w);
        }

        private ColorMatrix filterMatrix(int f) {
            ColorMatrix cm = new ColorMatrix();
            switch (f) {
                case 1: cm.setSaturation(0f); return cm;
                case 2: cm.set(new float[]{
                        0.393f, 0.769f, 0.189f, 0, 0,
                        0.349f, 0.686f, 0.168f, 0, 0,
                        0.272f, 0.534f, 0.131f, 0, 0,
                        0, 0, 0, 1, 0});
                    return cm;
                case 3: {
                    cm.setSaturation(1.6f);
                    cm.postConcat(contrast(1.1f));
                    return cm;
                }
                case 4: cm.set(new float[]{
                        0.9f, 0, 0, 0, 0,
                        0, 1f, 0, 0, 0,
                        0, 0, 1.15f, 0, 0,
                        0, 0, 0, 1, 0});
                    return cm;
                case 5: cm.set(new float[]{
                        1.15f, 0, 0, 0, 0,
                        0, 1.02f, 0, 0, 0,
                        0, 0, 0.88f, 0, 0,
                        0, 0, 0, 1, 0});
                    return cm;
                case 6: {
                    cm.setSaturation(0.8f);
                    cm.postConcat(contrast(1.4f));
                    return cm;
                }
                case 7: {
                    cm.setSaturation(0.9f);
                    cm.postConcat(contrast(0.85f));
                    return cm;
                }
                default: return null;
            }
        }

        private ColorMatrix contrast(float c) {
            float t = (0.5f - 0.5f * c) * 255f;
            return new ColorMatrix(new float[]{
                    c, 0, 0, 0, t,
                    0, c, 0, 0, t,
                    0, 0, c, 0, t,
                    0, 0, 0, 1, 0});
        }

        /** Desenha a foto (com filtro) e os textos num quadrado de lado v. */
        private void drawContent(Canvas c, float v) {
            c.drawColor(Color.BLACK);
            if (photo != null) {
                float base = Math.max(v / photo.getWidth(), v / photo.getHeight());
                float sc = base * zoom;
                Matrix m = new Matrix();
                m.postTranslate(-photo.getWidth() / 2f, -photo.getHeight() / 2f);
                m.postScale(sc, sc);
                m.postTranslate(v / 2f + tx * v, v / 2f + ty * v);
                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                ColorMatrix cm = filterMatrix(filter);
                if (cm != null) p.setColorFilter(new ColorMatrixColorFilter(cm));
                c.drawBitmap(photo, m, p);
            }
            for (Txt t : texts) {
                float size = t.size * v;
                fill.setTextSize(size);
                fill.setColor(t.color);
                stroke.setTextSize(size);
                stroke.setStrokeWidth(Math.max(2f, size * 0.12f));
                Paint.FontMetrics fm = fill.getFontMetrics();
                float y = t.y * v - (fm.ascent + fm.descent) / 2f;
                c.drawText(t.s, t.x * v, y, stroke);
                c.drawText(t.s, t.x * v, y, fill);
            }
        }

        Bitmap render(int size) {
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            drawContent(new Canvas(b), size);
            return b;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            drawContent(c, w);
            // escurece o que fica fora do circulo
            Path outside = new Path();
            outside.addCircle(w / 2f, w / 2f, w / 2f - dp(1), Path.Direction.CW);
            outside.setFillType(Path.FillType.INVERSE_WINDING);
            c.drawPath(outside, dim);
            c.drawCircle(w / 2f, w / 2f, w / 2f - dp(1), ring);
            // onde o relogio escreve a hora (aproximado)
            boolean top = Prefs.dialPosition(EditorActivity.this) == 0;
            float gy = top ? w * 0.17f : w * 0.71f;
            RectF r = new RectF(w * 0.30f, gy, w * 0.70f, gy + w * 0.12f);
            c.drawRoundRect(r, dp(10), dp(10), guide);
            fill.setTextSize(w * 0.05f);
            fill.setColor(0xCCFFFFFF);
            c.drawText("hora", w / 2f, r.centerY() + w * 0.018f, fill);
            if (mode == 2 && sel != null) {
                RectF b = bounds(sel, w);
                c.drawRoundRect(b, dp(6), dp(6), selPaint);
            }
        }

        private RectF bounds(Txt t, float v) {
            float size = t.size * v;
            fill.setTextSize(size);
            float half = fill.measureText(t.s) / 2f + dp(6);
            float cy = t.y * v, cx = t.x * v;
            return new RectF(cx - half, cy - size * 0.65f, cx + half, cy + size * 0.65f);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (photo == null) return true;
            float w = getWidth();
            if (mode == 2) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: {
                        Txt hit = null;
                        for (int i = texts.size() - 1; i >= 0; i--) {
                            if (bounds(texts.get(i), w).contains(e.getX(), e.getY())) { hit = texts.get(i); break; }
                        }
                        if (hit != null && hit != sel) select(hit);
                        dragging = hit != null;
                        lastX = e.getX();
                        lastY = e.getY();
                        break;
                    }
                    case MotionEvent.ACTION_MOVE:
                        if (dragging && sel != null) {
                            sel.x = Math.max(0f, Math.min(1f, sel.x + (e.getX() - lastX) / w));
                            sel.y = Math.max(0f, Math.min(1f, sel.y + (e.getY() - lastY) / w));
                            invalidate();
                        }
                        lastX = e.getX();
                        lastY = e.getY();
                        break;
                    default:
                        dragging = false;
                }
                return true;
            }
            // ajustar: mover e aproximar a foto
            sgd.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = e.getX();
                    lastY = e.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() == 1 && !sgd.isInProgress()) {
                        tx = Math.max(-1.5f, Math.min(1.5f, tx + (e.getX() - lastX) / w));
                        ty = Math.max(-1.5f, Math.min(1.5f, ty + (e.getY() - lastY) / w));
                        invalidate();
                    }
                    lastX = e.getX();
                    lastY = e.getY();
                    break;
                case MotionEvent.ACTION_POINTER_UP: {
                    int keep = e.getActionIndex() == 0 ? 1 : 0;
                    lastX = e.getX(keep);
                    lastY = e.getY(keep);
                    break;
                }
                default:
            }
            return true;
        }
    }

    // ---------- abrir a foto ----------

    /** Abre a foto ja reduzida (fotos de celular sao enormes) e na posicao certa. */
    private Bitmap loadScaled(Uri uri, int max) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= max) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, o2); }
        if (b == null) return null;
        int rot = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            int or = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (or == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
            else if (or == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
            else if (or == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
        } catch (Exception ignored) {}
        if (rot != 0) {
            Matrix m = new Matrix();
            m.postRotate(rot);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (r != b) b.recycle();
            b = r;
        }
        return b;
    }

    // ---------- pecas da tela ----------

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private TextView button(String s, boolean primary, View.OnClickListener l) {
        TextView t = text(s, 15, primary ? BG : TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(14), dp(14), dp(14));
        t.setBackground(round(primary ? ACCENT : FIELD, 14));
        t.setOnClickListener(l);
        return t;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
