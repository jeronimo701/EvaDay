package ru.nanospora.evaday;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class MainActivity extends Activity {
 static final Locale RU=Locale.forLanguageTag("ru-RU");
 static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm",RU), DATE=DateTimeFormatter.ofPattern("d MMMM",RU);
 DayStore store;DayGlass glass;DayEditors edit; DayCalendar calendar; CalendarLink calendars;
 private Intent pendingExternal;
 int tab; LocalDate selected=LocalDate.now(); YearMonth month=YearMonth.now();
 private LinearLayout shell,body;private DayDeck deck;private TextView screenTitle; private long pendingEdit=-1;private boolean resumed;
 private final Handler timer=new Handler(Looper.getMainLooper());
 static final int CHOOSE_AUDIO=201, LOCATION=202, CHOOSE_AUDIO_FOLDER=207;
 @Override public void onCreate(Bundle b){
  store=DayStore.get(this);if(store.theme()==2)setTheme(R.style.DayLight);
  super.onCreate(b);
  if(b!=null){tab=b.getInt("tab");pendingEdit=b.getLong("pendingEdit",-1);try{
   selected=LocalDate.parse(b.getString("day"));month=YearMonth.parse(b.getString("month"));}catch(Exception ignored){}
  }
  glass=new DayGlass(this,store.theme(),store.motion());edit=new DayEditors(this);edit.restoreZoneMap(b);calendars=new CalendarLink(this);calendar=new DayCalendar(this);if(b!=null)calendar.exportYear=b.getInt("exportYear");
  incoming(getIntent());render();
 }
 @Override protected void onNewIntent(Intent i){
  super.onNewIntent(i);setIntent(i);
  if(i.getData()!=null&&"evaday".equals(i.getData().getScheme())&&"widget".equals(i.getData().getAuthority()))edit.dismissSettings();
  if(i.getBooleanExtra("show_timer",false))edit.dismissSettings();
  incoming(i);if(resumed){render();handlePending();}
 }
 private void incoming(Intent i){
 boolean toTimer=i!=null&&i.getBooleanExtra("show_timer",false);if(toTimer)i.removeExtra("show_timer");
 if(i!=null&&i.getBooleanExtra("show_alarms",false)){
  tab=toTimer?TabGesture.TIMER:TabGesture.ALARMS;if(i.hasExtra("new_min")||i.hasExtra("new_alarm"))pendingExternal=new Intent(i);
  i.removeExtra("show_alarms");i.removeExtra("new_min");i.removeExtra("new_alarm");
 }
 if(i!=null&&i.getBooleanExtra("show_calendar",false)){
  tab=0;long stamp=i.getLongExtra("event_begin",0);
  ZoneId zone=i.getBooleanExtra("event_all_day",false)?ZoneOffset.UTC:ZoneId.systemDefault();
  if(stamp>0){selected=Instant.ofEpochMilli(stamp).atZone(zone).toLocalDate();month=YearMonth.from(selected);}
  if(i.getBooleanExtra("new_calendar_event",false))pendingExternal=new Intent(i);
  i.removeExtra("show_calendar");i.removeExtra("new_calendar_event");
 }
 if(i!=null&&i.hasExtra("alarm_edit_id")){
  pendingEdit=i.getLongExtra("alarm_edit_id",-1);i.removeExtra("alarm_edit_id");tab=1;
 }}
 @Override protected void onResume(){
  super.onResume();resumed=true; safeSchedule();TimerRuntime.restoreIfLost(this);render();handlePending();DayWidget.refresh(this);
 }
 private void handlePending(){
  Intent i=pendingExternal;pendingExternal=null;
  if(i!=null&&i.getBooleanExtra("new_calendar_event",false)){
   long stamp=i.getLongExtra("event_begin",0);int min=-1;
   if(stamp>0&&!i.getBooleanExtra("event_all_day",false)){var time=Instant.ofEpochMilli(stamp).atZone(ZoneId.systemDefault());min=time.getHour()*60+time.getMinute();}
   String t=i.getStringExtra("event_title");calendar.incoming(new DayStore.Event(0,t==null?"":t,selected.toString(),min,0));return;
  }
  if(i!=null&&i.hasExtra("new_min")){
   edit.alarmIncoming(new DayStore.Alarm(0,i.getStringExtra("new_alarm_name"),i.getIntExtra("new_min",0),i.getIntExtra("new_days",0),true,0,i.getLongExtra("new_epoch",0),0));return;
  }
  if(i!=null&&i.hasExtra("new_alarm")){edit.alarm(null);return;}
  if(pendingEdit<0)return;long id=pendingEdit;pendingEdit=-1;
  DayStore.Alarm a=store.alarm(id);if(a==null){say("Будильник больше не существует");return;}
  edit.adjust(a);
 }
 @Override protected void onPause(){super.onPause();resumed=false;timer.removeCallbacksAndMessages(null);}
 @Override protected void onSaveInstanceState(Bundle b){
  super.onSaveInstanceState(b);b.putInt("tab",tab);b.putString("day",selected.toString());b.putString("month",month.toString());b.putLong("pendingEdit",pendingEdit);b.putInt("exportYear",calendar.exportYear);edit.saveZoneMap(b);
 }
 void safeSchedule(){try{AlarmRuntime.reschedule(this);}catch(RuntimeException e){say("Не удалось обновить системное расписание");}}
 void changed(){safeSchedule();render();}
 long next(DayStore.Alarm a,long after){
  if(!a.enabled())return 0;
  DayStore.Profile p=store.profile(a.profileId());
  return AlarmRules.next(after,ZoneId.systemDefault(),a.minute()/60,a.minute()%60,a.days(),a.onceEpoch(),a.baseSkipEpoch(),p!=null&&p.workOnly());
 }
 DayStore.Alarm preview(){
  DayStore.Alarm best=null;long due=Long.MAX_VALUE,now=System.currentTimeMillis();
  for(DayStore.Alarm a:store.alarms()){
   long d=next(a,now);if(d>0&&d<due){due=d;best=a;}
  }return best;
 }
 String description(DayStore.Alarm a) {
  DayStore.Profile p=store.profile(a.profileId());if(p==null)return "Без профиля · звонит везде";
  DayStore.Zone z=store.zone(p.zoneId());String zone=z==null||p.geoMode()==0?"везде":(p.geoMode()==2?"вне зоны ":"в зоне ")+z.name();
  return p.name()+" · "+zone+(p.workOnly()?" · только рабочие дни":"");
 }
 String nextSentence(DayStore.Alarm a,long n){
  if(n<=0)return a.enabled()?"Нет ближайшего звонка":"Выключен";
  if(!AlarmRuntime.canSchedule(this))return "Не запланирован · нет разрешения";
  ZonedDateTime z=Instant.ofEpochMilli(n).atZone(ZoneId.systemDefault());
  String d=z.toLocalDate().equals(LocalDate.now())?"Сегодня":z.toLocalDate().equals(LocalDate.now().plusDays(1))?"Завтра":DATE.format(z);
  return d+" в "+TIME.format(z)+(a.days()!=0&&n==a.onceEpoch()?" · разово":"");
 }
 void render(){
  shell=glass.col();shell.setBackground(glass.bg());shell.setGravity(Gravity.CENTER_HORIZONTAL);setContentView(shell);glass.edge(this,shell,dp(14));
  body=glass.col();body.setFocusableInTouchMode(true);body.requestFocus();
  shell.addView(body,new LinearLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels-dp(28),dp(920)),-1));
  LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);body.addView(header);
  LinearLayout wordmark=glass.col();wordmark.setPadding(dp(4),dp(3),dp(5),dp(8));header.addView(wordmark,new LinearLayout.LayoutParams(0,-2,1));
  TextView mark=glass.tx("✦  День Евы",12,glass.t.accent());mark.setLetterSpacing(.18f);wordmark.addView(mark);
  screenTitle=glass.tx(sectionTitle(tab),27,glass.t.fg());screenTitle.setTypeface(Typeface.DEFAULT,Typeface.BOLD);screenTitle.setMaxLines(1);screenTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);wordmark.addView(screenTitle);
  TextView opts=glass.button("Настройки",false);header.addView(opts,new LinearLayout.LayoutParams(-2,-2));opts.setOnClickListener(v->edit.settings());
  deck=new DayDeck(this,glass,this::switchTab);
  LinearLayout.LayoutParams placement=new LinearLayout.LayoutParams(-1,0,1);placement.topMargin=dp(4);
  body.addView(deck,placement);deck.show(tab,false,false,()->page(tab));
 }
 static String sectionTitle(int n){return n==0?"Календарь":n==1?"Будильники":"Таймер";}
 void switchTab(int n){switchTab(n,false);}
 void switchTab(int n,boolean swipe){
  if(n==tab||deck==null||deck.busy())return;
  tab=n;screenTitle.setText(sectionTitle(n));deck.show(n,true,swipe,()->page(n));
 }
 @Override public boolean dispatchTouchEvent(MotionEvent event){
  DayDeck d=deck;int status=d==null?0:d.route(event);
  if(status==1){
   MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
   try{super.dispatchTouchEvent(cancel);}finally{cancel.recycle();}
   return true;
  }
  if(status==2)return true;
  return super.dispatchTouchEvent(event);
 }
 private ScrollView page(int n){
  ScrollView scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setFillViewport(true);
  LinearLayout contents=glass.col();contents.setPadding(dp(n==0?8:6),dp(n==0?0:2),dp(n==0?8:6),dp(12));scroll.addView(contents,new ScrollView.LayoutParams(-1,-2));
  if(n==0)calendar.render(contents);else if(n==1)alarmPage(contents);else new TimerPanel(this).renderPage(contents);
  return scroll;
 }
 private void alarmPage(LinearLayout out){
  if(!AlarmRuntime.canSchedule(this)){
   LinearLayout p=panel(out,false);label(p,"Точные будильники не разрешены",17,true);
   label(p,"Без этого разрешения приложение не обещает звонок по времени.",13,false);
   action(p,"Разрешить точные будильники",true,()->{
    try{startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));}catch(Exception e){say("Открой системные настройки приложения");}
   });
  }
  row(out,6,new String[]{"Добавить","Профили","Места"},-1,n->{if(n==0)edit.alarm(null);else if(n==1)edit.profiles();else edit.zones();});
  List<DayStore.Alarm> alarms=store.alarms();
  if(alarms.isEmpty()){
   LinearLayout p=panel(out,false);label(p,"Будильников пока нет",19,true);
   label(p,"Добавь разовый звонок или выбери профиль для постоянного расписания.",14,false);
  }
  for(DayStore.Alarm a:alarms){
   LinearLayout p=panel(out,a.enabled());p.setBackground(glass.tap(19,a.enabled()));p.setOnClickListener(v->menu(a));p.setFocusable(true);
   LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);p.addView(line,new LinearLayout.LayoutParams(-1,-2));
   TextView time=glass.tx(time(a.minute()),29,glass.t.fg());time.setTypeface(Typeface.DEFAULT,Typeface.BOLD);line.addView(time,new LinearLayout.LayoutParams(0,-2,1));
   TextView state=glass.button(a.enabled()?"Вкл":"Выкл",a.enabled());state.setContentDescription(a.enabled()?"Выключить "+a.title():"Включить "+a.title());
   line.addView(state,new LinearLayout.LayoutParams(dp(62),-2));state.setOnClickListener(v->edit.toggle(a));
   label(p,a.title()+" · "+days(a.days()),16,true);label(p,description(a),13,false);
   label(p,nextSentence(a,next(a,System.currentTimeMillis())),14,false);
  }
 }
 private void menu(DayStore.Alarm a) {
  ArrayList<String> actions=new ArrayList<>(Arrays.asList("Сдвинуть ближайший звонок","Пропустить ближайший","Изменить расписание"));
  if(a.days()!=0&&(a.onceEpoch()>0||a.baseSkipEpoch()>0))actions.add("Отменить разовое изменение");
  actions.add("Удалить будильник");
  DayDialogs.alert(this).setTitle(a.title()+" · "+time(a.minute())).setItems(actions.toArray(new String[0]),(d,n)->{
   switch(actions.get(n)){
    case "Сдвинуть ближайший звонок":edit.adjust(a);break;
    case "Пропустить ближайший":edit.skip(a);break;
    case "Изменить расписание":edit.alarm(a);break;
    case "Отменить разовое изменение":store.putAlarm(new DayStore.Alarm(a.id(),a.title(),a.minute(),a.days(),a.enabled(),a.profileId(),0,0));changed();break;
    default: DayDialogs.alert(this).setTitle("Удалить будильник?").setMessage(a.title()).setNegativeButton("Отмена",null)
     .setPositiveButton("Удалить",(x,y)->{store.removeAlarm(a.id());changed();}).show();
   }
  }).setNegativeButton("Закрыть",null).show();
 }
 static String time(int minute){return String.format(Locale.ROOT,"%02d:%02d",Math.floorMod(minute,1440)/60,Math.floorMod(minute,60));}
 static String days(int mask){
  if(mask==0)return "Один раз";if(mask==31)return "Пн–Пт";if(mask==127)return "Каждый день";
  String[] n={"Пн","Вт","Ср","Чт","Пт","Сб","Вс"};List<String> keep=new ArrayList<>();for(int i=0;i<7;i++)if((mask&(1<<i))!=0)keep.add(n[i]);return String.join(" · ",keep);
 }
 int dp(float d){return glass.dp(d);}
 void say(String t){Toast.makeText(this,t,Toast.LENGTH_SHORT).show();}
 LinearLayout panel(LinearLayout parent,boolean on){
  LinearLayout p=glass.col();p.setBackground(glass.face(19,on));p.setPadding(dp(12),dp(10),dp(12),dp(10));
  LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(8);parent.addView(p,params);return p;
 }
 TextView label(LinearLayout v,String name,int s,boolean strong){
  TextView t=glass.tx(name,s,strong?glass.t.fg():glass.t.muted());
  if(strong)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setPadding(0,dp(2),0,dp(2));v.addView(t);return t;
 }
 interface Pick {void picked(int n);}
 void row(LinearLayout v,int gap,String[] text,int selected,Pick cb){
  LinearLayout line=new LinearLayout(this);line.setBaselineAligned(false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(gap);v.addView(line,lp);
  for(int n=0;n<text.length;n++){
   final int k=n;TextView b=glass.button(text[n],n==selected);b.setSelected(n==selected);
   LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(0,-1,1);if(n>0)bp.leftMargin=dp(6);
   line.addView(b,bp);b.setOnClickListener(view->cb.picked(k));
  }
 }
 TextView action(LinearLayout v,String t,boolean on,Runnable run){
  TextView b=glass.button(t,on);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(7);v.addView(b,p);b.setOnClickListener(x->run.run());return b;
 }
 boolean locationEnabled(){
  return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||
         checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
 }
 @Override public void onRequestPermissionsResult(int code,String[] p,int[] grants){
  super.onRequestPermissionsResult(code,p,grants);
  if(code==LOCATION)edit.onLocationPermission();
  if(code==CalendarLink.READ_REQUEST||code==CalendarLink.WRITE_REQUEST)calendars.onPermissions(code);
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==ZoneMapActivity.REQUEST)edit.zoneMapResult(result,data);
  if(request==CHOOSE_AUDIO_FOLDER&&result==RESULT_OK&&data!=null)edit.onFolder(data);
  if(request==CHOOSE_AUDIO&&result==RESULT_OK&&data!=null)edit.onAudio(data);
  if(request==DayCalendar.EXPORT_HOLIDAYS&&result==RESULT_OK&&data!=null)calendar.savedCalendar(data.getData(),calendar.exportYear);
 }
}
