package ru.nanospora.evaday;

import java.time.*;
import java.util.List;

public final class RulesTest {
    private static final ZoneId UTC=ZoneOffset.UTC, BERLIN=ZoneId.of("Europe/Berlin");
    private static int checks;
    private static void eq(Object a,Object b){checks++;if(!a.equals(b))throw new AssertionError(a+" != "+b);}
    private static void ok(boolean b,String reason){checks++;if(!b)throw new AssertionError(reason);}
    private static long epoch(String s){return Instant.parse(s).toEpochMilli();}
    private static long utc(String s){return epoch(s+"Z");}
    private static List<Long> nexts(String after,int days,long once,long skip,boolean workOnly,int count){
        return AlarmRules.upcoming(utc(after),UTC,7,0,days,once,skip,workOnly,count);
    }
    private static void isWork(String d,boolean expected){eq(AlarmRules.isWorkingDay(LocalDate.parse(d)),expected);}
    public static void main(String[] args){
        eq(nexts("2026-12-13T14:00:00",1|4|64,0,0,false,4),List.of(
           utc("2026-12-14T07:00:00"),utc("2026-12-16T07:00:00"),utc("2026-12-20T07:00:00"),utc("2026-12-21T07:00:00")));
        long shifted=utc("2026-12-14T08:15:00"), base=utc("2026-12-14T07:00:00");
        eq(nexts("2026-12-13T14:00:00",1,shifted,base,false,2),List.of(shifted,utc("2026-12-21T07:00:00")));
        eq(nexts("2026-12-13T14:00:00",1,0,base,false,1),List.of(utc("2026-12-21T07:00:00")));
        eq(nexts("2026-12-13T14:00:00",1,base,base,false,2),List.of(base,utc("2026-12-21T07:00:00")));
        eq(nexts("2026-12-13T14:00:00",1,base,0,false,2),List.of(base,utc("2026-12-21T07:00:00")));
        eq(nexts("2026-12-13T14:00:00",0,shifted,0,true,4),List.of(shifted));
        eq(nexts("2026-12-14T08:15:00",0,shifted,0,true,4),List.of());
        eq(nexts("2026-12-14T07:00:00",1,0,0,false,1),List.of(utc("2026-12-21T07:00:00")));
        eq(nexts("2026-12-14T07:00:00",128,0,0,false,5),List.of());
        eq(nexts("2026-12-14T07:00:00",1,0,0,false,0),List.of());
        // Workday transfer from Monday to Saturday.
        eq(nexts("2027-02-19T23:59:00",31,0,0,true,2),List.of(utc("2027-02-20T07:00:00"),utc("2027-02-24T07:00:00")));
        eq(nexts("2027-02-19T23:59:00",31,0,0,false,2),List.of(utc("2027-02-22T07:00:00"),utc("2027-02-23T07:00:00")));
        eq(nexts("2027-02-19T23:59:00",1,0,0,true,2),List.of(utc("2027-02-20T07:00:00"),utc("2027-03-01T07:00:00")));
        eq(nexts("2027-02-19T23:59:00",32,0,0,true,1),List.of(utc("2027-02-20T07:00:00")));
        eq(nexts("2027-02-19T23:59:00",64,0,0,true,1),List.of());
        // Explicit override may be a nonworking date; following base date unchanged.
        eq(nexts("2027-02-19T23:59:00",31,utc("2027-02-22T08:00:00"),utc("2027-02-20T07:00:00"),true,2),
           List.of(utc("2027-02-22T08:00:00"),utc("2027-02-24T07:00:00")));
        eq(nexts("2026-12-30T09:00:00",31,0,0,true,2),List.of(utc("2027-01-11T07:00:00"),utc("2027-01-12T07:00:00")));
        isWork("2026-01-07",false); isWork("2026-01-09",false);isWork("2026-01-12",true);
        isWork("2026-03-09",false);isWork("2026-05-11",false);isWork("2026-06-12",false);isWork("2026-11-05",true);isWork("2026-12-31",false);
        isWork("2027-02-20",true);isWork("2027-02-22",false);isWork("2027-02-23",false);isWork("2027-05-03",false);
        isWork("2027-05-10",false);isWork("2027-06-14",false);isWork("2027-11-05",false);isWork("2027-12-31",false);
        isWork("2028-11-06",false); // known ordinary compensation, not annual-decree prediction.
        ok(AlarmRules.hasOfficialCalendar(LocalDate.parse("2026-01-01")),"2026 coverage");
        ok(AlarmRules.hasOfficialCalendar(LocalDate.parse("2027-12-31")),"2027 coverage");
        ok(!AlarmRules.hasOfficialCalendar(LocalDate.parse("2028-01-01")),"beyond official years");
        // DST gap advances to 03:30 local; overlap chooses early instant only.
        eq(AlarmRules.next(utc("2027-03-27T20:00:00"),BERLIN,2,30,64,0,0,false),utc("2027-03-28T01:30:00"));
        eq(AlarmRules.next(utc("2027-10-30T20:00:00"),BERLIN,2,30,64,0,0,false),utc("2027-10-31T00:30:00"));
        eq(AlarmRules.next(utc("2027-10-31T00:30:00"),BERLIN,2,30,64,0,0,false),utc("2027-11-07T01:30:00"));
        long a=utc("2027-03-28T04:30:00");
        eq(AlarmRules.reminder(a,BERLIN,0,240,22,30),0L);
        eq(AlarmRules.reminder(a,BERLIN,1,30,22,30),utc("2027-03-28T04:00:00"));
        eq(AlarmRules.reminder(a,BERLIN,2,30,22,30),utc("2027-03-27T21:30:00"));
        eq(AlarmRules.reminder(a,BERLIN,2,30,2,30),utc("2027-03-28T01:30:00"));
        eq(AlarmRules.reminder(a,BERLIN,2,30,6,30),utc("2027-03-27T05:30:00"));
        ok(AlarmRules.shouldRing(0,0,0,100,null,null,null),"anywhere");
        ok(AlarmRules.shouldRing(1,0,0,100,null,null,10d),"unknown fail open");
        ok(AlarmRules.shouldRing(2,0,0,100,0d,0d,Double.NaN),"bad accuracy fail open");
        ok(AlarmRules.shouldRing(1,0,0,100,0d,0d,15d),"clearly inside");
        ok(!AlarmRules.shouldRing(2,0,0,100,0d,0d,15d),"clearly not outside");
        ok(!AlarmRules.shouldRing(1,0,0,100,0d,0.005d,15d),"clearly not inside");
        ok(AlarmRules.shouldRing(2,0,0,100,0d,0.005d,15d),"clearly outside");
        ok(AlarmRules.shouldRing(1,0,0,100,0d,0.001d,30d),"uncertain boundary fail open inside");
        ok(AlarmRules.shouldRing(2,0,0,100,0d,0.001d,30d),"uncertain boundary fail open outside");
        ok(AlarmRules.distanceMeters(0,179.999,0,-179.999)<225,"short distance over antimeridian");
        System.out.println("PASS "+checks+" independent AlarmRules assertions");
    }
}
