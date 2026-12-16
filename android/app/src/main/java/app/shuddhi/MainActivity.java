package app.shuddhi;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

import static app.shuddhi.Ui.*;

public class MainActivity extends Activity {

    private static final int REQ_PERM = 1, REQ_TRASH = 2;

    private LinearLayout grid, orderRow, trashCard, binRow;
    private TextView status, trashTitle, trashSize, binInfo;
    private ProgressBar progress;
    private View permBtn;
    private boolean askedOnce;
    private String lastSig = "";
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() { refresh(); h.postDelayed(this, 800); }
    };

    private int dp(float v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(40), dp(24), dp(32));
        scroll.addView(root);

        root.addView(eyebrow(this, "Shuddhi  ·  शुद्धि", ACCENT));
        TextView headline = text(this, "Your gallery,\ndecluttered.", 34, TEXT, SERIF);
        headline.setLineSpacing(dp(2), 1f);
        root.addView(headline, lp(-1, -2, dp(14)));

        TextView privacy = text(this, "Private by design — works offline, nothing leaves this phone.", 13, MUTED, SANS);
        privacy.setLineSpacing(dp(2), 1f);
        root.addView(privacy, lp(-1, -2, dp(12)));

        // status + progress
        status = text(this, "", 13, MUTED, SANS);
        status.setLineSpacing(dp(3), 1f);
        root.addView(status, lp(-1, -2, dp(28)));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(LINE));
        root.addView(progress, lp(-1, dp(4), dp(10)));

        permBtn = pill(this, "Allow access to photos", ACCENT, true);
        permBtn.setOnClickListener(v -> askPermission());
        root.addView(permBtn, lp(-1, -2, dp(20)));

        // "ready to free" card
        trashCard = new LinearLayout(this);
        trashCard.setOrientation(LinearLayout.VERTICAL);
        trashCard.setPadding(dp(20), dp(20), dp(20), dp(20));
        trashCard.setBackground(rect(SURFACE, LINE, this, 20));
        trashCard.addView(eyebrow(this, "Ready to free", MUTED));
        trashSize = text(this, "", 32, TEXT, SERIF);
        trashCard.addView(trashSize, lp(-1, -2, dp(10)));
        trashTitle = text(this, "", 13, MUTED, SANS);
        trashCard.addView(trashTitle, lp(-1, -2, dp(6)));
        TextView go = pill(this, "Move to Trash", DELETE, true);
        go.setOnClickListener(v -> confirmTrash());
        trashCard.addView(go, lp(-1, -2, dp(16)));
        TextView unmark = text(this, "Un-mark all", 13, MUTED, MEDIUM);
        unmark.setGravity(Gravity.CENTER);
        unmark.setPadding(0, dp(14), 0, 0);
        unmark.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("Remove the deletion mark from all items?")
                .setPositiveButton("Un-mark", (d, w) -> { Repo.pending.clear(); Repo.save(); lastSig = ""; refresh(); })
                .setNegativeButton("Cancel", null).show());
        trashCard.addView(unmark);
        root.addView(trashCard, lp(-1, -2, dp(24)));

        // sort order: segmented control
        LinearLayout orderHeader = new LinearLayout(this);
        orderHeader.setGravity(Gravity.CENTER_VERTICAL);
        orderHeader.addView(eyebrow(this, "Collections", MUTED), new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(orderHeader, lp(-1, -2, dp(32)));
        orderRow = new LinearLayout(this);
        orderRow.setBackground(rect(SURFACE, LINE, this, 100));
        orderRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        root.addView(orderRow, lp(-1, -2, dp(12)));
        buildOrderRow();

        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        root.addView(grid, lp(-1, -2, dp(4)));

        // Android's Trash: many phone gallery apps don't show it, so Shuddhi does
        binRow = new LinearLayout(this);
        binRow.setGravity(Gravity.CENTER_VERTICAL);
        binRow.setPadding(dp(18), dp(16), dp(18), dp(16));
        binRow.setBackground(rect(SURFACE, LINE, this, 18));
        LinearLayout binText = new LinearLayout(this);
        binText.setOrientation(LinearLayout.VERTICAL);
        binText.addView(text(this, "Trash", 15, TEXT, MEDIUM));
        binInfo = text(this, "", 12, MUTED, SANS);
        binText.addView(binInfo, lp(-2, -2, dp(5)));
        binRow.addView(binText, new LinearLayout.LayoutParams(0, -2, 1));
        binRow.addView(text(this, "Restore · Empty  ›", 13, ACCENT, MEDIUM));
        pressFeedback(binRow);
        binRow.setOnClickListener(v -> startActivity(new Intent(this, TrashActivity.class)));
        binRow.setVisibility(View.GONE);
        root.addView(binRow, lp(-1, -2, dp(12)));

        TextView help = text(this, "Swipe left to mark for deletion, right to keep. Tap a photo to view it.\n"
                + "Nothing is removed until you tap Move to Trash. Trashed items can be restored for "
                + "30 days; empty the Trash to free the space straight away.", 12, MUTED, SANS);
        help.setLineSpacing(dp(3), 1f);
        root.addView(help, lp(-1, -2, dp(28)));

        TextView reset = text(this, "Show kept photos again", 12, ACCENT, MEDIUM);
        reset.setPadding(0, dp(16), 0, dp(8));
        reset.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setMessage("Photos you kept are hidden from now on. Show them all again?")
                .setPositiveButton("Show again", (d, w) -> { Repo.resetKept(); lastSig = ""; refresh(); })
                .setNegativeButton("Cancel", null).show());
        root.addView(reset);

        setContentView(scroll);
    }

    private void buildOrderRow() {
        orderRow.removeAllViews();
        String[] names = {"Newest", "Oldest", "Largest"};
        for (int i = 0; i < names.length; i++) {
            final int o = i;
            boolean sel = Repo.order == i;
            TextView t = text(this, names[i], 13, sel ? BG : MUTED, MEDIUM);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            if (sel) t.setBackground(rect(TEXT, 0, this, 100));
            t.setOnClickListener(v -> { Repo.setOrder(o); buildOrderRow(); });
            orderRow.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        lastSig = "";
        if (hasPermission()) {
            Repo.ensureStarted(this);
            refreshBin();
        } else if (!askedOnce) {
            askedOnce = true;
            askPermission();
        }
        h.post(tick);
    }

    @Override
    protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    private String[] perms() {
        return Build.VERSION.SDK_INT >= 33
                ? new String[]{Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO}
                : new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private boolean hasPermission() {
        for (String s : perms())
            if (checkSelfPermission(s) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }

    private void askPermission() {
        boolean canAsk = false;
        for (String s : perms()) if (shouldShowRequestPermissionRationale(s)) canAsk = true;
        if (!canAsk && getSharedPreferences("state", MODE_PRIVATE).getBoolean("denied", false)) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
            return;
        }
        requestPermissions(perms(), REQ_PERM);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] res) {
        if (code != REQ_PERM) return;
        if (hasPermission()) Repo.ensureStarted(this);
        else getSharedPreferences("state", MODE_PRIVATE).edit().putBoolean("denied", true).apply();
        refresh();
    }

    private void refresh() {
        boolean perm = hasPermission();
        int pv = perm ? View.GONE : View.VISIBLE;
        if (permBtn.getVisibility() != pv) permBtn.setVisibility(pv);
        if (!perm) {
            status.setText("To begin, allow access to your photos and videos. Choose “Allow all”.");
            progress.setVisibility(View.GONE);
            trashCard.setVisibility(View.GONE);
            grid.removeAllViews();
            return;
        }
        if (!Repo.loaded) {
            setText(status, "Reading your gallery…");
            progress.setIndeterminate(true);
            progress.setVisibility(View.VISIBLE);
            trashCard.setVisibility(View.GONE);
            return;
        }

        int photos = 0, videos = 0;
        Map<String, long[]> stats = new HashMap<>();
        for (Repo.Item it : Repo.items) {
            if (it.video) videos++; else photos++;
            String k = it.key();
            if (Repo.kept.contains(k) || Repo.pending.contains(k)) continue;
            add(stats, Repo.ALL, it.size);
            add(stats, it.cat == null ? Repo.UNSORTED : it.cat, it.size);
        }

        if (Repo.scanning) {
            int pct = Repo.scanTotal == 0 ? 0 : Repo.scanDone * 100 / Repo.scanTotal;
            setText(status, "Sorting on this phone · " + pct + "%  (" + Repo.scanDone + " of " + Repo.scanTotal
                    + ")\nYou can start swiping meanwhile.");
            progress.setIndeterminate(false);
            if (progress.getMax() != Math.max(1, Repo.scanTotal)) progress.setMax(Math.max(1, Repo.scanTotal));
            if (progress.getProgress() != Repo.scanDone) progress.setProgress(Repo.scanDone);
            progress.setVisibility(View.VISIBLE);
        } else {
            setText(status, String.format("%,d photo%s · %,d video%s", photos, photos == 1 ? "" : "s", videos, videos == 1 ? "" : "s"));
            progress.setVisibility(View.GONE);
        }

        int n = Repo.pending.size();
        int tv = n > 0 ? View.VISIBLE : View.GONE;
        if (trashCard.getVisibility() != tv) trashCard.setVisibility(tv);
        setText(trashSize, Repo.fmtBytes(Repo.pendingBytes()));
        setText(trashTitle, n + (n == 1 ? " item marked" : " items marked") + " for deletion");

        StringBuilder sig = new StringBuilder("s").append(Repo.scanning).append(Repo.items.size()).append(";");
        for (Map.Entry<String, long[]> e : stats.entrySet()) sig.append(e.getKey()).append(e.getValue()[0]).append(',');
        if (sig.toString().equals(lastSig) && grid.getChildCount() > 0) return;
        lastSig = sig.toString();

        grid.removeAllViews();
        grid.addView(tile(Repo.ALL, stats, true), lp(-1, -2, dp(12)));
        LinearLayout row = null;
        int col = 0;
        String[] cats = Repo.scanning ? append(Repo.CATS, Repo.UNSORTED) : Repo.CATS;
        for (String c : cats) {
            long[] v = stats.get(c);
            if (v == null || v[0] == 0) continue;
            if (col == 0) {
                row = new LinearLayout(this);
                grid.addView(row, lp(-1, -2, dp(12)));
            }
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1);
            if (col == 0) l.rightMargin = dp(6); else l.leftMargin = dp(6);
            row.addView(tile(c, stats, false), l);
            col = 1 - col;
        }
        if (col == 1) { // keep the last tile half-width
            row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        }
    }

    /** Avoids needless redraws: only touch the view when the text really changes. */
    private static void setText(TextView v, CharSequence s) {
        if (!s.toString().contentEquals(v.getText())) v.setText(s);
    }

    private static String[] append(String[] a, String s) {
        String[] r = java.util.Arrays.copyOf(a, a.length + 1);
        r[a.length] = s;
        return r;
    }

    private static void add(Map<String, long[]> m, String k, long size) {
        long[] v = m.get(k);
        if (v == null) m.put(k, v = new long[2]);
        v[0]++;
        v[1] += size;
    }

    private View tile(String cat, Map<String, long[]> stats, boolean wide) {
        long[] v = stats.get(cat);
        long count = v == null ? 0 : v[0], bytes = v == null ? 0 : v[1];
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setPadding(dp(18), dp(18), dp(18), dp(18));
        t.setBackground(rect(SURFACE, LINE, this, 18));

        String label = Repo.ALL.equals(cat) ? "Everything" : cat;
        t.addView(text(this, label, 14, MUTED, MEDIUM));
        TextView num = text(this, String.format("%,d", count), wide ? 34 : 28, TEXT, SERIF);
        t.addView(num, lp(-1, -2, dp(wide ? 14 : 12)));
        t.addView(text(this, Repo.fmtBytes(bytes), 12, wide ? ACCENT : MUTED, SANS), lp(-1, -2, dp(6)));

        pressFeedback(t);
        t.setOnClickListener(x -> {
            if (count > 0) startActivity(new Intent(this, SwipeActivity.class).putExtra("cat", cat));
        });
        return t;
    }

    /** Counts the system Trash in the background and shows the Trash row if it has anything. */
    private void refreshBin() {
        new Thread(() -> {
            long[] st = Repo.trashStats(this);
            h.post(() -> {
                if (st[0] == 0) { binRow.setVisibility(View.GONE); return; }
                binInfo.setText(st[0] + (st[0] == 1 ? " item · " : " items · ") + Repo.fmtBytes(st[1]) + " still on the phone");
                binRow.setVisibility(View.VISIBLE);
            });
        }).start();
    }

    private void confirmTrash() {
        int n = Repo.pending.size();
        new AlertDialog.Builder(this)
                .setTitle("Move " + n + (n == 1 ? " item" : " items") + " to Trash?")
                .setMessage("Android will ask you to confirm once. For 30 days you can restore "
                        + "them, or empty the Trash to free the space now, from Shuddhi's Trash.")
                .setPositiveButton("Continue", (d, w) -> Repo.requestTrash(this, REQ_TRASH))
                .setNegativeButton("Cancel", null).show();
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        if (code == REQ_TRASH && result == RESULT_OK) {
            Repo.trashDone();
            lastSig = "";
            refresh();
            refreshBin();
        }
    }
}
