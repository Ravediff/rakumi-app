package dev.rakumi.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Image loading: memory cache, disk cache (cacheDir/img, trimmed to 150 MB), decoding at the size shown.
 * Manga pages are cut into slices no taller than 2048 px, so very long strips stay sharp and never hit
 * the GPU's texture size limit.
 */
public final class Images {
    private Images() {}

    static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    static File dir;
    static LruCache<String, Bitmap> mem;

    public static void init(Context c) {
        if (mem != null) return;
        dir = new File(c.getCacheDir(), "img");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        int max = (int) Math.min(Runtime.getRuntime().maxMemory() / 6, 96L * 1024 * 1024);
        mem = new LruCache<String, Bitmap>(max) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getAllocationByteCount(); }
        };
        POOL.execute(Images::trimDisk);
    }

    static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes());
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) { return String.valueOf(s.hashCode()); }
    }

    /** The image's bytes from disk, or downloaded and saved. */
    static File file(String url) throws Exception {
        File f = new File(dir, hash(url));
        if (f.length() > 0) { f.setLastModified(System.currentTimeMillis()); return f; }
        byte[] b = Net.bytes(url);
        File tmp = new File(dir, f.getName() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(b); }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
        return f;
    }

    static void trimDisk() {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        long total = 0;
        for (File f : fs) total += f.length();
        long limit = 150L * 1024 * 1024;
        if (total <= limit) return;
        List<File> list = new ArrayList<>();
        Collections.addAll(list, fs);
        Collections.sort(list, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : list) { if (total <= limit * 0.8) break; total -= f.length(); f.delete(); }
    }

    static int sample(int w, int want) {
        int s = 1;
        while (w / (s * 2) >= want) s *= 2;
        return s;
    }

    /** Loads a cover/banner into an ImageView at about `width` pixels wide. */
    public static void load(ImageView v, String url, int width) {
        v.setTag(url);
        if (url == null || url.isEmpty()) { v.setImageDrawable(null); return; }
        String k = url + "@" + width;
        Bitmap hit = mem.get(k);
        if (hit != null) { v.setImageBitmap(hit); return; }
        v.setImageDrawable(null);
        POOL.execute(() -> {
            try {
                if (!url.equals(v.getTag())) return;     // the view was reused for another image
                File f = file(url);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                o.inJustDecodeBounds = false;
                o.inSampleSize = sample(o.outWidth, width);
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
                if (b == null) return;
                mem.put(k, b);
                Net.MAIN.post(() -> { if (url.equals(v.getTag())) v.setImageBitmap(b); });
            } catch (Exception ignored) {}
        });
    }

    public interface Slices { void done(List<Bitmap> parts); }

    /** A manga page decoded for a `width`-pixel screen, as vertical slices. */
    public static void page(String url, int width, Slices cb, Net.Fail err) {
        String k = url + "#page@" + width;
        POOL.execute(() -> {
            try {
                List<Bitmap> out = new ArrayList<>();
                Bitmap first = mem.get(k + "#0");
                if (first != null) {
                    for (int i = 0; ; i++) { Bitmap b = mem.get(k + "#" + i); if (b == null) break; out.add(b); }
                    Net.MAIN.post(() -> cb.done(out));
                    return;
                }
                File f = file(url);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                int w = o.outWidth, h = o.outHeight;
                if (w <= 0 || h <= 0) throw new Exception("not an image");
                int s = sample(w, width);
                BitmapFactory.Options d = new BitmapFactory.Options();
                d.inSampleSize = s;
                int sliceSrc = 2048 * s;      // source pixels per slice, so each decoded slice is ≤ 2048 px tall
                if (h <= sliceSrc) {
                    Bitmap b = BitmapFactory.decodeFile(f.getPath(), d);
                    if (b == null) throw new Exception("decode");
                    out.add(b);
                } else {
                    BitmapRegionDecoder rd = BitmapRegionDecoder.newInstance(f.getPath(), false);
                    try {
                        for (int y = 0; y < h; y += sliceSrc) {
                            Bitmap b = rd.decodeRegion(new Rect(0, y, w, Math.min(h, y + sliceSrc)), d);
                            if (b != null) out.add(b);
                        }
                    } finally { rd.recycle(); }
                }
                for (int i = 0; i < out.size(); i++) mem.put(k + "#" + i, out.get(i));
                Net.MAIN.post(() -> cb.done(out));
            } catch (Exception e) {
                if (err != null) Net.MAIN.post(() -> err.err(e));
            }
        });
    }

    /** Downloads the next pages ahead of time (to disk only). */
    public static void prefetch(String url) { POOL.execute(() -> { try { file(url); } catch (Exception ignored) {} }); }
}
