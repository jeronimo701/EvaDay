package ru.nanospora.evaday;

final class ZoneMercator {
 static final double MAX_LAT=85.05112878;
 static double x(double lon){return wrap((lon+180d)/360d);}
 static double y(double lat){
  double r=Math.toRadians(Math.max(-MAX_LAT,Math.min(MAX_LAT,lat)));
  return clamp((1d-Math.log(Math.tan(Math.PI/4d+r/2d))/Math.PI)/2d);
 }
 static double lon(double world){return wrap(world)*360d-180d;}
 static double lat(double world){return Math.toDegrees(Math.atan(Math.sinh(Math.PI*(1d-2d*clamp(world)))));}
 static double wrap(double n){return n-Math.floor(n);}
 static double clamp(double n){return Math.max(0d,Math.min(1d,n));}
 static double metresPerPixel(double latitude,double worldPixels){
  return 40075016.686d*Math.cos(Math.toRadians(latitude))/worldPixels;
 }
}
