package com.cosmerearchives.lark;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.cosmerearchives.lark.Catalog.App;
import java.util.*;

final class HomeSurface extends FrameLayout {
    private static final String[] DIRECTIONS = {"Up","Right","Down","Left"};
    private static final int[] DX = {0,1,0,-1}, DY = {-1,0,1,0};
    private static final int MINT = 0xff92e4cf;
    private final MainActivity owner;
    private final SharedPreferences prefs;
    private final int width, height, slop;
    private final List<String> groups = new ArrayList<>();
    private final Map<String,App> visible = new LinkedHashMap<>();
    private final Map<View,String> keys = new LinkedHashMap<>();
    private final View[] targets = new View[4];
    private FrameLayout overlay;
    private View hit;
    private float x0,y0,oldX,oldY;
    private enum Gesture { IDLE, PRESS, DRAG, RADIAL, SWIPE }
    private Gesture gesture = Gesture.IDLE;
    private TextView returnTarget;
    private int targetLeft,targetTop,targetWidth;
    private final Set<String> assigned = new HashSet<>();
    boolean onHome(String id){return assigned.contains(id);}
    private int selected = -1;
    private final Runnable hold = this::held;

    HomeSurface(MainActivity activity,SharedPreferences preferences) {
        super(activity);
        owner=activity;
        prefs=preferences;
        width=dp(84);
        height=dp(82);
        slop=ViewConfiguration.get(activity).getScaledTouchSlop();
        String saved=prefs.getString("radials","");
        if(!saved.isEmpty()) groups.addAll(Arrays.asList(saved.split(",")));
        setOnLongClickListener(v->{homeMenu(getWidth()/2f,getHeight()/2f);return true;});
    }
    private int dp(int n){return owner.dp(n);}
    private GradientDrawable shape(int color,int radius){
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(radius));
        return bg;
    }
    private String name(String id){return prefs.getString("name:"+id,"");}
    private String slot(String id,int i){return prefs.getString(id+":"+i,"");}
    private boolean radial(View v){return groups.contains(keys.get(v));}

    Set<String> requestedIds(List<String> pins,Set<String> hidden){
        Set<String> ids=new LinkedHashSet<>(pins);
        for(String group:groups)for(int i=0;i<4;i++)ids.add(slot(group,i));
        ids.remove("");
        ids.removeAll(hidden);
        return ids;
    }

    void updateChoices(List<App> available,Set<String> hidden){
        visible.clear();
        for(App a:available) if(!hidden.contains(a.id))visible.put(a.id,a);
    }

    void rebuild(List<App> pinned,List<App> available,Set<String> hidden){
        cancel();
        needsPlacement=true;
        removeAllViews();
        keys.clear();
        assigned.clear();
        updateChoices(available,hidden);
        for(App a:pinned){
            assigned.add(a.id);
            View tile=owner.shortcut(a);
            tile.setOnClickListener(v->owner.launch(a));
            addTile(tile,a.id);
        }
        for(String id:groups){
            LinearLayout tile=new LinearLayout(owner);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            FrameLayout badge=new FrameLayout(owner);
            GradientDrawable bg=shape(0xee152f35,18);
            bg.setStroke(dp(1),0xaa92e4cf);
            badge.setBackground(bg);
            for(int i=0;i<4;i++){
                App app=visible.get(slot(id,i));
                View dot;
                int size;
                if(app!=null){
                    assigned.add(app.id);
                    ImageView image=new ImageView(owner);
                    owner.bindIcon(image,app);
                    dot=image;
                    size=dp(18);
                } else {
                    dot=new View(owner);
                    dot.setBackground(shape(0x8892e4cf,4));
                    size=dp(5);
                }
                LayoutParams lp=new LayoutParams(size,size,Gravity.CENTER);
                dot.setTranslationX(dp(14)*DX[i]);
                dot.setTranslationY(dp(14)*DY[i]);
                badge.addView(dot,lp);
            }
            tile.addView(badge,dp(52),dp(52));
            TextView label=owner.text(name(id),13,Color.WHITE);
            label.setGravity(Gravity.CENTER);
            label.setShadowLayer(dp(4),0,dp(1),Color.BLACK);
            label.setPadding(0,dp(6),0,0);
            tile.addView(label,-1,-2);
            tile.setContentDescription(name(id)+", radial menu. Swipe to launch, tap to edit or hold to move.");
            tile.setOnClickListener(v->edit(id,-1,-1));
            addTile(tile,id);
        }
    }
    private void addTile(View tile,String id){
        keys.put(tile,id);
        tile.setFocusable(true);
        addView(tile,new LayoutParams(width,height));
    }

    // Positions are fractions of available travel, independent of pixel density.
    private void position(String id,float x,float y){
        prefs.edit().putFloat("x:"+id,x/Math.max(1,getWidth()-width))
            .putFloat("y:"+id,y/Math.max(1,getHeight()-height)).apply();
    }
    private static float bound(float n,float max){return Math.max(0,Math.min(n,max));}
    private boolean occupied(View except,float x,float y){
        for(View v:keys.keySet()){
            if(v!=except && Math.abs(v.getX()-x)<width*.64f && Math.abs(v.getY()-y)<height*.81f)return true;
        }
        return false;
    }
    private boolean needsPlacement=true;
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        int maxX=getWidth()-width,maxY=getHeight()-height;
        if(maxX<0 || maxY<0 || (!changed && !needsPlacement))return;
        needsPlacement=false;
        for(Map.Entry<View,String> entry:keys.entrySet()){
            View v=entry.getKey();
            String id=entry.getValue();
            if(gesture==Gesture.DRAG && v==hit)continue;
            if(!prefs.contains("x:"+id)){v.setX(-width*2);continue;}
            v.setX(maxX*prefs.getFloat("x:"+id,0));
            v.setY(maxY*prefs.getFloat("y:"+id,0));
        }
        int cols=Math.max(1,getWidth()/width);
        int rows=Math.max(1,getHeight()/height);
        for(Map.Entry<View,String> entry:keys.entrySet()){
            View v=entry.getKey();
            if(v.getX()>=0)continue;
            boolean placed=false;
            for(int i=0;i<cols*rows;i++){
                float x=(i%cols+.5f)*getWidth()/cols-width*.5f;
                float y=(i/cols+.5f)*getHeight()/rows-height*.5f;
                if(occupied(v,x,y))continue;
                v.setX(x); v.setY(y);
                position(entry.getValue(),x,y);
                placed=true;
                break;
            }
            if(!placed){v.setX(maxX/2f);v.setY(maxY/2f);}
        }
    }
    boolean back(){
        if(gesture==Gesture.IDLE)return false;
        cancel();
        return true;
    }
    void cancel(){
        removeCallbacks(hold);
        if(overlay!=null){removeView(overlay);overlay=null;Arrays.fill(targets,null);}
        if(returnTarget!=null){removeView(returnTarget);returnTarget=null;}
        if(gesture==Gesture.DRAG && hit!=null){
            hit.setScaleX(1);hit.setScaleY(1);hit.setTranslationZ(0);
            hit.setX(oldX);hit.setY(oldY);
        }
        gesture=Gesture.IDLE;
        hit=null;
        selected=-1;
    }
    private void homeMenu(float x,float y){
        new AlertDialog.Builder(owner).setItems(new String[]{"New radial menu","All apps"},(d,i)->{
            if(i==0)edit(null,x,y);
            else owner.showList(false);
        }).show();
    }
    void create(){owner.showHome();edit(null,-1,-1);}
    private void edit(String existing,float x,float y){
        boolean fresh=existing==null;
        String id=fresh?UUID.randomUUID().toString():existing;
        LinearLayout form=new LinearLayout(owner);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22),dp(8),dp(22),dp(8));
        EditText title=new EditText(owner);
        title.setHint("Name, e.g. Assistants");
        title.setSingleLine();
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        title.setText(name(id));
        form.addView(title);
        String[] draft=new String[4];
        for(int i=0;i<4;i++){
            final int index=i;
            draft[i]=slot(id,i);
            Button button=new Button(owner);
            button.setAllCaps(false);
            button.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            button.setSingleLine();
            button.setEllipsize(TextUtils.TruncateAt.END);
            Runnable update=()->{
                App app=visible.get(draft[index]);
                button.setText(DIRECTIONS[index]+"     "+(app!=null?app.name:draft[index].isEmpty()?"Choose app":"Unavailable"));
            };
            update.run();
            button.setOnClickListener(v->pick(index,draft,update));
            form.addView(button,-1,dp(52));
        }
        ScrollView scroll=new ScrollView(owner);
        scroll.addView(form);
        AlertDialog.Builder builder=new AlertDialog.Builder(owner).setTitle(fresh?"New radial menu":"Edit radial menu")
            .setView(scroll).setPositiveButton("Save",null).setNegativeButton("Cancel",null);
        if(!fresh)builder.setNeutralButton("Remove",(d,w)->new AlertDialog.Builder(owner)
            .setMessage("Remove "+name(id)+" from home? Your apps stay installed.")
            .setNegativeButton("Cancel",null).setPositiveButton("Remove",(confirm,which)->{
                groups.remove(id);
                SharedPreferences.Editor e=prefs.edit().remove("name:"+id).remove("x:"+id).remove("y:"+id);
                for(int i=0;i<4;i++)e.remove(id+":"+i);
                e.putString("radials",TextUtils.join(",",groups)).apply();
                owner.refresh();
            }).show());
        AlertDialog dialog=builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String label=title.getText().toString().trim();
            if(label.isEmpty()){title.setError("Enter a name");return;}
            if(fresh)groups.add(id);
            SharedPreferences.Editor e=prefs.edit().putString("radials",TextUtils.join(",",groups)).putString("name:"+id,label);
            for(int i=0;i<4;i++)e.putString(id+":"+i,draft[i]);
            e.apply();
            if(fresh && x>=0){
                float left=bound(x-width/2f,getWidth()-width),top=bound(y-height/2f,getHeight()-height);
                if(!occupied(null,left,top))position(id,left,top);
            }
            dialog.dismiss();
            owner.refresh();
        });
    }
    private void pick(int index,String[] draft,Runnable update){
        LinearLayout form=new LinearLayout(owner);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18),0,dp(18),0);
        EditText query=new EditText(owner);
        query.setHint("Search apps");
        query.setSingleLine();
        form.addView(query);
        ListView choices=new ListView(owner);
        List<App> matches=new ArrayList<>();
        ArrayAdapter<String> labels=new ArrayAdapter<>(owner,android.R.layout.simple_list_item_1);
        choices.setAdapter(labels);
        form.addView(choices,-1,dp(340));
        Runnable filter=()->{
            matches.clear();
            labels.setNotifyOnChange(false);
            labels.clear();
            String q=query.getText().toString().toLowerCase(Locale.getDefault()).trim();
            for(App app:visible.values()) if(app.search.contains(q)){matches.add(app);labels.add(app.name);}
            labels.notifyDataSetChanged();
        };
        query.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int b,int c){}
            public void afterTextChanged(Editable s){filter.run();}
        });
        filter.run();
        AlertDialog dialog=new AlertDialog.Builder(owner).setTitle(DIRECTIONS[index]).setView(form)
            .setNegativeButton("Cancel",null).setNeutralButton("Clear",(d,w)->{draft[index]="";update.run();}).show();
        choices.setOnItemClickListener((p,v,i,row)->{draft[index]=matches.get(i).id;update.run();dialog.dismiss();});
    }

    private void held(){
        if(gesture!=Gesture.PRESS)return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if(hit==null){
            cancel();
            homeMenu(x0,y0);
            return;
        }
        gesture=Gesture.DRAG;
        hit.setScaleX(1.12f);
        hit.setScaleY(1.12f);
        hit.setTranslationZ(dp(8));
        if(radial(hit))return;
        // Keep the drop zone away from the pickup point, including on short screens.
        targetWidth=Math.min(dp(196),getWidth());
        targetLeft=(getWidth()-targetWidth)/2;
        targetTop=y0>getHeight()/2f?dp(8):getHeight()-dp(60);
        returnTarget=owner.text("Move to All apps",16,Color.WHITE);
        returnTarget.setGravity(Gravity.CENTER);
        returnTarget.setBackground(shape(0xee193e40,26));
        returnTarget.setTranslationZ(dp(12));
        LayoutParams lp=new LayoutParams(targetWidth,dp(52),Gravity.LEFT|Gravity.TOP);
        lp.leftMargin=targetLeft; lp.topMargin=targetTop;
        addView(returnTarget,lp);
    }
    private void drag(float x,float y,boolean up){
        hit.setX(bound(oldX+x-x0,getWidth()-width));
        hit.setY(bound(oldY+y-y0,getHeight()-height));
        boolean remove=returnTarget!=null && x>=targetLeft && x<=targetLeft+targetWidth
            && y>=targetTop && y<=targetTop+dp(52);
        if(returnTarget!=null && remove!=returnTarget.isSelected()){
            returnTarget.setSelected(remove);
            returnTarget.setBackground(shape(remove?0xff267969:0xee193e40,26));
        }
        if(!up)return;
        String id=keys.get(hit);
        if(remove){
            cancel();
            owner.unpin(id);
            return;
        }
        if(!occupied(hit,hit.getX(),hit.getY())){
            oldX=hit.getX();
            oldY=hit.getY();
            position(id,oldX,oldY);
        }else Toast.makeText(owner,"That spot is occupied",Toast.LENGTH_SHORT).show();
        cancel();
    }
    private void showWheel(String id){
        overlay=new FrameLayout(owner);
        overlay.setBackgroundColor(0xcd07151c);
        int radius=Math.max(0,Math.min(dp(105),(Math.min(getWidth(),getHeight())-dp(90))/2));
        int margin=radius+dp(45);
        float cx=margin+bound(x0-margin,getWidth()-2*margin);
        float cy=margin+bound(y0-margin,getHeight()-2*margin);
        TextView center=owner.text(name(id),15,MINT);
        center.setGravity(Gravity.CENTER);
        center.setBackground(shape(0xff193e40,26));
        center.setPadding(dp(6),0,dp(6),0);
        put(center,cx,cy,Math.max(dp(44),radius),dp(48));
        for(int i=0;i<4;i++){
            App app=visible.get(slot(id,i));
            View tile;
            if(app!=null)tile=owner.shortcut(app);
            else{
                TextView blank=owner.text(DIRECTIONS[i]+"  –",13,0xff9aaeb6);
                blank.setGravity(Gravity.CENTER);
                tile=blank;
            }
            tile.setBackground(shape(0xff23323d,18));
            targets[i]=tile;
            put(tile,cx+radius*DX[i],cy+radius*DY[i],width,height);
        }
        addView(overlay,new LayoutParams(-1,-1));
    }
    private void put(View view,float x,float y,int w,int h){
        LayoutParams lp=new LayoutParams(w,h,Gravity.LEFT|Gravity.TOP);
        lp.leftMargin=Math.round(x-w/2f);
        lp.topMargin=Math.round(y-h/2f);
        overlay.addView(view,lp);
    }
    static int direction(float dx,float dy,int dead){
        if(Math.max(Math.abs(dx),Math.abs(dy))<dead)return -1;
        if(Math.abs(dx)>Math.abs(dy))return dx>0?1:3;
        return dy>0?2:0;
    }
    private void select(float dx,float dy){
        int choice=direction(dx,dy,dp(22));
        if(choice>=0 && !visible.containsKey(slot(keys.get(hit),choice)))choice=-1;
        if(choice==selected)return;
        if(selected>=0)targets[selected].setBackground(shape(0xff23323d,18));
        selected=choice;
        if(selected>=0){
            GradientDrawable bg=shape(0xff246359,18);
            bg.setStroke(dp(2),MINT);
            targets[selected].setBackground(bg);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e){return true;}
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        float x=e.getX(),y=e.getY();
        if(action==MotionEvent.ACTION_DOWN){
            cancel();
            gesture=Gesture.PRESS;
            x0=x;y0=y;
            for(View v:keys.keySet()){
                if(x>=v.getX() && x<v.getX()+width && y>=v.getY() && y<v.getY()+height)hit=v;
            }
            if(hit!=null){oldX=hit.getX();oldY=hit.getY();}
            postDelayed(hold,ViewConfiguration.getLongPressTimeout());
            return true;
        }
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_POINTER_DOWN){
            cancel();
            return true;
        }
        boolean up=action==MotionEvent.ACTION_UP;
        float dx=x-x0,dy=y-y0;
        // Only PRESS can choose a gesture. No change of direction or timeout can steal it.
        if(gesture==Gesture.PRESS && Math.hypot(dx,dy)>slop){
            removeCallbacks(hold);
            if(hit!=null && radial(hit)){
                gesture=Gesture.RADIAL;
                if(!up)showWheel(keys.get(hit));
            }else gesture=Gesture.SWIPE;
        }
        switch(gesture){
            case DRAG:
                drag(x,y,up);
                break;
            case RADIAL:
                if(up){
                    int slotIndex=direction(dx,dy,dp(22));
                    App app=slotIndex<0?null:visible.get(slot(keys.get(hit),slotIndex));
                    cancel();
                    if(app!=null)owner.launch(app);
                }else select(dx,dy);
                break;
            case SWIPE:
                if(-dy>Math.max(dp(52),Math.abs(dx)*1.3f)){
                    cancel();
                    owner.showList(false);
                }else if(up)cancel();
                break;
            case PRESS:
                if(up){
                    View v=hit;
                    cancel();
                    if(v!=null)v.performClick();
                }
                break;
            case IDLE: break;
        }
        return true;
    }
}
