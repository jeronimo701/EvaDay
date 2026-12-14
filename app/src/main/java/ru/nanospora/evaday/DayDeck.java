package ru.nanospora.evaday;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.PathInterpolator;
import android.widget.*;

import java.util.function.Supplier;

/** Shadow 2 navigation geometry with native views; the buried area is not touchable. */
final class DayDeck extends FrameLayout {
 static final int EDGE=0, SLIDE=1, SOFT=2, FLIP=3, NONE=4;
 static final String MONTH_GRID="eva_day_month_grid";
 interface TabOpen {void open(int index,boolean swipe);}
 static final String[] MOTION={"Из-за края","Рабочие столы","Мягкая смена","Переворот 180°","Без перехода"};
 static final String[] EXPLAIN={
  "Задняя карточка выходит из-за края.", "Карточки сдвигаются, как рабочие столы.",
  "Плавное появление без движения по экрану.", "Одна карточка сменяется другой на ребре.", "Без движения и задержки."};
 private final MainActivity owner;private final DayGlass g;private final TabOpen open;
 private Surface current;
 private ValueAnimator animator;private int reveal;
 private boolean candidate,edgeStart;private int axis,from;private float atX,atY;private long since;
 private final Rect visible=new Rect();private final int[] rootPosition=new int[2];
 DayDeck(MainActivity a,DayGlass g,TabOpen open){
  super(a);this.owner=a;this.g=g;this.open=open;
  int width=a.getResources().getConfiguration().screenWidthDp;
  reveal=g.dp(width<=355?31:width>=630?45:37);
  setClipChildren(true);setClipToPadding(true);
 }
 private int dp(int d){return g.dp(d);}
 boolean busy(){return animator!=null;}
 void show(int target,boolean animate,boolean swipe,Supplier<View> content){
  if(current!=null&&current.section==target)return;
  if(busy())return;
  Surface old=current,newOne=new Surface(target,content.get());
  addView(newOne,new FrameLayout.LayoutParams(-1,-1));current=newOne;
  int style=owner.store.tabMotion();
  if(old==null||!animate||style==NONE||!ValueAnimator.areAnimatorsEnabled()||getWidth()<=0){
   if(old!=null)removeView(old);return;
  }
  int side=target==1?1:-1;int width=getWidth(),flipSide=TabGesture.flipDirection(target,swipe);
  newOne.edge.setEnabled(false);old.edge.setEnabled(false);
  old.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
  newOne.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
  float distance=style==FLIP?Math.max(dp(1250),width*1.8f):Math.max(dp(1180),width*1.9f);
  newOne.setCameraDistance(distance);old.setCameraDistance(distance);
  int speed=owner.store.motion();float factor=speed==2?.76f:speed==3?1.32f:1f;
  animator=ValueAnimator.ofFloat(0,1);
  animator.setDuration(Math.round((style==FLIP?560:style==EDGE?420:style==SLIDE?380:300)*factor));
  animator.setInterpolator(new PathInterpolator(.26f,.13f,.27f,1f));
  pose(style,side,flipSide,width,old,newOne,0);
  animator.addUpdateListener(k->pose(style,side,flipSide,width,old,newOne,(float)k.getAnimatedValue()));
  animator.addListener(new android.animation.AnimatorListenerAdapter(){
   @Override public void onAnimationEnd(android.animation.Animator ignored){
    animator=null;removeView(old);newOne.setAlpha(1);newOne.setTranslationX(0);newOne.setRotationY(0);newOne.setTranslationY(0);newOne.setScaleX(1);newOne.setScaleY(1);
    newOne.card.setTranslationX(0);newOne.edge.setTranslationX(0);newOne.edge.setEnabled(true);
    newOne.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
   }
  });
  animator.start();
 }
 private void pose(int style,int side,int flipSide,int w,Surface old,Surface n,float t){
  float back=1-t;
  if(style==SLIDE){
   old.setTranslationX(-side*w*t);n.setTranslationX(side*w*back);old.setAlpha(1);n.setAlpha(1);
  }else if(style==SOFT){
   old.setAlpha(1-t);n.setAlpha(t);old.setScaleX(1-.034f*t);old.setScaleY(1-.034f*t);
   n.setScaleX(.966f+.034f*t);n.setScaleY(.966f+.034f*t);
  }else if(style==FLIP){
   // Like ShadowDeck: rotate around Y, with a small lift as the card turns edge-on.
   flipFrame(old,flipSide,Math.min(1,t*2));
   flipFrame(n,-flipSide,Math.min(1,back*2));
  }else{
   old.setAlpha(back);n.setAlpha(t);old.card.setTranslationX(-side*dp(21)*t);
   n.card.setTranslationX(side*dp(26)*back);old.edge.setTranslationX(side*dp(5)*t);n.edge.setTranslationX(-side*dp(6)*back);
  }
 }
 private void flipFrame(Surface view,int side,float travel){
  view.setRotationY(side*90f*travel);
  view.setTranslationY(-dp(17)*travel);
  view.setScaleX(1+.018f*travel);view.setScaleY(1+.018f*travel);
  view.setAlpha(travel<.83f?1:Math.max(0,(1-travel)/.17f));
 }
 // 0: child handles normally; 1: cancel child once; 2: deck owns the gesture.
 int route(MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){
   axis=TabGesture.NONE;candidate=false;
   if(current==null||busy())return 0;
   float x=e.getRawX(),y=e.getRawY();
   View grid=current.findViewWithTag(MONTH_GRID);
   if(grid!=null&&contains(grid,x,y))return 0;
   current.getLocationOnScreen(rootPosition);
   float rel=x-rootPosition[0];
   edgeStart=contains(current.edge,x,y)&&(current.section==0?rel>getWidth()-reveal:rel<reveal);
   int[] area=new int[2];owner.getWindow().getDecorView().getLocationOnScreen(area);
   View win=owner.getWindow().getDecorView();
   if(!edgeStart&&(x-area[0]<dp(22)||area[0]+win.getWidth()-x<dp(22)))return 0;
   atX=x;atY=y;since=e.getEventTime();from=current.section;candidate=true;return 0;
  }
  if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL){
   boolean taken=axis==TabGesture.HORIZONTAL||axis==TabGesture.SIDE_UP;
   candidate=false;axis=TabGesture.NONE;return taken?2:0;
  }
  if(!candidate)return 0;
  float density=getResources().getDisplayMetrics().density,dx=(e.getRawX()-atX)/density,dy=(e.getRawY()-atY)/density;
  if(action==MotionEvent.ACTION_MOVE&&axis==TabGesture.NONE){
   axis=TabGesture.classify(from,dx,dy,edgeStart);
   if(axis==TabGesture.REJECT){candidate=false;return 0;}
   if(axis!=TabGesture.NONE)return 1;
  }
  if(action==MotionEvent.ACTION_UP){
   boolean taken=axis==TabGesture.HORIZONTAL||axis==TabGesture.SIDE_UP;
   boolean changed=taken&&!busy()&&current.section==from&&TabGesture.complete(axis,from,dx,dy,e.getEventTime()-since);
   candidate=false;axis=TabGesture.NONE;
   if(changed)open.open(TabGesture.other(from),true);
   return taken?2:0;
  }
  return axis==TabGesture.HORIZONTAL||axis==TabGesture.SIDE_UP?2:0;
 }
 private boolean contains(View v,float x,float y){
  if(!v.isShown()||!v.getGlobalVisibleRect(visible))return false;
  v.getRootView().getLocationOnScreen(rootPosition);
  return visible.contains((int)(x-rootPosition[0]),(int)(y-rootPosition[1]));
 }
 @Override public boolean onInterceptTouchEvent(MotionEvent e){return busy()||super.onInterceptTouchEvent(e);}
 @Override public boolean onTouchEvent(MotionEvent e){return busy()||super.onTouchEvent(e);}
 @Override protected void onDetachedFromWindow(){if(animator!=null){animator.removeAllListeners();animator.cancel();animator=null;}super.onDetachedFromWindow();}
 private final class Surface extends FrameLayout {
  final int section;final FrameLayout card;final Edge edge;
  Surface(int tab,View view){
   super(owner);
   section=tab;
   boolean right=tab==TabGesture.CALENDAR;
   int destination=TabGesture.other(tab);
   // Same staggered cards as Shadow 2. Only the exposed stripe can receive taps.
   releaseClipping(this);
   GradientDrawable rear=g.face(0,false);
   float round=dp(21);rear.setCornerRadii(right?new float[]{0,0,round,round,round,round,0,0}:new float[]{round,round,0,0,0,0,round,round});
   edge=new Edge(right,MainActivity.sectionTitle(destination));
   edge.setBackground(new RippleDrawable(ColorStateList.valueOf(0x35efd8ff),rear,null));
   edge.setOnClickListener(v->{if(!busy())open.open(destination,false);});
   FrameLayout.LayoutParams e=new FrameLayout.LayoutParams(reveal+dp(22),-1,right?Gravity.RIGHT:Gravity.LEFT);
   e.topMargin=dp(15);e.bottomMargin=dp(22);addView(edge,e);
   card=new FrameLayout(owner);
   card.setBackground(g.face(23,true));
   card.setOutlineProvider(new ViewOutlineProvider(){
    @Override public void getOutline(View v,android.graphics.Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),dp(23));}
   });
   card.setClipToOutline(true);card.setElevation(dp(4));
   GradientDrawable face=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{g.t.lower(),g.t.edge()});face.setCornerRadius(dp(23));face.setStroke(dp(1),g.t.rim());card.setBackground(face);
   FrameLayout.LayoutParams c=new FrameLayout.LayoutParams(-1,-1);
   c.leftMargin=right?0:reveal;c.rightMargin=right?reveal:0;c.bottomMargin=dp(4);
   card.addView(view,new FrameLayout.LayoutParams(-1,-1));addView(card,c);
   // The edge is geometrically behind but the front doesn't let blank taps through.
   card.setClickable(true);
  }
 }
 private void releaseClipping(ViewGroup v){v.setClipChildren(false);v.setClipToPadding(false);}
 private final class Edge extends View{
  final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final boolean right;final String title;
  Edge(boolean right,String name){
   super(owner);this.right=right;title=name;setContentDescription("Открыть "+name.toLowerCase(MainActivity.RU));
   setFocusable(true);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
   p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,15,getResources().getDisplayMetrics()));p.setColor(g.t.fg());
  }
  @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setClassName(Button.class.getName());}
  @Override protected void onDraw(Canvas c){
   super.onDraw(c);float px=right?getWidth()-reveal*.52f:reveal*.52f;
   Paint.FontMetrics f=p.getFontMetrics();c.save();c.translate(px,getHeight()*.46f);c.rotate(right?90:-90);
   c.drawText(title,-p.measureText(title)*.5f,-(f.ascent+f.descent)*.5f,p);c.restore();
  }
 }
}
