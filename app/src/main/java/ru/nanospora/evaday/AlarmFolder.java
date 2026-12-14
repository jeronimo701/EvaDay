package ru.nanospora.evaday;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.util.*;

final class AlarmFolder {
 static final String PREFIX="tree:";
 static final int LIMIT=32;
 private static final Set<String> EXT=new HashSet<>(Arrays.asList("mp3","ogg","opus","wav","flac","m4a","aac","amr","mid","midi"));
 private static boolean local(Uri u){
  return u!=null&&"content".equals(u.getScheme())&&
   ("com.android.externalstorage.documents".equals(u.getAuthority())||"com.android.providers.downloads.documents".equals(u.getAuthority()));
 }
 static boolean allowed(Uri u){return local(u)&&DocumentsContract.isTreeUri(u);}
 static Uri tree(List<String> l){
  if(l.isEmpty()||!l.get(0).startsWith(PREFIX))return null;
  try{Uri u=Uri.parse(l.get(0).substring(PREFIX.length()));return allowed(u)?u:null;}
  catch(RuntimeException ignored){return null;}
 }
 static boolean child(Uri selected,Uri u){
  try{return allowed(selected)&&allowed(u)&&Objects.equals(selected.getAuthority(),u.getAuthority())
   &&DocumentsContract.getTreeDocumentId(selected).equals(DocumentsContract.getTreeDocumentId(u))
   &&u.getPathSegments().size()==4&&"document".equals(u.getPathSegments().get(2));}
  catch(RuntimeException bad){return false;}
 }
 static List<String> scan(Context c,Uri tree){
  if(!allowed(tree))return Collections.emptyList();
  String id=DocumentsContract.getTreeDocumentId(tree);
  ContentResolver cr=c.getContentResolver();
  Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
  TreeMap<String,String> valid=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
  try(Cursor x=cr.query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
   for(int i=0;x!=null&&i<1200&&x.moveToNext();i++){
    String key=x.getString(0),name=x.getString(1),mime=x.getString(2);
    if(key==null||Document.MIME_TYPE_DIR.equals(mime))continue;
    int dot=name==null?-1:name.lastIndexOf('.');
    if((mime==null||!mime.startsWith("audio/"))&&(dot<0||!EXT.contains(name.substring(dot+1).toLowerCase(Locale.ROOT))))continue;
    Uri audio=DocumentsContract.buildDocumentUriUsingTree(tree,key);
    if(audio.toString().length()<=2048){valid.put((name==null?"":name)+"\u0001"+key,audio.toString());if(valid.size()>LIMIT)valid.pollLastEntry();}
   }
  }
  if(valid.isEmpty())return Collections.emptyList();
  ArrayList<String> L=new ArrayList<>();L.add(PREFIX+tree);L.addAll(valid.values());return L;
 }
}
