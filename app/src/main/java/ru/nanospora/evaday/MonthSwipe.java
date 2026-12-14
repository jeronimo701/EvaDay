package ru.nanospora.evaday;

import android.content.Context;
import android.view.*;
import android.widget.FrameLayout;
import java.util.function.IntConsumer;

/** Owns gestures only in the date matrix; taps and ordinary vertical scroll remain native. */
final class MonthSwipe extends FrameLayout {
 private final IntConsumer shift;private float x,y;private boolean tracking,drag;private long down;
 private final float scale;
 MonthSwipe(Context c,IntConsumer cb){super(c);shift=cb;scale=getResources().getDisplayMetrics().density;}
 @Override public boolean onInterceptTouchEvent(MotionEvent e){
  int action=e.getActionMasked();
  if(action==MotionEvent.ACTION_DOWN){x=e.getX();y=e.getY();tracking=true;drag=false;down=e.getEventTime();return false;}
  if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_UP){tracking=false;return false;}
  if(action==MotionEvent.ACTION_MOVE&&tracking){
   float dx=Math.abs(e.getX()-x),dy=Math.abs(e.getY()-y);
   if(dy>20*scale&&dy>dx){tracking=false;return false;}
   if(dx>=24*scale&&dy<dx*.55f){
    drag=true;getParent().requestDisallowInterceptTouchEvent(true);return true;
   }
  }
  return false;
 }
 @Override public boolean onTouchEvent(MotionEvent e){
  if(!drag)return super.onTouchEvent(e);
  if(e.getActionMasked()==MotionEvent.ACTION_CANCEL||e.getActionMasked()==MotionEvent.ACTION_POINTER_DOWN){
   tracking=false;drag=false;getParent().requestDisallowInterceptTouchEvent(false);return true;
  }
  if(e.getActionMasked()==MotionEvent.ACTION_UP){
   float dx=e.getX()-x,dy=e.getY()-y;boolean change=tracking&&e.getEventTime()-down<=1300&&Math.abs(dx)>=65*scale&&Math.abs(dy)<Math.abs(dx)*.58f;
   tracking=false;drag=false;getParent().requestDisallowInterceptTouchEvent(false);
   if(change)shift.accept(dx<0?1:-1);
  }
  return true;
 }
}
