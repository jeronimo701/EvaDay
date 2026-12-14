package ru.nanospora.evaday;

import java.time.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/** Pure scheduling rules. All epochs are milliseconds; zero means no occurrence. */
public final class AlarmRules {
    private static final int WEEK_MASK=127, MAX_UPCOMING=128;
    private static final int JANUARY=1;
    private static final int[] HOLIDAY={223,308,501,509,612,1104};
    private static final LocalDate SWAPPED_SAT=LocalDate.of(2027,2,20);
    private static final LocalDate SWAPPED_MON=LocalDate.of(2027,2,22);
    private static final double EARTH_METERS=6_371_008.8;
    private AlarmRules(){}

    public static long next(long afterEpochMillis,ZoneId zone,int hour,int minute,int days,
                            long onceEpoch,long baseSkipEpoch,boolean skipNonWorking) {
        List<Long> result=upcoming(afterEpochMillis,zone,hour,minute,days,onceEpoch,baseSkipEpoch,skipNonWorking,1);
        return result.isEmpty()?0L:result.get(0);
    }

    /**
     * Return distinct ascending occurrences strictly after the given instant.
     * days=0 is an absolute single occurrence; otherwise onceEpoch is an optional one-time
     * replacement/addition, and baseSkipEpoch skips only the matching regular instant.
     * Workday filtering applies to the regular series, not to an explicit one-time override.
     */
    public static List<Long> upcoming(long afterEpochMillis,ZoneId zone,int hour,int minute,int days,
                                      long onceEpoch,long baseSkipEpoch,boolean skipNonWorking,int limit) {
        if(limit<=0||(days&~WEEK_MASK)!=0)return Collections.emptyList();
        int cap=Math.min(MAX_UPCOMING,limit);
        if(days==0)return validFuture(onceEpoch,afterEpochMillis)?Collections.singletonList(onceEpoch):Collections.emptyList();
        if(zone==null||hour<0||hour>23||minute<0||minute>59)
            return validFuture(onceEpoch,afterEpochMillis)?Collections.singletonList(onceEpoch):Collections.emptyList();
        LocalTime time=LocalTime.of(hour,minute);
        LocalDate date=Instant.ofEpochMilli(afterEpochMillis).atZone(zone).toLocalDate();
        TreeSet<Long> events=new TreeSet<>();
        if(validFuture(onceEpoch,afterEpochMillis))events.add(onceEpoch);
        // Weekly recurrence, including statutory breaks and an optional skip, needs far less
        // than this horizon. An impossible workday-only Saturday/Sunday mask stays bounded.
        int horizon=cap*14+370;
        for(int i=0;i<horizon;i++,date=date.plusDays(1)) {
            long candidate=wallEpoch(date,time,zone);
            if(events.size()>=cap&&candidate!=0&&candidate>=events.last())break;
            if(candidate==baseSkipEpoch||!validFuture(candidate,afterEpochMillis))continue;
            if(!matchesDay(date,days,skipNonWorking))continue;
            events.add(candidate);
            if(events.size()>cap)events.pollLast();
        }
        return Collections.unmodifiableList(new ArrayList<>(events));
    }

    private static boolean validFuture(long candidate,long after){return candidate>0&&candidate>after;}

    /** DST gap: move forward by the gap; overlap: ring once at the earlier offset. */
    private static long wallEpoch(LocalDate date,LocalTime time,ZoneId zone) {
        try {
            ZonedDateTime local=date.atTime(time).atZone(zone).withEarlierOffsetAtOverlap();
            // A full day may be absent (e.g. Pacific/Apia, 2011-12-30).
            if(!local.toLocalDate().equals(date))return 0;
            return local.toInstant().toEpochMilli();
        } catch(ArithmeticException|DateTimeException ignored){return 0;}
    }

    private static int mask(LocalDate d){return 1<<(d.getDayOfWeek().getValue()-1);}

    private static boolean matchesDay(LocalDate date,int selected,boolean workOnly) {
        if(workOnly&&!isWorkingDay(date))return false;
        int m=mask(date);
        if(workOnly&&date.equals(SWAPPED_SAT))m|=mask(SWAPPED_MON);
        return (m&selected)!=0;
    }

    /** The latest eligible bedtime wall clock instant strictly before the alarm. */
    public static long reminder(long alarmEpochMillis,ZoneId zone,int mode,int leadMinutes,
                                int bedtimeHour,int bedtimeMinute) {
        if(alarmEpochMillis<=0)return 0;
        if(mode==1) {
            if(leadMinutes<=0)return 0;
            return Math.max(0,alarmEpochMillis-60_000L*leadMinutes);
        }
        if(mode!=2||zone==null||bedtimeHour<0||bedtimeHour>23||bedtimeMinute<0||bedtimeMinute>59)return 0;
        LocalDate date=Instant.ofEpochMilli(alarmEpochMillis).atZone(zone).toLocalDate();
        LocalTime time=LocalTime.of(bedtimeHour,bedtimeMinute);
        for(int i=0;i<3;i++,date=date.minusDays(1)){
            long event=wallEpoch(date,time,zone);
            if(event>0&&event<alarmEpochMillis)return event;
        }
        return 0;
    }

    /** Ring by default unless the accuracy circle decisively contradicts the condition. */
    public static boolean shouldRing(int geoMode,double targetLat,double targetLon,double radiusMeters,
                                     Double lat,Double lon,Double accuracyMeters) {
        if(geoMode!=1&&geoMode!=2)return true;
        if(lat==null||lon==null||accuracyMeters==null||!validCoord(targetLat,targetLon)
            ||!validCoord(lat,lon)||!Double.isFinite(radiusMeters)||radiusMeters<=0
            ||!Double.isFinite(accuracyMeters)||accuracyMeters<0)return true;
        double distance=distanceMeters(targetLat,targetLon,lat,lon);
        return geoMode==1 ? distance-accuracyMeters<=radiusMeters
                          : distance+accuracyMeters>radiusMeters;
    }

    public static double distanceMeters(double lat1,double lon1,double lat2,double lon2) {
        if(!validCoord(lat1,lon1)||!validCoord(lat2,lon2))return Double.NaN;
        double t1=Math.toRadians(lat1),t2=Math.toRadians(lat2);
        double dy=Math.sin((t2-t1)/2), dx=Math.sin(Math.toRadians(lon2-lon1)/2);
        double a=Math.max(0,Math.min(1,dy*dy+Math.cos(t1)*Math.cos(t2)*dx*dx));
        return 2*EARTH_METERS*Math.asin(Math.sqrt(a));
    }

    private static boolean validCoord(double lat,double lon) {
        return Double.isFinite(lat)&&lat>=-90&&lat<=90&&Double.isFinite(lon)&&lon>=-180&&lon<=180;
    }

    /** Federal Russian five-day calendar; excludes regional/individual schedules. */
    public static boolean hasOfficialCalendar(LocalDate date) {
        return date!=null&&(date.getYear()==2026||date.getYear()==2027);
    }

    /**
     * Federal five-day calendar (art. 112 RF Labour Code, annual decrees 1466 and 1187).
     * Beyond 2026/27 this only predicts baseline weekdays and statutory holidays with their
     * ordinary compensatory days; it does not manufacture government-ordered transfers.
     */
    public static boolean isWorkingDay(LocalDate date) {
        if(date==null)return false;
        if(date.equals(SWAPPED_SAT))return true;
        return !weekend(date)&&!statutoryHoliday(date)&&!extraOff(date)&&!compensatoryOff(date);
    }

    private static boolean weekend(LocalDate date){return date.getDayOfWeek().getValue()>=6;}

    private static boolean statutoryHoliday(LocalDate date) {
        int month=date.getMonthValue(),day=date.getDayOfMonth();
        if(month==JANUARY&&day<=8)return true;
        for(int n:HOLIDAY)if(n==month*100+day)return true;
        return false;
    }

    private static boolean extraOff(LocalDate date) {
        int m=date.getMonthValue(),d=date.getDayOfMonth();
        if(date.getYear()==2026)return (m==1&&d==9)||(m==12&&d==31);
        if(date.getYear()==2027)return date.equals(SWAPPED_MON)||(m==11&&d==5)||(m==12&&d==31);
        return false;
    }

    private static boolean compensatoryOff(LocalDate date) {
        // Saturday/Sunday holidays outside 1–8 January move to the next nonholiday workday.
        int y=date.getYear();
        for(int n:HOLIDAY){
            LocalDate h=LocalDate.of(y,n/100,n%100);
            if(!weekend(h))continue;
            LocalDate t=h.plusDays(1);
            while(weekend(t)||statutoryHoliday(t)||extraOff(t))t=t.plusDays(1);
            if(t.equals(date))return true;
        }
        return false;
    }
}
