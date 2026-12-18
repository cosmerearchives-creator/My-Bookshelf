package com.cosmerearchives.lark;

import android.app.AlertDialog;
import android.content.*;
import android.view.*;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, qualifiers="w720dp-h1280dp-mdpi")
public class LauncherTest {
    private static <T extends View> T find(View view, Class<T> type) {
        if(type.isInstance(view)) return type.cast(view);
        if(view instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup)view;
            for(int i=0;i<parent.getChildCount();i++){
                T child=find(parent.getChildAt(i),type);
                if(child!=null)return child;
            }
        }
        return null;
    }
    @Test public void homeSwipeSearchHideRestore() {
        SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("launcher",0);
        Catalog.App first=new Catalog.App(new ComponentName("test.alpha","First"),"Alpha");
        Catalog.App second=new Catalog.App(new ComponentName("test.beta","Second"),"Beta");
        p.edit().clear().putBoolean("welcome",true).putLong("checked",System.currentTimeMillis())
            .putString("home",first.id).commit();
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=controller.get();
            a.onApps(Arrays.asList(first,second));
            ViewGroup root=a.findViewById(android.R.id.content);
            HomeSurface home=find(root,HomeSurface.class);
            assertEquals(1,home.getChildCount());
            assertEquals(1,((ViewGroup)home.getParent()).getChildCount());
            home.dispatchTouchEvent(MotionEvent.obtain(1,1,MotionEvent.ACTION_DOWN,50,500,0));
            home.dispatchTouchEvent(MotionEvent.obtain(1,60,MotionEvent.ACTION_MOVE,50,10,0));
            home.dispatchTouchEvent(MotionEvent.obtain(1,80,MotionEvent.ACTION_UP,50,10,0));
            ListView list=find(root,ListView.class);
            assertNotNull(list);
            assertEquals(1,list.getCount());
            EditText search=find(root,EditText.class);
            search.setText("ALP");
            assertEquals(0,list.getCount());
            search.setText("BET");
            assertEquals(1,list.getCount());
            list.getOnItemLongClickListener().onItemLongClick(list,null,0,0);
            AlertDialog options=ShadowAlertDialog.getLatestAlertDialog();
            ListView choices=options.getListView();
            for(int i=0;i<choices.getCount();i++){
                if("Hide app".equals(choices.getItemAtPosition(i))) choices.performItemClick(null,i,i);
            }
            assertTrue(p.getStringSet("hidden",Collections.emptySet()).contains(second.id));
            assertEquals(1,home.getChildCount());
            assertEquals(0,list.getCount());
            a.showList(true);
            assertEquals(1,list.getCount());
            list.performItemClick(null,0,0);
            assertEquals(0,list.getCount());
            assertEquals(1,home.getChildCount());
            a.onBackPressed();
            assertEquals(1,list.getCount());
            a.onBackPressed();
            assertEquals(View.VISIBLE,home.getVisibility());
        }
    }

    @Test public void cardinalDirectionsAndCancellation(){
        assertEquals(0,HomeSurface.direction(3,-75,20));
        assertEquals(1,HomeSurface.direction(70,5,20));
        assertEquals(2,HomeSurface.direction(-4,70,20));
        assertEquals(3,HomeSurface.direction(-90,10,20));
        assertEquals(-1,HomeSurface.direction(8,8,20));
    }

    private void layout(HomeSurface home){
        // Use the actual content bounds so a queued Android layout during the hold
        // cannot resize the surface relative to the synthetic touch coordinates.
        View parent=(View)home.getParent();
        int exact=View.MeasureSpec.EXACTLY;
        home.measure(View.MeasureSpec.makeMeasureSpec(parent.getWidth(),exact),View.MeasureSpec.makeMeasureSpec(parent.getHeight(),exact));
        home.layout(0,0,parent.getWidth(),parent.getHeight());
    }
    private void touch(HomeSurface home,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(1,5,action,x,y,0);
        home.dispatchTouchEvent(e);
        e.recycle();
    }
    private void waitForHold(){
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(
            java.time.Duration.ofMillis(ViewConfiguration.getLongPressTimeout()+50));
    }
    @Test public void regularHoldDragReturnsAppToList(){
        Catalog.App app=new Catalog.App(new ComponentName("test.alpha","First"),"Alpha");
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences("launcher",0);
        prefs.edit().clear().putBoolean("welcome",true).putLong("checked",System.currentTimeMillis())
            .putString("home",app.id).commit();
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=controller.get();
            waitForHold();
            a.onApps(Collections.singletonList(app));
            ViewGroup root=a.findViewById(android.R.id.content);
            HomeSurface home=find(root,HomeSurface.class);
            layout(home);
            View icon=home.getChildAt(0);
            touch(home,0,icon.getX()+15,icon.getY()+15);
            waitForHold();
            touch(home,2,315,490);
            touch(home,1,315,490);
            assertEquals(300,icon.getX(),1);
            assertEquals(475,icon.getY(),1);
            touch(home,0,315,490);
            waitForHold();
            float bottom=home.getHeight()-32*a.getResources().getDisplayMetrics().density;
            touch(home,2,home.getWidth()/2f,bottom);
            touch(home,1,home.getWidth()/2f,bottom);
            assertEquals(0,home.getChildCount());
            a.showList(false);
            assertEquals(1,find(root,ListView.class).getCount());
        }
    }
    @Test public void radialCanBeCreatedPlacedAndReopened(){
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences("launcher",0);
        prefs.edit().clear().putBoolean("welcome",true).putLong("checked",System.currentTimeMillis()).putString("home","").commit();
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=controller.get();
            waitForHold();
            Catalog.App app=new Catalog.App(new ComponentName("test.alpha","First"),"Alpha");
            a.onApps(Collections.singletonList(app));
            HomeSurface home=find(a.findViewById(android.R.id.content),HomeSurface.class);
            layout(home);
            home.create();
            AlertDialog dialog=ShadowAlertDialog.getLatestAlertDialog();
            EditText field=find(dialog.getWindow().getDecorView(),EditText.class);
            field.setText("Assistants");
            LinearLayout form=(LinearLayout)field.getParent();
            form.getChildAt(1).performClick();
            AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();
            ListView list=find(picker.getWindow().getDecorView(),ListView.class);
            list.performItemClick(null,0,0);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            layout(home);
            String id=prefs.getString("radials","");
            assertEquals("Assistants",prefs.getString("name:"+id,""));
            assertEquals(app.id,prefs.getString(id+":0",""));
            View icon=home.getChildAt(0);
            touch(home,0,icon.getX()+10,icon.getY()+10);
            waitForHold();
            assertEquals(1,home.getChildCount());
            assertTrue(icon.getScaleX()>1);
            touch(home,2,347,562);
            touch(home,1,347,562);
            home.back();
            a.refresh();
            layout(home);
            assertEquals(337,home.getChildAt(0).getX(),1);
            assertEquals(552,home.getChildAt(0).getY(),1);
            touch(home,0,365,584);
            touch(home,2,365,455);
            waitForHold();
            assertEquals(2,home.getChildCount());
            touch(home,2,365,480);
            touch(home,1,365,584);
            assertEquals(1,home.getChildCount());
            assertEquals(View.VISIBLE,home.getVisibility());
            assertNull(org.robolectric.Shadows.shadowOf(a).getNextStartedActivity());
            touch(home,0,365,584);
            touch(home,2,365,455);
            touch(home,1,365,455);
            assertEquals(View.VISIBLE,home.getVisibility());
            assertEquals(app.component,org.robolectric.Shadows.shadowOf(a).getNextStartedActivity().getComponent());
            a.showList(false);
            ListView drawer=find(a.findViewById(android.R.id.content),ListView.class);
            assertEquals(0,drawer.getCount());
            prefs.edit().putString(id+":0","").apply();
            a.refresh();
            assertEquals(1,drawer.getCount());
        }
    }

    @Test public void restoresHomeBeforeScanAndKeepsViewsOnReturn() throws Exception {
        SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("launcher",0);
        Catalog.App app=new Catalog.App(new ComponentName("test.alpha","First"),"Alpha");
        Catalog.App radial=new Catalog.App(new ComponentName("test.beta","Second"),"Beta");
        p.edit().clear().putBoolean("welcome",true).putLong("checked",System.currentTimeMillis())
            .putString("home",app.id).putString("radials","group").putString("name:group","Tools")
            .putString("group:0",radial.id).commit();
        List<Catalog.App> apps=Arrays.asList(app,radial);
        try(var first=Robolectric.buildActivity(MainActivity.class).setup()){
            first.get().onApps(apps);
            org.json.JSONArray rows=new org.json.JSONArray(p.getString("homeSnapshot",""));
            assertEquals(radial.id,rows.getJSONArray(1).getString(0));
        }
        try(var controller=Robolectric.buildActivity(MainActivity.class).create()){
            MainActivity a=controller.get();
            HomeSurface home=find(a.findViewById(android.R.id.content),HomeSurface.class);
            assertEquals(2,home.getChildCount());
            assertTrue(home.onHome(app.id));
            assertTrue(home.onHome(radial.id));
            View pin=home.getChildAt(0), menu=home.getChildAt(1);
            a.onApps(apps);
            a.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN);
            a.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));
            assertSame(pin,home.getChildAt(0));
            assertSame(menu,home.getChildAt(1));
            a.onApps(Collections.singletonList(radial));
            assertEquals(1,home.getChildCount());
            assertFalse(home.onHome(app.id));
        }
    }
}
