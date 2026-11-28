package io.ampy.stargate.bridge;

import android.app.*;
import android.content.*;
import android.os.*;
import org.json.JSONObject;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class PresenceService extends Service {
 static final class Config {
  final String url,token,id=java.util.UUID.randomUUID().toString();
  volatile boolean running=true;
  Config(String u,String t){url=u.replaceAll("/+$","");token=t;}
 }
 private static volatile Config config;
 private final Handler ui=new Handler(Looper.getMainLooper());
 private static final String CHANNEL="ampy_presence";
 private static final int NOTICE=320;
 static Config current(){return config;}
 static boolean valid(String u,String t){
  try{URI x=new URI(u);return "https".equalsIgnoreCase(x.getScheme())&&x.getHost()!=null&&x.getUserInfo()==null&&x.getQuery()==null&&x.getFragment()==null&&t.matches("[A-Za-z0-9._~+/=-]{32,256}");}catch(Exception e){return false;}
 }
 @Override public IBinder onBind(Intent i){return null;}
 private Notification notice(String state){
  Intent open=new Intent(this,MainActivity.class);
  PendingIntent launch=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,PresenceService.class).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
  return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_notify_sync)
   .setContentTitle("AmpyStargate • "+state).setContentText("Presenza remota; il controllo richiede autorizzazione locale.")
   .setContentIntent(launch).addAction(new Notification.Action.Builder(null,"STOP",stop).build())
   .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).build();
 }
 @Override public int onStartCommand(Intent i,int flags,int id){
  if(i==null||"STOP".equals(i.getAction())){halt();return START_NOT_STICKY;}
  if(config!=null)return START_NOT_STICKY;
  String u=i.getStringExtra("url"),t=i.getStringExtra("token");
  if(u==null||t==null||!valid(u,t)){stopSelf();return START_NOT_STICKY;}
  NotificationManager n=getSystemService(NotificationManager.class);
  n.createNotificationChannel(new NotificationChannel(CHANNEL,"AmpyStargate connessione",NotificationManager.IMPORTANCE_LOW));
  if(!n.areNotificationsEnabled()||n.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE){stopSelf();return START_NOT_STICKY;}
  startForeground(NOTICE,notice("Connessione"));
  Config c=new Config(u,t);config=c;new Thread(()->loop(c),"ampy-presence").start();
  return START_NOT_STICKY;
 }
 private void state(Config c,String s){ui.post(()->{if(config==c)getSystemService(NotificationManager.class).notify(NOTICE,notice(s));});}
 private void post(Config c,String route)throws Exception{
  HttpURLConnection h=(HttpURLConnection)new URL(c.url+"/v1/device/"+route).openConnection();
  try{
   h.setInstanceFollowRedirects(false);h.setConnectTimeout(12000);h.setReadTimeout(30000);
   h.setRequestMethod("POST");h.setDoOutput(true);h.setRequestProperty("Authorization","Bearer "+c.token);h.setRequestProperty("Content-Type","application/json");
   byte[] b=new JSONObject().put("presence_id",c.id).toString().getBytes(StandardCharsets.UTF_8);h.setFixedLengthStreamingMode(b.length);
   try(OutputStream o=h.getOutputStream()){o.write(b);}
   if(h.getResponseCode()!=200)throw new IOException("Relay unavailable");
   try(InputStream in=h.getInputStream()){while(in.read()!=-1){}}
  }finally{h.disconnect();}
 }
 private void loop(Config c){
  long delay=15000;
  while(c.running){
   try{post(c,"presence");if(c.running)state(c,"ONLINE / standby");delay=15000;}
   catch(Exception e){if(c.running)state(c,"Offline / riconnessione");delay=Math.min(60000,delay*2);}
   long until=SystemClock.elapsedRealtime()+delay;
   while(c.running&&SystemClock.elapsedRealtime()<until)try{Thread.sleep(500);}catch(InterruptedException e){break;}
  }
  try{post(c,"presence_stop");}catch(Exception ignored){}
 }
 private void halt(){RemoteControlService.stopRemote();Config c=config;config=null;if(c!=null)c.running=false;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
 @Override public void onDestroy(){Config c=config;config=null;if(c!=null)c.running=false;RemoteControlService.stopRemote();stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();}
}
