package ru.nanospora.evaday;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.http.HttpResponseCache;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.*;
import java.net.URL;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;

final class ZoneTiles {
 record Key(int z,int x,int y){}
 private static final String ENDPOINT="https://tile.openstreetmap.org/";
 private static final int LIMIT=450*1024;
 private final LruCache<Key,Bitmap> bitmaps=new LruCache<>(58);
 private final HashSet<Key> pending=new HashSet<>();
 private final HashMap<Key,Long> errors=new HashMap<>();
 private volatile Set<Key> visible=Collections.emptySet();
 private volatile boolean closed;
 private final ExecutorService io=Executors.newFixedThreadPool(3);
 private final Handler main=new Handler(Looper.getMainLooper());
 private final Runnable changed;
 ZoneTiles(Context context,Runnable changed){
  this.changed=changed;
  try{if(HttpResponseCache.getInstalled()==null)
   HttpResponseCache.install(new File(context.getCacheDir(),"map-http"),24L*1024*1024);
  }catch(IOException|RuntimeException ignored){}
 }
 Bitmap get(Key key){return bitmaps.get(key);}
 void viewport(Set<Key> keys){
  if(closed)return;
  visible=Collections.unmodifiableSet(new HashSet<>(keys));long now=System.currentTimeMillis();
  errors.entrySet().removeIf(e->e.getValue()<now);
  for(Key k:keys){
   if(bitmaps.get(k)!=null||pending.contains(k)||errors.containsKey(k)||pending.size()>=30)continue;
   pending.add(k);
   io.execute(()->{
    boolean attempted=!closed&&visible.contains(k);
    Bitmap b=attempted?load(k):null;
    main.post(()->{
     pending.remove(k);if(closed)return;
     if(b!=null)bitmaps.put(k,b);
     else if(attempted)errors.put(k,System.currentTimeMillis()+45_000);
     changed.run();
    });
   });
  }
 }
 void retry(){errors.clear();changed.run();}
 boolean allFailed(Set<Key> keys){return !keys.isEmpty()&&keys.stream().allMatch(errors::containsKey);}
 private Bitmap load(Key k){
  HttpsURLConnection c=null;
  try{
   c=(HttpsURLConnection)new URL(ENDPOINT+k.z+"/"+k.x+"/"+k.y+".png").openConnection();
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(4200);c.setReadTimeout(4700);c.setUseCaches(true);
   c.setRequestProperty("User-Agent","EvaDay-ZonePicker/1.0 (+https://jeronimo701.github.io/)");
   c.setRequestProperty("Accept","image/png");
   int status=c.getResponseCode();
   if(status!=200||c.getContentLength()>LIMIT){android.util.Log.w("EvaDayMap","Tile response "+status);return null;}
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){
    byte[] chunk=new byte[4096];int n;while((n=in.read(chunk))!=-1){
     if(out.size()+n>LIMIT)return null;out.write(chunk,0,n);
    }
   }
   byte[] raw=out.toByteArray();
   BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
   BitmapFactory.decodeByteArray(raw,0,raw.length,opts);
   if(opts.outWidth!=256||opts.outHeight!=256){android.util.Log.w("EvaDayMap","Tile rejected: image format");return null;}
   return BitmapFactory.decodeByteArray(raw,0,raw.length);
  }catch(IOException|RuntimeException e){android.util.Log.w("EvaDayMap","Tile request failed: "+e.getClass().getSimpleName());return null;}
  finally{if(c!=null)c.disconnect();}
 }
 void close(){
  closed=true;visible=Collections.emptySet();io.shutdownNow();bitmaps.evictAll();
  // The platform cache honors server directives and validators; no offline downloads.
 }
}
