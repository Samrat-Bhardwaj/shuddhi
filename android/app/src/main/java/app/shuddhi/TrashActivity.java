package app.shuddhi;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static app.shuddhi.Ui.*;

/**
 * Android's own Trash (MediaStore "trashed" items). Gallery apps from many phone makers
 * don't show it, so Shuddhi does: restore items, or delete them for good to free space.
 */
public class TrashActivity extends Activity {

    private static final int REQ_RESTORE = 11, REQ_DELETE = 12;
    private static final int BATCH = 400; // keep each system request small enough to send

    private final List<Repo.Item> all = new ArrayList<>();
    private final List<Repo.Item> shown = new ArrayList<>();
    private final Set<String> selected = new HashSet<>();
    private int filter; // 0 all, 1 photos, 2 videos

    // a multi-part request (more than BATCH items) continues after each confirmation
    private final List<Uri> queue = new ArrayList<>();
    private final List<Repo.Item> inFlight = new ArrayList<>();
    private int queueReq, part, parts;

    private TextView subtitle, selectAll, empty;
    private LinearLayout filterRow, actions;
    private GridView grid;
    private final Adapter adapter = new Adapter();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final Set<String> loading = new HashSet<>(), failed = new HashSet<>();
    private int cell;

    private int dp(float v) { return Ui.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));

        // header: back · title · select all
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text(this, "←", 18, TEXT, SANS);
        back.setGravity(Gravity.CENTER);
        back.setBackground(rect(SURFACE, LINE, this, 100));
        back.setOnClickListener(v -> finish());
        head.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        titles.addView(text(this, "Trash", 24, TEXT, SERIF));
        subtitle = text(this, "Loading…", 12, MUTED, SANS);
        titles.addView(subtitle, lp(-2, -2, dp(4)));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        selectAll = text(this, "Select all", 13, ACCENT, MEDIUM);
        selectAll.setPadding(dp(10), dp(10), 0, dp(10));
        selectAll.setOnClickListener(v -> toggleAll());
        head.addView(selectAll);
        root.addView(head);

        TextView note = text(this, "Android erases items here 30 days after they were trashed. "
                + "Until then they still use storage.", 12, MUTED, SANS);
        note.setLineSpacing(dp(2), 1f);
        root.addView(note, lp(-1, -2, dp(16)));

        filterRow = new LinearLayout(this);
        filterRow.setBackground(rect(SURFACE, LINE, this, 100));
        filterRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        root.addView(filterRow, lp(-1, -2, dp(16)));

        FrameLayout body = new FrameLayout(this);
        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(4));
        grid.setVerticalSpacing(dp(4));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(0));
        grid.setVerticalScrollBarEnabled(false);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            String k = shown.get(pos).key();
            if (!selected.remove(k)) selected.add(k);
            adapter.notifyDataSetChanged();
            updateActions();
        });
        body.addView(grid);
        empty = text(this, "", 15, MUTED, SANS);
        empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(dp(3), 1f);
        body.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1) {{ topMargin = dp(14); }});

        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        root.addView(actions, lp(-1, -2, dp(14)));

        setContentView(root);
        cell = (getResources().getDisplayMetrics().widthPixels - dp(40) - dp(8)) / 3;
        buildFilter();
        load();
    }

    @Override
    protected void onDestroy() { super.onDestroy(); loader.shutdownNow(); }

    private void load() {
        new Thread(() -> {
            List<Repo.Item> list = Repo.queryTrash(this);
            main.post(() -> {
                all.clear();
                all.addAll(list);
                Set<String> exist = new HashSet<>();
                for (Repo.Item it : all) exist.add(it.key());
                selected.retainAll(exist);
                apply();
            });
        }).start();
    }

    private void buildFilter() {
        filterRow.removeAllViews();
        String[] names = {"All", "Photos", "Videos"};
        for (int i = 0; i < names.length; i++) {
            final int f = i;
            boolean sel = filter == i;
            TextView t = text(this, names[i], 13, sel ? BG : MUTED, MEDIUM);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(9), 0, dp(9));
            if (sel) t.setBackground(rect(TEXT, 0, this, 100));
            t.setOnClickListener(v -> { filter = f; buildFilter(); apply(); });
            filterRow.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    private void apply() {
        shown.clear();
        for (Repo.Item it : all)
            if (filter == 0 || (filter == 2) == it.video) shown.add(it);
        adapter.notifyDataSetChanged();

        long bytes = 0, soonest = Long.MAX_VALUE;
        for (Repo.Item it : all) { bytes += it.size; if (it.expires > 0) soonest = Math.min(soonest, it.expires); }
        if (all.isEmpty()) {
            subtitle.setText("Empty");
        } else {
            String s = all.size() + (all.size() == 1 ? " item · " : " items · ") + Repo.fmtBytes(bytes);
            if (soonest != Long.MAX_VALUE) {
                long days = Math.max(0, (soonest - System.currentTimeMillis()) / 86_400_000L);
                s += " · next erased in " + (days == 0 ? "under a day" : days + (days == 1 ? " day" : " days"));
            }
            subtitle.setText(s);
        }
        empty.setText(all.isEmpty() ? "Nothing in the Trash." : shown.isEmpty()
                ? (filter == 2 ? "No videos in the Trash." : "No photos in the Trash.") : "");
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        selectAll.setVisibility(shown.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        updateActions();
    }

    private void toggleAll() {
        boolean allSel = true;
        for (Repo.Item it : shown) if (!selected.contains(it.key())) { allSel = false; break; }
        for (Repo.Item it : shown) if (allSel) selected.remove(it.key()); else selected.add(it.key());
        adapter.notifyDataSetChanged();
        updateActions();
    }

    private List<Repo.Item> selectedItems() {
        List<Repo.Item> out = new ArrayList<>();
        for (Repo.Item it : all) if (selected.contains(it.key())) out.add(it);
        return out;
    }

    private void updateActions() {
        boolean allSel = !shown.isEmpty();
        for (Repo.Item it : shown) if (!selected.contains(it.key())) { allSel = false; break; }
        selectAll.setText(allSel ? "Clear" : "Select all");

        actions.removeAllViews();
        if (all.isEmpty()) return;
        List<Repo.Item> sel = selectedItems();
        if (sel.isEmpty()) {
            long bytes = 0;
            for (Repo.Item it : all) bytes += it.size;
            TextView emptyAll = pill(this, "Empty Trash  ·  free " + Repo.fmtBytes(bytes), DELETE, true);
            emptyAll.setOnClickListener(v -> confirmDelete(new ArrayList<>(all), true));
            actions.addView(emptyAll);
            TextView hint = text(this, "Tap items to restore or delete only those.", 12, MUTED, SANS);
            hint.setGravity(Gravity.CENTER);
            actions.addView(hint, lp(-1, -2, dp(10)));
        } else {
            long bytes = 0;
            for (Repo.Item it : sel) bytes += it.size;
            LinearLayout row = new LinearLayout(this);
            TextView restore = pill(this, "Restore " + sel.size(), TEXT, false);
            restore.setOnClickListener(v -> start(REQ_RESTORE, sel));
            LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, -2, 1);
            l1.rightMargin = dp(6);
            row.addView(restore, l1);
            TextView del = pill(this, "Delete " + sel.size() + " forever", DELETE, true);
            del.setOnClickListener(v -> confirmDelete(sel, false));
            LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, -2, 1);
            l2.leftMargin = dp(6);
            row.addView(del, l2);
            actions.addView(row);
            TextView info = text(this, sel.size() + " selected · " + Repo.fmtBytes(bytes), 12, MUTED, SANS);
            info.setGravity(Gravity.CENTER);
            actions.addView(info, lp(-1, -2, dp(10)));
        }
    }

    private void confirmDelete(List<Repo.Item> list, boolean everything) {
        int n = list.size();
        long bytes = 0;
        for (Repo.Item it : list) bytes += it.size;
        String what = everything ? "Empty the Trash?" : "Delete " + n + (n == 1 ? " item" : " items") + " forever?";
        new AlertDialog.Builder(this)
                .setTitle(what)
                .setMessage(n + (n == 1 ? " item" : " items") + " (" + Repo.fmtBytes(bytes) + ") will be erased "
                        + "from this phone and can't be recovered. Android will ask you to confirm.")
                .setPositiveButton("Continue", (d, w) -> start(REQ_DELETE, list))
                .setNegativeButton("Cancel", null).show();
    }

    private void start(int req, List<Repo.Item> list) {
        queue.clear();
        inFlight.clear();
        inFlight.addAll(list);
        for (Repo.Item it : list) queue.add(it.uri);
        queueReq = req;
        parts = (queue.size() + BATCH - 1) / BATCH;
        part = 0;
        next();
    }

    /** Sends the next part of the queue to Android's confirmation dialog. */
    private void next() {
        if (queue.isEmpty()) { finishRequest(); return; }
        List<Uri> chunk = new ArrayList<>(queue.subList(0, Math.min(BATCH, queue.size())));
        part++;
        if (parts > 1) Toast.makeText(this, "Part " + part + " of " + parts, Toast.LENGTH_SHORT).show();
        try {
            PendingIntent pi = queueReq == REQ_RESTORE
                    ? MediaStore.createTrashRequest(getContentResolver(), chunk, false)
                    : MediaStore.createDeleteRequest(getContentResolver(), chunk);
            startIntentSenderForResult(pi.getIntentSender(), queueReq, null, 0, 0, 0);
        } catch (Exception e) {
            Toast.makeText(this, "Android couldn't open the confirmation. Try fewer items.", Toast.LENGTH_LONG).show();
            queue.clear();
            load();
        }
    }

    @Override
    protected void onActivityResult(int code, int result, android.content.Intent data) {
        if (code != REQ_RESTORE && code != REQ_DELETE) return;
        if (result == RESULT_OK) {
            queue.subList(0, Math.min(BATCH, queue.size())).clear();
            next();
        } else {
            // cancelled: stop here, show what really changed
            queue.clear();
            load();
        }
    }

    private void finishRequest() {
        int n = inFlight.size();
        if (queueReq == REQ_RESTORE) {
            Repo.restored(this, inFlight);
            Toast.makeText(this, n + (n == 1 ? " item restored to your gallery" : " items restored to your gallery"),
                    Toast.LENGTH_LONG).show();
        } else {
            long bytes = 0;
            for (Repo.Item it : inFlight) bytes += it.size;
            Toast.makeText(this, "Deleted · " + Repo.fmtBytes(bytes) + " freed", Toast.LENGTH_LONG).show();
        }
        for (Repo.Item it : inFlight) selected.remove(it.key());
        inFlight.clear();
        load();
    }

    // ---------- grid ----------

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int p) { return shown.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Holder hd;
            if (convert == null) {
                FrameLayout f = new FrameLayout(TrashActivity.this);
                f.setLayoutParams(new GridView.LayoutParams(-1, cell));
                f.setBackground(rect(SURFACE, 0, TrashActivity.this, 10));
                f.setClipToOutline(true);
                hd = new Holder();
                hd.img = new ImageView(TrashActivity.this);
                hd.img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                f.addView(hd.img, new FrameLayout.LayoutParams(-1, -1));
                hd.placeholder = text(TrashActivity.this, "No preview", 11, MUTED, SANS);
                hd.placeholder.setGravity(Gravity.CENTER);
                f.addView(hd.placeholder, new FrameLayout.LayoutParams(-1, -1));
                hd.badge = text(TrashActivity.this, "", 11, TEXT, MEDIUM);
                hd.badge.setPadding(dp(6), dp(3), dp(7), dp(3));
                hd.badge.setBackground(rect(0xAA000000, 0, TrashActivity.this, 100));
                FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
                bl.setMargins(dp(6), 0, 0, dp(6));
                f.addView(hd.badge, bl);
                hd.frame = new View(TrashActivity.this);
                f.addView(hd.frame, new FrameLayout.LayoutParams(-1, -1));
                hd.check = text(TrashActivity.this, "", 13, BG, MEDIUM);
                hd.check.setGravity(Gravity.CENTER);
                FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END);
                cl.setMargins(0, dp(6), dp(6), 0);
                f.addView(hd.check, cl);
                f.setTag(hd);
                convert = f;
            } else hd = (Holder) convert.getTag();

            Repo.Item it = shown.get(pos);
            String k = it.key();
            hd.key = k;
            Bitmap bm = cache.get(k);
            hd.img.setImageBitmap(bm);
            hd.placeholder.setVisibility(bm == null && failed.contains(k) ? View.VISIBLE : View.GONE);
            if (bm == null && !failed.contains(k)) fetch(it);

            if (it.video) {
                long s = it.duration / 1000;
                hd.badge.setText("▶ " + (s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                        : String.format("%d:%02d", s / 60, s % 60)));
            } else {
                hd.badge.setText(new java.text.SimpleDateFormat("d MMM yy", java.util.Locale.getDefault())
                        .format(new java.util.Date(it.date)));
            }

            boolean sel = selected.contains(k);
            GradientDrawable ring = new GradientDrawable();
            ring.setCornerRadius(dp(10));
            ring.setColor(sel ? 0x55000000 : 0);
            if (sel) ring.setStroke(dp(3), ACCENT);
            hd.frame.setBackground(ring);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            if (sel) dot.setColor(ACCENT); else { dot.setColor(0x55000000); dot.setStroke(dp(1.5f), 0xDDFFFFFF); }
            hd.check.setBackground(dot);
            hd.check.setText(sel ? "✓" : "");
            return convert;
        }
    }

    private static final class Holder {
        ImageView img;
        TextView placeholder, badge, check;
        View frame;
        String key;
    }

    private void fetch(Repo.Item it) {
        String k = it.key();
        if (!loading.add(k)) return;
        loader.execute(() -> {
            Bitmap b = Repo.loadBitmap(this, it, cell, cell);
            main.post(() -> {
                loading.remove(k);
                if (b == null) failed.add(k); else cache.put(k, b);
                for (int i = 0; i < grid.getChildCount(); i++) {
                    Holder hd = (Holder) grid.getChildAt(i).getTag();
                    if (hd != null && k.equals(hd.key)) {
                        hd.img.setImageBitmap(b);
                        hd.placeholder.setVisibility(b == null ? View.VISIBLE : View.GONE);
                    }
                }
            });
        });
    }
}
