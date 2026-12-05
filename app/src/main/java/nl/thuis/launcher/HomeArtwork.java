package nl.thuis.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.webkit.WebResourceResponse;
import android.widget.ImageView;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shares bounded, sampled bitmaps between visible native tiles. Only the existing local image
 * resolver can supply bytes.
 */
final class HomeArtwork implements AutoCloseable {
  interface Source {
    WebResourceResponse open(Uri uri);
  }

  private final Source source;
  private final Handler main = new Handler(Looper.getMainLooper());
  private final ExecutorService decode = Executors.newFixedThreadPool(2);
  private final Map<String, ArrayList<WeakReference<ImageView>>> waiting = new HashMap<>();
  private final LruCache<String, Bitmap> cache;
  private final ArrayDeque<String> pending = new ArrayDeque<>();
  private int running;
  private boolean closed;

  HomeArtwork(Source source, int bytes) {
    this.source = source;
    cache =
        new LruCache<String, Bitmap>(bytes) {
          @Override
          protected int sizeOf(String key, Bitmap value) {
            return value.getAllocationByteCount();
          }
        };
  }

  void show(ImageView target, String path, int width) {
    if (closed) return;
    if (path == null || path.isEmpty()) {
      clear(target);
      return;
    }
    Uri uri = Uri.parse(path.startsWith("art/") ? "https://thuis.local/" + path : path);
    if (!"https".equals(uri.getScheme()) || !"thuis.local".equals(uri.getHost())) {
      clear(target);
      return;
    }
    String key = width + "|" + uri;
    if (key.equals(target.getTag())) return;
    target.setTag(key);
    Bitmap hit = cache.get(key);
    target.setImageBitmap(hit);
    if (hit != null) return;
    ArrayList<WeakReference<ImageView>> listeners = waiting.get(key);
    if (listeners == null) {
      listeners = new ArrayList<>();
      waiting.put(key, listeners);
      pending.addLast(key);
    }
    listeners.add(new WeakReference<>(target));
    pump();
  }

  private void pump() {
    while (!closed && running < 2 && !pending.isEmpty()) {
      String key = pending.removeFirst();
      ArrayList<WeakReference<ImageView>> listeners = waiting.get(key);
      listeners.removeIf(
          ref -> {
            ImageView v = ref.get();
            return v == null || !key.equals(v.getTag());
          });
      if (listeners.isEmpty()) {
        waiting.remove(key);
        continue;
      }
      int split = key.indexOf('|');
      int width = Integer.parseInt(key.substring(0, split));
      Uri uri = Uri.parse(key.substring(split + 1));
      running++;
      decode.execute(
          () -> {
            Bitmap result = read(uri, width);
            main.post(
                () -> {
                  running--;
                  ArrayList<WeakReference<ImageView>> views = waiting.remove(key);
                  if (closed) return;
                  if (result != null) cache.put(key, result);
                  if (views != null)
                    for (WeakReference<ImageView> ref : views) {
                      ImageView v = ref.get();
                      if (v != null && key.equals(v.getTag())) v.setImageBitmap(result);
                    }
                  pump();
                });
          });
    }
  }

  private Bitmap read(Uri uri, int width) {
    try {
      WebResourceResponse response = source.open(uri);
      try (InputStream input = response.getData()) {
        if (response.getStatusCode() != 200 || input == null) return null;
        byte[] bytes = PhotoStore.read(input, 12 * 1024 * 1024);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return null;
        options.inSampleSize = 1;
        while (options.outWidth / (2 * options.inSampleSize) >= width
            || options.outHeight / options.inSampleSize > width * 3) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
      }
    } catch (Exception ignored) {
      return null;
    }
  }

  void clear(ImageView target) {
    target.setTag(null);
    target.setImageDrawable(null);
  }

  void trim() {
    cache.evictAll();
  }

  @Override
  public void close() {
    closed = true;
    waiting.clear();
    pending.clear();
    decode.shutdownNow();
    cache.evictAll();
  }
}
