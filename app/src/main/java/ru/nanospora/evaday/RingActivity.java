package ru.nanospora.evaday;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class RingActivity extends Activity {
 private final Handler h=new Handler(Looper.getMainLooper());
 private RingService.Ring expected;
 private final Runnable watch=new Runnable(){
  @Override public void run(){
   RingService.Ring now=RingService.current();
   if(expected==null||!expected.equals(now)){finish();return;}
   h.postDelayed(this,350);
  }
 };
 @Override protected void onCreate(Bundle b){
  super.onCreate(b);
  if(Build.VERSION.SDK_INT>=27){setShowWhenLocked(true);setTurnScreenOn(true);}
  else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED|WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
  show(getIntent());
 }
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);show(i);}
 private void show(Intent i){
  h.removeCallbacks(watch);
  RingService.Ring r=RingService.current();
  if(i==null||r==null||r.id()!=i.getLongExtra(AlarmRuntime.ID,-1)||r.when()!=i.getLongExtra(AlarmRuntime.WHEN,0)){
   finish();return;
  }
  expected=r;
  LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
  root.setGravity(Gravity.CENTER);root.setPadding(dp(24),dp(16),dp(24),dp(16));root.setBackgroundColor(0xff181423);
  TextView time=new TextView(this);time.setTextSize(56);time.setTextColor(0xfffdf6ff);
  time.setTypeface(Typeface.DEFAULT,Typeface.BOLD);time.setGravity(Gravity.CENTER);
  time.setText(DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(r.when())));
  root.addView(time,new LinearLayout.LayoutParams(-1,-2));
  TextView title=new TextView(this);title.setTextSize(23);title.setTextColor(0xffdcd1ef);title.setGravity(Gravity.CENTER);
  title.setText(AlarmRuntime.title(DayStore.get(this).alarm(r.id())));title.setPadding(0,dp(8),0,dp(24));
  root.addView(title,new LinearLayout.LayoutParams(-1,-2));
  Button snooze=new Button(this);snooze.setText("Отложить на 10 минут");
  snooze.setOnClickListener(v->startService(RingService.control(this,RingService.SNOOZE,r)));
  snooze.setMinHeight(dp(54));root.addView(snooze,new LinearLayout.LayoutParams(-1,-2));
  Button stop=new Button(this);stop.setText("Остановить");
  stop.setOnClickListener(v->startService(RingService.control(this,RingService.STOP,r)));
  stop.setMinHeight(dp(54));root.addView(stop,new LinearLayout.LayoutParams(-1,-2));
  setContentView(root);h.post(watch);
 }
 @Override protected void onDestroy(){h.removeCallbacksAndMessages(null);super.onDestroy();}
 private int dp(int value){return Math.round(getResources().getDisplayMetrics().density*value);}
}
