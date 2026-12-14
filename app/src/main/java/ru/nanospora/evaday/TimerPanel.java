package ru.nanospora.evaday;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.os.*;
import android.text.InputFilter;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.Locale;

final class TimerPanel {
 private final MainActivity a;
 private final Handler h=new Handler(Looper.getMainLooper());
 private View root;
 private TextView reading,status,primary,reset;
 private EditText hours,minutes,seconds;
 private LinearLayout fields,presets;
 private boolean needsDefault;
 private final Runnable tick=new Runnable(){@Override public void run(){
  if(root==null||!root.isAttachedToWindow())return;
  render();h.postDelayed(this,240);
 }};
 TimerPanel(MainActivity a){this.a=a;}
 void renderPage(LinearLayout contents){
  LinearLayout p=a.panel(contents,false);root=p;
  reading=a.label(p,"",43,true);reading.setGravity(Gravity.CENTER_HORIZONTAL);reading.setSingleLine();
  status=a.label(p,"",14,false);status.setGravity(Gravity.CENTER_HORIZONTAL);
  fields=new LinearLayout(a);p.addView(fields);
  hours=field("Часы");minutes=field("Минуты");seconds=field("Секунды");
  presets=a.glass.col();p.addView(presets);
  a.row(presets,6,new String[]{"1 мин","5 мин","10 мин","25 мин"},-1,n->{
   write(new int[]{1,5,10,25}[n]*60_000L);reading.setText(format(value()));
  });
  primary=a.action(p,"Запустить",true,this::go);
  reset=a.action(p,"Сбросить",false,()->{TimerRuntime.reset(a);write(TimerRuntime.get(a).duration());render();});
  a.label(p,"Таймер работает и на других вкладках, и при погашенном экране.",12,false);
  p.setFocusableInTouchMode(true);p.requestFocus();
  write(TimerRuntime.get(a).duration());render();
  p.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
   @Override public void onViewAttachedToWindow(View v){h.removeCallbacks(tick);h.post(tick);}
   @Override public void onViewDetachedFromWindow(View v){h.removeCallbacks(tick);}
  });
  if(p.isAttachedToWindow())h.post(tick);
 }
 private EditText field(String label){
  LinearLayout column=a.glass.col();column.setPadding(a.dp(4),a.dp(5),a.dp(4),a.dp(1));fields.addView(column,new LinearLayout.LayoutParams(0,-2,1));
  TextView caption=a.label(column,label,12,false);caption.setGravity(Gravity.CENTER_HORIZONTAL);
  EditText e=new EditText(a);e.setInputType(InputType.TYPE_CLASS_NUMBER);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
  e.setContentDescription(label);e.setTextColor(a.glass.t.fg());e.setGravity(Gravity.CENTER_HORIZONTAL);
  e.setSelectAllOnFocus(true);e.setTextSize(20);e.setBackgroundTintList(ColorStateList.valueOf(a.glass.t.accent()));
  column.addView(e);return e;
 }
 private void go(){
  if(!AlarmRuntime.canSchedule(a)){AlarmRuntime.requestExact(a);return;}
  TimerRuntime.State s=TimerRuntime.get(a);
  if(s.phase()==TimerRuntime.RUNNING){TimerRuntime.pause(a);render();return;}
  if(s.phase()==TimerRuntime.DONE){TimerRuntime.reset(a);render();return;}
  InputMethodManager imm=a.getSystemService(InputMethodManager.class);
  if(imm!=null)imm.hideSoftInputFromWindow(primary.getWindowToken(),0);
  long time=value();
  if(s.phase()==TimerRuntime.IDLE && time<=0){a.say("Введи время: секунды и минуты от 0 до 59");return;}
  if(!(s.phase()==TimerRuntime.PAUSED?TimerRuntime.resume(a):TimerRuntime.start(a,time)))a.say("Не удалось поставить точный таймер. Проверь разрешения Android.");
  render();
 }
 private void render(){
  TimerRuntime.State s=TimerRuntime.get(a);
  boolean idle=s.phase()==TimerRuntime.IDLE;
  if(idle&&needsDefault){write(s.duration());needsDefault=false;}else if(!idle)needsDefault=true;
  int vis=idle?View.VISIBLE:View.GONE;
  fields.setVisibility(vis);presets.setVisibility(vis);
  long left=idle?value():TimerRuntime.left(a,s);
  reading.setText(format(left));
  if(!AlarmRuntime.canSchedule(a)&&s.phase()!=TimerRuntime.DONE){status.setText("Нет разрешения на точные будильники");primary.setText("Разрешить");}
  else{
   status.setText(s.phase()==TimerRuntime.RUNNING?"Идёт отсчёт":s.phase()==TimerRuntime.PAUSED?"Пауза":s.phase()==TimerRuntime.DONE?"Время вышло":"Задай длительность");
   primary.setText(s.phase()==TimerRuntime.RUNNING?"Пауза":s.phase()==TimerRuntime.PAUSED?"Продолжить":s.phase()==TimerRuntime.DONE?"Остановить сигнал":"Запустить");
  }
  reset.setVisibility(idle||s.phase()==TimerRuntime.DONE?View.GONE:View.VISIBLE);
 }
 private void write(long value){
  long s=value/1000;hours.setText(String.format(Locale.ROOT,"%02d",s/3600));minutes.setText(String.format(Locale.ROOT,"%02d",s/60%60));
  seconds.setText(String.format(Locale.ROOT,"%02d",s%60));
 }
 private static int n(EditText e){try{return Integer.parseInt(e.getText().toString());}catch(NumberFormatException ignored){return 0;}}
 private long value(){
  long h=n(hours),m=n(minutes),s=n(seconds);return h<=23&&m<60&&s<60?(3600*h+60*m+s)*1000:0;
 }
 private static String format(long ms){
  long s=(ms+999)/1000;
  return String.format(Locale.ROOT,"%02d:%02d:%02d",s/3600,(s/60)%60,s%60);
 }
}
