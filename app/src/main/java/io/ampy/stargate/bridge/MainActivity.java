package io.ampy.stargate.bridge;

import android.app.*;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public final class MainActivity extends Activity {
 private EditText command;
 private TextView output;
 private AlertDialog pending;
 private static final String EXAMPLE="{\"action\":\"status\"}";
 private static final int LIMIT=4096;
 private static final Set<String> ACTIONS=new HashSet<>(Arrays.asList("status","list_apps","open_app","open_settings"));

 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  LinearLayout layout=new LinearLayout(this);
  layout.setOrientation(LinearLayout.VERTICAL);
  layout.setPadding(24,36,24,24);
  layout.setBackgroundColor(0xff0d1920);
  ScrollView scroll=new ScrollView(this);
  scroll.setFillViewport(true); scroll.addView(layout); setContentView(scroll);
  layout.setOnApplyWindowInsetsListener((v,insets)->{
   if(Build.VERSION.SDK_INT>=30){
    android.graphics.Insets a=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
    v.setPadding(24+a.left,24+a.top,24+a.right,24+a.bottom);
   }return insets;
  });
  TextView title=new TextView(this);title.setText("AMPYSTARGATE / AI BRIDGE");title.setTextSize(24);title.setTextColor(0xff9ee8d5);layout.addView(title);
  TextView subtitle=new TextView(this);subtitle.setText("V0.3.0  •  ANDROID REMOTE\nSessione locale o relay HTTPS autorizzato.\nOgni operazione richiede conferma.");subtitle.setTextColor(0xffc7d7de);subtitle.setPadding(0,12,0,12);layout.addView(subtitle);
  command=new EditText(this);command.setText(EXAMPLE);command.setTextColor(Color.WHITE);
  command.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  command.setMinLines(3);command.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(LIMIT)});layout.addView(command);
  button(layout,"ATTIVA ACCESSIBILITÀ",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  button(layout,"ONLINE IN BACKGROUND",this::presenceDialog);
  button(layout,"AVVIA SESSIONE REMOTA",this::remoteDialog);
  button(layout,"STOP REMOTO",()->{RemoteControlService.stopRemote();stopService(new Intent(this,PresenceService.class));show("Connessione e sessione revocate.");});
  button(layout,"INCOLLA COMANDO",this::paste);
  button(layout,"VERIFICA ED ESEGUI",this::review);
  button(layout,"STATO DISPOSITIVO",()->preset("status"));
  button(layout,"ELENCA APPLICAZIONI",()->preset("list_apps"));
  button(layout,"COPIA RISULTATO",()->{
   ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
   if(c!=null)c.setPrimaryClip(ClipData.newPlainText("AmpyStargate result",output.getText()));
  });
  button(layout,"AZZERA SESSIONE",()->{if(pending!=null)pending.dismiss();command.setText("");show("Sessione locale azzerata.");});
  output=new TextView(this);output.setTextColor(0xffb7e5d7);output.setTextIsSelectable(true);output.setPadding(0,20,0,20);layout.addView(output);
  show("Pronto. Nessun comando eseguito.");readShared(getIntent());
 }
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);readShared(i);}
 private void readShared(Intent i){
  if(i==null||!Intent.ACTION_SEND.equals(i.getAction())||!"text/plain".equals(i.getType()))return;
  CharSequence t=i.getCharSequenceExtra(Intent.EXTRA_TEXT);
  if(t==null||t.length()>LIMIT){show("Testo assente o troppo lungo.");return;}
  if(pending!=null)pending.dismiss();
  command.setText(t);show("Comando ricevuto. Verificalo e premi ESEGUI.");
 }
 private void button(LinearLayout p,String text,Runnable r){Button b=new Button(this);b.setText(text);b.setOnClickListener(v->r.run());p.addView(b);}
 private void show(String s){output.setText(s);}
 private void preset(String s){command.setText("{\"action\":\""+s+"\"}");review();}
 private void paste(){
  ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
  if(c==null||!c.hasPrimaryClip())return;
  ClipData clip=c.getPrimaryClip();
  if(clip==null||clip.getItemCount()==0)return;
  CharSequence t=clip.getItemAt(0).getText();
  if(t==null||t.length()>LIMIT){show("Incolla solo testo di massimo 4096 caratteri.");return;}
  command.setText(t);
 }
 private List<ResolveInfo> apps(){
  List<ResolveInfo> out=new ArrayList<>(getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
  out.sort((a,b)->a.activityInfo.packageName.compareTo(b.activityInfo.packageName));return out;
 }
 private void presenceDialog(){
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
   requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},19);show("Consenti notifiche, poi premi ONLINE IN BACKGROUND.");return;
  }
  if(PresenceService.current()!=null){show("Servizio di presenza già avviato. STOP per disconnettere.");return;}
  LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(24,16,24,16);
  EditText url=new EditText(this);url.setHint("https://relay.example.org");url.setSingleLine(true);fields.addView(url);
  EditText token=new EditText(this);token.setHint("Token dispositivo");token.setSingleLine(true);token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);fields.addView(token);
  new AlertDialog.Builder(this).setTitle("ONLINE / BACKGROUND").setMessage("Invia solo segnali di presenza. Non concede accesso allo schermo. La notifica STOP revoca anche il controllo remoto.").setView(fields).setNegativeButton("ANNULLA",null).setPositiveButton("CONNETTI",(d,w)->{
   String u=url.getText().toString().trim(),t=token.getText().toString();token.setText("");
   if(!PresenceService.valid(u,t)){show("URL HTTPS o token non valido.");return;}
   try{startForegroundService(new Intent(this,PresenceService.class).putExtra("url",u).putExtra("token",t));show("Connessione richiesta. Controlla la notifica.");}catch(RuntimeException e){show("Servizio non avviato.");}
  }).show();
 }
 private void remoteDialog(){
  if(!RemoteControlService.ready()){show("Abilita AmpyStargate Remote nelle impostazioni Accessibilità, poi riprova.");return;}
  if(RemoteControlService.active()){show("Sessione già attiva. Premi STOP per revocarla.");return;}
  LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(24,16,24,16);
  EditText url=new EditText(this);url.setHint("HTTPS relay (vuoto se ONLINE)");url.setSingleLine(true);url.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);fields.addView(url);
  EditText token=new EditText(this);token.setHint("Token (vuoto se ONLINE)");token.setSingleLine(true);token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);fields.addView(token);
  EditText pkg=new EditText(this);pkg.setHint("Package app autorizzata");pkg.setSingleLine(true);fields.addView(pkg);
  new AlertDialog.Builder(this).setTitle("REMOTE / SESSIONE 10 MIN").setMessage("Il relay scelto riceve solo screenshot approvati dell'app selezionata. Ogni azione richiede il tuo OK sul telefono. Non selezionare app bancarie, credenziali o dati sensibili.").setView(fields).setNegativeButton("ANNULLA",null).setPositiveButton("AUTORIZZA",(d,w)->{
   String target=pkg.getText().toString().trim();Intent launch=getPackageManager().getLaunchIntentForPackage(target);
   if(launch==null){show("App non avviabile.");return;}
   PresenceService.Config saved=PresenceService.current();
   String u=url.getText().toString().trim(),t=token.getText().toString();
   if(u.isEmpty()&&t.isEmpty()&&saved!=null){u=saved.url;t=saved.token;}
   String error=RemoteControlService.startRemote(u,t,target);
   token.setText("");
   if(error!=null){show(error);return;}
   try{startActivity(launch);show("Sessione avviata. STOP sul pannello remoto.");}catch(RuntimeException e){RemoteControlService.stopRemote();show("Impossibile aprire l'app.");}
  }).show();
 }
 private void review(){
  if(pending!=null&&pending.isShowing())return;
  try{
   String raw=command.getText().toString();
   if(raw.length()>LIMIT)throw new IllegalArgumentException("Comando troppo lungo");
   JSONTokener tok=new JSONTokener(raw);Object parsed=tok.nextValue();
   if(!(parsed instanceof JSONObject)||tok.nextClean()!=0)throw new IllegalArgumentException("Serve un singolo oggetto JSON");
   JSONObject obj=(JSONObject)parsed;Object a=obj.opt("action");
   if(!(a instanceof String)||!ACTIONS.contains(a))throw new IllegalArgumentException("Azione non consentita");
   String action=(String)a;boolean open="open_app".equals(action);
   if(obj.length()!=(open?2:1)||open&&!(obj.opt("package") instanceof String))throw new IllegalArgumentException("Parametri non validi");
   String pkg=open?obj.getString("package"):"";
   if(open&&!pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))throw new IllegalArgumentException("Package non valido");
   String detail;
   switch(action){
    case "status":detail="Leggere batteria, RAM e versione Android.";break;
    case "list_apps":detail="Elencare le applicazioni avviabili. Il risultato resta locale.";break;
    case "open_settings":detail="Aprire le impostazioni Android.";break;
    default:detail="Aprire l'applicazione "+pkg+".";
   }
   pending=new AlertDialog.Builder(this).setTitle("Autorizza operazione").setMessage(detail).setNegativeButton("ANNULLA",(d,w)->show("Annullato.")).setPositiveButton("ESEGUI",(d,w)->execute(action,pkg)).create();
   pending.setOnDismissListener(d->pending=null);pending.show();
  }catch(Exception e){show("Rifiutato: "+e.getMessage());}
 }
 private void execute(String action,String pkg){
  try{
   JSONObject result=new JSONObject();result.put("ok",true);result.put("action",action);
   if("status".equals(action)){
    BatteryManager battery=(BatteryManager)getSystemService(BATTERY_SERVICE);
    int pct=battery==null?-1:battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    ActivityManager.MemoryInfo mem=new ActivityManager.MemoryInfo();
    ((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mem);
    result.put("battery_percent",pct>=0&&pct<=100?pct:JSONObject.NULL);
    result.put("available_ram_mb",mem.availMem/1048576);
    result.put("total_ram_mb",mem.totalMem/1048576);
    result.put("android_sdk",Build.VERSION.SDK_INT);
   }else if("list_apps".equals(action)){
    JSONArray list=new JSONArray();Set<String> seen=new HashSet<>();
    for(ResolveInfo r:apps())if(seen.add(r.activityInfo.packageName)){
     JSONObject o=new JSONObject();o.put("package",r.activityInfo.packageName);o.put("label",r.loadLabel(getPackageManager()).toString());list.put(o);
    }result.put("apps",list);
   }else if("open_settings".equals(action)){
    startActivity(new Intent(Settings.ACTION_SETTINGS));
   }else if("open_app".equals(action)){
    Intent launch=getPackageManager().getLaunchIntentForPackage(pkg);
    if(launch==null)throw new IllegalArgumentException("App non avviabile");
    startActivity(launch);result.put("package",pkg);
   }
   show(result.toString(2));
  }catch(Exception e){show("Operazione non riuscita: "+e.getMessage());}
 }
}
