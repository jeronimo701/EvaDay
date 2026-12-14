package ru.nanospora.evaday;

import android.content.*;
public final class TimerReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context c,Intent i){
  if(i==null||i.getAction()==null)return;
  switch(i.getAction()){
   case TimerRuntime.FIRE:TimerRuntime.fire(c,i.getLongExtra("token",0));break;
   case TimerRuntime.STOP:TimerRuntime.reset(c);break;
   case Intent.ACTION_LOCKED_BOOT_COMPLETED:case Intent.ACTION_BOOT_COMPLETED:
   case Intent.ACTION_MY_PACKAGE_REPLACED:case Intent.ACTION_TIME_CHANGED:
   case "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED":
    TimerRuntime.recover(c);break;
   default:break;
  }
 }
}
