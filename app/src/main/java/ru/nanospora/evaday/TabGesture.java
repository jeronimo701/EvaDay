package ru.nanospora.evaday;

/** Gesture classification in dp, independent from layout or Android events. */
final class TabGesture {
 static final int NONE=0,HORIZONTAL=1,SIDE_UP=2,REJECT=3;
 static final int CALENDAR=0, ALARMS=1, TIMER=2;
 private TabGesture(){}
 static int other(int active){return active==CALENDAR?ALARMS:CALENDAR;}
 static int classify(int active,float dx,float dy,boolean edge){
  float x=Math.abs(dx),y=Math.abs(dy);
  if(edge&&dy<=-24&&x<y*.53f)return SIDE_UP;
  if(x>=24&&y<x*.49f)return (active==CALENDAR?dx<0:dx>0)?HORIZONTAL:REJECT;
  if(y>=28&&x<y*.70f)return REJECT; // Never steal an ordinary vertical page scroll.
  return NONE;
 }
 static boolean complete(int axis,int active,float dx,float dy,long ms){
  if(ms>1100||ms<0)return false;
  float x=Math.abs(dx),y=Math.abs(dy);
  if(axis==SIDE_UP)return dy<=-65&&x<y*.56f;
  return axis==HORIZONTAL&&x>=67&&y<x*.52f&&(active==CALENDAR?dx<0:dx>0);
 }
 // Match ShadowTabs: section selects the sign, swipe reverses it for that section.
 static int flipDirection(int target,boolean swipe){return (target==ALARMS||target==TIMER?1:-1)*(swipe?-1:1);}
}
