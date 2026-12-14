package ru.nanospora.evaday;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

final class DayStore {
 record Alarm(long id,String title,int minute,int days,boolean enabled,long profileId,long onceEpoch,long baseSkipEpoch){}
 record Profile(long id,String name,long zoneId,int geoMode,boolean workOnly,int volume,boolean ramp,String playlist){}
 record Zone(long id,String name,double lat,double lon,int radius){}
 record Prefs(int remindMode,int remindValue){}
 record Event(long id,String title,String date,int minute,int color){}
 record PersonalHoliday(long id,String title,String date,boolean annual){}
 private final SharedPreferences d;
 private static DayStore instance;
 static synchronized DayStore get(Context c){if(instance==null)instance=new DayStore(c.getApplicationContext());return instance;}
 private final Context app;
 private DayStore(Context c){
  app=c;d=c.createDeviceProtectedStorageContext().getSharedPreferences("alarm_state",Context.MODE_PRIVATE);
  // Calendar events are credential-protected and never opened by the boot receiver.
 }
 private SharedPreferences calendar(){return app.getSharedPreferences("calendar_state",Context.MODE_PRIVATE);}
 synchronized long id(){long n=d.getLong("id",0L)+1L;commit(d.edit().putLong("id",n));return n;}
 private static void commit(SharedPreferences.Editor e){if(!e.commit())throw new IllegalStateException("Не удалось сохранить данные");}
 synchronized List<Alarm> alarms(){
  ArrayList<Alarm> out=new ArrayList<>();for(JSONObject o:array(d,"alarms"))out.add(new Alarm(o.optLong("id"),o.optString("title"),o.optInt("minute"),o.optInt("days"),o.optBoolean("enabled"),o.optLong("profile"),o.optLong("once"),o.optLong("skip")));
  out.sort(Comparator.comparingInt(Alarm::minute).thenComparingLong(Alarm::id));return out;
 }
 synchronized Alarm alarm(long id){for(Alarm a:alarms())if(a.id==id)return a;return null;}
 synchronized void putAlarm(Alarm a){set(d,"alarms",a.id,obj("id",a.id,"title",a.title,"minute",a.minute,"days",a.days,"enabled",a.enabled,"profile",a.profileId,"once",a.onceEpoch,"skip",a.baseSkipEpoch));}
 synchronized void removeAlarm(long id){set(d,"alarms",id,null);}
 synchronized List<Profile> profiles(){
  ArrayList<Profile> out=new ArrayList<>();for(JSONObject o:array(d,"profiles"))out.add(new Profile(o.optLong("id"),o.optString("name"),o.optLong("zone"),o.optInt("mode"),o.optBoolean("work"),o.optInt("volume",80),o.optBoolean("ramp",true),o.optString("playlist")));
  return out;
 }
 synchronized Profile profile(long id){for(Profile p:profiles())if(p.id==id)return p;return null;}
 synchronized void putProfile(Profile p){set(d,"profiles",p.id,obj("id",p.id,"name",p.name,"zone",p.zoneId,"mode",p.geoMode,"work",p.workOnly,"volume",p.volume,"ramp",p.ramp,"playlist",p.playlist));}
 synchronized List<Zone> zones(){
  ArrayList<Zone> out=new ArrayList<>();for(JSONObject o:array(d,"zones"))out.add(new Zone(o.optLong("id"),o.optString("name"),o.optDouble("lat"),o.optDouble("lon"),o.optInt("radius",500)));
  return out;
 }
 synchronized Zone zone(long id){for(Zone z:zones())if(z.id==id)return z;return null;}
 synchronized void putZone(Zone z){set(d,"zones",z.id,obj("id",z.id,"name",z.name,"lat",z.lat,"lon",z.lon,"radius",z.radius));}
 synchronized Prefs prefs(){return new Prefs(d.getInt("remind_mode",0),d.getInt("remind_value",720));}
 synchronized void putPrefs(Prefs p){commit(d.edit().putInt("remind_mode",p.remindMode).putInt("remind_value",p.remindValue));}
 synchronized int theme(){return d.getInt("theme",0);}
 synchronized void setTheme(int t){commit(d.edit().putInt("theme",t));}
 synchronized int motion(){return d.getInt("motion",1);}
 synchronized int tabMotion(){int n=d.getInt("tab_motion",motion()==0?DayDeck.NONE:DayDeck.EDGE);return Math.max(0,Math.min(DayDeck.NONE,n));}
 synchronized void tabMotion(int n){commit(d.edit().putInt("tab_motion",n));}
 synchronized void setMotion(int t){commit(d.edit().putInt("motion",t));}
 synchronized List<Event> events(){
  ArrayList<Event> out=new ArrayList<>();for(JSONObject o:array(calendar(),"events"))out.add(new Event(o.optLong("id"),o.optString("title"),o.optString("date"),o.optInt("minute",-1),o.optInt("color")));
  out.sort(Comparator.comparing(Event::date).thenComparingInt(Event::minute));return out;
 }
 synchronized void putEvent(Event e){set(calendar(),"events",e.id,obj("id",e.id,"title",e.title,"date",e.date,"minute",e.minute,"color",e.color));}
 synchronized void removeEvent(long id){set(calendar(),"events",id,null);}
 synchronized List<PersonalHoliday> personalHolidays(){
  ArrayList<PersonalHoliday> out=new ArrayList<>();
  for(JSONObject o:array(calendar(),"personal_holidays")){
   String date=o.optString("date"),title=o.optString("title");
   try{java.time.LocalDate.parse(date);}catch(java.time.DateTimeException bad){continue;}
   if(!title.trim().isEmpty())out.add(new PersonalHoliday(o.optLong("id"),title,date,o.optBoolean("annual")));
  }
  out.sort(Comparator.comparing(PersonalHoliday::date).thenComparing(PersonalHoliday::title));return out;
 }
 synchronized void putHoliday(PersonalHoliday h){set(calendar(),"personal_holidays",h.id,obj("id",h.id,"title",h.title,"date",h.date,"annual",h.annual));}
 synchronized void removeHoliday(long id){set(calendar(),"personal_holidays",id,null);}
 synchronized boolean showHolidays(){return calendar().getBoolean("show_holidays",true);}
 synchronized void showHolidays(boolean v){commit(calendar().edit().putBoolean("show_holidays",v));}
 private static JSONObject obj(Object... v){try{JSONObject o=new JSONObject();for(int i=0;i<v.length;i+=2)o.put((String)v[i],v[i+1]);return o;}catch(JSONException bad){throw new IllegalArgumentException(bad);}}
 private static List<JSONObject> array(SharedPreferences p,String k){
  ArrayList<JSONObject> a=new ArrayList<>();
  try{JSONArray raw=new JSONArray(p.getString(k,"[]"));for(int i=0;i<raw.length();i++){JSONObject o=raw.optJSONObject(i);if(o!=null)a.add(o);}}catch(JSONException ignored){}
  return a;
 }
 private static void set(SharedPreferences p,String k,long id,JSONObject item){
  JSONArray next=new JSONArray();boolean seen=false;
  for(JSONObject o:array(p,k)){if(o.optLong("id")==id){if(!seen&&item!=null)next.put(item);seen=true;}else next.put(o);}
  if(!seen&&item!=null)next.put(item);commit(p.edit().putString(k,next.toString()));
 }
}
