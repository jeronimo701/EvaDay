package ru.nanospora.evaday;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.AlarmClock;
import java.time.*;
import java.util.*;

public final class SystemAlarmEntry extends Activity {
 @Override protected void onCreate(Bundle b){
  super.onCreate(b);
  Intent old=getIntent();Intent next=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("show_alarms",true);
  try{
   if(AlarmClock.ACTION_SET_ALARM.equals(old.getAction())){
    int h=old.getIntExtra(AlarmClock.EXTRA_HOUR,-1),m=old.getIntExtra(AlarmClock.EXTRA_MINUTES,-1),mask=0;
    ArrayList<Integer> days=old.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS);
    if(days!=null)for(Integer d:days)if(d!=null&&d>=Calendar.SUNDAY&&d<=Calendar.SATURDAY)mask|=1<<((d+5)%7);
    String message=old.getStringExtra(AlarmClock.EXTRA_MESSAGE);if(message==null||message.trim().isEmpty())message="Будильник";
    if(message.length()>140)message=message.substring(0,140);
    if(h>=0&&h<=23&&m>=0&&m<=59){
     LocalDate d=LocalDate.now();ZonedDateTime date=d.atTime(h,m).atZone(ZoneId.systemDefault());
     if(!date.toInstant().isAfter(Instant.now()))date=d.plusDays(1).atTime(h,m).atZone(ZoneId.systemDefault());
     long target=mask==0?date.toInstant().toEpochMilli():0;
     if(old.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI,false)&&!old.hasExtra(AlarmClock.EXTRA_RINGTONE)&&!old.hasExtra(AlarmClock.EXTRA_VIBRATE)&&AlarmRuntime.canSchedule(this)){
      DayStore s=DayStore.get(this);
      s.putAlarm(new DayStore.Alarm(s.id(),message,h*60+m,mask,true,0,target,0));AlarmRuntime.reschedule(this);finish();return;
     }
     next.putExtra("new_min",h*60+m).putExtra("new_days",mask).putExtra("new_epoch",target).putExtra("new_alarm_name",message);
    }else next.putExtra("new_alarm",true);
   }
  }catch(RuntimeException ignored){}
  startActivity(next);finish();
 }
}
