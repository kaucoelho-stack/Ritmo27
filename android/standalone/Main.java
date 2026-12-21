package br.ritmo.app;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.health.connect.*;
import android.health.connect.datatypes.*;
import static android.health.connect.datatypes.ExerciseSessionType.*;
import android.webkit.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.*;
import org.json.JSONObject;

public class Main extends Activity {
 static final String[] P={"android.permission.health.READ_STEPS","android.permission.health.READ_EXERCISE","android.permission.health.READ_NUTRITION","android.permission.health.READ_WEIGHT","android.permission.health.READ_BODY_FAT","android.permission.health.READ_LEAN_BODY_MASS","android.permission.health.READ_SLEEP","android.permission.health.READ_BODY_WATER_MASS","android.permission.health.READ_BASAL_METABOLIC_RATE"};
 WebView web; boolean ready,busy;
 HealthConnectManager hc;
 ValueCallback<Uri[]> callback;
 String payload;
 public static class Policy extends Activity {
  public void onCreate(Bundle state){
   super.onCreate(state); TextView text=new TextView(this);text.setPadding(40,80,40,40);text.setTextSize(18);
   text.setText("Beastly • Privacidade\n\nO app lê os dados autorizados de exercício, passos, nutrição, peso, composição corporal e sono. Lembretes e histórico são locais. Ao abrir, atualiza os últimos 7 dias e mantém seu histórico no aparelho. Nenhum dado é enviado para servidores. Backups incluem fotos e histórico sem senha. Você pode revogar o acesso na Conexão Saúde e apagar os dados nas configurações do app.");setContentView(text);
  }
 }
 public void onCreate(Bundle state){
  super.onCreate(state);hc=getSystemService(HealthConnectManager.class);
  getWindow().setStatusBarColor(0xff0d0e16);getWindow().setNavigationBarColor(0xff1a1b27);
  web=new WebView(this);setContentView(web);
  getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
   android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
    if(!ready){moveTaskToBack(true);return;}
    web.evaluateJavascript("typeof window.ritmoBack==='function' && window.ritmoBack()", value -> {
     if("false".equals(value)&&!isFinishing()&&!isDestroyed())moveTaskToBack(true);
    });
   });
  WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setBlockNetworkLoads(true);
  web.setWebViewClient(new WebViewClient(){
   public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
   public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
    Uri u=r.getUrl();String p=u.getPath();
    if("appassets.androidplatform.net".equals(u.getHost())&&p!=null&&p.matches("/(index.html|icon.svg|native.js)")){
     try{return new WebResourceResponse(p.endsWith(".js")?"application/javascript":p.endsWith(".svg")?"image/svg+xml":"text/html","UTF-8",getAssets().open(p.substring(1)));}catch(Exception ignored){}
    }
    return new WebResourceResponse("text/plain","UTF-8",null);
   }
   public void onPageFinished(WebView v,String url){ready=true;sync();resumeUI();}
  });
  web.setWebChromeClient(new WebChromeClient(){
   public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> c,FileChooserParams f){
    if(callback!=null)callback.onReceiveValue(null);callback=c;
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(Arrays.toString(f.getAcceptTypes()).contains("image")?"image/*":"*/*"),1);return true;
   }
  });
  web.addJavascriptInterface(new Object(){
   @JavascriptInterface public void healthSettings(){runOnUiThread(()->{
    try{startActivity(new Intent(HealthConnectManager.ACTION_MANAGE_HEALTH_PERMISSIONS).putExtra(Intent.EXTRA_PACKAGE_NAME,getPackageName()));}
    catch(RuntimeException ex){android.widget.Toast.makeText(Main.this,"Procure Conexão Saúde nos ajustes do Android.",android.widget.Toast.LENGTH_LONG).show();}
   });}
   @JavascriptInterface public void authorize(){runOnUiThread(()->requestPermissions(P,3));}
   @JavascriptInterface public boolean configure(String json){return Alerts.update(Main.this,json);}
   @JavascriptInterface public String events(){return Alerts.prefs(Main.this).getString("queue","{}");}
   @JavascriptInterface public void ack(String json){synchronized(Alerts.class){try{
    var p=Alerts.prefs(Main.this);var q=new JSONObject(p.getString("queue","{}"));
    var ids=new org.json.JSONArray(json);for(int i=0;i<ids.length();i++)q.remove(ids.getString(i));
    p.edit().putString("queue",q.toString()).apply();
   }catch(Exception ignored){}}}
   @JavascriptInterface public boolean enabled(){return Alerts.enabled(Main.this);}
   @JavascriptInterface public boolean exact(){return Alerts.exact(Main.this);}
   @JavascriptInterface public void allow(){runOnUiThread(()->{
    if(checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},4);
    else startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));
   });}
   @JavascriptInterface public void precise(){runOnUiThread(()->{try{
    startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName())));
   }catch(Exception e){Toast.makeText(Main.this,"Ajuste em Alarmes e lembretes",Toast.LENGTH_LONG).show();}});}
   @JavascriptInterface public void tick(){runOnUiThread(()->web.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK));}
   @JavascriptInterface public void refresh(){runOnUiThread(()->sync());}
   @JavascriptInterface public void policy(){runOnUiThread(()->startActivity(new Intent(Main.this,Policy.class)));}
   @JavascriptInterface public void download(String json){runOnUiThread(()->{
    payload=json;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"beastly-"+LocalDate.now()+".json"),2);
   });}
  },"Ritmo");
  web.loadUrl("https://appassets.androidplatform.net/index.html");
 }
 protected void onActivityResult(int request,int result,Intent intent){
  super.onActivityResult(request,result,intent);
  Uri uri=result==RESULT_OK&&intent!=null?intent.getData():null;
  if(request==1&&callback!=null){callback.onReceiveValue(uri==null?null:new Uri[]{uri});callback=null;}
  if(request==2){
   if(uri!=null&&payload!=null)try(OutputStream stream=getContentResolver().openOutputStream(uri)){
    stream.write(payload.getBytes("UTF-8"));Toast.makeText(this,"Backup salvo",Toast.LENGTH_SHORT).show();
   }catch(Exception e){Toast.makeText(this,"Falha ao gravar backup",Toast.LENGTH_LONG).show();}
   payload=null;
  }
 }
 public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);sync();resumeUI();}
 protected void onResume(){super.onResume();sync();resumeUI();}
 protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);resumeUI();}
 void resumeUI(){
  if(!ready)return;
  String r=getIntent().getStringExtra("route");getIntent().removeExtra("route");
  web.evaluateJavascript("window.onReturn&&window.onReturn("+JSONObject.quote(r==null?"":r)+")",null);
 }
 <T extends android.health.connect.datatypes.Record>T latest(TimeRangeFilter range,Class<T> cls)throws Exception{
  CompletableFuture<ReadRecordsResponse<T>> f=new CompletableFuture<>();
  hc.readRecords(new ReadRecordsRequestUsingFilters.Builder<>(cls).setTimeRangeFilter(range).setAscending(false).setPageSize(1).build(),getMainExecutor(),receiver(f));
  var l=f.get(10,TimeUnit.SECONDS).getRecords();return l.isEmpty()?null:l.get(0);
 }
 protected void onDestroy(){ready=false;web.destroy();super.onDestroy();}
 static <T> OutcomeReceiver<T,HealthConnectException> receiver(CompletableFuture<T> f){
  return new OutcomeReceiver<T,HealthConnectException>(){
   public void onResult(T v){f.complete(v);}
   public void onError(HealthConnectException e){f.completeExceptionally(e);}
  };
 }
 <T>T total(TimeRangeFilter range,AggregationType<T> metric)throws Exception{
  CompletableFuture<AggregateRecordsResponse<T>> f=new CompletableFuture<>();
  hc.aggregate(new AggregateRecordsRequest.Builder<T>(range).addAggregationType(metric).build(),getMainExecutor(),receiver(f));
  return f.get(10,TimeUnit.SECONDS).get(metric);
 }
 void sync(){
  if(!ready||busy)return;busy=true;
  new Thread(()->{
   JSONObject rows=new JSONObject();int n=0,mask=0;
   try{
    boolean[] ok=new boolean[P.length];for(int j=0;j<P.length;j++)if(checkSelfPermission(P[j])==0){ok[j]=true;n++;mask|=1<<j;}
    LocalDate today=LocalDate.now();ZoneId zone=ZoneId.systemDefault();
    for(int i=0;i<7&&n>0;i++){
     LocalDate d=today.minusDays(i);Instant start=d.atStartOfDay(zone).toInstant(),end=d.plusDays(1).atStartOfDay(zone).toInstant();
     TimeRangeFilter range=new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build();
     JSONObject row=new JSONObject();
     if(ok[0])row.put("s",total(range,StepsRecord.STEPS_COUNT_TOTAL));
     if(ok[2]){
      var kcal=total(range,NutritionRecord.ENERGY_TOTAL);var grams=total(range,NutritionRecord.PROTEIN_TOTAL);
      if(kcal!=null)row.put("k",Math.round(kcal.getInCalories()/1000));
      var carb=total(range,NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL);
      var lip=total(range,NutritionRecord.TOTAL_FAT_TOTAL);
      var fiber=total(range,NutritionRecord.DIETARY_FIBER_TOTAL);
      if(carb!=null)row.put("carb",Math.round(carb.getInGrams()));
      if(lip!=null)row.put("lip",Math.round(lip.getInGrams()));
      if(fiber!=null)row.put("fiber",Math.round(fiber.getInGrams()));
      if(grams!=null)row.put("p",Math.round(grams.getInGrams()));
     }
     if(ok[3]){var w=latest(range,WeightRecord.class);if(w!=null)row.put("w",Math.round(w.getWeight().getInGrams()/10)/100.0);}
     if(ok[4]){var fat=latest(range,BodyFatRecord.class);if(fat!=null)row.put("fat",Math.round(fat.getPercentage().getValue()*10)/10.0);}
     if(ok[5]){var lean=latest(range,LeanBodyMassRecord.class);if(lean!=null)row.put("lean",Math.round(lean.getMass().getInGrams()/100)/10.0);}
     if(ok[6]){var sleep=total(range,SleepSessionRecord.SLEEP_DURATION_TOTAL);if(sleep!=null)row.put("sleep",Math.round(sleep/60000.0));}
     if(ok[7])try{var water=latest(range,BodyWaterMassRecord.class);if(water!=null)row.put("bodyWater",Math.round(water.getBodyWaterMass().getInGrams()/100)/10.0);}catch(Exception ignored){}
     if(ok[8])try{var rate=latest(range,BasalMetabolicRateRecord.class);if(rate!=null)row.put("bmr",Math.round(rate.getBasalMetabolicRate().getInWatts()*86400/4184));}catch(Exception ignored){}
     if(ok[1]){
      CompletableFuture<ReadRecordsResponse<ExerciseSessionRecord>> f=new CompletableFuture<>();
      hc.readRecords(new ReadRecordsRequestUsingFilters.Builder<>(ExerciseSessionRecord.class).setTimeRangeFilter(range).build(),getMainExecutor(),receiver(f));
      org.json.JSONArray sessions=new org.json.JSONArray();long bike=0,om=0,fm=0;int other=0,force=0;Set<String> seen=new HashSet<>();
      for(ExerciseSessionRecord r:f.get(10,TimeUnit.SECONDS).getRecords()){
       if(r.getStartTime().isBefore(start)||!r.getStartTime().isBefore(end)||!seen.add(r.getStartTime()+"/"+r.getExerciseType()))continue;
       long duration=Math.round(Duration.between(r.getStartTime(),r.getEndTime()).toMillis()/1000.0);
       String kind=switch(r.getExerciseType()){
        case EXERCISE_SESSION_TYPE_SOCCER->"soccer";
        case EXERCISE_SESSION_TYPE_BASKETBALL->"basket";
        case EXERCISE_SESSION_TYPE_WALKING->"walk";
        case EXERCISE_SESSION_TYPE_RUNNING->"run";
        case EXERCISE_SESSION_TYPE_RUNNING_TREADMILL->"tread";
        case EXERCISE_SESSION_TYPE_ELLIPTICAL->"elliptical";
        case EXERCISE_SESSION_TYPE_STAIR_CLIMBING,EXERCISE_SESSION_TYPE_STAIR_CLIMBING_MACHINE->"stairs";
        case EXERCISE_SESSION_TYPE_SWIMMING_OPEN_WATER,EXERCISE_SESSION_TYPE_SWIMMING_POOL->"swim";
        case EXERCISE_SESSION_TYPE_ROWING,EXERCISE_SESSION_TYPE_ROWING_MACHINE->"row";
        case EXERCISE_SESSION_TYPE_HIKING->"hike";
        case EXERCISE_SESSION_TYPE_BIKING,EXERCISE_SESSION_TYPE_BIKING_STATIONARY->"bike";
        case EXERCISE_SESSION_TYPE_STRENGTH_TRAINING,EXERCISE_SESSION_TYPE_WEIGHTLIFTING->"force";
        case EXERCISE_SESSION_TYPE_OTHER_WORKOUT->"other";
        default->"misc";
       };
       boolean namedStrength=false;
       if(("other".equals(kind)||"misc".equals(kind))&&r.getTitle()!=null){
        String title=java.text.Normalizer.normalize(r.getTitle().toString(),java.text.Normalizer.Form.NFD)
         .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ").trim();
        namedStrength=title.matches("aparelhos (de )?musculacao|musculacao|treino de (forca|musculacao)|weight machines|strength training|weight training");
       }
       sessions.put(new org.json.JSONArray().put(r.getStartTime().atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT))).put(kind).put(duration).put(r.getStartTime().atZone(zone).toLocalTime().toSecondOfDay()).put(namedStrength));
       switch(r.getExerciseType()){
        case EXERCISE_SESSION_TYPE_BIKING:case EXERCISE_SESSION_TYPE_BIKING_STATIONARY:bike+=Duration.between(r.getStartTime(),r.getEndTime()).getSeconds();break;
        case EXERCISE_SESSION_TYPE_STRENGTH_TRAINING:case EXERCISE_SESSION_TYPE_WEIGHTLIFTING:force++;fm+=duration;break;
        case EXERCISE_SESSION_TYPE_OTHER_WORKOUT:other++;om+=duration;break;
       }
      }
      if(sessions.length()>0)row.put("sessions",sessions);
      if(om>0)row.put("om",Math.round(om/60.0));if(fm>0)row.put("fm",Math.round(fm/60.0));
      if(bike>0)row.put("m",Math.round(bike/60.0));if(other>0)row.put("other",other);if(force>0)row.put("force",force);
     }
     if(row.length()>0)rows.put(d.toString(),row);
    }
   }catch(Exception e){n=-1;}
   String script="receiveHealth("+rows+","+n+","+mask+")";
   runOnUiThread(()->{busy=false;if(ready)web.evaluateJavascript(script,null);});
  }).start();
 }
}
