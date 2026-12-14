package ru.nanospora.evaday;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;

final class DayEditors {
 private final MainActivity a;
 private ArrayList<String> selectingAudio;private TextView audioLabel;
 private Runnable pendingLocation;
 private boolean locating;
 DayEditors(MainActivity a){this.a=a;}
 private LinearLayout form(){LinearLayout box=a.glass.col();box.setPadding(a.dp(20),0,a.dp(20),a.dp(8));return box;}
 private ScrollView scroll(LinearLayout box){ScrollView s=new ScrollView(a);s.addView(box,new ScrollView.LayoutParams(-1,-2));return s;}
 private EditText field(LinearLayout p,String hint,String value,int type){
  EditText e=new EditText(a);e.setHint(hint);e.setText(value);e.setSingleLine(true);e.setInputType(type);e.setSelectAllOnFocus(true);p.addView(e);return e;
 }
 private TextView button(LinearLayout f,String s){return a.action(f,s,false,()->{});}
 private interface Validate {boolean save();}
 private AlertDialog editor(String title,LinearLayout f,Validate v){
  AlertDialog d=DayDialogs.alert(a).setTitle(title).setView(scroll(f)).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
  d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{if(v.save())d.dismiss();});return d;
 }
 private void choose(String caption,String[] values,int chosen,MainActivity.Pick cb){
  DayDialogs.alert(a).setTitle(caption).setSingleChoiceItems(values,chosen,(d,n)->{d.dismiss();cb.picked(n);}).setNegativeButton("Отмена",null).show();
 }
 private long epoch(LocalDate day,int mins){return day.atTime(mins/60,mins%60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();}
 private long nextClock(int m){LocalDate d=LocalDate.now();long n=epoch(d,m);return n>System.currentTimeMillis()?n:epoch(d.plusDays(1),m);}
 private String profileName(long id){var p=a.store.profile(id);return p==null?"Без профиля":p.name();}
 private void pickProfile(long id,java.util.function.LongConsumer cb){
  List<DayStore.Profile> p=a.store.profiles();String[] names=new String[p.size()+1];names[0]="Без профиля";int found=0;
  for(int n=0;n<p.size();n++){names[n+1]=p.get(n).name();if(p.get(n).id()==id)found=n+1;}
  choose("Профиль будильника",names,found,n->cb.accept(n==0?0:p.get(n-1).id()));
 }
 void alarm(DayStore.Alarm old){alarm(old,false);}
 void alarmIncoming(DayStore.Alarm draft){alarm(draft,true);}
 private void alarm(DayStore.Alarm old,boolean incoming){
  LocalDateTime soon=LocalDateTime.now().plusMinutes(2);
  int[] hour={old==null?soon.getHour()*60+soon.getMinute():old.minute()}, days={old==null?0:old.days()};
  long[] prof={old==null?0:old.profileId()};
  LocalDate[] date={old!=null&&old.days()==0&&old.onceEpoch()>0?Instant.ofEpochMilli(old.onceEpoch()).atZone(ZoneId.systemDefault()).toLocalDate():soon.toLocalDate()};
  LinearLayout p=form();
  EditText name=field(p,"Название будильника",old==null?"":old.title(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
  TextView clock=button(p,"Время · "+MainActivity.time(hour[0]));
  clock.setOnClickListener(v->DayDialogs.time(a,(t,h,m)->{hour[0]=h*60+m;clock.setText("Время · "+MainActivity.time(hour[0]));},hour[0]/60,hour[0]%60,true).show());
  TextView dateButton=button(p,"Дата · "+MainActivity.DATE.format(date[0]));
  dateButton.setOnClickListener(v->DayDialogs.date(a,(x,y,m,d)->{date[0]=LocalDate.of(y,m+1,d);dateButton.setText("Дата · "+MainActivity.DATE.format(date[0]));},date[0].getYear(),date[0].getMonthValue()-1,date[0].getDayOfMonth()).show());
  dateButton.setVisibility(days[0]==0?View.VISIBLE:View.GONE);
  TextView repeat=button(p,"Повтор · "+MainActivity.days(days[0]));
  repeat.setOnClickListener(v->choose("Повтор",new String[]{"Один раз","Пн–Пт","Каждый день","Выбрать дни"},days[0]==0?0:days[0]==31?1:days[0]==127?2:3,n->{
   if(n<3){days[0]=n==0?0:n==1?31:127;repeat.setText("Повтор · "+MainActivity.days(days[0]));dateButton.setVisibility(n==0?View.VISIBLE:View.GONE);return;}
   boolean[] checked=new boolean[7];for(int i=0;i<7;i++)checked[i]=(days[0]&(1<<i))!=0;
   DayDialogs.alert(a).setTitle("Дни недели").setMultiChoiceItems(new String[]{"Понедельник","Вторник","Среда","Четверг","Пятница","Суббота","Воскресенье"},checked,(d,j,on)->checked[j]=on)
    .setNegativeButton("Отмена",null).setPositiveButton("Применить",(d,k)->{
     int b=0;for(int e=0;e<7;e++)if(checked[e])b|=1<<e;
     days[0]=b;repeat.setText("Повтор · "+MainActivity.days(b));dateButton.setVisibility(b==0?View.VISIBLE:View.GONE);
    }).show();
  }));
  TextView profile=button(p,"Профиль · "+profileName(prof[0]));
  profile.setOnClickListener(v->pickProfile(prof[0],x->{prof[0]=x;profile.setText("Профиль · "+profileName(x));}));
  Switch on=new Switch(a);on.setText("Включён");on.setChecked(old==null||old.enabled());p.addView(on);
  editor(old==null||incoming?"Новый будильник":"Расписание",p,()->{
   long once=days[0]==0?epoch(date[0],hour[0]):0;
   if(on.isChecked()&&days[0]==0&&once<=System.currentTimeMillis()){a.say("Выбери время в будущем");return false;}
   String title=name.getText().toString().trim();if(title.isEmpty())title="Будильник";
   a.store.putAlarm(new DayStore.Alarm(old==null||incoming?a.store.id():old.id(),title,hour[0],days[0],on.isChecked(),prof[0],once,0));
   a.changed();if(on.isChecked()&&!AlarmRuntime.canSchedule(a))a.say("Сначала разреши точные будильники");return true;
  });
 }
 void toggle(DayStore.Alarm alarm){
  boolean on=!alarm.enabled();long once=alarm.onceEpoch();
  if(on&&alarm.days()==0&&once<=System.currentTimeMillis())once=nextClock(alarm.minute());
  a.store.putAlarm(new DayStore.Alarm(alarm.id(),alarm.title(),alarm.minute(),alarm.days(),on,alarm.profileId(),once,alarm.baseSkipEpoch()));
  a.changed();
 }
 void skip(DayStore.Alarm a0){
  DayStore.Alarm alarm=a.store.alarm(a0.id());if(alarm==null)return;
  long n=a.next(alarm,System.currentTimeMillis());if(n<=0){a.say("Нет ближайшего звонка");return;}
  if(alarm.days()==0){a.store.putAlarm(new DayStore.Alarm(alarm.id(),alarm.title(),alarm.minute(),0,false,alarm.profileId(),0,0));}
  else{
   long skip=n==alarm.onceEpoch()&&alarm.baseSkipEpoch()>0?alarm.baseSkipEpoch():n;
   a.store.putAlarm(new DayStore.Alarm(alarm.id(),alarm.title(),alarm.minute(),alarm.days(),true,alarm.profileId(),0,skip));
  }
  a.changed();a.say("Ближайший звонок пропущен");
 }
 void adjust(DayStore.Alarm alarm){
  long event=a.next(alarm,System.currentTimeMillis());if(event<=0){a.say("Нет ближайшего звонка, который можно сдвинуть");return;}
  ZonedDateTime z=Instant.ofEpochMilli(event).atZone(ZoneId.systemDefault());
  String[] options={"−30 мин","−20 мин","−10 мин","+10 мин","+20 мин","+30 мин","Выбрать время…"};
  LinearLayout p=form();a.label(p,a.nextSentence(alarm,event),18,true);a.label(p,"Профиль и обычное расписание сохранятся.",13,false);
  DayDialogs.alert(a).setTitle("Сдвинуть ближайший звонок").setItems(options,(x,n)->{
   if(n<6){int[] m={-30,-20,-10,10,20,30};applyShift(alarm.id(),event,event+m[n]*60000L);}
   else DayDialogs.time(a,(t,h,mm)->applyShift(alarm.id(),event,epoch(z.toLocalDate(),h*60+mm)),z.getHour(),z.getMinute(),true).show();
  }).setMessage(null).setNegativeButton("Отмена",null).show();
 }
 private void applyShift(long id,long original,long target){
  DayStore.Alarm alarm=a.store.alarm(id);long now=System.currentTimeMillis();
  if(alarm==null||a.next(alarm,now)!=original){a.say("Ближайший звонок уже изменился");a.render();return;}
  if(target<=now){a.say("Это время уже прошло");return;}
  if(target==original)return;
  long skip=alarm.days()==0?0:original==alarm.onceEpoch()&&alarm.baseSkipEpoch()>0?alarm.baseSkipEpoch():original;
  a.store.putAlarm(new DayStore.Alarm(alarm.id(),alarm.title(),alarm.minute(),alarm.days(),true,alarm.profileId(),target,skip));
  a.changed();a.say("Сдвинут только ближайший звонок");
 }


 void profiles(){
  List<DayStore.Profile> all=a.store.profiles();String[] list=new String[all.size()+1];list[0]="Новый профиль";
  for(int n=0;n<all.size();n++)list[n+1]=all.get(n).name()+(all.get(n).workOnly()?" · рабочие дни":"");
  DayDialogs.alert(a).setTitle("Профили будильника").setItems(list,(d,n)->profile(n==0?null:all.get(n-1))).setNegativeButton("Закрыть",null).show();
 }
 private void profile(DayStore.Profile old){
  LinearLayout p=form();EditText name=field(p,"Название профиля",old==null?"":old.name(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
  long[] zone={old==null?0:old.zoneId()};int[] mode={old==null?0:old.geoMode()};
  String[] modes={"Звонит везде","Только внутри зоны","Только вне зоны"};
  TextView where=button(p,modes[mode[0]]);TextView which=button(p,zoneLabel(zone[0]));
  which.setVisibility(mode[0]==0?View.GONE:View.VISIBLE);
  where.setOnClickListener(v->choose("Правило места",modes,mode[0],n->{
   mode[0]=n;where.setText(modes[n]);which.setVisibility(n==0?View.GONE:View.VISIBLE);
  }));
  which.setOnClickListener(v->{
   List<DayStore.Zone> items=a.store.zones();
   if(items.isEmpty()){a.say("Сначала добавь место через «Места»");return;}
   String[] names=new String[items.size()];int selected=-1;
   for(int n=0;n<items.size();n++){var z=items.get(n);names[n]=z.name()+" · "+z.radius()+" м";if(z.id()==zone[0])selected=n;}
   choose("Место",names,selected,n->{zone[0]=items.get(n).id();which.setText(zoneLabel(zone[0]));});
  });
  Switch work=new Switch(a);work.setText("Только в рабочие дни (Россия)");work.setChecked(old!=null&&old.workOnly());p.addView(work);
  a.label(p,"Для 2026–2027 учитываются федеральные переносы.",12,false);
  Switch ramp=new Switch(a);ramp.setText("Плавное нарастание");ramp.setChecked(old==null||old.ramp());p.addView(ramp);
  TextView level=a.label(p,"Громкость приложения: "+(old==null?80:old.volume())+"%",15,true);
  SeekBar volume=new SeekBar(a);volume.setMax(100);volume.setProgress(old==null?80:old.volume());p.addView(volume);
  volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar s,int n,boolean user){level.setText("Громкость приложения: "+Math.max(1,n)+"%");}
   public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}
  });
  a.label(p,"Системная громкость будильника не меняется.",12,false);
  ArrayList<String> playlist=new ArrayList<>();
  if(old!=null&&!old.playlist().isEmpty())playlist.addAll(Arrays.asList(old.playlist().split("\n")));
  TextView trackLabel=a.label(p,trackInfo(playlist),14,false);
  a.action(p,"Выбрать файлы плейлиста",false,()->{
   selectingAudio=playlist;audioLabel=trackLabel;
   Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
     .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
   try{a.startActivityForResult(i,MainActivity.CHOOSE_AUDIO);}catch(Exception e){a.say("Системный выбор аудио недоступен");}
  });
  a.action(p,"Выбрать папку с мелодиями",false,()->{
   selectingAudio=playlist;audioLabel=trackLabel;
   Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
     .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
   try{a.startActivityForResult(i,MainActivity.CHOOSE_AUDIO_FOLDER);}catch(RuntimeException e){a.say("Системный выбор папки недоступен");}
  });
  a.action(p,"Обновить список из папки",false,()->{
   Uri current=AlarmFolder.tree(playlist);
   if(current==null){a.say("Сначала выбери папку");return;}
   loadFolder(current,playlist,trackLabel);
  });
  a.action(p,"Стандартный звук",false,()->{playlist.clear();trackLabel.setText(trackInfo(playlist));});
  editor(old==null?"Новый профиль":"Профиль",p,()->{
   String s=name.getText().toString().trim();if(s.isEmpty()){name.setError("Введите название");return false;}
   if(mode[0]!=0&&a.store.zone(zone[0])==null){a.say("Выбери место для этого правила");return false;}
   a.store.putProfile(new DayStore.Profile(old==null?a.store.id():old.id(),s,zone[0],mode[0],work.isChecked(),Math.max(1,volume.getProgress()),ramp.isChecked(),String.join("\n",playlist)));
   a.changed();return true;
  });
 }
 private String zoneLabel(long id){var z=a.store.zone(id);return z==null?"Выбрать место":z.name()+" · "+z.radius()+" м";}
 void onAudio(Intent i){
  if(selectingAudio==null)return;LinkedHashSet<Uri> uris=new LinkedHashSet<>();
  if(i.getData()!=null)uris.add(i.getData());
  ClipData clip=i.getClipData();if(clip!=null)for(int n=0;n<Math.min(clip.getItemCount(),20);n++){Uri u=clip.getItemAt(n).getUri();if(u!=null)uris.add(u);}
  ArrayList<String> accepted=new ArrayList<>();
  for(Uri uri:uris){
   String id=uri.getAuthority();
   if(!"content".equals(uri.getScheme())||!Arrays.asList("com.android.externalstorage.documents","com.android.providers.downloads.documents","com.android.providers.media.documents","media").contains(id))continue;
   try{a.getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);accepted.add(uri.toString());}
   catch(SecurityException ignored){}
  }
  if(!accepted.isEmpty()){selectingAudio.clear();selectingAudio.addAll(accepted);if(audioLabel!=null)audioLabel.setText(trackInfo(selectingAudio));}
  if(accepted.size()<uris.size())a.say("Некоторые файлы недоступны. Выбери локальные аудиофайлы.");
  selectingAudio=null;audioLabel=null;
 }
 void onFolder(Intent i){
  ArrayList<String> list=selectingAudio;TextView label=audioLabel;
  selectingAudio=null;audioLabel=null;Uri u=i.getData();
  if(list==null||label==null||!AlarmFolder.allowed(u)){a.say("Выбери папку на телефоне");return;}
  try{a.getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
  catch(SecurityException e){a.say("Android не разрешил читать папку");return;}
  loadFolder(u,list,label);
 }
 private void loadFolder(Uri u,ArrayList<String> list,TextView label){
  List<String> before=new ArrayList<>(list);
  new Thread(()->{
   List<String> tracks;
   try{tracks=AlarmFolder.scan(a.getApplicationContext(),u);}catch(RuntimeException ex){tracks=Collections.emptyList();}
   List<String> result=tracks;
   a.runOnUiThread(()->{
    if(a.isFinishing()||a.isDestroyed()||!label.isAttachedToWindow()||!list.equals(before))return;
    if(result.isEmpty()){a.say("Нет доступных мелодий в этой папке");return;}
    list.clear();list.addAll(result);label.setText(trackInfo(list));
   });
  },"EvaDayFolder").start();
 }
 private String trackInfo(List<String> items){
  if(AlarmFolder.tree(items)!=null)return "Папка с мелодиями · треков: "+(items.size()-1)+"\nЕсли файл недоступен, прозвучит стандартный сигнал.";
  if(items.isEmpty())return "Звук: системная мелодия";
  ArrayList<String> titles=new ArrayList<>();
  for(String raw:items){
   Uri u=Uri.parse(raw);String title=null;
   try(Cursor c=a.getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
    if(c!=null&&c.moveToFirst())title=c.getString(0);
   }catch(Exception ignored){}
   if(title!=null)titles.add(title);if(titles.size()>=2)break;
  }
  return "Плейлист · "+items.size()+" треков"+(titles.isEmpty()?"":"\n"+String.join(", ",titles))+"\nЕсли файл недоступен, прозвучит стандартный сигнал.";
 }
 void zones(){
  List<DayStore.Zone> z=a.store.zones();String[] names=new String[z.size()+1];names[0]="Добавить место";
  for(int n=0;n<z.size();n++)names[n+1]=z.get(n).name()+" · "+z.get(n).radius()+" м";
  DayDialogs.alert(a).setTitle("Места").setItems(names,(d,n)->zone(n==0?null:z.get(n-1))).setNegativeButton("Закрыть",null).show();
 }
 private android.os.Bundle pendingZoneMap;
 private java.util.function.Consumer<Intent> applyZoneMap;
 void saveZoneMap(android.os.Bundle saved){if(pendingZoneMap!=null)saved.putBundle("zone_map_draft",pendingZoneMap);}
 void restoreZoneMap(android.os.Bundle saved){if(saved!=null)pendingZoneMap=saved.getBundle("zone_map_draft");}
 void zoneMapResult(int result,Intent selected){
  android.os.Bundle draft=pendingZoneMap;pendingZoneMap=null;
  java.util.function.Consumer<Intent> apply=applyZoneMap;applyZoneMap=null;
  if(result!=android.app.Activity.RESULT_OK)selected=null;
  if(apply!=null){if(selected!=null)apply.accept(selected);return;}
  if(draft==null)return;
  if(selected!=null){
   draft.putString("lat",String.format(Locale.ROOT,"%.6f",selected.getDoubleExtra(ZoneMapActivity.LAT,0)));
   draft.putString("lon",String.format(Locale.ROOT,"%.6f",selected.getDoubleExtra(ZoneMapActivity.LON,0)));
   draft.putString("radius",Integer.toString(selected.getIntExtra(ZoneMapActivity.RADIUS,500)));
  }
  zone(a.store.zone(draft.getLong("zone_id")),draft);
 }
 private void zone(DayStore.Zone old){zone(old,null);}
 private void zone(DayStore.Zone old,android.os.Bundle draft){
  LinearLayout p=form();EditText name=field(p,"Название · например Дом",old==null?"":old.name(),InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
  int decimal=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED;
  EditText lat=field(p,"Широта",old==null?"":Double.toString(old.lat()),decimal);
  EditText lon=field(p,"Долгота",old==null?"":Double.toString(old.lon()),decimal);
  EditText radius=field(p,"Радиус, м",old==null?"500":Integer.toString(old.radius()),InputType.TYPE_CLASS_NUMBER);
  if(draft!=null){
   name.setText(draft.getString("name",""));lat.setText(draft.getString("lat",""));
   lon.setText(draft.getString("lon",""));radius.setText(draft.getString("radius","500"));
  }
  a.action(p,"Выбрать на карте",true,()->{
   Intent map=new Intent(a,ZoneMapActivity.class);
   try{
    double atLat=Double.parseDouble(lat.getText().toString().trim().replace(',','.'));
    double atLon=Double.parseDouble(lon.getText().toString().trim().replace(',','.'));
    if(Double.isFinite(atLat)&&Double.isFinite(atLon)&&Math.abs(atLat)<=90&&Math.abs(atLon)<=180)
     map.putExtra(ZoneMapActivity.LAT,atLat).putExtra(ZoneMapActivity.LON,atLon).putExtra("explicit",true);
   }catch(NumberFormatException ignored){}
   try{map.putExtra(ZoneMapActivity.RADIUS,Integer.parseInt(radius.getText().toString().trim()));}
   catch(NumberFormatException ignored){}
   pendingZoneMap=new android.os.Bundle();
   pendingZoneMap.putLong("zone_id",old==null?0:old.id());pendingZoneMap.putString("name",name.getText().toString());
   pendingZoneMap.putString("lat",lat.getText().toString());pendingZoneMap.putString("lon",lon.getText().toString());
   pendingZoneMap.putString("radius",radius.getText().toString());
   applyZoneMap=result->{
    lat.setText(String.format(Locale.ROOT,"%.6f",result.getDoubleExtra(ZoneMapActivity.LAT,0)));
    lon.setText(String.format(Locale.ROOT,"%.6f",result.getDoubleExtra(ZoneMapActivity.LON,0)));
    radius.setText(Integer.toString(result.getIntExtra(ZoneMapActivity.RADIUS,500)));
   };
   a.startActivityForResult(map,ZoneMapActivity.REQUEST);
  });
  a.action(p,"Взять текущую точку",false,()->{
   Runnable set=()->locate(l->{
    lat.setText(String.format(Locale.ROOT,"%.6f",l.getLatitude()));lon.setText(String.format(Locale.ROOT,"%.6f",l.getLongitude()));
    if(l.hasAccuracy())a.say("Точность ±"+Math.round(l.getAccuracy())+" м");
   });
   if(!a.locationEnabled()){pendingLocation=set;a.requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},MainActivity.LOCATION);}
   else set.run();
  });
  a.label(p,"Место сохраняется локально. Если к звонку точка неизвестна или неточна, будильник не отменяется.",12,false);
  editor(old==null?"Новое место":"Место",p,()->{
   try{
    String s=name.getText().toString().trim();if(s.isEmpty()){name.setError("Введите название");return false;}
    double x=Double.parseDouble(lat.getText().toString().trim().replace(',','.')),y=Double.parseDouble(lon.getText().toString().trim().replace(',','.'));
    int r=Integer.parseInt(radius.getText().toString().trim());
    if(!Double.isFinite(x)||!Double.isFinite(y)||Math.abs(x)>90||Math.abs(y)>180||r<30||r>50000){a.say("Проверь координаты и радиус от 30 до 50 000 м");return false;}
    a.store.putZone(new DayStore.Zone(old==null?a.store.id():old.id(),s,x,y,r));a.changed();return true;
   }catch(NumberFormatException e){a.say("Укажи координаты и радиус");return false;}
  });
 }
 void onLocationPermission(){
  Runnable r=pendingLocation;pendingLocation=null;
  if(r!=null){if(a.locationEnabled())r.run();else a.say("Геолокация не разрешена");}
 }
 private void locate(java.util.function.Consumer<Location> use){
  if(a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED && a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED){a.say("Геолокация не разрешена");return;}
  if(locating)return;
  LocationManager manager=(LocationManager)a.getSystemService(Context.LOCATION_SERVICE);List<String> providers;
  try{providers=manager.getProviders(true);}catch(Exception e){a.say("Геолокация недоступна");return;}
  Location best=null;long elapsed=SystemClock.elapsedRealtimeNanos();
  for(String p:providers){
   try{Location l=manager.getLastKnownLocation(p);if(l!=null&&elapsed-l.getElapsedRealtimeNanos()<120_000_000_000L&&(best==null||l.getAccuracy()<best.getAccuracy()))best=l;}
   catch(SecurityException ignored){}catch(IllegalArgumentException ignored){}
  }
  if(best!=null){use.accept(best);return;}
  if(Build.VERSION.SDK_INT>=30&&!providers.isEmpty()){
   String p=providers.contains(LocationManager.GPS_PROVIDER)&&a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED?LocationManager.GPS_PROVIDER:providers.contains(LocationManager.NETWORK_PROVIDER)?LocationManager.NETWORK_PROVIDER:providers.get(0);
   CancellationSignal signal=new CancellationSignal();Handler h=new Handler(Looper.getMainLooper());
   locating=true;a.say("Определяю место…");
   try{
    Runnable stop=()->{if(!locating)return;locating=false;signal.cancel();a.say("Точка не найдена. Можно ввести координаты вручную.");};
    h.postDelayed(stop,8000);
    manager.getCurrentLocation(p,signal,a.getMainExecutor(),l->{
     if(!locating)return;locating=false;h.removeCallbacks(stop);
     if(l==null)a.say("Точка не найдена");else use.accept(l);
    });
   }catch(Exception e){locating=false;a.say("Геолокация недоступна");}
  }else a.say("Нет свежей точки. Можно ввести координаты вручную.");
 }


 private AlertDialog settingsDialog;
 void dismissSettings(){
  if(settingsDialog!=null){settingsDialog.dismiss();settingsDialog=null;}
 }
 void settings(){
  LinearLayout p=form();
  a.label(p,"Оформление",17,true);
  a.action(p,"Таймер",false,()->{dismissSettings();a.switchTab(TabGesture.TIMER);});
  a.action(p,"Тема · "+DayGlass.NAMES[a.store.theme()],false,()->choose("Тема",DayGlass.NAMES,a.store.theme(),n->{a.store.setTheme(n);a.recreate();}));
  String[] modes={"Быстро","Плавно","Медленно"};
  int[] codes={2,1,3};int selected=a.store.motion()==2?0:a.store.motion()==3?2:1;
  TextView transition=button(p,"Переход вкладок · "+DayDeck.MOTION[a.store.tabMotion()]);transition.setOnClickListener(v->transitionSettings(transition));
  a.action(p,"Скорость перехода · "+modes[selected],false,()->choose("Скорость перехода",modes,selected,n->{
   a.store.setMotion(codes[n]);a.say("Скорость: "+modes[n]);
  }));
  a.action(p,"Праздники и события",false,()->{dismissSettings();a.calendar.holidays();});
  a.label(p,"Будильник и напоминания",17,true);
  a.action(p,reminderText(),true,()->reminders());
  a.action(p,"Точные будильники · "+(AlarmRuntime.canSchedule(a)?"разрешены":"проверить"),false,()->{
   if(AlarmRuntime.canSchedule(a)){a.say("Точное расписание разрешено");return;}AlarmRuntime.requestExact(a);
  });
  a.action(p,"Разрешения и надёжность",false,()->permissions());
  a.action(p,"Google и другие календари Android",false,()->a.calendars.settings());
  a.action(p,"Добавить виджет «Что дальше?»",false,()->DayWidget.pin(a));
  a.label(p,"Версия "+a.getString(R.string.version_name)+" · Всё хранится на этом телефоне.",12,false);
  AlertDialog d=DayDialogs.alert(a).setTitle("Настройки").setView(scroll(p)).setPositiveButton("Закрыть",null).create();
  settingsDialog=d;
  d.setOnDismissListener(dialog->{if(settingsDialog==d)settingsDialog=null;});
  d.show();
 }
 private void transitionSettings(TextView label){
  int current=a.store.tabMotion();
  DayDialogs.alert(a).setTitle("Переход между вкладками")
   .setSingleChoiceItems(DayDeck.MOTION,current,(d,n)->{
    a.store.tabMotion(n);label.setText("Переход вкладок · "+DayDeck.MOTION[n]);d.dismiss();a.say(DayDeck.MOTION[n]+": "+DayDeck.EXPLAIN[n]);
   }).setNegativeButton("Отмена",null).show();
 }
 private String reminderText(){
  var r=a.store.prefs();return r.remindMode()==0?"Напоминание · выключено":r.remindMode()==2?"Перед сном · "+MainActivity.time(r.remindValue()):"Напоминание · за "+r.remindValue()+" мин";
 }
 void reminders(){
  var pref=a.store.prefs();
  choose("Когда напоминать",new String[]{"Не напоминать","За заданное время","Перед сном"},pref.remindMode(),mode->{
   if(mode==0){applyPrefs(new DayStore.Prefs(0,0));return;}
   if(mode==2){
    int cur=pref.remindMode()==2?pref.remindValue():22*60+30;
    DayDialogs.time(a,(t,h,m)->applyPrefs(new DayStore.Prefs(2,h*60+m)),cur/60,cur%60,true).show();return;
   }
   String[] names={"За 1 час","За 6 часов","За 12 часов","За 24 часа","Выбрать минуты…"};
   int[] mins={60,360,720,1440};
   choose("За сколько до звонка",names,-1,n->{
    if(n<4){applyPrefs(new DayStore.Prefs(1,mins[n]));return;}
    LinearLayout p=form();EditText input=field(p,"Минуты",Integer.toString(pref.remindMode()==1?pref.remindValue():720),InputType.TYPE_CLASS_NUMBER);
    editor("За сколько напоминать",p,()->{
     try{int v=Integer.parseInt(input.getText().toString().trim());if(v<1||v>10080)throw new NumberFormatException();applyPrefs(new DayStore.Prefs(1,v));return true;}
     catch(NumberFormatException e){input.setError("От 1 до 10 080 минут");return false;}
    });
   });
  });
 }
 private void applyPrefs(DayStore.Prefs p){
  a.store.putPrefs(p);a.changed();a.say(reminderText());
  if(p.remindMode()!=0&&Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
   a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},300);
 }
 private void permissions(){a.startActivity(new Intent(a,DayAccessActivity.class));}
}
