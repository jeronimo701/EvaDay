package ru.nanospora.evaday;

import android.content.*;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

final class CalendarDownload {
 static final String SOURCE="https://www.xmlcalendar.ru/index.php?country=ru";
 private static final long RETRY=24*60*60*1000L, FRESH=7*RETRY;
 private static final int MAX_BYTES=16384;
 private static final ExecutorService IO=Executors.newSingleThreadExecutor();
 private static final Handler UI=new Handler(Looper.getMainLooper());
 private static final Map<Integer,Optional<Data>> memory=new HashMap<>();
 private static final Set<Integer> pending=new HashSet<>();
 record Data(int year, Map<LocalDate,Character> marks, long saved){
  boolean working(LocalDate date){
   Character c=marks.get(date);return c==null||c=='*';
  }
  Character mark(LocalDate d){return marks.get(d);}
 }
 enum Result {SAVED, CACHED, NOT_PUBLISHED, UNAVAILABLE, INVALID}
 private CalendarDownload(){}
 static boolean supported(int year){return year>=2013&&year<=Math.min(2100,LocalDate.now().getYear()+3);}
 private static SharedPreferences store(Context c){return c.getSharedPreferences("production_download",Context.MODE_PRIVATE);}
 static boolean auto(Context c){return store(c).getBoolean("auto",true);}
 static void auto(Context c,boolean setting){store(c).edit().putBoolean("auto",setting).apply();CalendarDownloadJob.plan(c);}
 static synchronized Data cached(Context c,int year){
  Optional<Data> value=memory.get(year);
  if(value!=null)return value.orElse(null);
  SharedPreferences p=store(c);Data d=null;
  String raw=p.getString("payload-"+year,null);
  if(raw!=null)try{d=parse(raw,year,p.getLong("saved-"+year,0));}catch(JSONException|RuntimeException ignored){}
  memory.put(year,Optional.ofNullable(d));return d;
 }
 static void request(Context context,int year,boolean manual,Consumer<Result> done){
  Context c=context.getApplicationContext();
  if(!supported(year)||(!manual&&!auto(c))){if(done!=null)done.accept(Result.NOT_PUBLISHED);return;}
  synchronized(CalendarDownload.class){
   Data existing=cached(c,year);
   long now=System.currentTimeMillis(), at=store(c).getLong("attempt-"+year,0);
   if(!manual&&((existing!=null&&now-existing.saved<FRESH&&now>=existing.saved)||(now-at<RETRY&&now>=at)))return;
   if(pending.contains(year)){if(done!=null)done.accept(Result.CACHED);return;}
   pending.add(year);
  }
  IO.execute(()->{
   Result what=fetch(c,year);
   synchronized(CalendarDownload.class){pending.remove(year);}
   if(done!=null)UI.post(()->done.accept(what));
  });
 }
 static Result fetch(Context c,int year){
  long at=System.currentTimeMillis();
  SharedPreferences p=store(c);p.edit().putLong("attempt-"+year,at).apply();
  HttpsURLConnection connection=null;
  try{
   URL endpoint=new URL("https://www.xmlcalendar.ru/data/ru/"+year+"/calendar.json");
   connection=(HttpsURLConnection)endpoint.openConnection();
   connection.setConnectTimeout(7000);connection.setReadTimeout(7000);
   connection.setInstanceFollowRedirects(false);
   connection.setRequestProperty("Accept","application/json");
   int status=connection.getResponseCode();
   if(status==404||status==410)return Result.NOT_PUBLISHED;
   if(status!=200)return Result.UNAVAILABLE;
   if(connection.getContentLength()>MAX_BYTES)return Result.INVALID;
   byte[] tmp=new byte[2048];
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=connection.getInputStream()){
    int n;while((n=in.read(tmp))!=-1){if(bytes.size()+n>MAX_BYTES)return Result.INVALID;bytes.write(tmp,0,n);}
   }
   String source=new String(bytes.toByteArray(),StandardCharsets.UTF_8);
   Data data=parse(source,year,at);
   synchronized(CalendarDownload.class){
    if(!p.edit().putString("payload-"+year,source).putLong("saved-"+year,at).commit())return Result.UNAVAILABLE;
    memory.put(year,Optional.of(data));
   }
   return Result.SAVED;
  }catch(JSONException|IllegalArgumentException e){return Result.INVALID;}
  catch(IOException|SecurityException e){return Result.UNAVAILABLE;}
  finally{if(connection!=null)connection.disconnect();}
 }
 static Data parse(String raw,int year,long at)throws JSONException{
  if(raw.length()>MAX_BYTES||year<2013||year>2100)throw new JSONException("Bounds");
  JSONObject root=new JSONObject(raw);
  if(root.getInt("year")!=year)throw new JSONException("Wrong year");
  JSONArray months=root.getJSONArray("months");
  if(months.length()!=12)throw new JSONException("Missing months");
  Set<Integer> seen=new HashSet<>();
  Map<LocalDate,Character> marks=new HashMap<>();
  int daysOff=0;
  for(int i=0;i<12;i++){
   JSONObject token=months.getJSONObject(i);int month=token.getInt("month");
   if(month<1||month>12||!seen.add(month))throw new JSONException("Wrong month");
   String list=token.getString("days");if(list.isEmpty()||list.length()>160)throw new JSONException("Empty month");
   for(String cell:list.split(",",-1)){
    if(!cell.matches("[1-9][0-9]?[+*]?"))throw new JSONException("Day syntax");
    char last=cell.charAt(cell.length()-1);
    char type=last=='*'||last=='+'?last:'-';
    int day=Integer.parseInt(type=='-'?cell:cell.substring(0,cell.length()-1));
    LocalDate date;
    try{date=LocalDate.of(year,month,day);}catch(DateTimeException e){throw new JSONException("Bad day");}
    if(marks.put(date,type)!=null)throw new JSONException("Duplicate day");
    if(type!='*')daysOff++;
   }
  }
  JSONObject statistics=root.getJSONObject("statistic");
  if(daysOff<95||daysOff>150||statistics.getInt("holidays")!=daysOff||
     statistics.getInt("workdays")!=Year.of(year).length()-daysOff)throw new JSONException("Totals");
  Data data=new Data(year,Collections.unmodifiableMap(marks),at);
  for(int d=1;d<=8;d++)if(data.working(LocalDate.of(year,1,d)))throw new JSONException("Missing holidays");
  for(int key:new int[]{223,308,501,509,612,1104})
   if(data.working(LocalDate.of(year,key/100,key%100)))throw new JSONException("Missing holidays");
  // Weekend entries are explicit in this format, including marked working Saturdays.
  for(LocalDate d=LocalDate.of(year,1,1);d.getYear()==year;d=d.plusDays(1))
   if(d.getDayOfWeek().getValue()>=6&&data.mark(d)==null)throw new JSONException("Missing weekend");
  return data;
 }
}
