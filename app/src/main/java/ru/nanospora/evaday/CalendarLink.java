package ru.nanospora.evaday;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;
import java.time.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Optional system calendar bridge. Local entries are not moved, reconciled or silently synced. */
final class CalendarLink {
    static final int READ_REQUEST=205, WRITE_REQUEST=206;
    private static final String KEY="calendar_id";
    private static final int MAX_MONTH_ITEMS=2000, MAX_INSTANCE_SCAN=5000;
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"EvaDayCalendar");t.setDaemon(true);return t;
    });

    record Item(long eventId,String title,LocalDate date,int minute,String calendarName){}
    private record Choice(long id,String name,String account,int access){
        boolean writable(){return access>=Calendars.CAL_ACCESS_CONTRIBUTOR;}
        String label(){return name+(account.isEmpty()?"":" · "+account)+(writable()?"":" (только чтение)");}
    }
    private record Pending(long calendar,DayStore.Event event){}
    private final MainActivity activity;
    private final Context app;
    private final SharedPreferences prefs;
    private Pending pending;
    private boolean readingPermission,writingPermission,writeRunning,settingsLoading;

    CalendarLink(MainActivity activity){
        this.activity=activity;
        app=activity.getApplicationContext(); // Credential storage by default; never use the direct-boot context here.
        prefs=app.getSharedPreferences("system_calendar_link",Context.MODE_PRIVATE);
    }

    private boolean alive(){return !activity.isFinishing()&&!activity.isDestroyed();}
    private boolean has(String permission){return app.checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED;}
    private long selection(){return prefs.getLong(KEY,0);}
    static long selected(Context c){return c.getSharedPreferences("system_calendar_link",Context.MODE_PRIVATE).getLong(KEY,0);}

    void settings(){
        if(!alive()||readingPermission||settingsLoading)return;
        if(!has(Manifest.permission.READ_CALENDAR)){
            if(selection()!=0){
                DayDialogs.alert(activity).setTitle("Системный календарь")
                  .setMessage("Разрешение на чтение отключено. Локальные события по-прежнему доступны.")
                  .setPositiveButton("Разрешить чтение",(d,i)->requestRead())
                  .setNeutralButton("Отключить связь",(d,i)->choose(0))
                  .setNegativeButton("Отмена",null).show();
            }else requestRead();
            return;
        }
        settingsLoading=true;
        IO.execute(()->{
            List<Choice> result=null;
            try{result=choices(0);}catch(RuntimeException ignored){}
            List<Choice> list=result;
            activity.runOnUiThread(()->{
                settingsLoading=false;
                if(!alive())return;
                if(list==null){activity.say("Системный календарь сейчас недоступен.");return;}
                List<String> labels=new ArrayList<>();
                labels.add("Без системного календаря");
                int checked=0;
                long selected=selection();
                for(int i=0;i<list.size();i++){
                    Choice c=list.get(i);
                    if(c.id==selected)checked=i+1;
                    labels.add(c.label());
                }
                if(list.isEmpty())labels.set(0,"Нет доступных календарей · показывать только локальные");
                DayDialogs.alert(activity).setTitle("Системный календарь")
                 .setSingleChoiceItems(labels.toArray(new String[0]),checked,(dialog,index)->{
                    choose(index==0?0:list.get(index-1).id);
                    dialog.dismiss();
                 }).setNegativeButton("Отмена",null).show();
            });
        });
    }

    private void requestRead(){
        if(!alive()||readingPermission)return;
        readingPermission=true;
        activity.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR},READ_REQUEST);
    }

    private void choose(long calendarId){
        prefs.edit().putLong(KEY,calendarId).apply();DayWidget.refresh(app);
        activity.render();
    }

    void onPermissions(int code){
        if(code==READ_REQUEST){
            readingPermission=false;
            if(!alive())return;
            if(has(Manifest.permission.READ_CALENDAR))settings();
            else activity.say("Календарь не подключён: доступ на чтение не выдан.");
        }else if(code==WRITE_REQUEST){
            writingPermission=false;
            Pending p=pending;
            pending=null;
            if(!alive()||p==null)return;
            if(has(Manifest.permission.WRITE_CALENDAR))write(p);
            else activity.say("Копия не добавлена: доступ на запись не выдан. Локальное событие осталось.");
        }
    }

    private List<Choice> choices(long id){
        ArrayList<Choice> out=new ArrayList<>();
        String[] columns={Calendars._ID,Calendars.CALENDAR_DISPLAY_NAME,Calendars.ACCOUNT_NAME,Calendars.CALENDAR_ACCESS_LEVEL};
        String filter=id>0?Calendars._ID+"=?":null;
        String[] args=id>0?new String[]{Long.toString(id)}:null;
        try(Cursor c=app.getContentResolver().query(Calendars.CONTENT_URI,columns,filter,args,
                Calendars.CALENDAR_DISPLAY_NAME+" COLLATE LOCALIZED ASC")){
            if(c!=null)while(c.moveToNext()){
                long calendarId=c.getLong(0);
                if(calendarId>0)out.add(new Choice(calendarId,nonEmpty(c.getString(1),"Календарь"),nonEmpty(c.getString(2),""),c.getInt(3)));
            }
        }
        return out;
    }

    void load(YearMonth month,Consumer<List<Item>> cb){
        Objects.requireNonNull(cb);
        long calendar=selection();
        if(month==null||calendar<=0||!has(Manifest.permission.READ_CALENDAR)){
            activity.runOnUiThread(()->cb.accept(Collections.emptyList()));return;
        }
        ZoneId zone=ZoneId.systemDefault();
        IO.execute(()->{
            List<Item> found;
            try{found=query(month,zone,calendar);}
            catch(RuntimeException ignored){found=Collections.emptyList();}
            List<Item> result=found;
            activity.runOnUiThread(()->cb.accept(calendar==selection()&&has(Manifest.permission.READ_CALENDAR)
                    ?result:Collections.emptyList()));
        });
    }

    private List<Item> query(YearMonth month,ZoneId zone,long calendar){
        LocalDate start=month.atDay(1), until=month.plusMonths(1).atDay(1);
        // All-day boundaries are UTC; one extra local day on either side for zone drift.
        long lo=start.minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli();
        long hi=until.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli();
        Uri.Builder builder=Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder,lo);ContentUris.appendId(builder,hi);
        String[] cols={Instances.EVENT_ID,Instances.TITLE,Instances.BEGIN,Instances.END,
                Instances.ALL_DAY,Instances.CALENDAR_DISPLAY_NAME};
        String filter=Instances.CALENDAR_ID+"=? AND ("+Instances.STATUS+" IS NULL OR "
                +Instances.STATUS+"!=?)";
        String[] args={Long.toString(calendar),Integer.toString(Events.STATUS_CANCELED)};
        ArrayList<Item> result=new ArrayList<>();
        HashSet<Item> seen=new HashSet<>();
        try(Cursor c=app.getContentResolver().query(builder.build(),cols,filter,args,Instances.BEGIN+" ASC")){
            if(c==null)return Collections.emptyList();
            int scanned=0;
            while(scanned++<MAX_INSTANCE_SCAN&&result.size()<MAX_MONTH_ITEMS&&c.moveToNext()){
                long begin=c.getLong(2),end=c.getLong(3);
                boolean allDay=c.getInt(4)!=0;
                ZoneId eventDisplay=allDay?ZoneOffset.UTC:zone;
                ZonedDateTime first=Instant.ofEpochMilli(begin).atZone(eventDisplay);
                long lastInclusive=end>begin?end-1:begin;
                LocalDate last=Instant.ofEpochMilli(lastInclusive).atZone(eventDisplay).toLocalDate();
                LocalDate day=first.toLocalDate().isBefore(start)?start:first.toLocalDate();
                String title=nonEmpty(c.getString(1),"Без названия");
                String cal=nonEmpty(c.getString(5),"Календарь");
                while(!day.isAfter(last)&&day.isBefore(until)&&result.size()<MAX_MONTH_ITEMS){
                    int minute=allDay?-1:day.equals(first.toLocalDate())?first.getHour()*60+first.getMinute():0;
                    Item item=new Item(c.getLong(0),title,day,minute,cal);
                    if(seen.add(item))result.add(item);
                    day=day.plusDays(1);
                }
            }
        }
        result.sort(Comparator.comparing(Item::date).thenComparingInt(Item::minute).thenComparing(Item::title));
        return Collections.unmodifiableList(result);
    }

    void add(DayStore.Event event){
        if(!alive()||event==null||writingPermission||writeRunning)return;
        long id=selection();
        if(id<=0||!has(Manifest.permission.READ_CALENDAR)){
            activity.say("Сначала выберите системный календарь в настройках.");
            return;
        }
        LocalDate date;
        try{date=LocalDate.parse(event.date());}
        catch(RuntimeException invalid){activity.say("У события нет корректной даты.");return;}
        if(event.minute()<-1||event.minute()>=1440){
            activity.say("У события нет корректного времени.");return;
        }
        IO.execute(()->{
            Choice c=selectedChoice(id);
            activity.runOnUiThread(()->{
                if(!alive()||id!=selection()||writeRunning||writingPermission)return;
                if(c==null){activity.say("Выбранный системный календарь недоступен.");return;}
                if(!c.writable()){activity.say("Этот календарь доступен только для чтения.");return;}
                String time=event.minute()<0?"весь день":
                        String.format(Locale.ROOT,"%02d:%02d",event.minute()/60,event.minute()%60);
                DayDialogs.alert(activity).setTitle("Добавить копию в календарь?")
                  .setMessage(nonEmpty(event.title(),"Без названия")+"\n"+date+" · "+time+
                           "\n\nКалендарь: "+c.label()+"\nЛокальное событие останется без изменений.")
                  .setNegativeButton("Отмена",null).setPositiveButton("Добавить",(d,i)->authorize(new Pending(id,event)))
                  .show();
            });
        });
    }

    private Choice selectedChoice(long id){
        try{
            List<Choice> rows=choices(id);
            return rows.isEmpty()?null:rows.get(0);
        }catch(RuntimeException denied){return null;}
    }

    private void authorize(Pending p){
        if(!alive()||p.calendar!=selection()||writingPermission||writeRunning)return;
        if(has(Manifest.permission.WRITE_CALENDAR)){write(p);return;}
        pending=p;
        writingPermission=true;
        activity.requestPermissions(new String[]{Manifest.permission.WRITE_CALENDAR},WRITE_REQUEST);
    }

    private void write(Pending p){
        if(!alive()||p.calendar!=selection()||writeRunning)return;
        writeRunning=true;
        final ZoneId zone=ZoneId.systemDefault();
        IO.execute(()->{
            boolean ok=false;
            try{
                Choice c=selectedChoice(p.calendar);
                if(c!=null&&c.writable()&&p.calendar==selection()&&has(Manifest.permission.WRITE_CALENDAR)){
                    Uri saved=app.getContentResolver().insert(Events.CONTENT_URI,eventValues(p,zone));
                    ok=saved!=null;
                }
            }catch(RuntimeException denied){/* The local event is never removed. */}
            boolean done=ok;
            activity.runOnUiThread(()->{
                writeRunning=false;
                if(!alive())return;
                activity.say(done?"Копия добавлена в системный календарь."
                        :"Не удалось добавить копию. Локальное событие осталось.");
                if(done){DayWidget.refresh(app);activity.render();}
            });
        });
    }

    private static ContentValues eventValues(Pending p,ZoneId zone){
        DayStore.Event e=p.event;
        LocalDate date=LocalDate.parse(e.date());
        boolean allDay=e.minute()<0;
        ZonedDateTime start=allDay?date.atStartOfDay(ZoneOffset.UTC):
                date.atTime(e.minute()/60,e.minute()%60).atZone(zone);
        ZonedDateTime end=allDay?date.plusDays(1).atStartOfDay(ZoneOffset.UTC):start.plusHours(1);
        ContentValues values=new ContentValues();
        values.put(Events.CALENDAR_ID,p.calendar);
        values.put(Events.TITLE,nonEmpty(e.title(),"Без названия"));
        values.put(Events.DTSTART,start.toInstant().toEpochMilli());
        values.put(Events.DTEND,end.toInstant().toEpochMilli());
        values.put(Events.ALL_DAY,allDay?1:0);
        values.put(Events.EVENT_TIMEZONE,allDay?"UTC":zone.getId());
        values.put(Events.EVENT_END_TIMEZONE,allDay?"UTC":zone.getId());
        return values;
    }

    private static String nonEmpty(String s,String fallback){
        return s==null||s.trim().isEmpty()?fallback:s.trim();
    }
}
