package br.ritmo.app;
import android.app.*;
import android.content.*;
import android.net.Uri;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.json.*;

public final class Alerts extends BroadcastReceiver {
 public static class Widget extends android.appwidget.AppWidgetProvider {
  public void onUpdate(Context c,android.appwidget.AppWidgetManager a,int[] ids){
   try{
    JSONObject cfg=new JSONObject(prefs(c).getString("config","{}"));
    show(c,cfg);
   }catch(Exception ignored){}
  }
  static void show(Context c,JSONObject cfg){
   var manager=android.appwidget.AppWidgetManager.getInstance(c);
   int[] ids=manager.getAppWidgetIds(new ComponentName(c,Widget.class));
   if(ids.length==0)return;
   int layout=c.getResources().getIdentifier("summary","layout",c.getPackageName());
   var views=new android.widget.RemoteViews(c.getPackageName(),layout);
   views.setTextViewText(android.R.id.text1,"Beastly · 7 dias até "+cfg.optString("stamp","hoje")+"\n"+cfg.optString("widget","Abrir resumo"));
   Intent open=new Intent(c,Main.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("route","review");
   views.setOnClickPendingIntent(android.R.id.text1,PendingIntent.getActivity(c,10,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
   manager.updateAppWidget(ids,views);
  }
 }
 static final String CHANNEL="ritmo-local";
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("ritmo-local",0);}
 static NotificationManager nm(Context c){return c.getSystemService(NotificationManager.class);}
 static boolean exact(Context c){return c.getSystemService(AlarmManager.class).canScheduleExactAlarms();}
 static boolean enabled(Context c){
  var n=nm(c);var ch=n.getNotificationChannel(CHANNEL);
  return n.areNotificationsEnabled()&&(ch==null||ch.getImportance()!=NotificationManager.IMPORTANCE_NONE);
 }
 static PendingIntent action(Context c,String verb,String key){
  return PendingIntent.getBroadcast(c,0,new Intent(c,Alerts.class).setAction(verb)
   .setData(Uri.parse("ritmo://local/"+Uri.encode(key))).putExtra("key",key),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
 }
 static String key(JSONObject r,LocalDate d,String t){return r.optString("id")+"|"+d+"|"+t;}
 static boolean applies(JSONObject r,LocalDate d){
  if(d.toString().compareTo(r.optString("from"))<0||(!r.optString("to").isEmpty()&&d.toString().compareTo(r.optString("to"))>0))return false;
  int dow=d.getDayOfWeek().getValue()%7;
  return switch(r.optString("freq")){
   case "weekly" -> r.optString("days").contains(""+dow);
   case "interval" -> ChronoUnit.DAYS.between(LocalDate.parse(r.optString("from")),d)%Math.max(1,r.optInt("every"))==0;
   case "month" -> d.getDayOfMonth()==d.lengthOfMonth();
   default -> true;
  };
 }
 static long when(LocalDate d,String t){return d.atTime(LocalTime.parse(t)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();}
 static synchronized boolean update(Context c,String json){
  try{
   var p=prefs(c);var cfg=new JSONObject(json);
   if(json.equals(p.getString("config",""))&&p.getLong("next",0)>System.currentTimeMillis()&&p.getBoolean("precise",false)==exact(c))return true;
   if(!p.edit().putBoolean("precise",exact(c)).putString("config",json).commit())return false;
   for(var n:nm(c).getActiveNotifications()){
    String tag=n.getTag();if(tag==null)continue;
    if(!valid(cfg,tag)||cfg.optJSONObject("done").has(tag))nm(c).cancel(tag,1);
   }
   plan(c,false);try{Widget.show(c,cfg);}catch(Exception ignored){}return true;
  }catch(Exception e){return false;}
 }
 static boolean valid(JSONObject cfg,String k)throws Exception{
  String[] f=k.split("[|]");if(f.length!=3)return false;
  JSONArray a=cfg.getJSONArray("rules");
  for(int i=0;i<a.length();i++){
   JSONObject r=a.getJSONObject(i);
   if(r.getString("id").equals(f[0])&&applies(r,LocalDate.parse(f[1]))&&Arrays.asList(r.getString("times").split(",")).contains(f[2]))return true;
  }return false;
 }
 static void notifyUser(Context c,JSONObject r,String k,boolean low){
  var manager=nm(c);
  manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Rotina e lembretes",NotificationManager.IMPORTANCE_HIGH));
  boolean med=r.optBoolean("med");
  Intent open=new Intent(c,Main.class).setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("route",med?"med":r.optString("id"));
  var builder=new Notification.Builder(c,CHANNEL).setSmallIcon(android.R.drawable.ic_popup_reminder)
    .setContentTitle(med?"Beastly · Lembrete pessoal":"Beastly")
    .setContentText(r.optString("label")+(low?" · Estoque baixo":""))
    .setVisibility(Notification.VISIBILITY_SECRET).setAutoCancel(true)
    .setContentIntent(PendingIntent.getActivity(c,k.hashCode(),open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE));
  if(med)for(String[] pair:new String[][]{{"yes","Tomei"},{"later","Adiar 10 min"},{"no","Não tomei"}}){
   builder.addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,pair[1],action(c,pair[0],k)).setAuthenticationRequired(true).build());
  }
  manager.notify(k,1,builder.build());
 }
 static synchronized void plan(Context c,boolean fire){
  try{
   var p=prefs(c);var cfg=new JSONObject(p.getString("config","{}"));
   var am=c.getSystemService(AlarmManager.class);var alarm=action(c,"tick","alarm");
   var a=cfg.optJSONArray("rules");if(a==null)return;
   var done=cfg.getJSONObject("done");var queue=new JSONObject(p.getString("queue","{}"));
   long now=System.currentTimeMillis(),next=Long.MAX_VALUE,previous=p.getLong("next",0);
   LocalDate today=LocalDate.now();
   var edit=p.edit();
   for(int i=0;i<a.length();i++){
    var r=a.getJSONObject(i);boolean med=r.optBoolean("med");
    LocalDate start=today.minusDays(1);
    if(!r.optString("from").isEmpty()&&LocalDate.parse(r.getString("from")).isAfter(today))start=LocalDate.parse(r.getString("from"));
    for(int j=0;j<=369;j++){
     LocalDate d=start.plusDays(j);
     if(!applies(r,d))continue;
     boolean future=false;
     for(String time:r.getString("times").split(",")){
      String id=key(r,d,time);
      if(done.has(id)||queue.has(id))continue;
      long ts=when(d,time),later=p.getLong("later"+id,0);
      if(later>0)ts=later;
      else if(p.getBoolean("sent"+id,false))continue;
      if(ts>now){next=Math.min(next,ts);future=true;continue;}
      if(previous<=0||ts<previous||ts<now-3600000L)continue;
      if(!fire){next=Math.min(next,now+1000);continue;}
      if(enabled(c))notifyUser(c,r,id,r.optBoolean("low"));
      edit.putBoolean("sent"+id,true).remove("later"+id);
     }
     if(future)break;
    }
   }
   if(next==Long.MAX_VALUE){am.cancel(alarm);edit.putLong("next",0).apply();return;}
   edit.putLong("next",next<=now+1000&&previous>0?Math.min(previous,next):next).apply();
   if(exact(c)){
    try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm);return;}catch(SecurityException ignored){}
   }
   am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm);
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 @Override public void onReceive(Context c,Intent intent){
  synchronized(Alerts.class){
   try{
    var p=prefs(c);String verb=intent.getAction(),id=intent.getStringExtra("key");
    if(id!=null&&!"tick".equals(verb)){
     nm(c).cancel(id,1);
     var cfg=new JSONObject(p.getString("config","{}"));
     var q=new JSONObject(p.getString("queue","{}"));
     if(!valid(cfg,id)||q.has(id)||cfg.getJSONObject("done").has(id))return;
     if("later".equals(verb))p.edit().putLong("later"+id,System.currentTimeMillis()+600000).apply();
     else if("yes".equals(verb)||"no".equals(verb)){
      q.put(id,new JSONObject().put("state",verb).put("at",System.currentTimeMillis()));
      p.edit().putString("queue",q.toString()).apply();
     }
    }
    plan(c,true);
   }catch(Exception ignored){}
  }
 }
}
