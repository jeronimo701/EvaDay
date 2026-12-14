package ru.nanospora.evaday;

import java.time.*;
import java.util.*;

/** Calendar display only. The alarm engine remains the source of working-day status. */
final class HolidayCatalog {
 static final String LABOUR="https://sfr.gov.ru/files/branches/kirov/2025/3/6_Trudovoy_kodeks_Rossiyskoy_Federatsii_ot_30-12-2001_N_197-FZ.pdf#page=91";
 static final String ORDER26="https://publication.pravo.gov.ru/document/0001202509240023";
 static final String ORDER27="https://publication.pravo.gov.ru/document/0001202609180037";
 record Entry(LocalDate date,String title,String source,boolean working){}
 private HolidayCatalog(){}
 static Entry on(LocalDate d){
  int key=d.getMonthValue()*100+d.getDayOfMonth(),year=d.getYear();
  String named=switch(key){
   case 101,102,103,104,105,106,108->"Новогодние каникулы";
   case 107->"Рождество Христово";
   case 223->"День защитника Отечества";
   case 308->"Международный женский день";
   case 501->"Праздник Весны и Труда";
   case 509->"День Победы";
   case 612->"День России";
   case 1104->"День народного единства";
   default->null;
  };
  if(named!=null)return new Entry(d,named,"ТК РФ, ст. 112",false);
  if(year==2026&&(key==109||key==1231))
   return new Entry(d,"Перенесённый выходной","Постановление № 1466",false);
  if(year==2027){
   if(key==220)return new Entry(d,"Рабочая суббота","Постановление № 1187",true);
   if(key==222||key==1105||key==1231)return new Entry(d,"Перенесённый выходной","Постановление № 1187",false);
  }
  if(d.getDayOfWeek().getValue()<=5&&!AlarmRules.isWorkingDay(d))
   return new Entry(d,"Выходной после праздника","ТК РФ, ст. 112",false);
  return null;
 }
 static Entry on(LocalDate d,CalendarDownload.Data data){
  Entry baseline=on(d);
  if(data==null||AlarmRules.hasOfficialCalendar(d))return baseline;
  Character marker=data.mark(d);
  boolean weekday=d.getDayOfWeek().getValue()<=5;
  boolean working=data.working(d);
  if(baseline!=null&&baseline.title().equals("Новогодние каникулы"))return baseline;
  if(baseline!=null&&baseline.source().equals("ТК РФ, ст. 112")&&!baseline.title().equals("Выходной после праздника"))return baseline;
  if(working){
   if(marker!=null&&marker=='*')return new Entry(d,weekday?"Сокращённый рабочий день":"Рабочий день в выходной","XMLCalendar.ru",true);
   return null;
  }
  if(weekday||marker!=null&&marker=='+')return new Entry(d,marker!=null&&marker=='+'?"Перенесённый выходной":"Дополнительный выходной","XMLCalendar.ru",false);
  return null;
 }
 static List<Entry> dates(int year,CalendarDownload.Data data){
  ArrayList<Entry> entries=new ArrayList<>();
  for(LocalDate d=LocalDate.of(year,1,1);d.getYear()==year;d=d.plusDays(1)){
   Entry e=on(d,data);if(e!=null)entries.add(e);
  }
  return entries;
 }
 static boolean personalMatches(LocalDate stored,boolean annual,LocalDate day){
  return annual?!day.isBefore(stored)&&MonthDay.from(stored).equals(MonthDay.from(day)):stored.equals(day);
 }
}
