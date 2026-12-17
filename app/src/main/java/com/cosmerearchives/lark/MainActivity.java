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
import com.cosmerearchives.lark.Catalog.App;

public final class MainActivity extends Activity {
    private static final int WHITE = 0xfff6f8fa, MINT = 0xff91e3d1;
    private final Set<String> hidden = new HashSet<>();
    private final List<String> pins = new ArrayList<>();
    private final Map<String,App> byId = new HashMap<>();
    private List<App> installed = Collections.emptyList();
    private final Apps home = new Apps(true), drawer = new Apps(false);
    private SharedPreferences prefs;
    private Catalog catalog;
    private Updates updates;
    private FrameLayout root;
    private GridView grid;
    private LinearLayout panel;
    private EditText search;
    private TextView title, empty;
    private ListView list;
    private boolean managing, swipe, loaded, atBottom;
    private float startX, startY;

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private TextView text(String label,int size,int color) {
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
        grid = new GridView(this);
        grid.setNumColumns(Math.max(3,getResources().getConfiguration().screenWidthDp/86));
        grid.setPadding(dp(8),dp(20),dp(8),dp(16));
        grid.setClipToPadding(false);
        grid.setVerticalSpacing(dp(12));
        grid.setVerticalScrollBarEnabled(false);
        grid.setAdapter(home);
        grid.setOnItemClickListener((parent,v,i,id)->launch(home.getItem(i)));
        grid.setOnItemLongClickListener((parent,v,i,id)->{ options(home.getItem(i)); return true; });
        grid.setOnKeyListener((v,key,event)->{
            if (event.getAction()==KeyEvent.ACTION_DOWN && key==KeyEvent.KEYCODE_MENU) {
                showList(false);
                return true;
            }
            return false;
        });
        root.addView(grid);
        if (android.os.Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        setContentView(root);
        catalog = new Catalog(this,dp(54),this::onApps);
        updates = new Updates(this,prefs);
        if (!prefs.getBoolean("welcome",false)) {
            prefs.edit().putBoolean("welcome",true).apply();
            new AlertDialog.Builder(this).setTitle("Lark Launcher")
                .setMessage("Swipe up for all apps. Hold an app to pin, move or hide it. Find hidden apps and updates in the All apps menu.")
                .setPositiveButton("Choose home app",(d,w)->defaults())
                .setNegativeButton("Try first",null).show();
        }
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
        refresh();
    }

    private void save() {
        prefs.edit().putString("home",TextUtils.join("\n",pins))
            .putStringSet("hidden",new HashSet<>(hidden)).apply();
    }
    private void refresh() {
        home.items.clear();
        for (String id : pins) if (byId.containsKey(id) && !hidden.contains(id)) home.items.add(byId.get(id));
        home.notifyDataSetChanged();
        if (panel!=null && panel.getVisibility()==View.VISIBLE) filter();
    }
    private void filter() {
        String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        drawer.items.clear();
        for (App a : installed) if (hidden.contains(a.id)==managing && a.search.contains(q)) drawer.items.add(a);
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
    private void launch(App app) {
        open(Intent.makeMainActivity(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        showHome();
    }
    private void unhide(App app) {
        hidden.remove(app.id);
        save();
        refresh();
        Toast.makeText(this,app.name+" restored",Toast.LENGTH_SHORT).show();
    }
    private void options(App app) {
        if (managing && hidden.contains(app.id)) {unhide(app);return;}
        int pos = pins.indexOf(app.id);
        List<String> choices = new ArrayList<>();
        choices.add(pos<0?"Add to home":"Remove from home");
        if (pos>0) choices.add("Move earlier");
        if (pos>=0 && pos+1<pins.size()) choices.add("Move later");
        choices.add("Hide app");
        choices.add("App info");
        new AlertDialog.Builder(this).setTitle(app.name).setItems(choices.toArray(new String[0]),(d,i)->{
            switch (choices.get(i)) {
                case "Add to home": pins.add(app.id); break;
                case "Remove from home": pins.remove(app.id); break;
                case "Move earlier": Collections.swap(pins,pos,pos-1); break;
                case "Move later": Collections.swap(pins,pos,pos+1); break;
                case "Hide app": hidden.add(app.id); break;
                default: open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+app.component.getPackageName())));return;
            }
            save();
            refresh();
        }).show();
    }

    void showList(boolean hiddenOnly) {
        managing = hiddenOnly;
        if (panel==null) makePanel();
        panel.setVisibility(View.VISIBLE);
        grid.setVisibility(View.GONE);
        title.setText(managing?"Hidden apps":"All apps");
        search.setText("");
        list.requestFocus();
    }
    private void showHome() {
        if (panel==null || panel.getVisibility()!=View.VISIBLE) return;
        getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(),0);
        panel.setVisibility(View.GONE);
        grid.setVisibility(View.VISIBLE);
        managing = false;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN) {
            swipe = grid.getVisibility()==View.VISIBLE;
            atBottom = grid.getChildCount()==0 || !grid.canScrollVertically(1);
            startX = event.getX();
            startY = event.getY();
        }
        boolean fast = event.getEventTime()-event.getDownTime()<220 && startY-event.getY()>dp(105);
        if (swipe && (atBottom || fast) && event.getActionMasked()==MotionEvent.ACTION_MOVE &&
                startY-event.getY()>Math.max(dp(52),Math.abs(startX-event.getX())*1.3f)) {
            swipe = false;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            showList(false);
            return true;
        }
        return super.dispatchTouchEvent(event);
    }
    @Override public void onBackPressed() {
        if (managing) showList(false);
        else if (grid.getVisibility()!=View.VISIBLE) showHome();
        else if (!getPackageName().equals(defaultHome())) finish();
    }
    private String defaultHome() {
        ComponentName c = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).resolveActivity(getPackageManager());
        return c==null?"":c.getPackageName();
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);showHome();grid.setSelection(0);}
    @Override protected void onResume(){super.onResume();updates.resume();}
    @Override protected void onPause(){updates.pause();super.onPause();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(catalog!=null && level>=TRIM_MEMORY_RUNNING_LOW)catalog.trim();}
    @Override protected void onDestroy(){catalog.close();updates.close();super.onDestroy();}

    private final class Apps extends BaseAdapter implements SectionIndexer {
        final boolean tiles;
        final List<App> items = new ArrayList<>();
        final List<String> sections = new ArrayList<>();
        final List<Integer> starts = new ArrayList<>();
        Apps(boolean tiles){this.tiles=tiles;}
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
            Row row = recycled==null?new Row(tiles):(Row)recycled;
            App a = getItem(i);
            row.label.setText(a.name);
            catalog.bind(row.icon,a);
            if (!tiles) {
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
