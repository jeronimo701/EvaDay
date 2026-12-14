package ru.nanospora.evaday;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;

/** Keep all app-owned dialogs native, but use the active Eva surface for every entry point. */
final class DayDialogs {
 private DayDialogs(){}
 private static int theme(Context c){
  switch(DayStore.get(c).theme()){
   case 1:return R.style.DayDialogDusk;
   case 2:return R.style.DayDialogLight;
   default:return R.style.DayDialogEva;
  }
 }
 static AlertDialog.Builder alert(Context c){return new AlertDialog.Builder(c,theme(c));}
 static DatePickerDialog date(Context c,DatePickerDialog.OnDateSetListener l,int year,int month,int day){
  return new DatePickerDialog(c,theme(c),l,year,month,day);
 }
 static TimePickerDialog time(Context c,TimePickerDialog.OnTimeSetListener l,int hour,int minute,boolean is24Hour){
  return new TimePickerDialog(c,theme(c),l,hour,minute,is24Hour);
 }
}
