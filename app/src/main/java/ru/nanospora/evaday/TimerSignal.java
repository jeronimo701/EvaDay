package ru.nanospora.evaday;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;

public final class TimerSignal extends Service {
 private static final int ID=942;
 private static final String CHANNEL="eva_timer_done_v1";
 private final Handler h=new Handler(Looper.getMainLooper());
 private Ringtone sound; private ToneGenerator tone;
 static void start(Context c){
  try{c.startForegroundService(new Intent(c,TimerSignal.class));}catch(RuntimeException ignored){}
 }
 static void stop(Context c){try{c.stopService(new Intent(c,TimerSignal.class));}catch(RuntimeException ignored){}}
 @Override public IBinder onBind(Intent i){return null;}
 @Override public int onStartCommand(Intent i,int flags,int id){
  if(i==null||TimerRuntime.get(this).phase()!=TimerRuntime.DONE){stopSelf();return START_NOT_STICKY;}
  if(sound!=null||tone!=null)return START_NOT_STICKY;
  NotificationManager nm=getSystemService(NotificationManager.class);
  if(nm==null){stopSelf();return START_NOT_STICKY;}
  NotificationChannel ch=new NotificationChannel(CHANNEL,"Окончание таймера",NotificationManager.IMPORTANCE_HIGH);
  ch.setSound(null,null);nm.createNotificationChannel(ch);
  int pi=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
  Intent open=new Intent(this,MainActivity.class).putExtra("show_alarms",true).putExtra("show_timer",true)
   .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  PendingIntent show=PendingIntent.getActivity(this,949,open,pi);
  PendingIntent off=PendingIntent.getBroadcast(this,949,new Intent(this,TimerReceiver.class).setAction(TimerRuntime.STOP),pi);
  Notification.Builder n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle("Таймер закончился")
   .setContentText("Открыть или выключить сигнал").setCategory(Notification.CATEGORY_ALARM).setOngoing(true)
   .setContentIntent(show).addAction(android.R.drawable.ic_media_pause,"Остановить",off).setOnlyAlertOnce(true);
  try{startForeground(ID,n.build());}catch(RuntimeException ignored){stopSelf();return START_NOT_STICKY;}
  AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
  try{
   sound=RingtoneManager.getRingtone(this,RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM));
   if(sound!=null){sound.setAudioAttributes(attrs);if(Build.VERSION.SDK_INT>=28)sound.setLooping(true);sound.play();}
  }catch(RuntimeException ignored){sound=null;}
  if(sound==null||!sound.isPlaying())pulse();
  h.postDelayed(this::stopSelf,60_000);
  return START_NOT_STICKY;
 }
 private void pulse(){
  try{
   if(tone==null)tone=new ToneGenerator(AudioManager.STREAM_ALARM,75);
   tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,350);
   h.postDelayed(this::pulse,1400);
  }catch(RuntimeException ignored){}
 }
 @Override public void onDestroy(){
  h.removeCallbacksAndMessages(null);if(sound!=null)try{sound.stop();}catch(RuntimeException ignored){}
  if(tone!=null)tone.release();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
 }
}
