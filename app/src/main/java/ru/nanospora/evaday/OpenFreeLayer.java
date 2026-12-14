package ru.nanospora.evaday;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.webkit.*;
import android.view.View;
import java.io.*;
import java.util.*;

final class OpenFreeLayer {
 private static final String LOCAL="evaday-map.invalid", HOST="tiles.openfreemap.org";
 private static final String PAGE="https://"+LOCAL+"/index.html";
 private static final Map<String,String> FILES=Map.of(
  "/index.html","text/html", "/zone.js","text/javascript", "/zone.css","text/css",
  "/maplibre-gl-csp.js","text/javascript", "/maplibre-gl-csp-worker.js","text/javascript",
  "/maplibre-gl.css","text/css");
 final WebView view;
 private final Runnable changed;
 private boolean closed, pageReady, sent, ready, failed;
 private double lat,lon;
 private int zoom;
 private final Runnable send=this::push, check=this::poll;
 private long deadline;
 @SuppressLint("SetJavaScriptEnabled")
 OpenFreeLayer(Context c,Runnable changed){
  this.changed=changed;
  view=new WebView(c);
  view.setBackgroundColor(Color.TRANSPARENT);
  view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
  WebSettings w=view.getSettings();
  w.setAllowFileAccess(false);w.setAllowContentAccess(false);
  w.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  w.setJavaScriptEnabled(true);w.setGeolocationEnabled(false);
  w.setJavaScriptCanOpenWindowsAutomatically(false);
  w.setSupportMultipleWindows(false);
  w.setUserAgentString(w.getUserAgentString()+" EvaDay-ZonePicker/1.1");
  CookieManager.getInstance().setAcceptThirdPartyCookies(view,false);
  view.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
   @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
    Uri u=r.getUrl();
    if(!"https".equals(u.getScheme())||(u.getPort()!=-1&&u.getPort()!=443)||u.getUserInfo()!=null)return deny();
    if(!r.isForMainFrame()&&HOST.equals(u.getHost()))return null;
    String path=u.getEncodedPath(),type=FILES.get(path);
    if(LOCAL.equals(u.getHost())&&u.getQuery()==null&&type!=null&&r.isForMainFrame()=="/index.html".equals(path)){
     try{return new WebResourceResponse(type,"utf-8",c.getAssets().open("zone-map"+path));}
     catch(IOException ignored){}
    }
    return deny();
   }
   @Override public void onPageFinished(WebView v,String url){
    if(closed||!PAGE.equals(url))return;
    pageReady=true;push();
   }
   @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail details){
    pageReady=false;failed=true;ready=false;close();changed.run();return true;
   }
  });
  reset();
 }
 private static WebResourceResponse deny(){
  return new WebResourceResponse("text/plain","utf-8",403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
 }
 private void reset(){
  ready=false;failed=false;pageReady=false;sent=false;
  deadline=android.os.SystemClock.uptimeMillis()+15000;
  view.removeCallbacks(check);view.postDelayed(check,400);
  view.loadUrl(PAGE);
 }
 boolean ready(){return ready;}
 boolean failed(){return failed;}
 void camera(double lat,double lon,int zoom){
  this.lat=lat;this.lon=lon;this.zoom=zoom;
  if(closed||!pageReady||failed)return;
  view.removeCallbacks(send);view.postDelayed(send,22);
 }
 private void push(){
  if(closed||!pageReady||failed)return;
  sent=true;
  view.evaluateJavascript(String.format(Locale.ROOT,"window.zoneCamera?.(%.8f,%.8f,%d)",lon,lat,zoom-1),null);
 }
 private void poll(){
  if(closed||failed||ready)return;
  if(android.os.SystemClock.uptimeMillis()>=deadline){failed=true;changed.run();return;}
  if(!sent){view.postDelayed(check,350);return;}
  view.evaluateJavascript("window.zoneState || 'loading'",r->{
   if(closed||failed)return;
   if("\"ready\"".equals(r)){ready=true;changed.run();}
   else if("\"failed\"".equals(r)){failed=true;changed.run();}
   else view.postDelayed(check,350);
  });
 }
 void close(){
  if(closed)return;
  closed=true;view.removeCallbacks(send);view.removeCallbacks(check);
  if(view.getParent() instanceof android.view.ViewGroup p)p.removeView(view);
  view.destroy();
 }
}