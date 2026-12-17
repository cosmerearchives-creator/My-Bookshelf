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
@Config(sdk=34)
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
            assertEquals(2,list.getCount());
            EditText search=find(root,EditText.class);
            search.setText("ALP");
            assertEquals(1,list.getCount());
            list.getOnItemLongClickListener().onItemLongClick(list,null,0,0);
            AlertDialog options=ShadowAlertDialog.getLatestAlertDialog();
            ListView choices=options.getListView();
            for(int i=0;i<choices.getCount();i++){
                if("Hide app".equals(choices.getItemAtPosition(i))) choices.performItemClick(null,i,i);
            }
            assertTrue(p.getStringSet("hidden",Collections.emptySet()).contains(first.id));
            assertEquals(0,home.getChildCount());
            assertEquals(0,list.getCount());
            a.showList(true);
            assertEquals(1,list.getCount());
            list.performItemClick(null,0,0);
            assertEquals(0,list.getCount());
            assertEquals(1,home.getChildCount());
            a.onBackPressed();
            assertEquals(2,list.getCount());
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
        int exact=View.MeasureSpec.EXACTLY;
        home.measure(View.MeasureSpec.makeMeasureSpec(720,exact),View.MeasureSpec.makeMeasureSpec(1280,exact));
        home.layout(0,0,720,1280);
    }
    private void touch(HomeSurface home,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(1,5,action,x,y,0);
        home.dispatchTouchEvent(e);
        e.recycle();
    }
    @Test public void radialCanBeCreatedPlacedAndReopened(){
        SharedPreferences prefs=RuntimeEnvironment.getApplication().getSharedPreferences("launcher",0);
        prefs.edit().clear().putBoolean("welcome",true).putLong("checked",System.currentTimeMillis()).putString("home","").commit();
        try(var controller=Robolectric.buildActivity(MainActivity.class).setup()){
            MainActivity a=controller.get();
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
            home.moveIcons();
            touch(home,0,icon.getX()+10,icon.getY()+10);
            touch(home,2,347,562);
            touch(home,1,347,562);
            home.back();
            a.refresh();
            layout(home);
            assertEquals(337,home.getChildAt(0).getX(),1);
            assertEquals(552,home.getChildAt(0).getY(),1);
            touch(home,0,365,584);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(310));
            assertEquals(2,home.getChildCount());
            touch(home,2,365,480);
            touch(home,1,365,584);
            assertEquals(1,home.getChildCount());
            assertEquals(View.VISIBLE,home.getVisibility());
        }
    }
}
