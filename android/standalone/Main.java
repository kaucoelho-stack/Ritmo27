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
 static final String[] P={"android.permission.health.READ_STEPS","android.permission.health.READ_EXERCISE","android.permission.health.READ_NUTRITION"};
 WebView web; boolean ready,busy;
 HealthConnectManager hc;
 ValueCallback<Uri[]> callback;
 String payload;
 public static class Policy extends Activity {
  public void onCreate(Bundle state){
   super.onCreate(state); TextView text=new TextView(this);text.setPadding(40,80,40,40);text.setTextSize(18);
   text.setText("Ritmo 27 • Privacidade\n\nO app lê apenas passos, exercícios e nutrição autorizados na Conexão Saúde. Ao abrir, atualiza os últimos 7 dias e mantém seu histórico no aparelho. Nenhum dado é enviado para servidores. Backups incluem fotos e histórico sem senha. Você pode revogar o acesso na Conexão Saúde e apagar os dados nas configurações do app.");setContentView(text);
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
   public void onPageFinished(WebView v,String url){ready=true;sync();}
  });
  web.setWebChromeClient(new WebChromeClient(){
   public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> c,FileChooserParams f){
    if(callback!=null)callback.onReceiveValue(null);callback=c;
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(Arrays.toString(f.getAcceptTypes()).contains("image")?"image/*":"*/*"),1);return true;
   }
  });
  web.addJavascriptInterface(new Object(){
   @JavascriptInterface public void authorize(){runOnUiThread(()->requestPermissions(P,3));}
   @JavascriptInterface public void refresh(){runOnUiThread(()->sync());}
   @JavascriptInterface public void policy(){runOnUiThread(()->startActivity(new Intent(Main.this,Policy.class)));}
   @JavascriptInterface public void download(String json){runOnUiThread(()->{
    payload=json;startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"ritmo-"+LocalDate.now()+".json"),2);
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
 public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);sync();}
 protected void onResume(){super.onResume();sync();}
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
    boolean[] ok=new boolean[3];for(int j=0;j<3;j++)if(checkSelfPermission(P[j])==0){ok[j]=true;n++;mask|=1<<j;}
    LocalDate today=LocalDate.now();ZoneId zone=ZoneId.systemDefault();
    for(int i=0;i<7&&n>0;i++){
     LocalDate d=today.minusDays(i);Instant start=d.atStartOfDay(zone).toInstant(),end=d.plusDays(1).atStartOfDay(zone).toInstant();
     TimeRangeFilter range=new TimeInstantRangeFilter.Builder().setStartTime(start).setEndTime(end).build();
     JSONObject row=new JSONObject();
     if(ok[0])row.put("s",total(range,StepsRecord.STEPS_COUNT_TOTAL));
     if(ok[2]){
      var kcal=total(range,NutritionRecord.ENERGY_TOTAL);var grams=total(range,NutritionRecord.PROTEIN_TOTAL);
      if(kcal!=null)row.put("k",Math.round(kcal.getInCalories()/1000));
      if(grams!=null)row.put("p",Math.round(grams.getInGrams()));
     }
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
       sessions.put(new org.json.JSONArray().put(r.getStartTime().atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT))).put(kind).put(duration).put(r.getStartTime().atZone(zone).toLocalTime().toSecondOfDay()));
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
