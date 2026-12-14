package ru.nanospora.evaday;
public final class ZoneMercatorTest {
 static void close(double a,double b,double e){if(Math.abs(a-b)>e)throw new AssertionError(a+" != "+b);}
 public static void main(String[] args){
  for(double lat:new double[]{-85,-61.5,-10,0,55.7512,67.3,85})close(lat,ZoneMercator.lat(ZoneMercator.y(lat)),1e-7);
  for(double lon:new double[]{-179.97,-150,-37,0,37.6184,179.99})close(lon,ZoneMercator.lon(ZoneMercator.x(lon)),1e-7);
  close(-179,ZoneMercator.lon(ZoneMercator.x(181)),1e-7);
  close(179,ZoneMercator.lon(ZoneMercator.x(-181)),1e-7);
  close(ZoneMercator.MAX_LAT,ZoneMercator.lat(ZoneMercator.y(90)),1e-6);
  double size=(1L<<15)*256,eps=1e-8;
  double equator=ZoneMercator.metresPerPixel(0,size);
  close(equator/2,ZoneMercator.metresPerPixel(60,size),eps);
  close(equator/2,ZoneMercator.metresPerPixel(0,size*2),eps);
  System.out.println("PASS projection coordinates, screen scaling and date-line wrapping");
 }
}
