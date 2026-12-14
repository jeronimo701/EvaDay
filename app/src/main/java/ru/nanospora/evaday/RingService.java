package ru.nanospora.evaday;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RingService extends Service {
 static final String PLAY="ru.nanospora.evaday.PLAY", STOP="ru.nanospora.evaday.STOP", SNOOZE="ru.nanospora.evaday.SNOOZE";
 private static final int NOTIFICATION=801;
 private static final int MAX_QUEUE=8;
 private static final long RING_LIMIT=10*60_000L, RAMP_LENGTH=25_000L;
 private static final String TAG="EvaDayRing";
 record Ring(long id,long when,long occurrence) {}
 private static volatile Ring active;
 private static volatile RingService running;
 private final Handler h=new Handler(Looper.getMainLooper());
 private final ExecutorService opener=Executors.newCachedThreadPool();
 private final ArrayDeque<Ring> waiting=new ArrayDeque<>();
 private final ArrayDeque<Uri> tracks=new ArrayDeque<>();
 private AudioAttributes attributes;
 private AudioFocusRequest focus;
 private PowerManager.WakeLock wake;
 private MediaPlayer player;
 private ToneGenerator generator;
 private int attempt;
 private boolean fallback, toneActive, ramp;
 private float volume;
 private long started;
 private final Runnable expire=()->finishRing(false);
 private final Runnable rampTick=new Runnable(){
  @Override public void run(){
   if(active==null||player==null||!ramp)return;
   float v=level();
   try{player.setVolume(v,v);}catch(RuntimeException ignored){}
   if(SystemClock.elapsedRealtime()-started<RAMP_LENGTH)h.postDelayed(this,500);
  }
 };
 private final Runnable toneTick=new Runnable(){
  @Override public void run(){
   if(active==null||!toneActive)return;
   if(volume>0)try{
    int gain=Math.max(1,Math.min(100,Math.round(level()*100)));
    if(generator!=null)generator.release();
    generator=new ToneGenerator(AudioManager.STREAM_ALARM,gain);
    generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,650);
   }catch(RuntimeException e){Log.w(TAG,"Alarm tone unavailable",e);}
   h.postDelayed(this,1400);
  }
 };

 static Ring current(){return active;}
 static void stopIfDisabled(Context c){
  Ring r=active;RingService service=running;
  if(r==null||service==null)return;
  DayStore.Alarm a=DayStore.get(c).alarm(r.id());
  if(a==null||!a.enabled())service.h.post(()->{
   if(r.equals(active))service.finishRing(false);
  });
 }
 @Override public void onCreate(){
  super.onCreate();running=this;
  attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
  AlarmRuntime.channels(this);
 }
 @Override public IBinder onBind(Intent i){return null;}
 @Override public int onStartCommand(Intent i,int flags,int startId){
  if(i==null){if(active==null)stopSelf(startId);return START_NOT_STICKY;}
  long id=i.getLongExtra(AlarmRuntime.ID,-1), when=i.getLongExtra(AlarmRuntime.WHEN,0), occurrence=i.getLongExtra(AlarmRuntime.OCCURRENCE,0);
  Ring r=active;
  if(STOP.equals(i.getAction())||SNOOZE.equals(i.getAction())){
   if(r!=null&&r.id()==id&&r.when()==when){
    boolean snooze=SNOOZE.equals(i.getAction());
    if(!snooze || AlarmRuntime.snooze(this,id,r.occurrence()))finishRing(snooze);
    else android.widget.Toast.makeText(this,"Не удалось отложить. Проверь разрешение на точные будильники.",android.widget.Toast.LENGTH_LONG).show();
   }else if(r==null)stopSelf(startId);
   return START_NOT_STICKY;
  }
  if(!PLAY.equals(i.getAction())){if(r==null)stopSelf(startId);return START_NOT_STICKY;}
  DayStore.Alarm a=DayStore.get(this).alarm(id);
  long now=System.currentTimeMillis();
  if(a==null||!a.enabled()||when<=0||when>now+2000||now-when>AlarmRuntime.FIRE_WINDOW){
   if(r==null){
    // The app may disable the alarm between the exact broadcast and delivery here.
    try{startForeground(NOTIFICATION,basicNotification("Будильник отключён"));}catch(RuntimeException ignored){}
    stopForeground(STOP_FOREGROUND_REMOVE);stopSelf(startId);
   }
   return START_NOT_STICKY;
  }
  Ring item=new Ring(id,when,occurrence);
  if(r==null)begin(item,a);
  else if(!r.equals(item)&&!waiting.contains(item)&&waiting.size()<MAX_QUEUE)waiting.addLast(item);
  return START_NOT_STICKY;
 }

 private Notification basicNotification(String title){
  return new Notification.Builder(this,AlarmRuntime.RING_CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
     .setContentTitle(title).setCategory(Notification.CATEGORY_ALARM).setOngoing(true).build();
 }
 private Uri identity(String action,Ring r){
  return new Uri.Builder().scheme("evaday").authority("ring").appendPath(action)
      .appendPath(Long.toString(r.id())).appendPath(Long.toString(r.when())).build();
 }
 static Intent control(Context c,String action,Ring r){
  return new Intent(c,RingService.class).setAction(action)
      .putExtra(AlarmRuntime.ID,r.id()).putExtra(AlarmRuntime.WHEN,r.when());
 }
 private PendingIntent button(String action,Ring r){
  Intent n=control(this,action,r).setData(identity(action,r));
  return PendingIntent.getService(this,0,n,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 private Notification ringingNotification(Ring r,DayStore.Alarm a){
  Intent open=new Intent(this,RingActivity.class).setData(identity("screen",r))
    .putExtra(AlarmRuntime.ID,r.id()).putExtra(AlarmRuntime.WHEN,r.when())
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
  PendingIntent screen=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  Notification.Builder b=new Notification.Builder(this,AlarmRuntime.RING_CHANNEL).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
    .setCategory(Notification.CATEGORY_ALARM).setContentTitle(AlarmRuntime.title(a)).setContentText("Звонит будильник")
    .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setAutoCancel(false)
    .setContentIntent(screen)
    .addAction(android.R.drawable.ic_media_pause,"Остановить",button(STOP,r))
    .addAction(android.R.drawable.ic_input_add,"Отложить на 10 минут",button(SNOOZE,r));
  NotificationManager n=getSystemService(NotificationManager.class);
  if(Build.VERSION.SDK_INT<34||(n!=null&&n.canUseFullScreenIntent()))b.setFullScreenIntent(screen,true);
  if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
  return b.build();
 }
 private void begin(Ring r,DayStore.Alarm a){
  active=r;
  Notification n=ringingNotification(r,a);
  try{
   if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
   else startForeground(NOTIFICATION,n);
  }catch(RuntimeException denied){
   Log.w(TAG,"Alarm foreground service could not be started",denied);
   active=null;stopSelf();return;
  }
  started=SystemClock.elapsedRealtime();
  h.postDelayed(expire,RING_LIMIT);
  PowerManager manager=getSystemService(PowerManager.class);
  if(manager!=null)try{
   wake=manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"EvaDay:alarm");
   wake.setReferenceCounted(false);wake.acquire(RING_LIMIT+10_000L);
  }catch(RuntimeException ignored){}
  DayStore.Profile p=DayStore.get(this).profile(a.profileId());
  volume=(p==null?80:Math.min(100,Math.max(0,p.volume())))/100f;
  ramp=p==null||p.ramp();
  requestFocus();
  fallback=false;tracks.clear();
  if(p!=null&&p.playlist()!=null){
   try{
    java.util.List<String> values=java.util.Arrays.asList(p.playlist().split("\\n",34));
    Uri selected=AlarmFolder.tree(values);
    boolean folderAccessible=selected!=null&&persisted(selected);
    for(int idx=selected==null?0:1;idx<values.size();idx++){
     String text=values.get(idx);
     if(tracks.size()>=32)break;
     if(text.length()>2048)continue;
     Uri u=Uri.parse(text.trim());
     boolean granted=selected==null?localProvider(u)&&persisted(u):folderAccessible&&AlarmFolder.child(selected,u);
     if(granted&&!tracks.contains(u))tracks.addLast(u);
    }
   }catch(RuntimeException e){Log.w(TAG,"Local playlist unavailable; using standard alarm");}
  }
  playNext();
 }
 private static boolean localProvider(Uri u){
  if(!"content".equals(u.getScheme()))return false;
  String a=u.getAuthority();
  // SAF can expose cloud accounts. Only system on-device providers are opened unattended.
  return "com.android.externalstorage.documents".equals(a) || "com.android.providers.downloads.documents".equals(a)
      || "com.android.providers.media.documents".equals(a) || "media".equals(a);
 }
 private boolean persisted(Uri u){
  for(UriPermission permission:getContentResolver().getPersistedUriPermissions())
   if(permission.isReadPermission()&&permission.getUri().equals(u))return true;
  return false;
 }
 private void requestFocus(){
  AudioManager m=getSystemService(AudioManager.class);
  if(m==null)return;
  try{
   focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
      .setAudioAttributes(attributes).setOnAudioFocusChangeListener(change->{}).build();
   m.requestAudioFocus(focus);
  }catch(RuntimeException ignored){}
 }
 private float level(){
  if(!ramp)return volume;
  float part=Math.min(1f,Math.max(0f,(SystemClock.elapsedRealtime()-started)/(float)RAMP_LENGTH));
  return volume*(.14f+.86f*part);
 }
 private static void release(MediaPlayer p){
  if(p!=null)try{p.release();}catch(RuntimeException ignored){}
 }
 private void stopPlayer(){
  h.removeCallbacks(rampTick);
  release(player);player=null;
 }
 private void playNext(){
  stopPlayer();
  if(active==null)return;
  Uri next=tracks.pollFirst();
  boolean loop=false;
  if(next==null&&!fallback){
   fallback=true;loop=true;
   next=RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
  }
  if(next==null){playTone();return;}
  final int ticket=++attempt;
  final Uri uri=next;
  final boolean repeat=loop;
  Runnable timeout=()->{
   if(ticket!=attempt||active==null)return;
   if(repeat)playTone();else {tracks.clear();playNext();}
  };
  h.postDelayed(timeout,2200);
  opener.execute(()->{
   MediaPlayer candidate=null;
   try{
    candidate=new MediaPlayer();candidate.setAudioAttributes(attributes);
    candidate.setDataSource(getApplicationContext(),uri);
    MediaPlayer prepared=candidate;
    h.post(()->{
     if(ticket!=attempt||active==null){release(prepared);return;}
     player=prepared;
     try{
      player.setLooping(repeat);
      player.setOnPreparedListener(p->{
       if(ticket!=attempt||active==null||p!=player)return;
       h.removeCallbacks(timeout);
       try{float v=level();p.setVolume(v,v);p.start();if(ramp)h.postDelayed(rampTick,500);}
       catch(RuntimeException e){if(repeat)playTone();else playNext();}
      });
      player.setOnCompletionListener(p->{if(ticket==attempt&&active!=null)playNext();});
      player.setOnErrorListener((p,what,extra)->{
       if(ticket==attempt&&active!=null){h.removeCallbacks(timeout);if(repeat)playTone();else playNext();}
       return true;
      });
      player.prepareAsync();
     }catch(RuntimeException e){h.removeCallbacks(timeout);if(repeat)playTone();else playNext();}
    });
   }catch(Exception|OutOfMemoryError e){
    release(candidate);
    h.post(()->{
     if(ticket!=attempt||active==null)return;
     h.removeCallbacks(timeout);
     if(repeat)playTone();else playNext();
    });
   }
  });
 }
 private void playTone(){
  attempt++;stopPlayer();
  if(!toneActive&&active!=null){toneActive=true;h.post(toneTick);}
 }
 private void clearEffects(){
  h.removeCallbacksAndMessages(null);
  attempt++;toneActive=false;
  stopPlayer();
  if(generator!=null){generator.release();generator=null;}
  if(focus!=null){
   AudioManager m=getSystemService(AudioManager.class);
   if(m!=null)try{m.abandonAudioFocusRequest(focus);}catch(RuntimeException ignored){}
   focus=null;
  }
  if(wake!=null){if(wake.isHeld())wake.release();wake=null;}
 }
 private void finishRing(boolean snoozed){
  Ring r=active;
  if(r==null)return;
  active=null;clearEffects();
  AlarmRuntime.complete(this,r.id(),r.occurrence(),!snoozed);
  for(Ring next;(next=waiting.pollFirst())!=null;){
   DayStore.Alarm a=DayStore.get(this).alarm(next.id());
   if(a!=null&&a.enabled()&&System.currentTimeMillis()-next.when()<=AlarmRuntime.FIRE_WINDOW){begin(next,a);return;}
  }
  stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
 }
 @Override public void onDestroy(){
  if(running==this){running=null;active=null;}
  clearEffects();opener.shutdownNow();waiting.clear();
  super.onDestroy();
 }
}
