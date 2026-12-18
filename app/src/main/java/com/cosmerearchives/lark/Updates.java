package com.cosmerearchives.lark;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.Toast;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.concurrent.*;

final class Updates {
    private static final String REPO = "cosmerearchives-creator/My-Bookshelf";
    private static final String API = "https://api.github.com/repos/"+REPO+"/releases/latest";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final DownloadManager manager;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::inspect;
    private boolean active, busy, closed, waiting;
    private AlertDialog dialog;

    Updates(Activity activity,SharedPreferences prefs) {
        this.activity=activity;
        this.prefs=prefs;
        manager=activity.getSystemService(DownloadManager.class);
    }
    private long download(){return prefs.getLong("download",-1);}
    private final Runnable automatic=()->check(false);
    void resume() {
        active=true;
        if(!waiting && download()<0){
            main.postDelayed(automatic,1500);
            return;
        }
        if(waiting && !activity.getPackageManager().canRequestPackageInstalls()){
            waiting=false;
            message("Installation permission is still off. Use Check for updates to retry.");
            return;
        }
        waiting=false;
        check(false);
    }
    void pause(){active=false;main.removeCallbacks(automatic);main.removeCallbacks(poll);}
    void close(){closed=true;worker.shutdownNow();main.removeCallbacksAndMessages(null);}
    private void message(String text){Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    private void prompt(String text,String button,Runnable action) {
        dialog=new AlertDialog.Builder(activity).setTitle("Lark Launcher")
            .setMessage(text).setPositiveButton(button,(d,w)->action.run())
            .setNegativeButton("Later",(d,w)->prefs.edit().putLong("later",System.currentTimeMillis()).apply()).create();
        dialog.show();
    }
    void check(boolean manual){
        main.removeCallbacks(automatic);
        if(busy || (dialog!=null && dialog.isShowing())) return;
        long now=System.currentTimeMillis();
        long since=now-prefs.getLong("later",0);
        if(!manual && since>=0 && since<86400000L) return;
        if(download()!=-1){inspect();return;}
        long elapsed=now-prefs.getLong("checked",0);
        if(!manual && elapsed>=0 && elapsed<21600000L) return;
        prefs.edit().putLong("checked",now).apply();
        busy=true;
        worker.execute(()->{
            try {
                int current=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionCode;
                int latest=latest();
                main.post(()->{
                    busy=false;
                    if(!active || closed) return;
                    if(1000000+latest>current){
                        prompt("Lark 1.0."+latest+" is available. Download this update? Android will ask before installation.",
                            "Download",()->start(latest));
                    } else if(manual) message("Lark is up to date.");
                });
            } catch(Exception e){
                main.post(()->{busy=false;if(active && manual)message("Unable to check for updates. Try again later.");});
            }
        });
    }
    private int latest() throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(API).openConnection();
        c.setRequestProperty("User-Agent","Lark-Android");
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] chunk=new byte[8192];
            int n;
            while((n=in.read(chunk))!=-1){
                bytes.write(chunk,0,n);
                if(bytes.size()>1048576) throw new IOException();
            }
            JSONObject release=new JSONObject(bytes.toString("UTF-8"));
            String tag=release.getString("tag_name");
            if(!tag.matches("v1\\.0\\.[0-9]{1,8}")) throw new IOException();
            int build=Integer.parseInt(tag.substring(5));
            JSONArray assets=release.getJSONArray("assets");
            for(int i=0;i<assets.length();i++){
                if(link(build).equals(assets.getJSONObject(i).optString("browser_download_url"))) return build;
            }
            throw new IOException();
        } finally { c.disconnect(); }
    }
    private String link(int build){
        return "https://github.com/"+REPO+"/releases/download/v1.0."+build+"/Lark.apk";
    }
    private void start(int build){
        try {
            String file="lark-"+build+"-"+System.currentTimeMillis()+".apk";
            DownloadManager.Request request=new DownloadManager.Request(Uri.parse(link(build)))
                .setTitle("Lark Launcher 1.0."+build)
                .setDestinationInExternalFilesDir(activity,Environment.DIRECTORY_DOWNLOADS,file);
            long id=manager.enqueue(request);
            prefs.edit().putLong("download",id).putString("file",file).putInt("build",build).remove("later").apply();
            inspect();
        }catch(Exception e){message("Download could not start.");}
    }
    private void clear(long id){
        prefs.edit().remove("download").remove("file").remove("build").apply();
        try {manager.remove(id);} catch(RuntimeException ignored){}
    }
    private void inspect(){
        if(!active || busy || closed) return;
        long id=download();
        if(id<0)return;
        busy=true;
        worker.execute(()->{
            try(Cursor cursor=manager.query(new DownloadManager.Query().setFilterById(id))){
                if(cursor==null || !cursor.moveToFirst()) throw new IOException();
                int status=cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                if(status==DownloadManager.STATUS_FAILED) throw new IOException();
                if(status!=DownloadManager.STATUS_SUCCESSFUL){
                    main.post(()->{busy=false;if(active)main.postDelayed(poll,2500);});
                    return;
                }
                PackageManager pm=activity.getPackageManager();
                PackageInfo installed=pm.getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNATURES);
                int expected=1000000+prefs.getInt("build",0);
                if(expected<=installed.versionCode){
                    clear(id);
                    main.post(()->busy=false);
                    return;
                }
                File file=new File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),prefs.getString("file",""));
                PackageInfo apk=pm.getPackageArchiveInfo(file.getPath(),PackageManager.GET_SIGNATURES);
                if(apk==null || !installed.packageName.equals(apk.packageName) || apk.versionCode!=expected
                    || installed.signatures==null || installed.signatures.length==0
                    || !Arrays.equals(installed.signatures,apk.signatures)) throw new SecurityException();
                Uri uri=manager.getUriForDownloadedFile(id);
                if(uri==null) throw new IOException();
                main.post(()->{busy=false;if(active && !closed)install(uri);});
            }catch(Exception e){
                clear(id);
                main.post(()->{busy=false;if(active)message("Download or signature verification failed. No update installed.");});
            }
        });
    }
    private void install(Uri uri){
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            prompt("Allow Lark to request app installation in Android settings to continue.","Settings",()->{
                try {
                    waiting=true;
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));
                }catch(RuntimeException e){waiting=false;message("Unable to open settings.");}
            });
            return;
        }
        prefs.edit().putLong("later",System.currentTimeMillis()).apply();
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(RuntimeException e){message("Android could not open the installer.");}
    }
}
