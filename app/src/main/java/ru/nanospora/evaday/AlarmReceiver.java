package ru.nanospora.evaday;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.util.Log;
import java.util.ArrayList;
import java.util.List;

public final class AlarmReceiver extends BroadcastReceiver {
 private static final String TAG="EvaDayAlarm";
 private static final long QUICK_AGE=120_000L, LOCATION_WAIT=5000L;
 @Override public void onReceive(Context source,Intent i){
  if(i==null||i.getAction()==null)return;
  Context c=source.getApplicationContext();
  try{
   switch(i.getAction()){
    case AlarmRuntime.FIRE:
     AlarmRuntime.Fire f=AlarmRuntime.claim(c,i);
     if(f==null)return;
     if("remind".equals(f.slot())){AlarmRuntime.showReminder(c,f);return;}
     AlarmRuntime.cancelReminder(c,f.id());
     DayStore d=DayStore.get(c);
     DayStore.Profile p=d.profile(f.alarm().profileId());
     DayStore.Zone z=p==null?null:d.zone(p.zoneId());
     if(z==null||p.geoMode()==0){resolve(c,f,null);return;}
     locate(c,f,z);return;
    case AlarmRuntime.DELAY:case AlarmRuntime.SKIP:
     AlarmRuntime.reminderAction(c,i);return;
    case Intent.ACTION_LOCKED_BOOT_COMPLETED:case Intent.ACTION_BOOT_COMPLETED:case Intent.ACTION_USER_UNLOCKED:
    case Intent.ACTION_MY_PACKAGE_REPLACED:case Intent.ACTION_TIME_CHANGED:case Intent.ACTION_TIMEZONE_CHANGED:
    case "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED":
     AlarmRuntime.reschedule(c,true);return;
    default:return;
   }
  }catch(RuntimeException e){Log.w(TAG,"Alarm event could not be processed",e);}
 }
 private static long age(Location x){
  long nanos=x.getElapsedRealtimeNanos();
  return nanos<=0?Long.MAX_VALUE:(SystemClock.elapsedRealtimeNanos()-nanos)/1_000_000L;
 }
 private static boolean viable(Location x,long limit){
  return x!=null&&x.hasAccuracy()&&Float.isFinite(x.getAccuracy())&&x.getAccuracy()>=0&&
        age(x)>=0&&age(x)<=limit&&Double.isFinite(x.getLatitude())&&Double.isFinite(x.getLongitude());
 }
 private static boolean confident(Location x,DayStore.Zone z){
  if(!viable(x,QUICK_AGE)||z.radius()<1 || x.getAccuracy()>Math.max(100,z.radius()/2f))return false;
  float[] meters=new float[1];
  Location.distanceBetween(x.getLatitude(),x.getLongitude(),z.lat(),z.lon(),meters);
  return Math.abs(meters[0]-z.radius())>x.getAccuracy();
 }
 private void locate(Context c,AlarmRuntime.Fire f,DayStore.Zone z){
  LocationManager lm=c.getSystemService(LocationManager.class);
  boolean fine=c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;
  boolean permitted=fine||c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
  UserManager users=c.getSystemService(UserManager.class);
  if(!permitted||lm==null||(users!=null&&!users.isUserUnlocked())){resolve(c,f,null);return;}
  List<String> providers=new ArrayList<>();
  Location best=null;
  try{
   for(String name:lm.getProviders(true)){
    if("passive".equals(name)||(!fine&&"gps".equals(name)))continue;
    providers.add(name);
    try{
     Location x=lm.getLastKnownLocation(name);
     if(viable(x,QUICK_AGE)&&(best==null||x.getAccuracy()<best.getAccuracy()))best=x;
    }catch(SecurityException|IllegalArgumentException ignored){}
   }
  }catch(RuntimeException ignored){}
  if(viable(best,QUICK_AGE)&&confident(best,z)){resolve(c,f,best);return;}
  if(Build.VERSION.SDK_INT<30||providers.isEmpty()){resolve(c,f,confident(best,z)?best:null);return;}
  PendingResult result=goAsync();
  Handler h=new Handler(Looper.getMainLooper());
  final Location[] cand={best};
  final boolean[] done={false};
  final ArrayList<CancellationSignal> requests=new ArrayList<>();
  Runnable decide=()->{
   if(done[0])return;
   done[0]=true;
   for(CancellationSignal request:requests)try{request.cancel();}catch(RuntimeException ignored){}
   try{resolve(c,f,confident(cand[0],z)?cand[0]:null);}finally{result.finish();}
  };
  h.postDelayed(decide,LOCATION_WAIT);
  boolean started=false;
  for(String name:providers){
   if(requests.size()>=3)break;
   CancellationSignal s=new CancellationSignal();
   try{
    lm.getCurrentLocation(name,s,c.getMainExecutor(),x->{
     if(done[0]||!viable(x,QUICK_AGE))return;
     if(confident(x,z)){
      cand[0]=x;h.removeCallbacks(decide);decide.run();
     }else if(cand[0]==null||!viable(cand[0],QUICK_AGE)||x.getAccuracy()<cand[0].getAccuracy())cand[0]=x;
    });
    requests.add(s);started=true;
   }catch(RuntimeException ignored){}
  }
  if(!started){h.removeCallbacks(decide);decide.run();}
 }
 private static void resolve(Context c,AlarmRuntime.Fire f,Location x){
  try{
   if(!AlarmRuntime.validFire(c,f))return;
   DayStore d=DayStore.get(c);
   DayStore.Profile p=d.profile(f.alarm().profileId());
   DayStore.Zone z=p==null?null:d.zone(p.zoneId());
   boolean geoAlarm=z!=null&&p.geoMode()!=0;
   boolean normalSlot=!"snooze".equals(f.slot());
   // A snooze is an explicit action on an alarm that already rang, so do not gate it again.
   boolean ring=!geoAlarm||!normalSlot||AlarmRules.shouldRing(p.geoMode(),z.lat(),z.lon(),z.radius(),
        x==null?null:x.getLatitude(),x==null?null:x.getLongitude(),x==null?null:(double)x.getAccuracy());
   if(ring){
    Intent i=new Intent(c,RingService.class).setAction(RingService.PLAY)
      .putExtra(AlarmRuntime.ID,f.id()).putExtra(AlarmRuntime.WHEN,f.when()).putExtra(AlarmRuntime.OCCURRENCE,f.occurrence());
    c.startForegroundService(i);
   }
   AlarmRuntime.complete(c,f.id(),f.occurrence(),!ring);
  }catch(RuntimeException e){
   Log.w(TAG,"Alarm could not be played",e);
   AlarmRuntime.complete(c,f.id(),f.occurrence(),true);
  }
 }
}
