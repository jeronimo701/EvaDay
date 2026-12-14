package ru.nanospora.evaday;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

/** Explicit permission controls. Opening this screen never requests anything. */
public final class DayAccessActivity extends Activity {
 private DayGlass glass; private LinearLayout items; private ScrollView scroll;
 private static final int REQUEST=641;
 @Override public void onCreate(Bundle b){
  if(DayStore.get(this).theme()==2)setTheme(R.style.DayLight);super.onCreate(b);
  var d=DayStore.get(this);glass=new DayGlass(this,d.theme(),d.motion());
 }
 @Override protected void onResume(){super.onResume();render();}
 @Override public void onRequestPermissionsResult(int code,String[] p,int[] result){
  super.onRequestPermissionsResult(code,p,result);if(code==REQUEST)render();
 }
 private boolean has(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED;}
 private void render(){
  int position=scroll==null?0:scroll.getScrollY();
  LinearLayout box=glass.col();box.setBackground(glass.bg());glass.edge(this,box,glass.dp(14));
  TextView back=glass.button("Назад",false);box.addView(back);back.setOnClickListener(v->finish());
  scroll=new ScrollView(this);scroll.setFillViewport(true);box.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  items=glass.col();items.setPadding(glass.dp(5),glass.dp(4),glass.dp(5),glass.dp(10));scroll.addView(items);
  text(items,"Разрешения и надёжность",24,true);
  text(items,"Приложение не запрашивает доступы само. Ты решаешь, какие функции использовать.",14,false);
  boolean exact=AlarmRuntime.canSchedule(this);
  row("Точные будильники",exact?"Разрешены":"Не разрешены","Без этого Android не поставит звонок на точное время.",
      exact?null:"Разрешить точные будильники",()->open(AlarmRuntime.exactSettings(this)));
  NotificationManager nm=getSystemService(NotificationManager.class);
  boolean notify=nm!=null&&nm.areNotificationsEnabled();
  row("Уведомления",notify?"Включены":"Выключены","Нужны для напоминаний и кнопок управления в шторке.",
      notify?"Настроить уведомления":"Включить уведомления",()->{
       if(Build.VERSION.SDK_INT>=33&&!has(Manifest.permission.POST_NOTIFICATIONS))
        ask(new String[]{Manifest.permission.POST_NOTIFICATIONS},notificationSettings());
       else open(notificationSettings());
      });
  boolean full=Build.VERSION.SDK_INT<34||(nm!=null&&nm.canUseFullScreenIntent());
  row("Экран звонка на блокировке",Build.VERSION.SDK_INT<34?"Отдельный доступ не нужен":full?"Разрешён":"Не разрешён",
      "Влияет на открытие экрана звонка, а не на время будильника.",
      Build.VERSION.SDK_INT>=34&&!full?"Настроить экран звонка":null,()->open(packageIntent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)));
  PowerManager power=getSystemService(PowerManager.class);
  boolean unrestricted=power!=null&&power.isIgnoringBatteryOptimizations(getPackageName());
  row("Работа в фоне",unrestricted?"В исключениях экономии Android":"Обычные правила Android",
      "Не меняй ограничения без причины. Если Honor пропускает тестовый звонок, проверь системные настройки батареи для «Дня Евы».",
      "Открыть настройки батареи",()->open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
  text(items,"Только если тебе нужно",20,true);
  boolean fine=has(Manifest.permission.ACCESS_FINE_LOCATION),coarse=has(Manifest.permission.ACCESS_COARSE_LOCATION);
  row("Геолокация для зон",fine?"Точное место разрешено":coarse?"Только приблизительное место":"Не разрешена",
      "Для обычного будильника доступ не нужен. Если точного места нет, будильник звонит по времени.",
      fine?null:"Разрешить геолокацию",()->ask(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},appSettings()));
  android.location.LocationManager location=getSystemService(android.location.LocationManager.class);
  boolean deviceLocation=false;
  if(location!=null)try{
   deviceLocation=Build.VERSION.SDK_INT>=28?location.isLocationEnabled():location.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)||location.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER);
  }catch(RuntimeException ignored){}
  row("Геолокация телефона",deviceLocation?"Включена":"Выключена",
      "Это общий переключатель Android. Менять его нужно только для будильника с геозоной.",
      deviceLocation?null:"Открыть настройки геолокации",()->open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
  boolean bg=Build.VERSION.SDK_INT<29?fine||coarse:has(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
  row("Проверка зоны в фоне",bg?"Разрешена":"Не разрешена",
      "Для геозоны при закрытом приложении выбери «Разрешать всегда» в разрешениях Android.",
      !bg&&(fine||coarse)?"Открыть разрешения приложения":null,()->open(appSettings()));
  boolean read=has(Manifest.permission.READ_CALENDAR),write=has(Manifest.permission.WRITE_CALENDAR);
  row("Системный календарь",read?(write?"Чтение и запись разрешены":"Чтение разрешено"):"Чтение не разрешено",
      "Для событий Google. После выдачи выбери календарь в настройках «Дня Евы». Запись запрашивается только при отправке события.",
      read?null:"Разрешить чтение календаря",()->ask(new String[]{Manifest.permission.READ_CALENDAR},appSettings()));
  TextView open=glass.button("Настройки приложения Android",false);
  items.addView(open);open.setOnClickListener(v->open(appSettings()));
  setContentView(box);if(position>0)scroll.post(()->scroll.scrollTo(0,position));
 }
 private void text(LinearLayout g,String s,int size,boolean title){
  TextView t=glass.tx(s,size,title?glass.t.fg():glass.t.muted());
  if(title)t.setTypeface(null,android.graphics.Typeface.BOLD);
  t.setPadding(0,glass.dp(4),0,glass.dp(4));g.addView(t);
 }
 private void row(String name,String state,String detail,String action,Runnable run){
  LinearLayout p=glass.col();p.setBackground(glass.face(18,false));p.setPadding(glass.dp(10),glass.dp(5),glass.dp(10),glass.dp(8));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,glass.dp(5),0,glass.dp(5));items.addView(p,lp);
  text(p,name,17,true);text(p,state,15,true);text(p,detail,14,false);
  if(action!=null){TextView b=glass.button(action,false);p.addView(b);b.setOnClickListener(v->run.run());}
 }
 private Intent packageIntent(String action){return new Intent(action,Uri.parse("package:"+getPackageName()));}
 private Intent appSettings(){return packageIntent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);}
 private Intent notificationSettings(){return new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());}
 private void ask(String[] permissions,Intent fallback){
  // If Android suppresses the prompt after a refusal, app settings remains available.
  android.content.SharedPreferences p=getSharedPreferences("access_prompts",MODE_PRIVATE);
  boolean denied=p.getBoolean(permissions[0],false)&&!shouldShowRequestPermissionRationale(permissions[0]);
  if(denied){open(fallback);return;}
  p.edit().putBoolean(permissions[0],true).apply();requestPermissions(permissions,REQUEST);
 }
 private void open(Intent intent){
  try{startActivity(intent);}catch(ActivityNotFoundException|SecurityException e){
   try{startActivity(appSettings());}catch(RuntimeException ignored){Toast.makeText(this,"Этот системный экран недоступен",Toast.LENGTH_SHORT).show();}
  }
 }
}
