package ru.nanospora.evaday;

import android.app.*;
import android.content.*;
import android.os.*;
import android.provider.Settings;

final class TimerRuntime {
 static final int IDLE=0,RUNNING=1,PAUSED=2,DONE=3;
 static final long MAX=86_399_000L;
 static final String FIRE="ru.nanospora.evaday.TIMER_FIRE", STOP="ru.nanospora.evaday.TIMER_STOP";
 private static final String KEY="timer_v1";
 record State(int phase,long duration,long left,long deadline,long wall,int boot,long token) {}
 private static SharedPreferences prefs(Context c){return c.createDeviceProtectedStorageContext().getSharedPreferences(KEY,Context.MODE_PRIVATE);}
 static State get(Context c){
  var p=prefs(c);
  return new State(p.getInt("phase",IDLE),p.getLong("duration",300_000),p.getLong("left",0),
   p.getLong("deadline",0),p.getLong("wall",0),p.getInt("boot",-1),p.getLong("token",0));
 }
 private static boolean save(Context c,State s){
  return prefs(c).edit().putInt("phase",s.phase()).putLong("duration",s.duration()).putLong("left",s.left())
   .putLong("deadline",s.deadline()).putLong("wall",s.wall()).putInt("boot",s.boot()).putLong("token",s.token()).commit();
 }
 private static int boot(Context c){
  try{return Settings.Global.getInt(c.getContentResolver(),Settings.Global.BOOT_COUNT,-1);}
  catch(RuntimeException ignored){return -1;}
 }
 static long left(Context c,State s){
  if(s.phase()==PAUSED)return s.left();
  if(s.phase()!=RUNNING)return 0;
  boolean same=s.boot()==boot(c);
  return Math.max(0,Math.min(s.duration(),same?s.deadline()-SystemClock.elapsedRealtime():s.wall()-System.currentTimeMillis()));
 }
 private static PendingIntent op(Context c,long token,int flags){
  return PendingIntent.getBroadcast(c,672,new Intent(c,TimerReceiver.class).setAction(FIRE).putExtra("token",token),
   PendingIntent.FLAG_IMMUTABLE|flags);
 }
 private static boolean schedule(Context c,State s){
  if(!AlarmRuntime.canSchedule(c))return false;
  try{
   var m=c.getSystemService(AlarmManager.class);
   if(m==null)return false;
   m.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,s.deadline(),op(c,s.token(),PendingIntent.FLAG_UPDATE_CURRENT));
   return true;
  }catch(RuntimeException ignored){return false;}
 }
 private static void remove(Context c){
  var i=op(c,0,PendingIntent.FLAG_NO_CREATE);var m=c.getSystemService(AlarmManager.class);
  if(i!=null){if(m!=null)m.cancel(i);i.cancel();}
 }
 private static State idle(State s,int phase,long left){
  return new State(phase,s.duration(),left,0,0,-1,0);
 }
 static synchronized boolean start(Context c,long duration){
  if(duration<1000||duration>MAX)return false;
  State cur=get(c);if(cur.phase()==RUNNING)return false;
  State base=new State(IDLE,duration,0,0,0,-1,0);
  return startAt(c,base,duration);
 }
 static synchronized boolean resume(Context c){
  State s=get(c);
  return s.phase()==PAUSED&&startAt(c,s,Math.max(1_000,s.left()));
 }
 private static boolean startAt(Context c,State s,long wait){
  if(!AlarmRuntime.canSchedule(c))return false;
  long now=SystemClock.elapsedRealtime();
  State next=new State(RUNNING,s.duration(),0,now+wait,System.currentTimeMillis()+wait,boot(c),System.nanoTime());
  if(!save(c,next))return false;
  if(schedule(c,next)){TimerSignal.stop(c);return true;}
  remove(c);save(c,s);return false;
 }
 static synchronized void pause(Context c){
  State s=get(c);long left=left(c,s);
  if(s.phase()!=RUNNING||left<=0)return;
  if(save(c,idle(s,PAUSED,left)))remove(c);
 }
 static synchronized void reset(Context c){
  State s=get(c);if(save(c,idle(s,IDLE,0)))remove(c);TimerSignal.stop(c);
 }
 static synchronized void fire(Context c,long token){
  State s=get(c);
  if(s.phase()!=RUNNING||s.token()!=token||left(c,s)>500)return;
  if(save(c,idle(s,DONE,0))){remove(c);TimerSignal.start(c);}
 }
 static synchronized void restoreIfLost(Context c){
  if(get(c).phase()==RUNNING&&op(c,0,PendingIntent.FLAG_NO_CREATE)==null)recover(c);
 }
 static synchronized void recover(Context c){
  State s=get(c);if(s.phase()!=RUNNING)return;
  long remaining=left(c,s);
  if(remaining==0){
   // A recently expired timer may notify after reboot. Never sound an old timer hours later.
   long late=(s.boot()==boot(c)?SystemClock.elapsedRealtime()-s.deadline():System.currentTimeMillis()-s.wall());
   if(late<=300_000){
    long instant=SystemClock.elapsedRealtime()+500;
    State retry=new State(RUNNING,s.duration(),0,instant,System.currentTimeMillis()+500,boot(c),s.token());
    if(!save(c,retry)||!schedule(c,retry))save(c,idle(s,DONE,0));
   }
   else if(save(c,idle(s,DONE,0)))remove(c);
   return;
  }
  long now=SystemClock.elapsedRealtime();
  State fixed=new State(RUNNING,s.duration(),0,now+remaining,System.currentTimeMillis()+remaining,boot(c),s.token());
  if(save(c,fixed)&&!schedule(c,fixed)){remove(c);save(c,idle(s,PAUSED,remaining));}
 }
}
