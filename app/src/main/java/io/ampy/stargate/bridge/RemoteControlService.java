package io.ampy.stargate.bridge;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.*;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class RemoteControlService extends AccessibilityService {
 private static RemoteControlService instance;
 private final Handler ui=new Handler(Looper.getMainLooper());
 private Session session;
 private LinearLayout panel;
 private TextView label;
 private Button approve, reject;
 private JSONObject pending;
 private boolean executing;
 private long pendingUntil;
 private final Runnable expire=()->{if(pending!=null&&!executing)complete(session,pending,false,"Comando scaduto",null);};
 private static final class Session {
  final String url,token,pkg; final long until=SystemClock.elapsedRealtime()+600000;
  volatile boolean running=true; String id;
  final ConcurrentLinkedQueue<JSONObject> results=new ConcurrentLinkedQueue<>();
  Session(String u,String t,String p){url=u;token=t;pkg=p;}
 }
 public static boolean ready(){return instance!=null;}
 public static boolean active(){return instance!=null&&instance.session!=null;}
 public static void stopRemote(){if(instance!=null)instance.stop("Revocato");}
 public static String startRemote(String url,String token,String pkg){
  if(instance==null)return "Servizio non attivo";
  if(instance.session!=null)return "Sessione già attiva";
  try{
   URI u=new URI(url);
   if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null)throw new IllegalArgumentException();
   if(token.length()<32||token.length()>256||!token.matches("[A-Za-z0-9._~+/=-]+"))return "Token non valido";
   if(!safePackage(pkg))return "App esclusa dal controllo";
   return instance.start(new Session(url.replaceAll("/+$",""),token,pkg));
  }catch(Exception e){return "URL HTTPS non valido";}
 }
 private static boolean safePackage(String p){
  String v=p.toLowerCase(Locale.ROOT);
  return p.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")&&!v.equals("android")&&!v.startsWith("io.ampy.stargate")&&!v.contains("systemui")&&!v.contains("permission")&&!v.contains("packageinstaller")&&!v.contains("settings")&&!v.contains("bank")&&!v.contains("wallet")&&!v.contains("password")&&!v.contains("authenticator")&&!v.contains("payment");
 }
 @Override protected void onServiceConnected(){super.onServiceConnected();instance=this;}
 @Override public void onAccessibilityEvent(AccessibilityEvent e){}
 @Override public void onInterrupt(){stop("Interrotto");}
 @Override public boolean onUnbind(Intent i){stop("Disabilitato");if(instance==this)instance=null;return super.onUnbind(i);}
 @Override public void onDestroy(){stop("Terminato");if(instance==this)instance=null;super.onDestroy();}
 private String start(Session s){
  session=s;panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(12,8,12,8);panel.setBackgroundColor(0xff143e46);
  label=new TextView(this);label.setTextColor(0xffffffff);panel.addView(label);
  LinearLayout row=new LinearLayout(this);approve=new Button(this);approve.setText("OK");approve.setOnClickListener(v->runApproved());row.addView(approve);
  reject=new Button(this);reject.setText("NO");reject.setOnClickListener(v->{if(pending!=null)complete(session,pending,false,"Rifiutato",null);});row.addView(reject);
  Button stop=new Button(this);stop.setText("STOP");stop.setOnClickListener(v->stop("Revocato"));row.addView(stop);panel.addView(row);
  WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP;
  try{((WindowManager)getSystemService(WINDOW_SERVICE)).addView(panel,p);}catch(RuntimeException e){stop("Overlay non disponibile");return "Overlay non disponibile";}
  status("Connessione HTTPS…");new Thread(()->loop(s),"ampy-remote").start();return null;
 }
 private void status(String msg){if(label!=null){label.setText("AMPY REMOTE • "+msg+"\n"+(session==null?"":session.pkg));approve.setEnabled(pending!=null&&!executing);reject.setEnabled(pending!=null&&!executing);}}
 private void stop(String reason){
  Session s=session;session=null;if(s!=null){s.running=false;s.results.clear();}
  pending=null;executing=false;ui.removeCallbacks(expire);
  if(panel!=null){try{((WindowManager)getSystemService(WINDOW_SERVICE)).removeView(panel);}catch(RuntimeException ignored){}panel=null;label=null;}
 }
 private boolean unlocked(){
  KeyguardManager k=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
  PowerManager p=(PowerManager)getSystemService(POWER_SERVICE);
  return k!=null&&!k.isKeyguardLocked()&&p!=null&&p.isInteractive();
 }
 private boolean alive(Session s){return s!=null&&s==session&&s.running&&SystemClock.elapsedRealtime()<s.until&&unlocked();}
 private JSONObject post(Session s,String path,JSONObject body)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(s.url+"/v1/device/"+path).openConnection();
  try{
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(path.equals("start")?20000:4000);c.setReadTimeout(path.equals("start")?60000:4000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Authorization","Bearer "+s.token);c.setRequestProperty("Content-Type","application/json");
   byte[] b=body.toString().getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(b.length);
   try(OutputStream o=c.getOutputStream()){o.write(b);}
   if(c.getResponseCode()!=200)throw new IOException("Relay HTTP "+c.getResponseCode());
   try(InputStream in=c.getInputStream();ByteArrayOutputStream o=new ByteArrayOutputStream()){
    byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(o.size()+n>65536)throw new IOException("Response too large");o.write(buf,0,n);}return new JSONObject(o.toString("UTF-8"));
   }
  }finally{c.disconnect();}
 }
 private void loop(Session s){
  try{
   s.id=post(s,"start",new JSONObject().put("package",s.pkg)).getString("session");
   ui.post(()->{if(alive(s))status("ONLINE • attesa comando");});
   while(s.running&&SystemClock.elapsedRealtime()<s.until&&unlocked()){
    JSONObject r;while(s.running&&(r=s.results.poll())!=null){r.put("session",s.id);post(s,"result",r);}
    if(!s.running)break;
    JSONObject res=post(s,"next",new JSONObject().put("session",s.id));
    JSONObject job=res.optJSONObject("job");if(job!=null)ui.post(()->receive(s,job));
    Thread.sleep(900);
   }
  }catch(Exception ignored){}
  finally{
   if(s.id!=null)try{post(s,"stop",new JSONObject().put("session",s.id));}catch(Exception ignored){}
   ui.post(()->{if(session==s)stop("Sessione conclusa");});
  }
 }
 private void receive(Session s,JSONObject job){
  if(!alive(s))return;
  if(pending!=null){complete(s,job,false,"Dispositivo occupato",null);return;}
  JSONObject cmd=job.optJSONObject("command");if(cmd==null){complete(s,job,false,"Comando non valido",null);return;}
  String action=cmd.optString("action");
  if(!action.equals("screen")&&!action.equals("tap")&&!action.equals("swipe")&&!action.equals("back")&&!action.equals("status")){complete(s,job,false,"Azione non consentita",null);return;}
  pending=job;pendingUntil=SystemClock.elapsedRealtime()+30000;executing=false;
  String detail=action.equals("screen")?"INVIA IMMAGINE DELL'APP AL RELAY":cmd.toString();
  status("RICHIESTA: "+detail);ui.postDelayed(expire,30000);
 }
 private AccessibilityNodeInfo validatedRoot(Session s){
  if(!alive(s))return null;
  AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null||root.getPackageName()==null||!s.pkg.contentEquals(root.getPackageName()))return null;
  AccessibilityWindowInfo win=root.getWindow();if(win==null||win.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||!win.isActive())return null;
  ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);int count=0;
  while(!q.isEmpty()){
   if(++count>500)return null;AccessibilityNodeInfo n=q.removeFirst();
   if(n.isPassword()||(Build.VERSION.SDK_INT>=34&&n.isAccessibilityDataSensitive()))return null;
   for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.add(child);}
  }return root;
 }
 private Rect bounds(AccessibilityNodeInfo root){
  Rect r=new Rect();root.getWindow().getBoundsInScreen(r);return r;
 }
 private float coord(JSONObject cmd,String key)throws Exception{
  Object v=cmd.get(key);if(!(v instanceof Number))throw new IllegalArgumentException("Coordinate numeriche richieste");
  double n=((Number)v).doubleValue();if(!Double.isFinite(n)||n<0.02||n>0.98)throw new IllegalArgumentException("Coordinate fuori area");return(float)n;
 }
 private boolean outsidePanel(float x,float y){
  if(panel==null)return false;int[] p=new int[2];panel.getLocationOnScreen(p);
  return x<p[0]||x>p[0]+panel.getWidth()||y<p[1]||y>p[1]+panel.getHeight();
 }
 private void runApproved(){
  final Session s=session;final JSONObject job=pending;if(job==null||executing)return;
  if(!alive(s)||SystemClock.elapsedRealtime()>pendingUntil){complete(s,job,false,"Sessione scaduta",null);return;}
  executing=true;status("ESECUZIONE");
  try{
   JSONObject cmd=job.getJSONObject("command");String a=cmd.getString("action");
   if("status".equals(a)){complete(s,job,true,"Sessione autorizzata",new JSONObject().put("package",s.pkg));return;}
   AccessibilityNodeInfo root=validatedRoot(s);
   if(root==null){complete(s,job,false,"App diversa, schermata bloccata o sensibile",null);return;}
   Rect r=bounds(root);
   if("screen".equals(a)){capture(s,job,root.getWindowId(),r);return;}
   if("back".equals(a)){boolean ok=performGlobalAction(GLOBAL_ACTION_BACK);complete(s,job,ok,ok?"Indietro":"Non disponibile",null);return;}
   float x=r.left+coord(cmd,"x")*r.width(),y=r.top+coord(cmd,"y")*r.height();
   float x2="swipe".equals(a)?r.left+coord(cmd,"x2")*r.width():x,y2="swipe".equals(a)?r.top+coord(cmd,"y2")*r.height():y;
   if(!outsidePanel(x,y)||!outsidePanel(x2,y2)){complete(s,job,false,"Tocco sul pannello remoto escluso",null);return;}
   Path p=new Path();p.moveTo(x,y);if("swipe".equals(a))p.lineTo(x2,y2);
   GestureDescription g=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,"swipe".equals(a)?400:60)).build();
   if(!dispatchGesture(g,new GestureResultCallback(){
    @Override public void onCompleted(GestureDescription d){complete(s,job,true,"Gesto completato",null);}
    @Override public void onCancelled(GestureDescription d){complete(s,job,false,"Gesto annullato",null);}
   },ui))complete(s,job,false,"Gesto non disponibile",null);
  }catch(Exception e){complete(s,job,false,"Operazione non disponibile",null);}
 }
 private void capture(Session s,JSONObject job,int windowId,Rect r){
  if(Build.VERSION.SDK_INT<34){complete(s,job,false,"Screenshot finestra richiede Android 14+",null);return;}
  takeScreenshotOfWindow(windowId,getMainExecutor(),new TakeScreenshotCallback(){
   @Override public void onFailure(int code){complete(s,job,false,"Screenshot negato: "+code,null);}
   @Override public void onSuccess(ScreenshotResult shot){
    HardwareBuffer buffer=shot.getHardwareBuffer();Bitmap raw=null,software=null,scaled=null;
    try{
     AccessibilityNodeInfo now=validatedRoot(s);if(now==null||now.getWindowId()!=windowId||pending!=job)return;
     raw=Bitmap.wrapHardwareBuffer(buffer,shot.getColorSpace());if(raw==null)throw new IOException();
     software=raw.copy(Bitmap.Config.ARGB_8888,false);if(software==null)throw new IOException();
     float factor=Math.min(1f,960f/Math.max(software.getWidth(),software.getHeight()));
     scaled=Bitmap.createScaledBitmap(software,Math.max(1,Math.round(software.getWidth()*factor)),Math.max(1,Math.round(software.getHeight()*factor)),true);
     ByteArrayOutputStream out=new ByteArrayOutputStream();if(!scaled.compress(Bitmap.CompressFormat.JPEG,70,out)||out.size()>1000000)throw new IOException();
     JSONObject data=new JSONObject().put("jpeg",android.util.Base64.encodeToString(out.toByteArray(),android.util.Base64.NO_WRAP)).put("width",scaled.getWidth()).put("height",scaled.getHeight());
     complete(s,job,true,"Immagine autorizzata",data);
    }catch(Exception e){complete(s,job,false,"Immagine non disponibile",null);}
    finally{if(scaled!=null&&scaled!=software)scaled.recycle();if(software!=null)software.recycle();if(raw!=null)raw.recycle();buffer.close();if(session==s&&pending==job)complete(s,job,false,"Finestra cambiata",null);}
   }
  });
 }
 private void complete(Session s,JSONObject job,boolean ok,String msg,JSONObject data){
  if(!alive(s)||job==null)return;
  try{
   JSONObject result=data==null?new JSONObject():data;
   result.put("ok",ok).put("message",msg);
   s.results.add(new JSONObject().put("id",job.getString("id")).put("result",result));
  }catch(JSONException ignored){}
  if(pending==job){pending=null;executing=false;ui.removeCallbacks(expire);status(msg);}
 }
}
