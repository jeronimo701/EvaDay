'use strict';
let map;
window.zoneState='loading';
window.zoneCamera=(lon,lat,zoom)=>{
 if(![lon,lat,zoom].every(Number.isFinite)||window.zoneState==='failed')return;
 if(map){
  const pos=map.getCenter();
  if(Math.abs(pos.lng-lon)>1e-8||Math.abs(pos.lat-lat)>1e-8||Math.abs(map.getZoom()-zoom)>0.001)
   map.jumpTo({center:[lon,lat],zoom});
  return;
 }
 try {
  maplibregl.setWorkerUrl(location.origin+'/maplibre-gl-csp-worker.js');
  map=new maplibregl.Map({
   container:'map',style:'https://tiles.openfreemap.org/styles/liberty',
   center:[lon,lat],zoom,minZoom:3,maxZoom:18,interactive:false,
   attributionControl:false,bearing:0,pitch:0,trackResize:true,
   fadeDuration:0,
   transformRequest(url) {
    const parsed=new URL(url,location.href);
    if(parsed.origin!=='https://tiles.openfreemap.org')throw new Error('Unexpected map resource host');
    return {url:parsed.href,credentials:'omit'};
   }
  });
  const visible=()=>{
   if(window.zoneState==='ready'||!map||!map.isStyleLoaded()||!map.getSource('openmaptiles'))return;
   if(map.queryRenderedFeatures().some(f=>f.source==='openmaptiles'))window.zoneState='ready';
  };
  map.on('idle',visible);
  map.on('error',e=>{if(!map.getSource('openmaptiles'))console.warn('OpenFreeMap base style error');});
 } catch (_) {window.zoneState='failed';}
};