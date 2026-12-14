package ru.nanospora.evaday;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.os.Build;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
final class DayGlass {
 record Theme(int wall,int lower,int edge,int pane,int paneLow,int active,int activeLow,int rim,int accent,int fg,int muted,boolean light){}
 // Base palette and easing from EvaShadow2 EvaGlass and ShadowTabs.
 static final Theme[] THEMES={
  new Theme(0xff171225,0xff211933,0xff181428,0xca3d2c50,0xe027203c,0xe6543c70,0xec3e304f,0x9ca285ba,0xffd5b9ef,0xfff6edff,0xffc8b8d8,false),
  new Theme(0xff101521,0xff151d2b,0xff10151e,0xe027364f,0xe01d2635,0xe6384b68,0xec2c3a55,0xaa657995,0xffa5cbfa,0xffeef4ff,0xffb5c6e0,false),
  new Theme(0xfff6effc,0xffe9dff5,0xfff7f1f9,0xefffffff,0xeaf0e7f8,0xffdec9f0,0xffe8d7f0,0xaa9e85b6,0xff5d3b7f,0xff281b35,0xff564465,true)
 };
 static final int[] EVENT={0xffa88bd6,0xff77c9d2,0xffffad82,0xff91d8ab};
 static final String[] NAMES={"Феечка","Сумерки","Светлая"};
 final Context c;final Theme t;final int motion;
 DayGlass(Context c,int style,int motion){this.c=c;t=THEMES[Math.max(0,Math.min(THEMES.length-1,style))];this.motion=motion;}
 int dp(float d){return Math.round(c.getResources().getDisplayMetrics().density*d);}
 LinearLayout col(){LinearLayout v=new LinearLayout(c);v.setOrientation(LinearLayout.VERTICAL);return v;}
 GradientDrawable bg(){return new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{t.wall,t.lower,t.edge});}
 GradientDrawable face(int r,boolean on){
  GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,on?new int[]{t.active,t.activeLow}:new int[]{t.pane,t.paneLow});
  d.setCornerRadius(dp(r));d.setStroke(dp(1),on?t.accent:t.rim);return d;
 }
 RippleDrawable tap(int radius,boolean on){return new RippleDrawable(ColorStateList.valueOf(t.light?0x28694791:0x35efd8ff),face(radius,on),null);}
 TextView tx(String s,int sp,int color){TextView v=new TextView(c);v.setText(s);v.setTextSize(sp);v.setTextColor(color);return v;}
 TextView button(String s,boolean on){
  TextView v=tx(s,14,t.fg);v.setGravity(Gravity.CENTER);v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setPadding(dp(7),dp(6),dp(7),dp(6));
  v.setMinHeight(dp(48));v.setBackground(tap(18,on));v.setFocusable(true);return v;
 }
 void arrive(View v,int millis){
  if(motion==0||!ValueAnimator.areAnimatorsEnabled())return;
  v.setAlpha(0f);v.setTranslationY(dp(7));
  v.animate().alpha(1f).translationY(0).setDuration(motion==2?millis/2:millis)
    .setInterpolator(new PathInterpolator(.26f,.13f,.27f,1f)).start();
 }
 void edge(Activity a,View box,int gap){
  Window w=a.getWindow();w.setStatusBarColor(Color.TRANSPARENT);w.setNavigationBarColor(Color.TRANSPARENT);View decor=w.getDecorView();
  if(Build.VERSION.SDK_INT>=30){
   w.setDecorFitsSystemWindows(false);WindowInsetsController ic=w.getInsetsController();
   if(ic!=null)ic.setSystemBarsAppearance(t.light?WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS:0,
      WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
  }else{
   int f=View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
   if(t.light){f|=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;}decor.setSystemUiVisibility(f);
  }
  if(Build.VERSION.SDK_INT>=29)w.setNavigationBarContrastEnforced(false);
  box.setOnApplyWindowInsetsListener((v,i)->{
   int l,t0,r,b;
   if(Build.VERSION.SDK_INT>=30){var s=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());var k=i.getInsets(WindowInsets.Type.ime());l=s.left;t0=s.top;r=s.right;b=Math.max(s.bottom,k.bottom);}
   else{l=i.getSystemWindowInsetLeft();t0=i.getSystemWindowInsetTop();r=i.getSystemWindowInsetRight();b=i.getSystemWindowInsetBottom();}
   v.setPadding(l+gap,t0+gap,r+gap,b+gap);return i;
  });box.requestApplyInsets();
 }
}
