package com.cosmerearchives.lark;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import org.json.*;
import com.cosmerearchives.lark.Catalog.App;

public final class MainActivity extends Activity {
    private static final int WHITE = 0xfff6f8fa, MINT = 0xff91e3d1;
    private final Set<String> hidden = new HashSet<>();
    private final List<String> pins = new ArrayList<>();
    private final Map<String,App> byId = new HashMap<>();
    private List<App> installed = Collections.emptyList();
    private final Apps drawer = new Apps();
    private SharedPreferences prefs;
    private Catalog catalog;
    private Updates updates;
    private FrameLayout root;
    private HomeSurface home;
    private LinearLayout panel;
    private EditText search;
    private TextView title, empty;
    private ListView list;
    private boolean managing, loaded;


    int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    TextView text(String label,int size,int color) {
        TextView v = new TextView(this);
        v.setText(label);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }
    private TextView action(String label, View.OnClickListener click) {
        TextView v = text(label,15,MINT);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(12),0,dp(12),0);
        v.setMinWidth(dp(48));
        v.setMinHeight(dp(48));
        v.setBackgroundResource(android.R.drawable.list_selector_background);
        v.setOnClickListener(click);
        v.setFocusable(true);
        return v;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("launcher",MODE_PRIVATE);
        hidden.addAll(prefs.getStringSet("hidden",Collections.emptySet()));
        String saved = prefs.getString("home","");
        if (!saved.isEmpty()) pins.addAll(Arrays.asList(saved.split("\n")));
        root = new FrameLayout(this);
        home = new HomeSurface(this,prefs);
        home.setOnKeyListener((v,key,event)->{
            if (event.getAction()==KeyEvent.ACTION_DOWN && key==KeyEvent.KEYCODE_MENU) {
                showList(false);
                return true;
            }
            return false;
        });
        root.addView(home);
        if (android.os.Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        setContentView(root);
        catalog = new Catalog(this,dp(54),this::onApps);
        restoreHome();
        catalog.start();
        updates = new Updates(this,prefs);
        if (!prefs.getBoolean("welcome",false)) {
            prefs.edit().putBoolean("welcome",true).apply();
            new AlertDialog.Builder(this).setTitle("Lark Launcher")
                .setMessage("Swipe up for all apps. Hold empty space to create a radial menu. Swipe a menu to launch. Hold any home icon to move it.")
                .setPositiveButton("Choose home app",(d,w)->defaults())
                .setNegativeButton("Try first",null).show();
        }
    }

    // Restore only the shortcuts needed for the first frame. The full package
    // scan subsequently reconciles removed, renamed and updated activities.
    private String snapshot;
    private void restoreHome(){
        String saved=prefs.getString("homeSnapshot",null);
        if(saved==null)return;
        try{
            JSONArray rows=new JSONArray(saved);
            List<App> cached=new ArrayList<>();
            for(int i=0;i<rows.length();i++){
                JSONArray row=rows.getJSONArray(i);
                ComponentName c=ComponentName.unflattenFromString(row.getString(0));
                if(c==null)return;
                cached.add(new App(c,row.getString(1),row.getString(2)));
            }
            installed=cached;
            for(App app:cached)byId.put(app.id,app);
            snapshot=saved;
            refresh();
        }catch(JSONException ignored){ /* Rebuild from the package manager. */ }
    }

    void onApps(List<App> apps) {
        installed = apps;
        byId.clear();
        for (App a : apps) byId.put(a.id,a);
        if (!prefs.contains("home") && !apps.isEmpty()) {
            for (String category : new String[]{Intent.CATEGORY_APP_MESSAGING,Intent.CATEGORY_APP_BROWSER,
                    Intent.CATEGORY_APP_EMAIL,Intent.CATEGORY_APP_MAPS,Intent.CATEGORY_APP_CALENDAR,
                    Intent.CATEGORY_APP_GALLERY,Intent.CATEGORY_APP_MUSIC,Intent.CATEGORY_APP_CONTACTS}) {
                Intent target = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,category);
                ComponentName match = target.resolveActivity(getPackageManager());
                if (match==null) continue;
                for (App a : apps) if (a.component.getPackageName().equals(match.getPackageName())) {
                    if (!pins.contains(a.id)) pins.add(a.id);
                    break;
                }
            }
            for (App a : apps) {
                if (pins.size()>=8) break;
                if (!pins.contains(a.id)) pins.add(a.id);
            }
            save();
        }
        loaded = true;
        refresh(true);
    }

    private void save() {
        prefs.edit().putString("home",TextUtils.join("\n",pins))
            .putStringSet("hidden",new HashSet<>(hidden)).apply();
    }
    void refresh(){refresh(false);}
    private void refresh(boolean reconcile) {
        Set<String> ids=home.requestedIds(pins,hidden);
        catalog.setHomeIds(ids);
        JSONArray rows=new JSONArray();
        for(String id:ids){
            App app=byId.get(id);
            if(app!=null)rows.put(new JSONArray().put(id).put(app.name).put(app.revision));
        }
        String current=rows.toString();
        boolean same=current.equals(snapshot);
        if(loaded && !same){
            snapshot=current;
            prefs.edit().putString("homeSnapshot",current).apply();
        }
        if(reconcile && same && !catalog.changedOnHome(ids)){
            home.updateChoices(installed,hidden);
        }else{
            List<App> pinned=new ArrayList<>();
            for(String id:pins)if(byId.containsKey(id) && !hidden.contains(id))pinned.add(byId.get(id));
            home.rebuild(pinned,installed,hidden);
        }
        if (panel!=null && panel.getVisibility()==View.VISIBLE) filter();
    }
    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        drawer.items.clear();
        for (App a : installed) if (hidden.contains(a.id)==managing && (managing || !home.onHome(a.id)) && a.search.contains(q)) drawer.items.add(a);
        drawer.index();
        drawer.notifyDataSetChanged();
        list.setFastScrollEnabled(drawer.items.size()>24);
        empty.setText(!loaded?"Loading apps…":!q.isEmpty()?"No matches":managing?"No hidden apps":"No visible apps");
    }

    private void makePanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xff10181f);
        panel.setPadding(dp(12),dp(6),dp(12),0);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = action("‹",v->{if(managing)showList(false);else showHome();});
        back.setTextSize(32);
        back.setContentDescription("Back");
        top.addView(back);
        title = text("All apps",24,WHITE);
        top.addView(title,new LinearLayout.LayoutParams(0,dp(58),1));
        TextView menu = action("⋮",this::menu);
        menu.setTextSize(26);
        menu.setContentDescription("Launcher settings");
        top.addView(menu);
        panel.addView(top);
        search = new EditText(this);
        search.setHint("Search apps");
        search.setHintTextColor(0xffa7b9c6);
        search.setTextColor(WHITE);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setPadding(dp(18),0,dp(14),0);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(16));
        shape.setColor(0xff22303b);
        search.setBackground(shape);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e){filter();list.setSelection(0);}
        });
        search.setOnEditorActionListener((v,key,event)->{
            if (!managing && drawer.getCount()>0) launch(drawer.getItem(0));
            return true;
        });
        panel.addView(search,-1,dp(48));
        list = new ListView(this);
        list.setDivider(null);
        list.setPadding(0,dp(8),0,dp(18));
        list.setClipToPadding(false);
        list.setAdapter(drawer);
        list.setOnItemClickListener((p,v,i,id)->{
            App a = drawer.getItem(i);
            if (managing) unhide(a); else launch(a);
        });
        list.setOnItemLongClickListener((p,v,i,id)->{options(drawer.getItem(i));return true;});
        panel.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        empty = text("",16,WHITE);
        empty.setGravity(Gravity.CENTER);
        panel.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        list.setEmptyView(empty);
        root.addView(panel);
    }
    private void menu(View anchor) {
        PopupMenu menu = new PopupMenu(this,anchor);
        menu.getMenu().add("New radial menu").setOnMenuItemClickListener(i->{home.create();return true;});
        menu.getMenu().add(managing?"All apps":"Hidden apps").setOnMenuItemClickListener(i->{showList(!managing);return true;});
        menu.getMenu().add("Default home app").setOnMenuItemClickListener(i->{defaults();return true;});
        menu.getMenu().add("Check for updates").setOnMenuItemClickListener(i->{updates.check(true);return true;});
        menu.getMenu().add("Phone settings").setOnMenuItemClickListener(i->{open(new Intent(Settings.ACTION_SETTINGS));return true;});
        menu.show();
    }
    private void defaults(){open(new Intent(Settings.ACTION_HOME_SETTINGS));}
    private void open(Intent intent) {
        try {startActivity(intent);}
        catch (ActivityNotFoundException | SecurityException e){Toast.makeText(this,"Unavailable on this phone",Toast.LENGTH_SHORT).show();}
    }
    void launch(App app) {
        open(Intent.makeMainActivity(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        showHome();
    }
    private void unhide(App app) {
        hidden.remove(app.id);
        save();
        refresh();
        Toast.makeText(this,app.name+" restored",Toast.LENGTH_SHORT).show();
    }
    void unpin(String id) {
        pins.remove(id);
        prefs.edit().remove("x:"+id).remove("y:"+id).apply();
        save();
        refresh();
        Toast.makeText(this,home.onHome(id)?"Still assigned to a radial menu":"Moved to All apps",Toast.LENGTH_SHORT).show();
    }
    private void options(App app) {
        if (managing && hidden.contains(app.id)) {unhide(app);return;}
        List<String> choices = new ArrayList<>();
        choices.add("Add to home");
        choices.add("Hide app");
        choices.add("App info");
        new AlertDialog.Builder(this).setTitle(app.name).setItems(choices.toArray(new String[0]),(d,i)->{
            switch (choices.get(i)) {
                case "Add to home": pins.add(app.id); break;
                case "Hide app": hidden.add(app.id); break;
                default: open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+app.component.getPackageName())));return;
            }
            save();
            refresh();
        }).show();
    }

    void showList(boolean hiddenOnly) {
        home.cancel();
        managing = hiddenOnly;
        if (panel==null) makePanel();
        panel.setVisibility(View.VISIBLE);
        home.setVisibility(View.GONE);
        title.setText(managing?"Hidden apps":"All apps");
        search.setText("");
        list.requestFocus();
    }
    void showHome() {
        if (panel==null || panel.getVisibility()!=View.VISIBLE) return;
        if(search.hasFocus())getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(),0);
        panel.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
        managing = false;
    }
    void bindIcon(ImageView icon,App app){catalog.bind(icon,app);}
    View shortcut(App app){
        Row row=new Row(true);
        row.label.setText(app.name);
        bindIcon(row.icon,app);
        return row;
    }
    @Override public void onBackPressed() {
        if(home.back())return;
        if (managing) showList(false);
        else if (home.getVisibility()!=View.VISIBLE) showHome();
        else if (!getPackageName().equals(defaultHome())) finish();
    }
    private String defaultHome() {
        ComponentName c = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(getPackageManager());
        return c==null?"":c.getPackageName();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);showHome();home.cancel();}
    @Override protected void onResume(){super.onResume();updates.resume();}
    @Override protected void onPause(){home.cancel();updates.pause();super.onPause();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(catalog!=null && level!=TRIM_MEMORY_UI_HIDDEN && level>=TRIM_MEMORY_RUNNING_LOW)catalog.trim();}
    @Override protected void onDestroy(){catalog.close();updates.close();super.onDestroy();}

    private final class Apps extends BaseAdapter implements SectionIndexer {

        final List<App> items = new ArrayList<>();
        final List<String> sections = new ArrayList<>();
        final List<Integer> starts = new ArrayList<>();

        void index(){
            sections.clear();starts.clear();
            for(int i=0;i<items.size();i++) if(first(i)){
                sections.add(items.get(i).section);
                starts.add(i);
            }
        }
        boolean first(int i){return i==0 || !items.get(i).section.equals(items.get(i-1).section);}
        public Object[] getSections(){return sections.toArray();}
        public int getPositionForSection(int i){return starts.isEmpty()?0:starts.get(Math.max(0,Math.min(i,starts.size()-1)));}
        public int getSectionForPosition(int i){int p=Collections.binarySearch(starts,i);return p<0?Math.max(0,-p-2):p;}
        public int getCount(){return items.size();}
        public App getItem(int i){return items.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View recycled,ViewGroup parent){
            Row row = recycled==null?new Row(false):(Row)recycled;
            App a = getItem(i);
            row.label.setText(a.name);
            catalog.bind(row.icon,a);
            {
                row.letter.setText(first(i)?a.section:"");
                row.restore.setVisibility(managing?View.VISIBLE:View.GONE);
            }
            return row;
        }
    }
    private final class Row extends LinearLayout {
        final ImageView icon = new ImageView(MainActivity.this);
        final TextView label;
        TextView letter, restore;
        Row(boolean tiles){
            super(MainActivity.this);
            setOrientation(tiles?VERTICAL:HORIZONTAL);
            setGravity(tiles?Gravity.CENTER:Gravity.CENTER_VERTICAL);
            label = text("",tiles?13:17,WHITE);
            if (tiles){
                setPadding(dp(2),dp(5),dp(2),dp(5));
                addView(icon,dp(52),dp(52));
                label.setShadowLayer(dp(4),0,dp(1),Color.BLACK);
                label.setPadding(0,dp(6),0,0);
                label.setGravity(Gravity.CENTER);
                addView(label,-1,-2);
            } else {
                setMinimumHeight(dp(58));
                letter = text("",16,MINT);
                letter.setGravity(Gravity.CENTER);
                addView(letter,dp(34),-2);
                addView(icon,dp(38),dp(38));
                label.setPadding(dp(14),0,dp(10),0);
                addView(label,new LayoutParams(0,-2,1));
                restore = text("Restore",13,MINT);
                restore.setPadding(0,0,dp(14),0);
                addView(restore);
            }
        }
    }
}
