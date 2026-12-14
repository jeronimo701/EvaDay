package ru.nanospora.evaday;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class ZoneMapActivity extends Activity {
 static final int REQUEST=208;
 static final String LAT="lat",LON="lon",RADIUS="radius";
 private static final int LOCATION=44;
 private static final int[] PRESETS={100,500,1000};
 private DayGlass g;private MapCanvas map;private TextView info,radiusText,retry,source,attribution;
 private FrameLayout frame;private OpenFreeLayer freeLayer;
 private boolean useFree,freeStartFailed;
 private SeekBar radiusSeek;private int radius;private boolean seekInside;
 private CancellationSignal locateSignal;
 @Override protected void onCreate(Bundle restored){
  super.onCreate(restored);
  DayStore s=DayStore.get(this);g=new DayGlass(this,s.theme(),s.motion());
  Bundle b=restored==null?getIntent().getExtras():restored;
  if(b==null)b=new Bundle();
  double lat=b.getDouble(LAT,55.7512),lon=b.getDouble(LON,37.6184);
  radius=clampR(b.getInt(RADIUS,500));if(!Double.isFinite(lat)||!Double.isFinite(lon)){lat=55.7512;lon=37.6184;}
  int z=b.getInt("zoom",b.getBoolean("explicit")
   ?Math.max(5,Math.min(18,(int)Math.round(Math.log(Math.max(1,40075016d*Math.cos(Math.toRadians(lat))*175/(radius*256d)))/Math.log(2))))
   :12);
  LinearLayout root=g.col();root.setBackground(g.bg());setContentView(root);g.edge(this,root,g.dp(12));
  TextView h=g.tx("Место на карте",25,g.t.fg());h.setTypeface(Typeface.DEFAULT,Typeface.BOLD);root.addView(h);
  TextView help=g.tx("Нажми на место или передвинь карту под крестик.",14,g.t.muted());
  help.setPadding(0,g.dp(3),0,g.dp(6));root.addView(help);
  frame=new FrameLayout(this);
  frame.setBackground(g.face(16,false));frame.setClipToOutline(true);
  root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
  map=new MapCanvas(this,lat,lon,z);frame.addView(map,new FrameLayout.LayoutParams(-1,-1));
  TextView osm=attribution=g.tx("© OpenStreetMap contributors",11,Color.WHITE);
  osm.setPadding(g.dp(6),g.dp(4),g.dp(6),g.dp(4));osm.setBackgroundColor(0xd0252032);
  FrameLayout.LayoutParams credit=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.RIGHT);
  frame.addView(osm,credit);
  osm.setOnClickListener(v->openAttribution());
  LinearLayout tools=new LinearLayout(this);tools.setGravity(Gravity.CENTER);FrameLayout.LayoutParams toolPos=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.RIGHT);
  toolPos.topMargin=g.dp(7);toolPos.rightMargin=g.dp(7);frame.addView(tools,toolPos);
  mapTool(tools,"−","Уменьшить масштаб",()->map.changeZoom(-1));
  mapTool(tools,"+","Увеличить масштаб",()->map.changeZoom(1));
  retry=g.button("Повторить",true);
  FrameLayout.LayoutParams retryPos=new FrameLayout.LayoutParams(-2,-2,Gravity.LEFT|Gravity.TOP);
  retryPos.topMargin=g.dp(57);retryPos.leftMargin=g.dp(7);frame.addView(retry,retryPos);
  retry.setVisibility(View.GONE);
  retry.setOnClickListener(v->{switchSource(true);});
  source=g.button("OpenStreetMap ▾",false);
  source.setTextSize(13);source.setContentDescription("Источник карты: OpenStreetMap");
  FrameLayout.LayoutParams sourcePos=new FrameLayout.LayoutParams(-2,-2,Gravity.LEFT|Gravity.TOP);
  sourcePos.topMargin=g.dp(7);sourcePos.leftMargin=g.dp(7);frame.addView(source,sourcePos);
  source.setOnClickListener(v->pickSource());
  LinearLayout stats=new LinearLayout(this);stats.setGravity(Gravity.CENTER_VERTICAL);
  stats.setPadding(0,g.dp(4),0,0);root.addView(stats);
  info=g.tx("",13,g.t.muted());stats.addView(info,new LinearLayout.LayoutParams(0,-2,1));
  TextView gps=g.button("Моё место",false);stats.addView(gps,new LinearLayout.LayoutParams(-2,-2));gps.setOnClickListener(v->requestGps());
  radiusText=g.tx("",16,g.t.fg());radiusText.setTypeface(Typeface.DEFAULT,Typeface.BOLD);radiusText.setPadding(g.dp(4),g.dp(4),0,0);
  root.addView(radiusText);radiusText.setFocusable(true);radiusText.setOnClickListener(v->editRadius());
  radiusSeek=new SeekBar(this);radiusSeek.setMax(100);radiusSeek.setContentDescription("Радиус зоны");root.addView(radiusSeek,new LinearLayout.LayoutParams(-1,g.dp(35)));
  radiusSeek.setProgress((int)Math.round(100*Math.log(radius/30d)/Math.log(50000d/30d)));
  radiusSeek.setProgressTintList(android.content.res.ColorStateList.valueOf(g.t.accent()));
  radiusSeek.setThumbTintList(android.content.res.ColorStateList.valueOf(g.t.accent()));
  radiusSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
   public void onProgressChanged(SeekBar b,int p,boolean user){
    if(!user||seekInside)return;
    int value=(int)Math.round(30*Math.pow(50000d/30d,p/100d));
    int step=value<300?10:value<2000?25:value<10000?100:500;
    setRadius(Math.round(value/(float)step)*step,false);
   }
  });
  LinearLayout presets=new LinearLayout(this);root.addView(presets);
  for(int r:PRESETS)action(presets,r<1000?r+" м":(r/1000)+" км",false,()->setRadius(r,true));
  LinearLayout actions=new LinearLayout(this);root.addView(actions);
  action(actions,"Отмена",false,this::finish);
  action(actions,"Выбрать зону",true,()->{
   Intent res=new Intent().putExtra(LAT,map.lat()).putExtra(LON,map.lon()).putExtra(RADIUS,radius);
   setResult(RESULT_OK,res);finish();
  });
  showPosition();setRadius(radius,true);
  switchSource(b.getBoolean("map_openfree",getSharedPreferences("zone_map",MODE_PRIVATE).getBoolean("openfree",false)));
 }
 private void openUrl(String address){
  try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(address)));}catch(ActivityNotFoundException ignored){}
 }
 private void openAttribution(){
  if(!useFree){openUrl("https://www.openstreetmap.org/copyright");return;}
  String[] names={"OpenFreeMap","© OpenMapTiles","Данные OpenStreetMap"};
  String[] urls={"https://openfreemap.org/","https://openmaptiles.org/","https://www.openstreetmap.org/copyright"};
  DayDialogs.alert(this).setTitle("Данные карты").setItems(names,(d,n)->openUrl(urls[n])).show();
 }
 private void pickSource(){
  DayDialogs.alert(this).setTitle("Источник карты")
   .setSingleChoiceItems(new String[]{"OpenStreetMap","OpenFreeMap"},useFree?1:0,(d,which)->{
    d.dismiss();switchSource(which==1);
   }).setNegativeButton("Отмена",null).show();
 }
 private void switchSource(boolean free){
  if(freeLayer!=null){freeLayer.close();freeLayer=null;}
  useFree=free;freeStartFailed=false;retry.setVisibility(View.GONE);
  getSharedPreferences("zone_map",MODE_PRIVATE).edit().putBoolean("openfree",free).apply();
  String name=free?"OpenFreeMap":"OpenStreetMap";
  source.setText(name+" ▾");source.setContentDescription("Источник карты: "+name);
  attribution.setText(free?"OpenFreeMap · © OpenMapTiles · OpenStreetMap":"© OpenStreetMap contributors");
  retry.setText(free?"Повторить":"Открыть OpenFreeMap");
  if(free){
   map.tiles.viewport(Collections.emptySet());
   try{
    freeLayer=new OpenFreeLayer(this,map::invalidate);
    frame.addView(freeLayer.view,0,new FrameLayout.LayoutParams(-1,-1));
    sendMapCamera();
   }catch(RuntimeException unsupported){freeStartFailed=true;}
  }else map.tiles.retry();
  map.invalidate();
 }
 private void sendMapCamera(){if(freeLayer!=null)freeLayer.camera(map.lat(),map.lon(),map.zoom);}
 private void mapTool(LinearLayout p,String t,String desc,Runnable run){
  TextView v=g.button(t,false);v.setContentDescription(desc);
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(g.dp(45),g.dp(46));
  lp.leftMargin=g.dp(4);p.addView(v,lp);v.setOnClickListener(w->run.run());
 }
 private void action(LinearLayout p,String t,boolean active,Runnable run){
  TextView v=g.button(t,active);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
  if(p.getChildCount()!=0)lp.leftMargin=g.dp(6);lp.topMargin=g.dp(4);
  p.addView(v,lp);v.setOnClickListener(w->run.run());
 }
 private static int clampR(int n){return Math.max(30,Math.min(n,50000));}
 private void showPosition(){
  if(info!=null)info.setText(String.format(Locale.ROOT,"%.5f, %.5f",map.lat(),map.lon()));
 }
 private void setRadius(int n,boolean update){
  radius=clampR(n);radiusText.setText("Радиус: "+radius+" м  ·  изменить");
  if(update){seekInside=true;radiusSeek.setProgress((int)Math.round(100*Math.log(radius/30d)/Math.log(50000d/30d)));seekInside=false;}
  map.invalidate();
 }
 private void editRadius(){
  EditText input=new EditText(this);input.setSingleLine();input.setInputType(InputType.TYPE_CLASS_NUMBER);input.setText(Integer.toString(radius));input.setSelectAllOnFocus(true);
  AlertDialog d=DayDialogs.alert(this).setTitle("Радиус, м (30–50 000)").setView(input).setNegativeButton("Отмена",null).setPositiveButton("Применить",null).create();
  d.show();d.getButton(-1).setOnClickListener(x->{
   try{int n=Integer.parseInt(input.getText().toString());if(n<30||n>50000)throw new NumberFormatException();setRadius(n,true);d.dismiss();}
   catch(NumberFormatException e){input.setError("От 30 до 50 000 м");}
  });
 }
 private boolean hasLocation(){return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||
  checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
 private void requestGps(){
  if(!hasLocation()){requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION},LOCATION);return;}
  LocationManager lm=getSystemService(LocationManager.class);
  try{
   List<String> all=lm.getProviders(true);Location best=null;
   for(String p:all){
    Location l;try{l=lm.getLastKnownLocation(p);}catch(SecurityException no){continue;}
    if(l!=null&&SystemClock.elapsedRealtimeNanos()-l.getElapsedRealtimeNanos()<120_000_000_000L&&(best==null||l.getAccuracy()<best.getAccuracy()))best=l;
   }
   if(best!=null){use(best);return;}
   if(Build.VERSION.SDK_INT>=30&&!all.isEmpty()){
    String provider=all.contains(LocationManager.GPS_PROVIDER)&&checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED
     ?LocationManager.GPS_PROVIDER:all.contains(LocationManager.NETWORK_PROVIDER)?LocationManager.NETWORK_PROVIDER:all.get(0);
    if(locateSignal!=null)locateSignal.cancel();
    CancellationSignal pending=new CancellationSignal();locateSignal=pending;
    say("Определяю точку…");
    map.postDelayed(()->{if(locateSignal==pending){pending.cancel();locateSignal=null;say("Точка ещё не найдена");}},8000);
    lm.getCurrentLocation(provider,pending,getMainExecutor(),l->{
     if(isFinishing()||locateSignal!=pending)return;
     locateSignal=null;if(l!=null)use(l);else say("Точка не найдена");
    });
   }else say("Нет свежей геопозиции. Выбери место на карте.");
  }catch(SecurityException e){say("Геолокация не разрешена");}
  catch(RuntimeException e){say("Геопозиция недоступна");}
 }
 private void use(Location l){map.center(l.getLatitude(),l.getLongitude(),15);if(l.hasAccuracy())say("Точность ±"+Math.round(l.getAccuracy())+" м");}
 private void say(String t){Toast.makeText(this,t,Toast.LENGTH_SHORT).show();}
 @Override public void onRequestPermissionsResult(int code,String[] p,int[] result){
  super.onRequestPermissionsResult(code,p,result);
  if(code==LOCATION&&hasLocation())requestGps();
 }
 @Override protected void onSaveInstanceState(Bundle b){
  super.onSaveInstanceState(b);b.putDouble(LAT,map.lat());b.putDouble(LON,map.lon());b.putInt(RADIUS,radius);b.putInt("zoom",map.zoom);b.putBoolean("map_openfree",useFree);
 }
 @Override protected void onDestroy(){
  if(locateSignal!=null)locateSignal.cancel();if(freeLayer!=null)freeLayer.close();if(map!=null)map.finishMap();super.onDestroy();
 }
 private final class MapCanvas extends View {
  final ZoneTiles tiles;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
  final ScaleGestureDetector scaling;final int tileSize=g.dp(256);
  double cx,cy;int zoom;float px,py,sx,sy,factor=1;boolean dragging,pinched;
  private final Runnable settled=()->{dragging=false;invalidate();};
  MapCanvas(Context c,double lat,double lon,int z){
   super(c);cx=ZoneMercator.x(lon);cy=ZoneMercator.y(lat);zoom=Math.max(4,Math.min(19,z));
   setContentDescription("Карта выбора центра зоны");setFocusable(true);
   tiles=new ZoneTiles(c,this::invalidate);
   scaling=new ScaleGestureDetector(c,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
    @Override public boolean onScaleBegin(ScaleGestureDetector d){factor=1;pinched=true;dragging=true;return true;}
    @Override public boolean onScale(ScaleGestureDetector d){
     factor*=d.getScaleFactor();if(factor>1.27f){changeZoom(1);factor=1;}else if(factor<.79f){changeZoom(-1);factor=1;}return true;
    }
   });
   scaling.setQuickScaleEnabled(false);
  }
  double lat(){return ZoneMercator.lat(cy);}
  double lon(){return ZoneMercator.lon(cx);}
  double world(){return (1<<zoom)*(double)tileSize;}
  void center(double lat,double lon,int z){cx=ZoneMercator.x(lon);cy=ZoneMercator.y(lat);zoom=Math.max(4,Math.min(19,z));changed();}
  void changeZoom(int d){zoom=Math.max(4,Math.min(19,zoom+d));changed();}
  private void changed(){showPosition();sendMapCamera();invalidate();removeCallbacks(settled);postDelayed(settled,150);}
  @Override protected void onDraw(Canvas c){
   super.onDraw(c);
   if(useFree){
    boolean ready=freeLayer!=null&&freeLayer.ready(),failed=freeStartFailed||(freeLayer!=null&&freeLayer.failed());
    if(!ready){c.drawColor(g.t.light()?0xffe5e2eb:0xff202337);mapStatus(c,failed?"Карта недоступна. Выбери другой источник.":"Загружаю OpenFreeMap…");}
    setRetry(failed);
   }else drawOsm(c);
   drawRadius(c);
  }
  private void drawOsm(Canvas c){
   c.drawColor(g.t.light()?0xffe5e2eb:0xff202337);
   int axis=1<<zoom;double offsetX=cx*world()-getWidth()*.5,offsetY=cy*world()-getHeight()*.5;
   int tx0=(int)Math.floor(offsetX/tileSize),ty0=(int)Math.floor(offsetY/tileSize);
   int tx1=(int)Math.ceil((offsetX+getWidth())/tileSize),ty1=(int)Math.ceil((offsetY+getHeight())/tileSize);
   HashSet<ZoneTiles.Key> view=new HashSet<>();boolean loaded=false;
   for(int tx=tx0;tx<tx1;tx++)for(int ty=Math.max(0,ty0);ty<Math.min(axis,ty1);ty++){
    ZoneTiles.Key key=new ZoneTiles.Key(zoom,Math.floorMod(tx,axis),ty);view.add(key);
    float x=(float)(tx*(double)tileSize-offsetX),y=(float)(ty*(double)tileSize-offsetY);
    Bitmap bmp=tiles.get(key);
    if(bmp!=null){
     paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);paint.setAlpha(255);
     c.drawBitmap(bmp,null,new RectF(x,y,x+tileSize+1,y+tileSize+1),paint);loaded=true;
    }else{
     paint.setColor(g.t.light()?0xffcbc5d3:0xff363850);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1);
     c.drawRect(x,y,x+tileSize,y+tileSize,paint);paint.setStyle(Paint.Style.FILL);
    }
   }
   if(!dragging)tiles.viewport(view);
   boolean failed=!loaded&&tiles.allFailed(view);
   setRetry(failed);
   if(!loaded&&!view.isEmpty())mapStatus(c,failed?"Карта недоступна. Попробуй OpenFreeMap.":"Загружаю карту…");
  }
  private void setRetry(boolean failed){
   if(retry!=null&&((retry.getVisibility()==View.VISIBLE)!=failed))post(()->retry.setVisibility(failed?View.VISIBLE:View.GONE));
  }
  private void mapStatus(Canvas c,String label){
   paint.setTextSize(g.dp(12));paint.setTextAlign(Paint.Align.CENTER);paint.setStyle(Paint.Style.FILL);paint.setColor(g.t.fg());
   c.drawText(label,getWidth()*.5f,getHeight()-g.dp(31),paint);
  }
  private void drawRadius(Canvas c){
   float dx=getWidth()*.5f,dy=getHeight()*.5f;
   float r=(float)(radius/ZoneMercator.metresPerPixel(lat(),world()));
   if(Float.isFinite(r)&&r<60000){
    paint.setStyle(Paint.Style.FILL);paint.setColor(0x48733AC6);c.drawCircle(dx,dy,r,paint);
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(g.dp(2));paint.setColor(0xff622BAA);c.drawCircle(dx,dy,r,paint);
   }
   paint.setStyle(Paint.Style.FILL);paint.setColor(0xff532681);c.drawCircle(dx,dy,g.dp(8),paint);
   paint.setStrokeWidth(g.dp(2));paint.setColor(Color.WHITE);
   c.drawLine(dx-g.dp(5),dy,dx+g.dp(5),dy,paint);c.drawLine(dx,dy-g.dp(5),dx,dy+g.dp(5),paint);
  }
  @Override public boolean onTouchEvent(MotionEvent e){
   scaling.onTouchEvent(e);
   int a=e.getActionMasked();
   if(a==MotionEvent.ACTION_DOWN){px=sx=e.getX();py=sy=e.getY();dragging=false;pinched=false;return true;}
   if(a==MotionEvent.ACTION_POINTER_DOWN){pinched=true;dragging=true;return true;}
   if(a==MotionEvent.ACTION_MOVE&&!pinched&&!scaling.isInProgress()){
    float x=e.getX(),y=e.getY();
    if(dragging||Math.hypot(x-sx,y-sy)>g.dp(5)){
     dragging=true;cx=ZoneMercator.wrap(cx-(x-px)/world());cy=ZoneMercator.clamp(cy-(y-py)/world());showPosition();sendMapCamera();invalidate();
    }
    px=x;py=y;return true;
   }
   if(a==MotionEvent.ACTION_UP){
    if(!dragging&&!pinched){
     cx=ZoneMercator.wrap(cx+(e.getX()-getWidth()*.5)/world());
     cy=ZoneMercator.clamp(cy+(e.getY()-getHeight()*.5)/world());performClick();
    }
    changed();return true;
   }
   if(a==MotionEvent.ACTION_CANCEL){changed();return true;}
   return true;
  }
  @Override public boolean performClick(){super.performClick();return true;}
  void finishMap(){removeCallbacks(settled);tiles.close();}
 }
}
