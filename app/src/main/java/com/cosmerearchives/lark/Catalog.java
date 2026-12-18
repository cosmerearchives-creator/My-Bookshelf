package com.cosmerearchives.lark;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.os.*;
import android.util.LruCache;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import android.widget.ImageView;
import java.text.Collator;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Catalog {
    static final class App {
        final ComponentName component;
        final String id, name, search, section, revision;
        App(ComponentName c, String title) { this(c,title,""); }
        App(ComponentName c, String title, String revision) {
            this.revision=revision;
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
    private static final LruCache<String,Bitmap> icons = new LruCache<String,Bitmap>(6*1024*1024) {
        @Override protected int sizeOf(String id, Bitmap icon) { return icon.getAllocationByteCount(); }
    };
    private final int size;
    private final File cacheDir;
    private final Set<String> homeIds = new HashSet<>();
    private final Set<String> changed = new HashSet<>();
    private final ExecutorService storage = Executors.newSingleThreadExecutor();
    private final Set<String> persisted = new HashSet<>();
    private int generation;
    private boolean closed;
    private final Consumer<List<App>> callback;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent intent) {
            if(intent.getData()!=null)changed.add(intent.getData().getSchemeSpecificPart());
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
        cacheDir = new File(context.getCacheDir(),"home-icons");
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        context.registerReceiver(receiver,f);
    }

    void start() { reload(); }

    boolean changedOnHome(Set<String> ids){
        if(changed.isEmpty())return false;
        for(String id:ids){
            ComponentName c=ComponentName.unflattenFromString(id);
            if(c!=null && changed.contains(c.getPackageName()))return true;
        }
        return false;
    }

    private void reload() {
        int ticket = ++generation;
        scan.execute(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<App> found = new ArrayList<>();
            for (ResolveInfo result : pm.queryIntentActivities(launch,0)) {
                ActivityInfo a = result.activityInfo;
                if (!a.exported || context.getPackageName().equals(a.packageName)) continue;
                try {
                    found.add(new App(new ComponentName(a.packageName,a.name),result.loadLabel(pm).toString().trim(),a.applicationInfo.sourceDir+":"+a.getIconResource()));
                } catch (RuntimeException ignored) { /* Package changed while scanning. */ }
            }
            Collator order = Collator.getInstance();
            found.sort((a,b) -> {
                int bySection = order.compare(a.section,b.section);
                return bySection != 0 ? bySection : order.compare(a.name,b.name);
            });
            main.post(() -> {
                if (closed || ticket != generation) return;
                for(App app:found) if(changed.contains(app.component.getPackageName())){
                    String key=key(app);
                    icons.remove(key);
                    persisted.remove(key);
                }
                callback.accept(found);
                changed.clear();
            });
        });
    }

    private String key(App app){
        return app.id+"|"+app.revision+"|"+size+"|"+context.getResources().getConfiguration().uiMode;
    }

    private File path(String key){
        return new File(cacheDir,UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8))+".png");
    }

    void setHomeIds(Set<String> ids){
        homeIds.clear();
        homeIds.addAll(ids);
    }

    private void persist(String key,Bitmap bitmap){
        if(!persisted.add(key))return;
        storage.execute(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            if(!cacheDir.isDirectory() && !cacheDir.mkdirs())return;
            AtomicFile file=new AtomicFile(path(key));
            FileOutputStream output=null;
            try{
                output=file.startWrite();
                if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,output))throw new IOException();
                file.finishWrite(output);
            }catch(IOException failure){
                if(output!=null)file.failWrite(output);
            }
        });
    }

    void bind(ImageView view, App app) {
        pending.remove(view);
        String key=key(app);
        boolean pinned=homeIds.contains(app.id);
        Bitmap icon=icons.get(key);
        view.setImageBitmap(icon);
        if(icon!=null){
            if(pinned)persist(key,icon);
            return;
        }
        pending.put(view,app);
        if(!loading.add(key))return;
        boolean useDisk=pinned && !changed.contains(app.component.getPackageName());
        loader.execute(()->{
            Bitmap cached=null;
            if(useDisk){
                File f=path(key);
                if(f.isFile())cached=BitmapFactory.decodeFile(f.getPath());
            }
            final Bitmap bitmap;
            boolean fromDisk=cached!=null;
            if(fromDisk)bitmap=cached;
            else{
                bitmap=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);
                try{
                    Drawable d=pm.getActivityIcon(app.component);
                    d.setBounds(0,0,size,size);
                    d.draw(new Canvas(bitmap));
                }catch(PackageManager.NameNotFoundException | RuntimeException ignored){
                    main.post(()->loading.remove(key));
                    return;
                }
            }
            main.post(()->{
                if(closed)return;
                loading.remove(key);
                icons.put(key,bitmap);
                if(fromDisk)persisted.add(key);
                else if(homeIds.contains(app.id))persist(key,bitmap);
                pending.entrySet().removeIf(entry -> {
                    if(!key(entry.getValue()).equals(key))return false;
                    ImageView target=entry.getKey();
                    if(target!=null)target.setImageBitmap(bitmap);
                    return true;
                });
            });
        });
    }

    void trim(){ icons.evictAll(); }

    void close(){
        closed=true;
        context.unregisterReceiver(receiver);
        main.removeCallbacks(refresh);
        scan.shutdownNow();
        loader.shutdownNow();
        storage.shutdown();
        pending.clear();
    }
}
