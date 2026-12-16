package app.shuddhi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.LruCache;
import android.util.Size;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SwipeActivity extends Activity {

    private static final int REQ_TRASH = 7;

    private String cat;
    private List<Repo.Item> deck;
    private int idx;
    private final ArrayDeque<Object[]> undo = new ArrayDeque<>(); // {Item, Boolean keep}

    private FrameLayout card;
    private ImageView img;
    private TextView stamp, info, counter, trashBtn, done, noPreview, playBadge;
    private View doneView;
    private final Set<String> failed = new HashSet<>();
    private float downX, downY;
    private boolean moved, animating;

    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> cache = new LruCache<>(5);
    private final Set<String> loading = new HashSet<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cat = getIntent().getStringExtra("cat");
        if (!Repo.loaded || cat == null) { // app was restarted by Android: go back to the start screen
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(dp(16), dp(20), dp(16), dp(20));

        // top bar: back · title/count
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = Ui.text(this, "←", 20, Ui.TEXT, Ui.LIGHT);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.rect(Ui.SURFACE, Ui.LINE, this, 100));
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(Ui.text(this, Repo.ALL.equals(cat) ? "Everything" : cat, 22, Ui.TEXT, Ui.SERIF));
        counter = Ui.text(this, "", 12, Ui.MUTED, Ui.SANS);
        titles.addView(counter, Ui.lp(-2, -2, dp(4)));
        top.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top);

        trashBtn = Ui.pill(this, "", Ui.DELETE, false);
        trashBtn.setTextSize(13);
        trashBtn.setPadding(dp(12), dp(11), dp(12), dp(11));
        trashBtn.setOnClickListener(v -> confirmTrash());
        root.addView(trashBtn, Ui.lp(-1, -2, dp(14)));

        // card area
        FrameLayout area = new FrameLayout(this);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(-1, 0, 1);
        alp.topMargin = dp(16);
        alp.bottomMargin = dp(20);
        root.addView(area, alp);

        done = Ui.text(this, "All clear.", 30, Ui.TEXT, Ui.SERIF);
        done.setGravity(Gravity.CENTER);
        TextView doneSub = Ui.text(this, "Nothing left in this collection.", 13, Ui.MUTED, Ui.SANS);
        doneSub.setGravity(Gravity.CENTER);
        LinearLayout doneBox = new LinearLayout(this);
        doneBox.setOrientation(LinearLayout.VERTICAL);
        doneBox.setGravity(Gravity.CENTER);
        doneBox.addView(done);
        doneBox.addView(doneSub, Ui.lp(-2, -2, dp(10)));
        area.addView(doneBox, new FrameLayout.LayoutParams(-1, -1));
        doneView = doneBox;

        card = new FrameLayout(this);
        card.setBackground(Ui.rect(Ui.SURFACE, Ui.LINE, this, 24));
        card.setClipToOutline(true);
        card.setElevation(dp(8));
        img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        card.addView(img, new FrameLayout.LayoutParams(-1, -1));

        noPreview = Ui.text(this, "No preview available\ntap to open it", 14, Ui.MUTED, Ui.SANS);
        noPreview.setGravity(Gravity.CENTER);
        noPreview.setLineSpacing(dp(4), 1f);
        card.addView(noPreview, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        playBadge = Ui.text(this, "▶", 22, Ui.TEXT, Ui.SANS);
        playBadge.setGravity(Gravity.CENTER);
        playBadge.setPadding(dp(4), 0, 0, 0);
        android.graphics.drawable.GradientDrawable pb = new android.graphics.drawable.GradientDrawable();
        pb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        pb.setColor(0x99000000);
        pb.setStroke(dp(1), 0x66FFFFFF);
        playBadge.setBackground(pb);
        card.addView(playBadge, new FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER));

        stamp = Ui.text(this, "", 22, Ui.TEXT, Ui.MEDIUM);
        stamp.setLetterSpacing(0.25f);
        stamp.setPadding(dp(18), dp(10), dp(18), dp(10));
        stamp.setAlpha(0);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        slp.topMargin = dp(36);
        card.addView(stamp, slp);

        info = Ui.text(this, "", 12, 0xCCFFFFFF, Ui.SANS);
        info.setLineSpacing(dp(3), 1f);
        info.setPadding(dp(20), dp(48), dp(20), dp(18));
        info.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xE6000000, 0x00000000}));
        card.addView(info, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        area.addView(card, new FrameLayout.LayoutParams(-1, -1));
        card.setOnTouchListener(this::onCardTouch);

        // bottom: delete · undo · keep
        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        bottom.addView(roundButton("✕", Ui.DELETE, 64, v -> fling(false)));
        bottom.addView(roundButton("↺", Ui.MUTED, 46, v -> undo()));
        bottom.addView(roundButton("✓", Ui.KEEP, 64, v -> fling(true)));
        root.addView(bottom);

        setContentView(root);
        rebuildDeck();
    }

    private void rebuildDeck() {
        deck = Repo.deck(cat);
        idx = 0;
        undo.clear();
        show();
    }

    private void show() {
        updateBars();
        card.setTranslationX(0);
        card.setRotation(0);
        stamp.setAlpha(0);
        if (idx >= deck.size()) {
            card.setVisibility(View.GONE);
            doneView.setVisibility(View.VISIBLE);
            return;
        }
        card.setVisibility(View.VISIBLE);
        doneView.setVisibility(View.INVISIBLE);
        card.setAlpha(0f);
        card.setScaleX(0.96f);
        card.setScaleY(0.96f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        Repo.Item it = deck.get(idx);
        Bitmap bm = cache.get(it.key());
        img.setImageBitmap(bm);
        noPreview.setVisibility(bm == null && failed.contains(it.key()) ? View.VISIBLE : View.GONE);
        playBadge.setVisibility(it.video ? View.VISIBLE : View.GONE);
        if (bm == null) load(it);
        for (int i = 1; i <= 2 && idx + i < deck.size(); i++) load(deck.get(idx + i));

        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
        s.append(DateFormat.getDateInstance(DateFormat.LONG).format(new Date(it.date)));
        s.setSpan(new android.text.style.RelativeSizeSpan(1.5f), 0, s.length(), 0);
        s.setSpan(new android.text.style.TypefaceSpan("serif"), 0, s.length(), 0);
        s.setSpan(new android.text.style.ForegroundColorSpan(Ui.TEXT), 0, s.length(), 0);
        s.append("\n");
        if (it.video) s.append("Video · ").append(fmtDuration(it.duration)).append(" · ");
        s.append(Repo.fmtBytes(it.size));
        String folder = it.folder.replaceAll("/+$", "");
        folder = folder.substring(folder.lastIndexOf('/') + 1); // just the album name
        if (!folder.isEmpty()) s.append(" · ").append(folder);
        s.append(it.video ? "  —  tap to play" : "  —  tap to view");
        info.setText(s);
    }

    private void updateBars() {
        int left = Math.max(0, deck.size() - idx);
        counter.setText(String.format("%,d remaining", left));
        int n = Repo.pending.size();
        trashBtn.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        trashBtn.setText("Move " + n + (n == 1 ? " item" : " items") + " to Trash  ·  " + Repo.fmtBytes(Repo.pendingBytes()));
    }

    private void load(Repo.Item it) {
        String k = it.key();
        if (cache.get(k) != null || failed.contains(k) || !loading.add(k)) return;
        int w = Math.min(getResources().getDisplayMetrics().widthPixels, 1080);
        loader.execute(() -> {
            final Bitmap res = Repo.loadBitmap(this, it, w, w * 4 / 3);
            runOnUiThread(() -> {
                loading.remove(k);
                boolean current = idx < deck.size() && deck.get(idx).key().equals(k);
                if (res == null) {
                    failed.add(k);
                    if (current) noPreview.setVisibility(View.VISIBLE);
                    return;
                }
                cache.put(k, res);
                if (idx < deck.size() && deck.get(idx).key().equals(k)) img.setImageBitmap(res);
            });
        });
    }

    private boolean onCardTouch(View v, MotionEvent e) {
        if (animating) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                moved = false;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - downX;
                if (Math.abs(dx) > dp(10) || Math.abs(e.getRawY() - downY) > dp(10)) moved = true;
                card.setTranslationX(dx);
                card.setRotation(dx / 25f);
                styleStamp(dx > 0);
                stamp.setAlpha(Math.min(1f, Math.abs(dx) / (card.getWidth() * 0.25f)));
                return true;
            }
            case MotionEvent.ACTION_UP: {
                float dx = e.getRawX() - downX;
                if (Math.abs(dx) > card.getWidth() * 0.25f) fling(dx > 0);
                else if (!moved) openFull();
                else snapBack();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                snapBack();
                return true;
        }
        return false;
    }

    private void snapBack() {
        card.animate().translationX(0).rotation(0).setDuration(150).start();
        stamp.animate().alpha(0).setDuration(150).start();
    }

    private void fling(boolean keep) {
        if (animating || idx >= deck.size()) return;
        animating = true;
        float dir = keep ? 1 : -1;
        styleStamp(keep);
        stamp.setAlpha(1);
        card.animate().translationX(dir * card.getWidth() * 1.5f).rotation(dir * 25).setDuration(170)
                .withEndAction(() -> {
                    animating = false;
                    Repo.Item it = deck.get(idx);
                    if (keep) Repo.keep(it); else Repo.markDelete(it);
                    undo.push(new Object[]{it, keep});
                    idx++;
                    show();
                }).start();
    }

    private void undo() {
        if (animating || undo.isEmpty()) return;
        Object[] last = undo.pop();
        Repo.unmark((Repo.Item) last[0]);
        idx--;
        show();
    }

    private void openFull() {
        if (idx >= deck.size()) return;
        Repo.Item it = deck.get(idx);
        try {
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(it.uri, it.video ? "video/*" : "image/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private void confirmTrash() {
        int n = Repo.pending.size();
        new AlertDialog.Builder(this)
                .setTitle("Move " + n + (n == 1 ? " item" : " items") + " to Trash?")
                .setMessage("This includes items you marked in every group. Android will ask you to "
                        + "confirm once. For 30 days you can restore them, or empty the Trash to free the space now, from Shuddhi's Trash.")
                .setPositiveButton("Continue", (d, w) -> Repo.requestTrash(this, REQ_TRASH))
                .setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code == REQ_TRASH && result == RESULT_OK) {
            Repo.trashDone();
            deck = Repo.deck(cat);
            idx = 0;
            undo.clear();
            show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loader.shutdownNow();
    }

    // ---------- helpers ----------

    private static String fmtDuration(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
                : String.format("%d:%02d", s / 60, s % 60);
    }

    private void styleStamp(boolean keep) {
        int c = keep ? Ui.KEEP : Ui.DELETE;
        stamp.setText(keep ? "KEEP" : "DELETE");
        stamp.setTextColor(c);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xB3000000);
        g.setCornerRadius(dp(8));
        g.setStroke(dp(2), c);
        stamp.setBackground(g);
        stamp.setRotation(keep ? -8 : 8);
    }

    private TextView roundButton(String label, int color, int sizeDp, View.OnClickListener l) {
        TextView t = Ui.text(this, label, sizeDp > 50 ? 24 : 18, color, Ui.LIGHT);
        t.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(Ui.SURFACE);
        bg.setStroke(dp(1), sizeDp > 50 ? color : Ui.LINE);
        t.setBackground(bg);
        t.setOnClickListener(l);
        Ui.pressFeedback(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.leftMargin = lp.rightMargin = dp(18);
        t.setLayoutParams(lp);
        return t;
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

}
