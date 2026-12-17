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
            GridView home=find(root,GridView.class);
            assertEquals(1,home.getCount());
            assertEquals(1,((ViewGroup)home.getParent()).getChildCount());
            a.dispatchTouchEvent(MotionEvent.obtain(1,1,MotionEvent.ACTION_DOWN,50,500,0));
            a.dispatchTouchEvent(MotionEvent.obtain(1,60,MotionEvent.ACTION_MOVE,50,10,0));
            a.dispatchTouchEvent(MotionEvent.obtain(1,80,MotionEvent.ACTION_UP,50,10,0));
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
            assertEquals(0,home.getCount());
            assertEquals(0,list.getCount());
            a.showList(true);
            assertEquals(1,list.getCount());
            list.performItemClick(null,0,0);
            assertEquals(0,list.getCount());
            assertEquals(1,home.getCount());
            a.onBackPressed();
            assertEquals(2,list.getCount());
            a.onBackPressed();
            assertEquals(View.VISIBLE,home.getVisibility());
        }
    }
}
