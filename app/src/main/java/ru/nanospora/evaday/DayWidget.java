package ru.nanospora.evaday;

import android.Manifest;
import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.CalendarContract.*;
import android.widget.RemoteViews;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Read-only view of the schedule. Never creates or shifts an alarm. */
public final class DayWidget extends AppWidgetProvider {
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static final Executor IO=Executors.newSingleThreadExecutor();
 private static boolean queued;
 private record Event(String title,LocalDate day,long rank,long epoch,boolean allDay) {}
 @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){
  PendingResult result=goAsync(); AtomicBoolean finished=new AtomicBoolean();
  Runnable finish=()->{if(finished.compareAndSet(false,true))result.finish();};
  MAIN.postDelayed(finish,8500);
  Context app=c.getApplicationContext();
  IO.execute(()->{try{update(app);}catch(RuntimeException ignored){}finally{MAIN.removeCallbacks(finish);finish.run();}});
 }
 @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){onUpdate(c,m,new int[]{id});}
 static void refresh(Context source){
  Context c=source.getApplicationContext();
  // Coalesce multiple edits. Immediate local updates don't require a new alarm or network job.
  MAIN.post(()->{if(queued)return;queued=true;MAIN.postDelayed(()->{
   queued=false;
   try{if(ids(c).length!=0)IO.execute(()->{try{update(c);}catch(RuntimeException ignored){}});}
   catch(RuntimeException ignored){}
  },180);});
 }
 private static ComponentName provider(Context c){return new ComponentName(c,DayWidget.class);}
 private static int[] ids(Context c){return AppWidgetManager.getInstance(c).getAppWidgetIds(provider(c));}
 static void pin(Context c){
  AppWidgetManager manager=AppWidgetManager.getInstance(c);
  boolean launch=false;
  try{launch=Build.VERSION.SDK_INT>=26&&manager.isRequestPinAppWidgetSupported()&&manager.requestPinAppWidget(provider(c),null,null);}
  catch(RuntimeException ignored){}
  if(!launch)android.widget.Toast.makeText(c,"Зажми пустое место на рабочем столе → Виджеты → День Евы.",android.widget.Toast.LENGTH_LONG).show();
 }
 private static String format(long ms,ZoneId zone){
  var datetime=Instant.ofEpochMilli(ms).atZone(zone);
  LocalDate today=LocalDate.now(zone), day=datetime.toLocalDate();
  String date=day.equals(today)?"Сегодня":day.equals(today.plusDays(1))?"Завтра":MainActivity.DATE.format(datetime);
  return date+" · "+MainActivity.TIME.format(datetime);
 }
 private static String eventWhen(Event e,ZoneId z){
  if(!e.allDay())return format(e.epoch(),z);
  LocalDate d=LocalDate.now(z);
  return (e.day().equals(d)?"Сегодня":e.day().equals(d.plusDays(1))?"Завтра":MainActivity.DATE.format(e.day()))+" · весь день";
 }
 private static Event pick(Event oldest,Event item){return oldest==null||item.rank()<oldest.rank()?item:oldest;}
 private static Event local(Context c,long time,ZoneId zone){
  Event best=null;
  for(DayStore.Event entry:DayStore.get(c).events())try{
   LocalDate date=LocalDate.parse(entry.date());
   int minute=entry.minute(); if(minute < -1 || minute >=1440)continue;
   boolean allDay=minute<0;
   long start=(allDay?date.atStartOfDay(zone):date.atTime(minute/60,minute%60).atZone(zone)).toInstant().toEpochMilli();
   long rank=allDay?date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()-1:start;
   if(rank<time)continue;
   best=pick(best,new Event(entry.title(),date,rank,start,allDay));
  }catch(DateTimeException ignored){}
  return best;
 }
 private static Event linked(Context c,long now,ZoneId zone,Event best){
  if(c.checkSelfPermission(Manifest.permission.READ_CALENDAR)!=PackageManager.PERMISSION_GRANTED)return best;
  long calendar=CalendarLink.selected(c);
  if(calendar<=0)return best;
  Uri.Builder b=Instances.CONTENT_URI.buildUpon();
  ContentUris.appendId(b,now-2*86400000L);ContentUris.appendId(b,now+31*86400000L);
  String[] fields={Instances.BEGIN,Instances.END,Instances.TITLE,Instances.ALL_DAY};
  String filter=Instances.CALENDAR_ID+"=? AND ("+Instances.STATUS+" IS NULL OR "+Instances.STATUS+"!=?)";
  String[] args={String.valueOf(calendar),String.valueOf(Events.STATUS_CANCELED)};
  CancellationSignal signal=new CancellationSignal();
  Runnable limit=()->signal.cancel();
  MAIN.postDelayed(limit,2200);
  try(Cursor x=c.getContentResolver().query(b.build(),fields,filter,args,Instances.BEGIN+" ASC",signal)){
   if(x!=null)for(int seen=0;seen<1800&&x.moveToNext();seen++){
    long start=x.getLong(0); boolean allDay=x.getInt(3)!=0;
    LocalDate d=Instant.ofEpochMilli(start).atZone(allDay?ZoneOffset.UTC:zone).toLocalDate();
    long rank=start;
    if(allDay){
     LocalDate current=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
     long end=x.getLong(1);LocalDate last=Instant.ofEpochMilli(Math.max(start,end-1)).atZone(ZoneOffset.UTC).toLocalDate();
     if(d.isBefore(current)&&!last.isBefore(current))d=current;
     rank=d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()-1;
    }
    if(rank>=now)best=pick(best,new Event(x.getString(2),d,rank,start,allDay));
   }
  }catch(RuntimeException ignored){}finally{MAIN.removeCallbacks(limit);}
  return best;
 }
 private static PendingIntent open(Context c,boolean alarm,Event event){
  Intent i=new Intent(c,MainActivity.class).setData(Uri.parse("evaday://widget/"+(alarm?"alarms":"calendar")))
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  if(alarm)i.putExtra("show_alarms",true);
  else{
   i.putExtra("show_calendar",true);
   if(event!=null)i.putExtra("event_begin",event.day().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
  }
  return PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 private static String title(String s){return s==null||s.trim().isEmpty()?"Без названия":s;}
 private static void update(Context c){
  int[] ids=ids(c);if(ids.length==0)return;
  UserManager um=c.getSystemService(UserManager.class);
  if(um!=null&&!um.isUserUnlocked())return;
  long now=System.currentTimeMillis();ZoneId zone=ZoneId.systemDefault();
  Event event=linked(c,now,zone,local(c,now,zone));
  AlarmRuntime.WidgetAlarm alarm=AlarmRuntime.widgetAlarm(c,System.currentTimeMillis());
  RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.day_widget);
  var theme=new DayGlass(c,DayStore.get(c).theme(),0).t;
  v.setInt(R.id.widget_root,"setBackgroundResource",theme.light()?R.drawable.widget_light:R.drawable.widget_dark);
  v.setTextColor(R.id.widget_title,theme.accent());
  for(int id:new int[]{R.id.widget_event,R.id.widget_alarm})v.setTextColor(id,theme.fg());
  for(int id:new int[]{R.id.widget_event_time,R.id.widget_alarm_time})v.setTextColor(id,theme.muted());
  v.setTextViewText(R.id.widget_event,event==null?"Нет ближайших событий":title(event.title()));
  v.setTextViewText(R.id.widget_event_time,event==null?"Открыть календарь":eventWhen(event,zone));
  v.setTextViewText(R.id.widget_alarm,alarm==null?"Будильник":AlarmRuntime.title(alarm.alarm()));
  v.setTextViewText(R.id.widget_alarm_time,alarm==null?(AlarmRuntime.canSchedule(c)?"Не запланирован":"Нет разрешения на точный звонок"):
      format(alarm.when(),zone)+(alarm.snooze()?" · отложен":alarm.alarm().days()!=0&&alarm.alarm().onceEpoch()==alarm.when()?" · разовый сдвиг":""));
  v.setOnClickPendingIntent(R.id.widget_event_box,open(c,false,event));
  v.setOnClickPendingIntent(R.id.widget_alarm_box,open(c,true,null));
  AppWidgetManager.getInstance(c).updateAppWidget(ids,v);
 }
}
