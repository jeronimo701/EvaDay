package ru.nanospora.evaday;

import android.app.job.*;
import android.content.*;
import java.time.LocalDate;

public final class CalendarDownloadJob extends JobService {
 private static final int ID=742019;
 private volatile boolean cancelled;
 @Override public boolean onStartJob(JobParameters params){
  cancelled=false;
  if(!CalendarDownload.auto(this))return false;
  int y=LocalDate.now().getYear();
  new Thread(()->{
   if(!cancelled)CalendarDownload.fetch(this,y);
   if(!cancelled)CalendarDownload.fetch(this,y+1);
   if(!cancelled)jobFinished(params,false);
  },"eva-day-calendar-sync").start();
  return true;
 }
 @Override public boolean onStopJob(JobParameters params){cancelled=true;return false;}
 static void plan(Context context){
  JobScheduler scheduler=context.getSystemService(JobScheduler.class);
  if(!CalendarDownload.auto(context)){scheduler.cancel(ID);return;}
  if(scheduler.getPendingJob(ID)!=null)return;
  JobInfo j=new JobInfo.Builder(ID,new ComponentName(context,CalendarDownloadJob.class))
   .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(7*24*60*60*1000L)
   .setPersisted(true).build();
  try{scheduler.schedule(j);}catch(RuntimeException ignored){}
 }
}
