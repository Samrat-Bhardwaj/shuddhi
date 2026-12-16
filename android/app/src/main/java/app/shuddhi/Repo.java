package app.shuddhi;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Size;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Everything stays on the phone: gallery list, categories, kept / marked state. */
public final class Repo {

    public static final class Item {
        long id;
        boolean video;
        long size;
        long date;
        long duration;
        long expires; // trashed items only: when Android erases it (ms)
        String folder = "";
        Uri uri;
        volatile String cat; // null = not sorted yet

        String key() { return (video ? "v" : "i") + id; }
    }

    public static final String ALL = "All photos & videos";
    public static final String UNSORTED = "Not sorted yet";
    public static final String[] CATS = {
            "People", "Food", "Nature", "Animals", "Screenshots", "WhatsApp", "Other", "Videos"
    };

    public static final int ORDER_NEWEST = 0, ORDER_OLDEST = 1, ORDER_BIGGEST = 2;
    public static final String[] ORDER_NAMES = {"Newest first", "Oldest first", "Biggest first"};
    public static int order = ORDER_NEWEST;

    static volatile List<Item> items = new ArrayList<>();
    static final Set<String> kept = new HashSet<>();
    static final Set<String> pending = new HashSet<>(); // marked for deletion
    static volatile boolean loaded, scanning, started;
    static volatile int scanDone, scanTotal;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static SharedPreferences prefs;

    /** Read gallery, then sort new photos into categories in the background. Safe to call often. */
    public static synchronized void ensureStarted(Context ctx) {
        if (started) return;
        started = true;
        final Context app = ctx.getApplicationContext();
        prefs = app.getSharedPreferences("state", Context.MODE_PRIVATE);
        kept.addAll(prefs.getStringSet("kept", Collections.emptySet()));
        pending.addAll(prefs.getStringSet("pending", Collections.emptySet()));
        order = prefs.getInt("order", ORDER_NEWEST);
        EXEC.execute(() -> {
            List<Item> list = query(app);
            Map<String, String> cache = readCache(app);
            for (Item it : list) {
                String c = pathCategory(it);
                it.cat = c != null ? c : cache.get(it.key());
            }
            MAIN.post(() -> {
                items = list;
                Set<String> exist = new HashSet<>();
                for (Item it : list) exist.add(it.key());
                pending.retainAll(exist); // forget items deleted outside the app
                kept.retainAll(exist);
                save();
                loaded = true;
            });
            classifyAll(app, list);
        });
    }

    private static String pathCategory(Item it) {
        if (it.video) return "Videos";
        String p = it.folder.toLowerCase();
        if (p.contains("screenshot") || p.contains("screen record")) return "Screenshots";
        if (p.contains("whatsapp")) return "WhatsApp";
        return null;
    }

    private static List<Item> query(Context ctx) {
        List<Item> out = new ArrayList<>();
        ContentResolver cr = ctx.getContentResolver();
        readTable(cr, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out);
        readTable(cr, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out);
        return out;
    }

    private static void readTable(ContentResolver cr, Uri table, boolean video, List<Item> out) {
        String[] proj = video
                ? new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DURATION}
                : new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.RELATIVE_PATH};
        try (Cursor c = cr.query(table, proj, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                Item it = new Item();
                it.id = c.getLong(0);
                it.video = video;
                it.size = c.getLong(1);
                long taken = c.getLong(2);
                it.date = taken > 0 ? taken : c.getLong(3) * 1000L;
                String rp = c.getString(4);
                it.folder = rp == null ? "" : rp;
                if (video) it.duration = c.getLong(5);
                it.uri = ContentUris.withAppendedId(table, it.id);
                out.add(it);
            }
        } catch (Exception ignored) {
        }
    }

    // ---------- Android's Trash ----------

    /** Everything in Android's system Trash (photos and videos), most recently trashed first. */
    static List<Item> queryTrash(Context ctx) {
        List<Item> out = new ArrayList<>();
        ContentResolver cr = ctx.getContentResolver();
        readTrash(cr, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out);
        readTrash(cr, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out);
        out.sort((a, b) -> Long.compare(b.expires, a.expires));
        return out;
    }

    private static void readTrash(ContentResolver cr, Uri table, boolean video, List<Item> out) {
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DATE_EXPIRES,
                video ? MediaStore.MediaColumns.DURATION : MediaStore.MediaColumns.SIZE};
        android.os.Bundle q = new android.os.Bundle();
        q.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY);
        try (Cursor c = cr.query(table, proj, q, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                Item it = new Item();
                it.id = c.getLong(0);
                it.video = video;
                it.size = c.getLong(1);
                long taken = c.getLong(2);
                it.date = taken > 0 ? taken : c.getLong(3) * 1000L;
                String rp = c.getString(4);
                it.folder = rp == null ? "" : rp;
                it.expires = c.getLong(5) * 1000L;
                if (video) it.duration = c.getLong(6);
                it.uri = ContentUris.withAppendedId(table, it.id);
                out.add(it);
            }
        } catch (Exception e) {
            android.util.Log.w("Shuddhi", "trash query failed", e);
        }
    }

    /** {count, bytes} of the system Trash. Call off the UI thread. */
    static long[] trashStats(Context ctx) {
        long n = 0, b = 0;
        for (Item it : queryTrash(ctx)) { n++; b += it.size; }
        return new long[]{n, b};
    }

    /** Items restored from the Trash come back to the gallery, marked as kept (you chose them). */
    static void restored(Context ctx, List<Item> back) {
        if (!loaded) return; // the next full read will pick them up
        Map<String, String> cache = readCache(ctx);
        List<Item> list = new ArrayList<>(items);
        Set<String> have = new HashSet<>();
        for (Item it : list) have.add(it.key());
        for (Item it : back) {
            if (!have.add(it.key())) continue;
            it.expires = 0;
            String c = pathCategory(it);
            if (c == null) c = cache.get(it.key());
            it.cat = c != null ? c : "Other";
            list.add(it);
            kept.add(it.key());
        }
        items = list;
        save();
    }

    // ---------- image loading (with fallbacks) ----------

    /**
     * Returns a bitmap roughly target x target or larger, or null.
     * 1) Android's thumbnail service, 2) decode the file ourselves (downsampled),
     * 3) for videos, grab a frame.
     */
    static Bitmap loadBitmap(Context ctx, Item it, int targetW, int targetH) {
        ContentResolver cr = ctx.getContentResolver();
        try {
            return cr.loadThumbnail(it.uri, new Size(targetW, targetH), null);
        } catch (Throwable ignored) {
        }
        if (it.video) {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(ctx, it.uri);
                return r.getScaledFrameAtTime(1_000_000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        targetW, targetH);
            } catch (Throwable t) {
                return null;
            } finally {
                try { r.release(); } catch (Throwable ignored) { }
            }
        }
        try {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = cr.openInputStream(it.uri)) {
                android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = 1;
            while (o.outWidth / (sample * 2) >= targetW && o.outHeight / (sample * 2) >= targetH) sample *= 2;
            o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap b;
            try (java.io.InputStream in = cr.openInputStream(it.uri)) {
                b = android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
            return b == null ? null : rotateByExif(cr, it, b);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap rotateByExif(ContentResolver cr, Item it, Bitmap b) {
        try (java.io.InputStream in = cr.openInputStream(it.uri)) {
            int o = new android.media.ExifInterface(in).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL);
            int deg = o == android.media.ExifInterface.ORIENTATION_ROTATE_90 ? 90
                    : o == android.media.ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : o == android.media.ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            if (deg == 0) return b;
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(deg);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (r != b) b.recycle();
            return r;
        } catch (Throwable t) {
            return b;
        }
    }

    // ---------- on-device categorisation ----------

    private static File cacheFile(Context ctx) { return new File(ctx.getFilesDir(), "categories.tsv"); }

    private static Map<String, String> readCache(Context ctx) {
        Map<String, String> m = new HashMap<>();
        File f = cacheFile(ctx);
        if (!f.exists()) return m;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = r.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t > 0) m.put(line.substring(0, t), line.substring(t + 1));
            }
        } catch (Exception ignored) {
        }
        return m;
    }

    private static void classifyAll(Context ctx, List<Item> list) {
        List<Item> todo = new ArrayList<>();
        for (Item it : list) if (it.cat == null) todo.add(it);
        if (todo.isEmpty()) return;
        // newest first, so the photos you see first get sorted first
        todo.sort((a, b) -> Long.compare(b.date, a.date));
        scanTotal = todo.size();
        scanDone = 0;
        scanning = true;
        Classifier cl = new Classifier();
        try (FileWriter w = new FileWriter(cacheFile(ctx), true)) {
            int n = 0;
            for (Item it : todo) {
                String cat = "Other";
                try {
                    Bitmap b = loadBitmap(ctx, it, 320, 320);
                    if (b != null) {
                        cat = cl.classify(b);
                        b.recycle();
                    }
                } catch (Throwable t) {
                    android.util.Log.w("Shuddhi", "classify failed for " + it.uri, t);
                }
                it.cat = cat;
                w.write(it.key() + "\t" + cat + "\n");
                if (++n % 25 == 0) w.flush();
                scanDone = n;
            }
        } catch (Exception ignored) {
        } finally {
            cl.close();
            for (Item it : todo) if (it.cat == null) it.cat = "Other";
            scanning = false;
        }
    }

    // ---------- decks & decisions (UI thread) ----------

    static boolean inCategory(Item it, String cat) {
        if (ALL.equals(cat)) return true;
        if (UNSORTED.equals(cat)) return it.cat == null;
        return cat.equals(it.cat);
    }

    static List<Item> deck(String cat) {
        List<Item> out = new ArrayList<>();
        for (Item it : items) {
            String k = it.key();
            if (!kept.contains(k) && !pending.contains(k) && inCategory(it, cat)) out.add(it);
        }
        Comparator<Item> cmp;
        if (order == ORDER_BIGGEST) cmp = (a, b) -> Long.compare(b.size, a.size);
        else if (order == ORDER_OLDEST) cmp = (a, b) -> Long.compare(a.date, b.date);
        else cmp = (a, b) -> Long.compare(b.date, a.date);
        out.sort(cmp);
        return out;
    }

    static void keep(Item it) { kept.add(it.key()); save(); }
    static void markDelete(Item it) { pending.add(it.key()); save(); }
    static void unmark(Item it) { kept.remove(it.key()); pending.remove(it.key()); save(); }
    static void resetKept() { kept.clear(); save(); }

    static void setOrder(int o) { order = o; if (prefs != null) prefs.edit().putInt("order", o).apply(); }

    static long pendingBytes() {
        long s = 0;
        for (Item it : items) if (pending.contains(it.key())) s += it.size;
        return s;
    }

    static void save() {
        if (prefs == null) return;
        prefs.edit()
                .putStringSet("kept", new HashSet<>(kept))
                .putStringSet("pending", new HashSet<>(pending))
                .apply();
    }

    /** Shows Android's own "Move N items to Trash?" dialog. Returns false if nothing to do. */
    static boolean requestTrash(Activity a, int requestCode) {
        List<Uri> uris = new ArrayList<>();
        for (Item it : items) if (pending.contains(it.key())) uris.add(it.uri);
        if (uris.isEmpty()) return false;
        try {
            PendingIntent pi = MediaStore.createTrashRequest(a.getContentResolver(), uris, true);
            a.startIntentSenderForResult(pi.getIntentSender(), requestCode, null, 0, 0, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Call after the system dialog returned RESULT_OK. */
    static void trashDone() {
        List<Item> left = new ArrayList<>();
        for (Item it : items) if (!pending.contains(it.key())) left.add(it);
        items = left;
        pending.clear();
        save();
    }

    static String fmtBytes(long b) {
        if (b >= 1L << 30) return String.format("%.1f GB", b / (double) (1L << 30));
        if (b >= 1L << 20) return String.format("%.0f MB", b / (double) (1L << 20));
        return String.format("%.0f KB", b / 1024.0);
    }
}
