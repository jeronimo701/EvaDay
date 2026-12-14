package ru.nanospora.evaday;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;

public final class SystemCalendarEntry extends Activity {
 @Override protected void onCreate(Bundle b){
  super.onCreate(b);
  Intent src=getIntent(),next=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("show_calendar",true);
  try{
   if(Intent.ACTION_INSERT.equals(src.getAction())||Intent.ACTION_INSERT_OR_EDIT.equals(src.getAction())){
    String title=src.getStringExtra(CalendarContract.Events.TITLE);
    if(title!=null&&title.length()>160)title=title.substring(0,160);
    next.putExtra("new_calendar_event",true).putExtra("event_title",title)
     .putExtra("event_begin",src.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,0))
     .putExtra("event_all_day",src.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY,false));
   }else{
    Uri data=src.getData();
    if(data!=null&&data.getPathSegments().size()==2&&"time".equals(data.getPathSegments().get(0)))
     next.putExtra("event_begin",Long.parseLong(data.getLastPathSegment()));
   }
  }catch(RuntimeException ignored){}
  startActivity(next);finish();
 }
}
