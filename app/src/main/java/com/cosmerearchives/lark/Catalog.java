package com.cosmerearchives.lark;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.util.LruCache;
import android.widget.ImageView;
import java.text.Collator;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Catalog {
    static final class App {
        final ComponentName component;
        final String id, name, search, section;
        App(ComponentName c, String title) {
            component = c;
            id = c.flattenToString();
            name = title.isEmpty() ? c.getPackageName() : title;
            search = name.toLowerCase(Locale.getDefault());
            int first = name.codePointAt(0);
            section = Character.isLetter(first) ? new String(Character.toChars(Character.toUpperCase(first))) : "#";
        }
    }

    private final Context context;
    private final PackageManager pm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService scan = Executors.newSingleThreadExecutor();
    private final ExecutorService loader = Executors.newFixedThreadPool(2);
    private final Set<String> loading = new HashSet<>();
    private final Map<ImageView,App> pending = new WeakHashMap<>();
    private final LruCache<String,Bitmap> icons = new LruCache<String,Bitmap>(6*1024*1024) {
        @Override protected int sizeOf(String id, Bitmap icon) { return icon.getAllocationByteCount(); }
    };
    private final int size;
    private int generation;
    private boolean closed;
    private final Consumer<List<App>> callback;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            main.removeCallbacks(refresh);
            main.postDelayed(refresh,250);
        }
    };
    private final Runnable refresh = this::reload;

    Catalog(Context c, int pixels, Consumer<List<App>> callback) {
        context = c.getApplicationContext();
        pm = context.getPackageManager();
        size = Math.min(192,pixels);
        this.callback = callback;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        context.registerReceiver(receiver,f);
        reload();
    }

    private void reload() {
        int ticket = ++generation;
        scan.execute(() -> {
            Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<App> found = new ArrayList<>();
            for (ResolveInfo result : pm.queryIntentActivities(launch,0)) {
                ActivityInfo a = result.activityInfo;
                if (!a.exported || context.getPackageName().equals(a.packageName)) continue;
                try {
                    found.add(new App(new ComponentName(a.packageName,a.name),result.loadLabel(pm).toString().trim()));
                } catch (RuntimeException ignored) { /* Package changed while scanning. */ }
            }
            Collator order = Collator.getInstance();
            found.sort((a,b) -> {
                int bySection = order.compare(a.section,b.section);
                return bySection != 0 ? bySection : order.compare(a.name,b.name);
            });
            main.post(() -> {
                if (closed || ticket != generation) return;
                icons.evictAll();
                pending.clear();
                callback.accept(found);
            });
        });
    }

    void bind(ImageView view, App app) {
        pending.remove(view);
        Bitmap icon = icons.get(app.id);
        view.setImageBitmap(icon);
        if (icon != null) return;
        pending.put(view,app);
        if (!loading.add(app.id)) return;
        loader.execute(() -> {
            Bitmap bitmap = Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
            try {
                Drawable d = pm.getActivityIcon(app.component);
                d.setBounds(0,0,size,size);
                d.draw(new Canvas(bitmap));
            } catch (PackageManager.NameNotFoundException | RuntimeException ignored) { }
            main.post(() -> {
                if (closed) return;
                loading.remove(app.id);
                icons.put(app.id,bitmap);
                pending.entrySet().removeIf(entry -> {
                    if (!entry.getValue().id.equals(app.id)) return false;
                    entry.getKey().setImageBitmap(bitmap);
                    return true;
                });
            });
        });
    }

    void trim() { icons.evictAll(); }

    void close() {
        closed = true;
        context.unregisterReceiver(receiver);
        main.removeCallbacks(refresh);
        scan.shutdownNow();
        loader.shutdownNow();
        pending.clear();
        trim();
    }
}
