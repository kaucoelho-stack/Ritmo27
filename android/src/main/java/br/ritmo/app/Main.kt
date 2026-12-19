package br.ritmo.app

import android.app.Activity
import android.os.Bundle
import android.net.Uri
import android.content.Intent
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.*
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import androidx.webkit.WebViewAssetLoader
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.*
import kotlin.math.roundToInt

class Privacy: Activity() {
 override fun onCreate(state: Bundle?) {
  super.onCreate(state)
  setContentView(TextView(this).apply {
   setPadding(44,90,44,44); textSize=18f
   text="Ritmo 27 • Privacidade\n\nO app lê passos, exercícios e nutrição dos últimos 7 dias ao abrir, conforme sua autorização. Os dados ficam no aparelho. Não há envio para servidores. Backups manuais incluem fotos e histórico sem senha. Revogue o acesso na Conexão Saúde. Limpar dados apaga o histórico local."
  })
 }
}
class Main: ComponentActivity() {
 private lateinit var web: WebView
 private val steps=HealthPermission.getReadPermission(StepsRecord::class)
 private val sessions=HealthPermission.getReadPermission(ExerciseSessionRecord::class)
 private val food=HealthPermission.getReadPermission(NutritionRecord::class)
 private val permissions=setOf(steps,sessions,food)
 private val ask=registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { sync() }
 private var callback: ValueCallback<Array<Uri>>?=null
 private val pick=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
  callback?.onReceiveValue(uri?.let { arrayOf(it) }); callback=null
 }
 private var output:String?=null
 private val export=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
  val payload=output; output=null
  if(uri!=null && payload!=null) runCatching {
   requireNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(payload) }
   notice("Backup salvo")
  }.onFailure { notice("Falha ao salvar backup") }
 }
 private fun notice(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
 private var ready=false
 private var busy=false
 override fun onCreate(state:Bundle?) {
  super.onCreate(state)
  val assetsLoader=WebViewAssetLoader.Builder().addPathHandler("/assets/",WebViewAssetLoader.AssetsPathHandler(this)).build()
  web=WebView(this)
  setContentView(web)
  web.settings.apply { javaScriptEnabled=true; domStorageEnabled=true; allowContentAccess=false; allowFileAccess=false; blockNetworkLoads=true }
  web.webViewClient=object:WebViewClient(){
   override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest)=true
   override fun shouldInterceptRequest(view:WebView,request:WebResourceRequest)=assetsLoader.shouldInterceptRequest(request.url)
   override fun onPageFinished(view:WebView,url:String){
    ready=true; sync()
   }
  }
  web.webChromeClient=object:WebChromeClient(){
   override fun onShowFileChooser(view:WebView,cb:ValueCallback<Array<Uri>>,params:WebChromeClient.FileChooserParams):Boolean {
    callback?.onReceiveValue(null);callback=cb
    pick.launch(if(params.acceptTypes.any{it.startsWith("image")}) arrayOf("image/*") else arrayOf("*/*"))
    return true
   }
  }
  web.addJavascriptInterface(object {
   @JavascriptInterface fun authorize(){runOnUiThread { ask.launch(permissions) }}
   @JavascriptInterface fun refresh(){runOnUiThread { sync() }}
   @JavascriptInterface fun policy(){runOnUiThread { startActivity(Intent(this@Main,Privacy::class.java)) }}
   @JavascriptInterface fun download(json:String){runOnUiThread { output=json; export.launch("ritmo-"+LocalDate.now()+".json") }}
  },"Ritmo")
  web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
 }
 override fun onResume(){super.onResume();if(ready)sync()}
 override fun onDestroy(){ready=false;web.destroy();super.onDestroy()}
 private fun sync(){
  if(busy||!ready)return
  busy=true
  lifecycleScope.launch {
   try{
    val client=HealthConnectClient.getOrCreate(this@Main)
    val granted=client.permissionController.getGrantedPermissions().intersect(permissions)
    val rows=JSONObject()
    val zone=ZoneId.systemDefault()
    val today=LocalDate.now(zone)
    if(granted.isNotEmpty())for(i in 0..6){
     val d=today.minusDays(i.toLong())
     val start=d.atStartOfDay(zone).toInstant()
     val end=d.plusDays(1).atStartOfDay(zone).toInstant()
     val range=TimeRangeFilter.between(start,end)
     val row=JSONObject()
     if(steps in granted){
      val metric=StepsRecord.COUNT_TOTAL
      client.aggregate(AggregateRequest(setOf(metric),range))[metric]?.let{row.put("s",it)}
     }
     if(food in granted){
      val result=client.aggregate(AggregateRequest(setOf(NutritionRecord.ENERGY_TOTAL,NutritionRecord.PROTEIN_TOTAL),range))
      result[NutritionRecord.ENERGY_TOTAL]?.let{row.put("k",it.inKilocalories.roundToInt())}
      result[NutritionRecord.PROTEIN_TOTAL]?.let{row.put("p",it.inGrams.roundToInt())}
     }
     if(sessions in granted){
      val list=client.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class,timeRangeFilter=range)).records
      var bike=0L;var other=0;var strength=0
      for(rec in list.filter{it.startTime>=start&&it.startTime<end}.distinctBy{it.startTime to it.exerciseType}){
       val seconds=Duration.between(rec.startTime,rec.endTime).seconds
       when(rec.exerciseType){
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING,ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY->bike+=seconds
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING->strength++
        ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT->other++
       }
      }
      if(bike>0)row.put("m",(bike/60.0).roundToInt())
      if(other>0)row.put("other",other)
      if(strength>0)row.put("force",strength)
     }
     if(row.length()>0)rows.put(d.toString(),row)
    }
    web.evaluateJavascript("receiveHealth("+rows+","+granted.size+")",null)
   }catch(e:Exception){if(ready)web.evaluateJavascript("receiveHealth({},-1)",null)}
   finally{busy=false}
  }
 }
}
