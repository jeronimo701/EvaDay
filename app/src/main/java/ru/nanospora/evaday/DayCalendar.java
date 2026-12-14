package ru.nanospora.evaday;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class DayCalendar {
 static final int EXPORT_HOLIDAYS=204;
 private final MainActivity a;
 private static final DateTimeFormatter MONTH=DateTimeFormatter.ofPattern("LLLL yyyy",MainActivity.RU);
 int exportYear, generation;
 private FrameLayout monthHost;
 private LinearLayout monthCards;
 DayCalendar(MainActivity a){this.a=a;}
 void render(LinearLayout v){
  DayStore.Alarm next=a.preview();
  if(next!=null){
   LinearLayout p=a.panel(v,true);p.setOnClickListener(x->a.switchTab(1));p.setFocusable(true);
   a.label(p,"Ближайший будильник",13,false);a.label(p,a.nextSentence(next,a.next(next,System.currentTimeMillis())),22,true);
   a.label(p,a.description(next),14,false);
  }
  monthCards=null;monthHost=new FrameLayout(a);monthHost.setClipChildren(true);
  v.addView(monthHost,new LinearLayout.LayoutParams(-1,-2));
  paintMonth(0);
  CalendarDownloadJob.plan(a);
  CalendarDownload.request(a,LocalDate.now().getYear()+1,false,null);
 }
 private void paintMonth(int direction){
  if(monthHost==null||a.tab!=TabGesture.CALENDAR){a.render();return;}
  FrameLayout host=monthHost;
  LinearLayout old=monthCards;
  for(int i=host.getChildCount()-1;i>=0;i--){
   View child=host.getChildAt(i);
   child.animate().cancel();
   if(child!=old)host.removeViewAt(i);
  }
  boolean animate=old!=null&&direction!=0&&android.animation.ValueAnimator.areAnimatorsEnabled()&&a.store.motion()!=0;
  LinearLayout cards=a.glass.col();
  monthCards=cards;host.addView(cards,new FrameLayout.LayoutParams(-1,-2));
  drawCards(cards,Collections.emptyList());
  int motion=a.store.motion();long ms=motion==2?185:motion==3?310:240;
  if(old!=null){
   if(!animate)host.removeView(old);
   else{
    old.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    old.setAlpha(1);old.setTranslationX(0);
    float travel=a.dp(32)*Integer.signum(direction);
    var easing=new android.view.animation.PathInterpolator(.22f,.1f,.32f,1f);
    cards.setAlpha(.20f);cards.setTranslationX(travel);
    old.animate().alpha(0).translationX(-travel).setInterpolator(easing).setDuration(ms).withEndAction(()->host.removeView(old)).start();
    cards.animate().alpha(1).translationX(0).setInterpolator(easing).setDuration(ms).start();
   }
  }
  YearMonth m=a.month;int pass=++generation;
  CalendarDownload.request(a,m.getYear(),false,result->{
   if(result==CalendarDownload.Result.SAVED&&!a.isDestroyed()&&a.tab==0&&m.equals(a.month)&&pass==generation)paintMonth(0);
  });
  a.calendars.load(m,items->{
   if(items.isEmpty())return;
   Runnable apply=()->{
    if(a.isDestroyed()||a.tab!=0||pass!=generation||cards!=monthCards||!m.equals(a.month))return;
    cards.removeAllViews();drawCards(cards,items);
   };
   if(animate)cards.postDelayed(apply,ms);else apply.run();
  });
 }
 private void drawCards(LinearLayout v,List<CalendarLink.Item> linked){
  LinearLayout gridSide,agendaSide;
  if(a.getResources().getConfiguration().screenWidthDp>=630){
   LinearLayout two=new LinearLayout(a);v.addView(two,new LinearLayout.LayoutParams(-1,-2));
   gridSide=a.glass.col();agendaSide=a.glass.col();two.addView(gridSide,new LinearLayout.LayoutParams(0,-2,1.3f));
   LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1f);right.leftMargin=a.dp(12);two.addView(agendaSide,right);
  }else{gridSide=v;agendaSide=v;}
  drawMonth(gridSide,linked);drawAgenda(agendaSide,linked);
 }
 private void drawMonth(LinearLayout out,List<CalendarLink.Item> linked){
  LinearLayout p=a.panel(out,false);
  p.setPadding(a.dp(12),a.dp(12),a.dp(12),a.dp(12));
  LinearLayout head=new LinearLayout(a);head.setGravity(Gravity.CENTER_VERTICAL);p.addView(head);
  TextView previous=a.glass.button("‹",false);previous.setContentDescription("Предыдущий месяц");
  TextView forward=a.glass.button("›",false);forward.setContentDescription("Следующий месяц");
  head.addView(previous,new LinearLayout.LayoutParams(a.dp(38),-2));
  String raw=MONTH.format(a.month);
  TextView name=a.glass.tx(raw.substring(0,1).toUpperCase(MainActivity.RU)+raw.substring(1),a.getResources().getConfiguration().screenWidthDp<370?16:19,a.glass.t.fg());
  name.setGravity(Gravity.CENTER);name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);name.setOnClickListener(x->monthPicker());name.setFocusable(true);
  head.addView(name,new LinearLayout.LayoutParams(0,-2,1));head.addView(forward,new LinearLayout.LayoutParams(a.dp(38),-2));
  previous.setOnClickListener(x->changeMonth(-1));forward.setOnClickListener(x->changeMonth(1));
  HashMap<LocalDate,List<DayStore.Event>> index=new HashMap<>();
  List<DayStore.PersonalHoliday> custom=a.store.personalHolidays();
  for(var e:a.store.events()){try{index.computeIfAbsent(LocalDate.parse(e.date()),k->new ArrayList<>()).add(e);}catch(Exception ignored){}}
  LinearLayout dates=a.glass.col();MonthSwipe gesture=new MonthSwipe(a,this::changeMonth);gesture.setTag(DayDeck.MONTH_GRID);gesture.addView(dates,new FrameLayout.LayoutParams(-1,-2));p.addView(gesture,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout labels=new LinearLayout(a);dates.addView(labels,new LinearLayout.LayoutParams(-1,-2));
  String[] keys={"ПН","ВТ","СР","ЧТ","ПТ","СБ","ВС"};
  for(String k:keys){TextView l=a.glass.tx(k,11,a.glass.t.muted());l.setGravity(Gravity.CENTER);l.setPadding(0,a.dp(10),0,a.dp(4));labels.addView(l,new LinearLayout.LayoutParams(0,-2,1));}
  LocalDate first=a.month.atDay(1);LocalDate start=first.minusDays(first.getDayOfWeek().getValue()-1L);
  int weeks=(first.getDayOfWeek().getValue()-1+a.month.lengthOfMonth()+6)/7;
  for(int w=0;w<weeks;w++){
   LinearLayout line=new LinearLayout(a);dates.addView(line,new LinearLayout.LayoutParams(-1,-2));
   for(int j=0;j<7;j++){
    LocalDate d=start.plusDays(w*7L+j);boolean selected=d.equals(a.selected),other=d.getMonth()!=a.month.getMonth();
    HolidayCatalog.Entry official=a.store.showHolidays()?HolidayCatalog.on(d,downloaded(d)):null;
    boolean holiday=official!=null;
    boolean personal=custom.stream().anyMatch(h->matches(h,d));
    LinearLayout tile=a.glass.col();tile.setGravity(Gravity.CENTER);tile.setMinimumHeight(a.dp(45));tile.setFocusable(true);
    if(selected)tile.setBackground(a.glass.tap(12,true));else if(d.equals(LocalDate.now()))tile.setBackground(a.glass.tap(12,false));
    TextView t=a.glass.tx(Integer.toString(d.getDayOfMonth()),15,other?a.glass.t.muted():holiday||personal?a.glass.t.accent():a.glass.t.fg());
    if(other)t.setAlpha(.63f);if(selected||d.equals(LocalDate.now()))t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);t.setGravity(Gravity.CENTER);
    tile.addView(t,new LinearLayout.LayoutParams(-1,-2));
    List<DayStore.Event> events=index.get(d);boolean system=linked.stream().anyMatch(i->i.date().equals(d));
    LinearLayout dots=new LinearLayout(a);dots.setGravity(Gravity.CENTER);
    LinearLayout.LayoutParams dotParams=new LinearLayout.LayoutParams(-1,a.dp(7));dotParams.topMargin=a.dp(3);tile.addView(dots,dotParams);
    if(holiday)dot(dots,a.glass.t.accent());if(personal)dot(dots,DayGlass.EVENT[2]);if(system)dot(dots,DayGlass.EVENT[1]);if(events!=null)for(int q=0;q<Math.min(3,events.size());q++)dot(dots,DayGlass.EVENT[Math.floorMod(events.get(q).color(),4)]);
    tile.setContentDescription(MainActivity.DATE.format(d)+(selected?", выбрано":"")+(holiday?", "+official.title():"")+(personal?", личный праздник":"")+(events==null?"":", событий: "+events.size())+(system?", системный календарь":""));
    tile.setOnClickListener(x->{YearMonth target=YearMonth.from(d);int direction=target.compareTo(a.month);a.selected=d;a.month=target;paintMonth(direction);});
    line.addView(tile,new LinearLayout.LayoutParams(0,-2,1));
   }
  }
  a.row(p,6,new String[]{"Сегодня","Дни РФ","Связать"},-1,n->{if(n==0){int direction=YearMonth.now().compareTo(a.month);a.selected=LocalDate.now();a.month=YearMonth.now();paintMonth(direction);}else if(n==1)holidays();else a.calendars.settings();});
 }
 private void dot(LinearLayout parent,int color){
  View v=new View(a);GradientDrawable fill=new GradientDrawable();fill.setColor(color);fill.setCornerRadius(a.dp(2));v.setBackground(fill);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(a.dp(6),a.dp(3));p.leftMargin=a.dp(1);p.rightMargin=a.dp(1);parent.addView(v,p);
 }
 private void drawAgenda(LinearLayout out,List<CalendarLink.Item> linked){
  LinearLayout p=a.panel(out,false);a.label(p,MainActivity.DATE.format(a.selected),21,true);
  if(a.store.showHolidays()){
   CalendarDownload.Data data=downloaded(a.selected);
   String msg=data==null?dayType(a.selected):data.working(a.selected)?"Рабочий день по загруженным данным":"Выходной по загруженным данным";
   a.label(p,msg,13,false);
   HolidayCatalog.Entry official=HolidayCatalog.on(a.selected,data);if(official!=null)a.label(p,official.title()+" · "+official.source(),14,true);
   if(!AlarmRules.hasOfficialCalendar(a.selected)&&data==null)a.label(p,"Для этого года переносы пока не загружены.",12,false);
  }
  int n=0;
  for(var h:a.store.personalHolidays())if(matches(h,a.selected)){
   n++;LinearLayout card=a.panel(p,false);card.setBackground(a.glass.tap(14,false));card.setFocusable(true);
   card.setOnClickListener(v->personalMenu(h,false));
   a.label(card,h.title(),16,true);a.label(card,h.annual()?"Личный праздник · ежегодно":"Личный праздник",12,false);
  }
  for(var e:a.store.events())if(e.date().equals(a.selected.toString())){
   n++;LinearLayout card=a.panel(p,false);card.setBackground(a.glass.tap(14,false));card.setFocusable(true);card.setOnClickListener(v->eventMenu(e));
   a.label(card,(e.minute()<0?"Весь день":MainActivity.time(e.minute()))+" · "+e.title(),16,true);
  }
  for(var e:linked)if(e.date().equals(a.selected)){
   n++;LinearLayout card=a.panel(p,false);a.label(card,(e.minute()<0?"Весь день":MainActivity.time(e.minute()))+" · "+e.title(),16,true);
   a.label(card,"Системный календарь · "+e.calendarName(),12,false);
  }
  if(n==0)a.label(p,"Событий нет",14,false);
  a.action(p,"Добавить событие",true,()->event(null));
 }
 private static boolean changedDay(LocalDate d){
  boolean week=d.getDayOfWeek().getValue()<=5;
  return AlarmRules.isWorkingDay(d)!=week;
 }
 private static String dayType(LocalDate d){
  if(changedDay(d))return AlarmRules.isWorkingDay(d)?"Рабочий день по производственному календарю":"Выходной по производственному календарю";
  return AlarmRules.isWorkingDay(d)?"Рабочий день":"Выходной";
 }
 private CalendarDownload.Data downloaded(LocalDate d){
  return AlarmRules.hasOfficialCalendar(d)?null:CalendarDownload.cached(a,d.getYear());
 }
 private static boolean matches(DayStore.PersonalHoliday h,LocalDate d){
  return HolidayCatalog.personalMatches(LocalDate.parse(h.date()),h.annual(),d);
 }
 private void changeMonth(int sign){a.month=a.month.plusMonths(sign);a.selected=a.month.atDay(Math.min(a.selected.getDayOfMonth(),a.month.lengthOfMonth()));paintMonth(sign);}
 private void monthPicker(){
  LocalDate d=a.selected;DayDialogs.date(a,(v,y,m,day)->{a.selected=LocalDate.of(y,m+1,day);YearMonth target=YearMonth.from(a.selected);int direction=target.compareTo(a.month);a.month=target;paintMonth(direction);},d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();
 }
 private void eventMenu(DayStore.Event e){
  DayDialogs.alert(a).setTitle(e.title()).setItems(new String[]{"Редактировать","Добавить копию в системный календарь","Удалить"},(d,n)->{
   if(n==0)event(e);
   else if(n==1)a.calendars.add(e);
   else DayDialogs.alert(a).setTitle("Удалить событие?").setNegativeButton("Отмена",null)
    .setPositiveButton("Удалить",(x,y)->{a.store.removeEvent(e.id());DayWidget.refresh(a);a.render();}).show();
  }).setNegativeButton("Закрыть",null).show();
 }
 void incoming(DayStore.Event draft){event(draft);}
 private void event(DayStore.Event e){
  LinearLayout v=a.glass.col();v.setPadding(a.dp(19),0,a.dp(19),a.dp(6));
  EditText title=new EditText(a);title.setHint("Название события");title.setSingleLine(true);if(e!=null)title.setText(e.title());v.addView(title);
  LocalDate[] date={e==null?a.selected:LocalDate.parse(e.date())};int[] min={e==null?-1:e.minute()};int[] color={e==null?0:e.color()};
  TextView day=a.action(v,MainActivity.DATE.format(date[0]),false,()->{});
  day.setOnClickListener(x->DayDialogs.date(a,(z,y,m,d)->{date[0]=LocalDate.of(y,m+1,d);day.setText(MainActivity.DATE.format(date[0]));},date[0].getYear(),date[0].getMonthValue()-1,date[0].getDayOfMonth()).show());
  TextView clock=a.action(v,min[0]<0?"Весь день":MainActivity.time(min[0]),false,()->{});
  clock.setOnClickListener(x->DayDialogs.alert(a).setTitle("Время события").setItems(new String[]{"Весь день","Выбрать время"},(d,n)->{
   if(n==0){min[0]=-1;clock.setText("Весь день");}
   else DayDialogs.time(a,(t,h,m)->{min[0]=h*60+m;clock.setText(MainActivity.time(min[0]));},min[0]<0?9:min[0]/60,min[0]<0?0:min[0]%60,true).show();
  }).show());
  String[] colors={"Сиреневый","Бирюзовый","Персиковый","Зелёный"};
  TextView palette=a.action(v,"Цвет: "+colors[Math.floorMod(color[0],4)],false,()->{});
  palette.setOnClickListener(x->DayDialogs.alert(a).setTitle("Цвет").setItems(colors,(d,n)->{color[0]=n;palette.setText("Цвет: "+colors[n]);}).show());
  AlertDialog d=DayDialogs.alert(a).setTitle(e==null||e.id()==0?"Новое событие":"Изменить событие").setView(v).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(-1).setOnClickListener(x->{
   String s=title.getText().toString().trim();if(s.isEmpty()){title.setError("Введите название");return;}
   a.store.putEvent(new DayStore.Event(e==null||e.id()==0?a.store.id():e.id(),s,date[0].toString(),min[0],color[0]));
   DayWidget.refresh(a);a.selected=date[0];a.month=YearMonth.from(date[0]);a.tab=TabGesture.CALENDAR;d.dismiss();a.render();
  });
 }
 void holidays(){
  LinearLayout body=a.glass.col();body.setPadding(a.dp(18),0,a.dp(18),a.dp(12));
  a.label(body,"Производственный календарь РФ",17,true);
  a.label(body,"2026–2027: проверенная офлайн-копия. Новые годы приложение загружает из XMLCalendar.ru, когда они появляются у источника.",14,false);
  a.label(body,"Загруженные данные меняют только просмотр календаря. Они не могут сами отменить рабочий будильник.",13,false);
  AlertDialog[] dialog=new AlertDialog[1];
  a.row(body,7,new String[]{"Даты 2026","Даты 2027"},-1,n->officialDates(n==0?2026:2027));
  int y=a.month.getYear();if(y!=2026&&y!=2027)a.action(body,"Даты "+y,false,()->officialDates(y));
  TextView status=a.label(body,downloadStatus(y),13,false);
  if(CalendarDownload.supported(y))a.action(body,"Загрузить календарь · "+y,true,()->{
   status.setText("Проверяю "+y+" год…");
   CalendarDownload.request(a,y,true,result->{
    if(a.isDestroyed())return;
    if(result==CalendarDownload.Result.SAVED){status.setText(downloadStatus(y));if(a.tab==0&&a.month.getYear()==y)paintMonth(0);}
    else if(result==CalendarDownload.Result.NOT_PUBLISHED)status.setText("На сайте пока нет "+y+" года. Сохранённая копия не изменена.");
    else if(result==CalendarDownload.Result.INVALID)status.setText("Получены неполные или неверные данные. Сохранённая копия не изменена.");
    else if(result==CalendarDownload.Result.CACHED)status.setText("Этот год уже проверяется. Открой список чуть позже.");
    else status.setText("Не удалось загрузить. Сохранённая копия не изменена.");
   });
  });
  CheckBox auto=new CheckBox(a);auto.setTextColor(a.glass.t.fg());auto.setText("Автообновление через интернет");auto.setChecked(CalendarDownload.auto(a));body.addView(auto);
  auto.setOnCheckedChangeListener((button,enabled)->{
   CalendarDownload.auto(a,enabled);
   if(enabled){CalendarDownload.request(a,y,false,null);CalendarDownload.request(a,LocalDate.now().getYear()+1,false,null);}
  });
  a.action(body,"Источник загрузки · XMLCalendar.ru",false,()->openSource(CalendarDownload.SOURCE));
  a.action(body,"Трудовой кодекс · статья 112",false,()->openSource(HolidayCatalog.LABOUR));
  a.action(body,"Постановление № 1466 · 2026",false,()->openSource(HolidayCatalog.ORDER26));
  a.action(body,"Постановление № 1187 · 2027",false,()->openSource(HolidayCatalog.ORDER27));
  String state=a.store.showHolidays()?"Скрыть федеральные пометки":"Показать федеральные пометки";
  a.action(body,state,false,()->{dialog[0].dismiss();a.store.showHolidays(!a.store.showHolidays());if(a.tab==0)paintMonth(0);});
  a.action(body,"Сохранить производственный ICS",false,()->{dialog[0].dismiss();export();});
  a.label(body,"Личное",17,true).setPadding(0,a.dp(14),0,0);
  a.label(body,"Свои праздники и обычные события не меняют правила рабочего будильника.",13,false);
  a.action(body,"Добавить свой праздник",true,()->{dialog[0].dismiss();personalEditor(null);});
  a.action(body,"Добавить событие",false,()->{dialog[0].dismiss();event(null);});
  a.action(body,"Мои праздники",false,this::personalList);
  ScrollView scroll=new ScrollView(a);scroll.addView(body);
  dialog[0]=DayDialogs.alert(a).setTitle("Праздники и события").setView(scroll).setPositiveButton("Закрыть",null).show();
 }
 private String downloadStatus(int year){
  CalendarDownload.Data data=CalendarDownload.cached(a,year);
  if(data==null)return (year==2026||year==2027)?"Показана проверенная офлайн-копия":"Загруженной копии за "+year+" год пока нет";
  String saved=java.time.Instant.ofEpochMilli(data.saved()).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy",MainActivity.RU));
  return "Копия XMLCalendar.ru · "+saved+(year==2026||year==2027?" · показаны встроенные проверенные даты":" · доступна без интернета");
 }
 private void officialDates(int year){
  LinearLayout rows=a.glass.col();rows.setPadding(a.dp(18),0,a.dp(18),a.dp(12));
  CalendarDownload.Data data=downloaded(LocalDate.of(year,1,1));
  a.label(rows,downloadStatus(year),13,false);
  if(year!=2026&&year!=2027&&data==null)a.label(rows,"Только федеральные даты и обычные компенсации. Переносы ещё не загружены.",14,false);
  DateTimeFormatter fmt=DateTimeFormatter.ofPattern("d MMMM",MainActivity.RU);
  for(var item:HolidayCatalog.dates(year,data)){
   a.label(rows,fmt.format(item.date())+" · "+item.title(),15,true).setPadding(0,a.dp(8),0,0);
   a.label(rows,item.source(),12,false);
  }
  ScrollView scroll=new ScrollView(a);scroll.addView(rows);scroll.setFillViewport(false);
  DayDialogs.alert(a).setTitle("Праздники и переносы · "+year).setView(scroll).setPositiveButton("Закрыть",null).show();
 }
 private void openSource(String url){
  try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(ActivityNotFoundException ignored){a.say("На телефоне нет браузера для ссылки");}
 }
 private void personalList(){
  LinearLayout rows=a.glass.col();rows.setPadding(a.dp(18),0,a.dp(18),a.dp(12));AlertDialog[] dialog=new AlertDialog[1];
  List<DayStore.PersonalHoliday> entries=a.store.personalHolidays();
  if(entries.isEmpty())a.label(rows,"Личных праздников пока нет.",14,false);
  for(var h:entries)a.action(rows,MainActivity.DATE.format(LocalDate.parse(h.date()))+" · "+h.title()+(h.annual()?" · ежегодно":""),false,()->{
   dialog[0].dismiss();personalMenu(h,true);
  });
  a.action(rows,"Добавить свой праздник",true,()->{dialog[0].dismiss();personalEditor(null);});
  ScrollView scroll=new ScrollView(a);scroll.addView(rows);
  dialog[0]=DayDialogs.alert(a).setTitle("Мои праздники").setView(scroll).setPositiveButton("Закрыть",null).show();
 }
 private void personalMenu(DayStore.PersonalHoliday h,boolean fromList){
  DayDialogs.alert(a).setTitle(h.title()).setItems(new String[]{"Редактировать","Удалить"},(d,n)->{
   if(n==0)personalEditor(h);
   else DayDialogs.alert(a).setTitle("Удалить личный праздник?").setMessage(h.title()).setNegativeButton("Отмена",null)
    .setPositiveButton("Удалить",(x,y)->{a.store.removeHoliday(h.id());if(a.tab==0)paintMonth(0);if(fromList)personalList();}).show();
  }).setNegativeButton("Закрыть",null).show();
 }
 private void personalEditor(DayStore.PersonalHoliday existing){
  LinearLayout body=a.glass.col();body.setPadding(a.dp(18),0,a.dp(18),a.dp(12));
  EditText title=new EditText(a);title.setHint("Название праздника");title.setSingleLine(true);
  if(existing!=null)title.setText(existing.title());body.addView(title);
  LocalDate[] date={existing==null?a.selected:LocalDate.parse(existing.date())};
  TextView when=a.action(body,MainActivity.DATE.format(date[0]),false,()->{});
  when.setOnClickListener(v->DayDialogs.date(a,(q,y,m,d)->{date[0]=LocalDate.of(y,m+1,d);when.setText(MainActivity.DATE.format(date[0]));},date[0].getYear(),date[0].getMonthValue()-1,date[0].getDayOfMonth()).show());
  CheckBox annual=new CheckBox(a);annual.setText("Повторять каждый год");annual.setTextColor(a.glass.t.fg());annual.setChecked(existing==null||existing.annual());body.addView(annual);
  a.label(body,"Праздник появится в календаре, но не отменит будильник.",13,false);
  AlertDialog d=DayDialogs.alert(a).setTitle(existing==null?"Новый личный праздник":"Изменить личный праздник")
   .setView(body).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create();
  d.show();d.getButton(-1).setOnClickListener(v->{
   String name=title.getText().toString().trim();if(name.isEmpty()){title.setError("Введите название");return;}
   a.store.putHoliday(new DayStore.PersonalHoliday(existing==null?a.store.id():existing.id(),name,date[0].toString(),annual.isChecked()));
   a.selected=date[0];a.month=YearMonth.from(date[0]);a.tab=TabGesture.CALENDAR;d.dismiss();a.render();
  });
 }
 private void export(){
  int y=a.month.getYear();if(!AlarmRules.hasOfficialCalendar(LocalDate.of(y,1,1))){a.say("ICS с подтверждёнными переносами есть для 2026–2027");return;}
  exportYear=y;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
   .setType("text/calendar").putExtra(Intent.EXTRA_TITLE,"EvaDay-RU-"+y+".ics");
  try{a.startActivityForResult(i,EXPORT_HOLIDAYS);}catch(Exception e){a.say("Системный выбор папки недоступен");}
 }
 void savedCalendar(Uri uri,int y){
  if(uri==null||y<2026||y>2027)return;
  new Thread(()->{
   try(OutputStream os=a.getContentResolver().openOutputStream(uri,"wt")){
    if(os==null)throw new IOException();
    StringBuilder s=new StringBuilder("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Eva Day//RU Workdays//RU\r\nCALSCALE:GREGORIAN\r\n");
    LocalDate d=LocalDate.of(y,1,1);DateTimeFormatter fmt=DateTimeFormatter.BASIC_ISO_DATE;
    for(;d.getYear()==y;d=d.plusDays(1))if(changedDay(d)){
     String date=fmt.format(d);s.append("BEGIN:VEVENT\r\nUID:ru-").append(date).append("@evaday.local\r\nDTSTAMP:").append(date)
       .append("T000000Z\r\nDTSTART;VALUE=DATE:").append(date).append("\r\nDTEND;VALUE=DATE:").append(fmt.format(d.plusDays(1)))
       .append("\r\nSUMMARY:").append(AlarmRules.isWorkingDay(d)?"Перенесённый рабочий день":"Праздничный выходной").append("\r\nEND:VEVENT\r\n");
    }
    s.append("END:VCALENDAR\r\n");os.write(s.toString().getBytes(StandardCharsets.UTF_8));a.runOnUiThread(()->a.say("Календарь сохранён"));
   }catch(IOException|RuntimeException e){a.runOnUiThread(()->a.say("Не удалось сохранить календарь"));}
  },"evaday-calendar-export").start();
 }
}
