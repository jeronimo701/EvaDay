package ru.nanospora.evaday;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import java.time.ZoneId;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;

final class AlarmRuntime {
 static final String FIRE="ru.nanospora.evaday.FIRE", DELAY="ru.nanospora.evaday.DELAY", SKIP="ru.nanospora.evaday.SKIP";
 static final String ID="alarm_id", WHEN="alarm_when", OCCURRENCE="alarm_occurrence", SLOT="alarm_slot", TOKEN="alarm_token";
 static final String REMINDER_CHANNEL="eve_reminders_v1", RING_CHANNEL="eve_ring_v1";
 static final long MINUTE=60_000L, FIRE_WINDOW=90_000L;
 private static final String TAG="EvaDayAlarm";
 private static final String[] SLOTS={"ring","remind","snooze"};

 private AlarmRuntime(){}
 static boolean canSchedule(Context c){
  AlarmManager m=c.getSystemService(AlarmManager.class);
  return m!=null && (Build.VERSION.SDK_INT<31 || m.canScheduleExactAlarms());
 }
 static Intent exactSettings(Context c){
  return Build.VERSION.SDK_INT>=31 ? new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+c.getPackageName())) : new Intent(Settings.ACTION_SETTINGS);
 }
 static void requestExact(Context c){
  Intent i=exactSettings(c);if(!(c instanceof android.app.Activity))i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
  try{c.startActivity(i);}catch(android.content.ActivityNotFoundException ignored){}
 }

 private static SharedPreferences state(Context c){
  return c.createDeviceProtectedStorageContext().getSharedPreferences("alarm_runtime_v1",Context.MODE_PRIVATE);
 }
 private static String key(String slot,long id){return slot+"."+id;}
 private static String field(String key,String name){return key+"."+name;}
 private static String type(Intent i){return i.getStringExtra(SLOT);}
 private static boolean known(String slot){return "ring".equals(slot)||"remind".equals(slot)||"snooze".equals(slot);}
 private static Uri unique(String slot,long id){
  return Uri.EMPTY.buildUpon().scheme("evaday").authority("alarm").appendPath(slot).appendPath(Long.toString(id)).build();
 }
 private static Intent broadcast(Context c,String slot,long id){
  return new Intent(c,AlarmReceiver.class).setAction(FIRE).setData(unique(slot,id)).putExtra(ID,id).putExtra(SLOT,slot);
 }
 private static PendingIntent existing(Context c,String slot,long id){
  return PendingIntent.getBroadcast(c,0,broadcast(c,slot,id),PendingIntent.FLAG_NO_CREATE|PendingIntent.FLAG_IMMUTABLE);
 }
 private static void erase(SharedPreferences.Editor e,String k){
  e.remove(field(k,"when")).remove(field(k,"event")).remove(field(k,"token")).remove(field(k,"fingerprint"));
 }
 private static void cancel(Context c,String slot,long id){
  PendingIntent p=existing(c,slot,id);
  if(p!=null){AlarmManager m=c.getSystemService(AlarmManager.class);if(m!=null)m.cancel(p);p.cancel();}
  SharedPreferences sp=state(c);String k=key(slot,id);
  if(sp.contains(field(k,"when"))){SharedPreferences.Editor e=sp.edit();erase(e,k);e.commit();}
 }
 static PendingIntent edit(Context c,long id){
  Intent i=new Intent(c,MainActivity.class).setData(unique("edit",id)).putExtra("alarm_edit_id",id)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  return PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 private static long fingerprint(DayStore.Alarm a){
  // Alert timing must survive process death but never accidentally target an edited schedule.
  long h=17;h=h*31+a.minute();h=h*31+a.days();h=h*31+(a.enabled()?1:0);h=h*31+a.profileId();
  h=h*31+a.onceEpoch();h=h*31+a.baseSkipEpoch();return h;
 }
 private static boolean set(Context c,String slot,DayStore.Alarm a,long at,long occurrence,boolean force){
  long id=a.id();
  if(at<=0 || !canSchedule(c)){cancel(c,slot,id);return false;}
  SharedPreferences sp=state(c);String k=key(slot,id);long fp=fingerprint(a);
  if(!force && sp.getLong(field(k,"when"),0)==at && sp.getLong(field(k,"event"),0)==occurrence &&
     sp.getLong(field(k,"fingerprint"),0)==fp && existing(c,slot,id)!=null)return true;
  android.app.AlarmManager m=c.getSystemService(AlarmManager.class);
  long token;do{token=java.util.concurrent.ThreadLocalRandom.current().nextLong();}while(token==0);
  Intent i=broadcast(c,slot,id).putExtra(WHEN,at).putExtra(OCCURRENCE,occurrence).putExtra(TOKEN,token);
  // Cancel the previous identity so an already-dispatched PendingIntent cannot inherit new extras.
  PendingIntent old=existing(c,slot,id);
  if(old!=null){m.cancel(old);old.cancel();}
  if(!sp.edit().putLong(field(k,"when"),at).putLong(field(k,"event"),occurrence)
        .putLong(field(k,"token"),token).putLong(field(k,"fingerprint"),fp).commit())return false;
  PendingIntent p=PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE);
  try{
   if("remind".equals(slot))m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,p);
   else m.setAlarmClock(new AlarmManager.AlarmClockInfo(at,edit(c,id)),p);
   return true;
  }catch(SecurityException|IllegalStateException e){
   Log.w(TAG,"Exact alarm scheduling not available",e);
   cancel(c,slot,id);return false;
  }
 }

 static long next(Context c,DayStore.Alarm a,long after){
  if(a==null||!a.enabled())return 0;
  DayStore.Profile p=DayStore.get(c).profile(a.profileId());
  return AlarmRules.next(after,ZoneId.systemDefault(),a.minute()/60,a.minute()%60,a.days(),a.onceEpoch(),a.baseSkipEpoch(),p!=null&&p.workOnly());
 }
 private static long reminder(Context c,long event){
  if(event<=0)return 0;
  DayStore.Prefs p=DayStore.get(c).prefs();
  return AlarmRules.reminder(event,ZoneId.systemDefault(),p.remindMode(),p.remindMode()==1?p.remindValue():0,
        p.remindMode()==2?p.remindValue()/60:0,p.remindMode()==2?p.remindValue()%60:0);
 }
 static void reschedule(Context c){reschedule(c,false);}
 static synchronized void reschedule(Context source,boolean reset){
  Context c=source.getApplicationContext();
  long now=System.currentTimeMillis();
  DayStore d=DayStore.get(c);
  SharedPreferences sp=state(c);
  boolean allowed=canSchedule(c);
  HashSet<Long> active=new HashSet<>();
  for(DayStore.Alarm a:d.alarms()){
   if(!a.enabled()|| !allowed){for(String slot:SLOTS)cancel(c,slot,a.id());cancelReminder(c,a.id());continue;}
   active.add(a.id());
   long event=next(c,a,now);
   String rk=key("ring",a.id());
   long existing=sp.getLong(field(rk,"when"),0);
   // Do not remove a valid alarm within the delivery window merely because the activity resumed.
   boolean due=!reset && existing<=now && existing>now-FIRE_WINDOW &&
        sp.getLong(field(rk,"fingerprint"),0)==fingerprint(a);
   if(!due)set(c,"ring",a,event,event,reset);
   long estimate=reminder(c,due?existing:event);
   if(estimate<=0)cancelReminder(c,a.id());
   String nk=key("remind",a.id());
   long old=sp.getLong(field(nk,"when"),0);
   if(estimate>now)set(c,"remind",a,estimate,event,reset);
   else if(reset||old!=estimate||old<=now-FIRE_WINDOW||sp.getLong(field(nk,"fingerprint"),0)!=fingerprint(a))
    cancel(c,"remind",a.id());
   String sk=key("snooze",a.id());
   long snooze=sp.getLong(field(sk,"when"),0);
   if(snooze>now)set(c,"snooze",a,snooze,sp.getLong(field(sk,"event"),snooze),reset);
   else if(snooze>0 && (reset||snooze<=now-FIRE_WINDOW))cancel(c,"snooze",a.id());
  }
  for(String field:sp.getAll().keySet()){
   if(!field.endsWith(".when"))continue;
   String[] f=field.split("\\.");
   if(f.length!=3||!known(f[0]))continue;
   try{long id=Long.parseLong(f[1]);if(!active.contains(id)){cancel(c,f[0],id);cancelReminder(c,id);}}catch(NumberFormatException ignored){}
  }
  RingService.stopIfDisabled(c);
  DayWidget.refresh(c);
 }
 record WidgetAlarm(DayStore.Alarm alarm,long when,boolean snooze) {}
 static synchronized WidgetAlarm widgetAlarm(Context c,long now){
  if(!canSchedule(c))return null;
  DayStore d=DayStore.get(c);SharedPreferences sp=state(c);WidgetAlarm best=null;
  for(DayStore.Alarm a:d.alarms()){
   if(!a.enabled())continue;
   for(String slot:new String[]{"ring","snooze"}){
    String k=key(slot,a.id());long when=sp.getLong(field(k,"when"),0);
    if(when>now&&(best==null||when<best.when())&&sp.getLong(field(k,"fingerprint"),0)==fingerprint(a)&&existing(c,slot,a.id())!=null)
     best=new WidgetAlarm(a,when,"snooze".equals(slot));
   }
  }
  return best;
 }

 record Fire(String slot,long id,long when,long occurrence,DayStore.Alarm alarm) {}
 static synchronized Fire claim(Context c,Intent i){
  long id=i.getLongExtra(ID,-1), at=i.getLongExtra(WHEN,0), occurrence=i.getLongExtra(OCCURRENCE,0);
  long token=i.getLongExtra(TOKEN,0), now=System.currentTimeMillis();String slot=type(i);
  if(id<0||at<=0||token==0||!known(slot)||!unique(slot,id).equals(i.getData()))return null;
  SharedPreferences sp=state(c);String k=key(slot,id);
  if(sp.getLong(field(k,"token"),0)!=token||sp.getLong(field(k,"when"),0)!=at||
       sp.getLong(field(k,"event"),0)!=occurrence)return null;
  long fp=sp.getLong(field(k,"fingerprint"),0);
  cancel(c,slot,id);
  DayStore.Alarm a=DayStore.get(c).alarm(id);
  if(a==null||!a.enabled()||fingerprint(a)!=fp||now<at-2000||now-at>FIRE_WINDOW){
   reschedule(c,false);return null;
  }
  if(!"remind".equals(slot))DayWidget.refresh(c);return new Fire(slot,id,at,occurrence,a);
 }

 static synchronized boolean snooze(Context c,long id,long event){
  DayStore.Alarm a=DayStore.get(c).alarm(id);
  if(a==null||!a.enabled()||!canSchedule(c))return false;
  boolean saved=set(c,"snooze",a,System.currentTimeMillis()+10*MINUTE,event,true);if(saved)DayWidget.refresh(c);return saved;
 }
 static synchronized boolean validFire(Context c,Fire f){
  DayStore.Alarm a=DayStore.get(c).alarm(f.id());
  return a!=null && a.enabled() && fingerprint(a)==fingerprint(f.alarm());
 }
 static synchronized void complete(Context c,long id,long occurrence,boolean stopOneTime){
  DayStore d=DayStore.get(c);
  synchronized(d){
   DayStore.Alarm a=d.alarm(id);
   if(a==null)return;
   if(a.days()==0 && stopOneTime && a.onceEpoch()>0 && a.onceEpoch()<=System.currentTimeMillis() && a.onceEpoch()==occurrence){
    d.putAlarm(new DayStore.Alarm(a.id(),a.title(),a.minute(),a.days(),false,a.profileId(),0,0));
   }else if(a.days()!=0&&a.onceEpoch()==occurrence){
    d.putAlarm(new DayStore.Alarm(a.id(),a.title(),a.minute(),a.days(),a.enabled(),a.profileId(),0,a.baseSkipEpoch()));
   }
  }
  reschedule(c,false);
 }
 static synchronized void reminderAction(Context c,Intent i){
  long id=i.getLongExtra(ID,-1), target=i.getLongExtra(OCCURRENCE,0), now=System.currentTimeMillis();
  if(id<0||target<=now || !canSchedule(c))return;
  DayStore d=DayStore.get(c);
  synchronized(d){
   DayStore.Alarm a=d.alarm(id);
   if(a==null||!a.enabled()||next(c,a,now)!=target)return;
   boolean delay=DELAY.equals(i.getAction());
   long once=a.onceEpoch(),skip=a.baseSkipEpoch();
   if(a.days()==0){
    if(!delay)d.putAlarm(new DayStore.Alarm(a.id(),a.title(),a.minute(),0,false,a.profileId(),0,0));
    else d.putAlarm(new DayStore.Alarm(a.id(),a.title(),a.minute(),0,true,a.profileId(),target+10*MINUTE,0));
   }else{
    if(target!=once)skip=target;
    once=delay?target+10*MINUTE:target==once?0:once;
    d.putAlarm(new DayStore.Alarm(a.id(),a.title(),a.minute(),a.days(),true,a.profileId(),once,skip));
   }
  }
  cancelReminder(c,id);reschedule(c,false);
 }

 static String title(DayStore.Alarm a){
  return a==null||a.title()==null||a.title().trim().isEmpty()?"Будильник":a.title();
 }
 static void channels(Context c){
  NotificationManager m=c.getSystemService(NotificationManager.class);
  if(m==null)return;
  NotificationChannel n=new NotificationChannel(REMINDER_CHANNEL,"Напоминания о будильнике",NotificationManager.IMPORTANCE_DEFAULT);
  m.createNotificationChannel(n);
  NotificationChannel ring=new NotificationChannel(RING_CHANNEL,"Звонок будильника",NotificationManager.IMPORTANCE_HIGH);
  ring.setSound(null,null);ring.enableVibration(false);
  m.createNotificationChannel(ring);
 }
 private static PendingIntent action(Context c,String name,long id,long when){
  Intent i=new Intent(c,AlarmReceiver.class).setAction(name).setData(unique(name,id).buildUpon().appendPath(Long.toString(when)).build())
      .putExtra(ID,id).putExtra(OCCURRENCE,when);
  return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 private static String reminderTag(long id){return "remind."+id;}
 static void cancelReminder(Context c,long id){
  NotificationManager n=c.getSystemService(NotificationManager.class);
  if(n!=null)n.cancel(reminderTag(id),7);
 }
 static void showReminder(Context c,Fire f){
  if(f.occurrence()<=System.currentTimeMillis()||!validFire(c,f))return;
  if(Build.VERSION.SDK_INT>=33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
  channels(c);
  NotificationManager m=c.getSystemService(NotificationManager.class);
  if(m==null)return;
  String at=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(f.occurrence()));
  try{
   DayStore store=DayStore.get(c);
   DayStore.Profile p=store.profile(f.alarm().profileId());DayStore.Zone z=p==null?null:store.zone(p.zoneId());
   String detail=title(f.alarm())+(p==null?"":" · "+p.name())+(p==null||z==null||p.geoMode()==0?"":(p.geoMode()==1?" · только в зоне ":" · только вне зоны ")+z.name());
   m.notify(reminderTag(f.id()),7,new Notification.Builder(c,REMINDER_CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
     .setContentTitle("Будильник в "+at).setContentText(detail).setStyle(new Notification.BigTextStyle().bigText(detail)).setVisibility(Notification.VISIBILITY_PRIVATE).setCategory(Notification.CATEGORY_REMINDER)
     .setOngoing(false).setAutoCancel(true).setContentIntent(edit(c,f.id()))
     .setTimeoutAfter(Math.max(1000,f.occurrence()-System.currentTimeMillis()))
     .addAction(android.R.drawable.ic_input_add,"На 10 минут позже",action(c,DELAY,f.id(),f.occurrence()))
     .addAction(android.R.drawable.ic_menu_close_clear_cancel,"Пропустить",action(c,SKIP,f.id(),f.occurrence()))
     .addAction(android.R.drawable.ic_menu_edit,"Изменить время",edit(c,f.id())).build());
  }catch(SecurityException ignored){}
 }
}
