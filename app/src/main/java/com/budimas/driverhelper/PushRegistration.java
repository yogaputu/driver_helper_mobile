package com.budimas.driverhelper;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import com.google.firebase.messaging.FirebaseMessaging;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class PushRegistration {
    public static final int PERMISSION_REQUEST = 7311;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final String APP = "driver";
    private static final String BASE = BuildConfig.API_BASE_URL;
    private static long lastSync;
    private static boolean syncing;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("budimas_push",Context.MODE_PRIVATE);
    }
    private static String bearer(Context c) {
        try { return new AppSession(c).token(); } catch(Exception ignored) { return ""; }
    }
    private static String hash(String value) {
        try {
            StringBuilder out=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))) out.append(String.format("%02x",b));
            return out.toString();
        } catch(Exception ignored) { return ""; }
    }
    private static String installation(Context c) {
        SharedPreferences p=prefs(c);String id=p.getString("installation","");
        if(id.isEmpty()){id=UUID.randomUUID().toString();p.edit().putString("installation",id).commit();}
        return id;
    }
    public static void foreground(Activity a) {
        if(bearer(a).isEmpty()) { if(prefs(a).contains("owner")) logout(a); return; }
        if(!prefs(a).getBoolean("prompted",false)) {
            prefs(a).edit().putBoolean("prompted",true).apply();
            settings(a);
        } else refresh(a);
        if(a.getIntent().getBooleanExtra("budimas_notification",false)){
            a.getIntent().removeExtra("budimas_notification");inbox(a);
        }
    }
    public static void settings(Activity a) {
        boolean allowed=prefs(a).getBoolean("allowed",false);
        new AlertDialog.Builder(a).setTitle("Notifikasi Budimas")
            .setMessage("Aktivitas sales mengikuti penugasan akun Anda. Rincian hanya dibuka setelah login.")
            .setPositiveButton(allowed?"Nonaktifkan":"Aktifkan",(d,w)->{
                if(allowed) logout(a);
                else {
                    prefs(a).edit().putBoolean("allowed",true).putBoolean("prompted",true).apply();
                    if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                        a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},PERMISSION_REQUEST);
                    else refresh(a);
                }
            }).setNeutralButton("Lihat notifikasi",(d,w)->inbox(a)).setNegativeButton("Tutup",null).show();
    }
    public static synchronized void refresh(Context input) {
        Context c=input.getApplicationContext();
        if(!prefs(c).getBoolean("allowed",false) || bearer(c).isEmpty())return;
        if(!NotificationManagerCompat.from(c).areNotificationsEnabled())return;
        String owner=hash(bearer(c));
        if(syncing || owner.equals(prefs(c).getString("owner","")) && System.currentTimeMillis()-lastSync<900000)return;
        syncing=true;
        try {
            channel(c);
            FirebaseMessaging.getInstance().setAutoInitEnabled(true);
            FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task->{
                if(!task.isSuccessful()){synchronized(PushRegistration.class){syncing=false;}return;}
                String token=task.getResult();
                IO.execute(()->{
                    try {
                        String auth=bearer(c);
                        if(auth.isEmpty() || !owner.equals(hash(auth)) || !prefs(c).getBoolean("allowed",false))return;
                        JSONObject payload=new JSONObject().put("app",APP).put("installation_id",installation(c)).put("token",token);
                        JSONObject result=request("POST","push-notifications/devices",auth,payload);
                        if(owner.equals(hash(bearer(c))) && prefs(c).getBoolean("allowed",false)){
                            prefs(c).edit().putString("owner",owner).putString("revision",String.valueOf(result.getInt("revision"))).apply();
                            lastSync=System.currentTimeMillis();
                        }
                    } catch(Exception ignored) {
                        // Never log bearer tokens, FCM tokens, or response bodies.
                    } finally {synchronized(PushRegistration.class){syncing=false;}}
                });
            });
        } catch(Exception ignored){syncing=false;}
    }
    public static void newToken(Context c) {
        lastSync=0;refresh(c);
    }
    public static void logout(Context input) {
        Context c=input.getApplicationContext();String auth=bearer(c),id=installation(c);
        prefs(c).edit().putBoolean("allowed",false).remove("owner").remove("revision").apply();
        lastSync=0;
        if(Build.VERSION.SDK_INT>=23) for(android.service.notification.StatusBarNotification n:c.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if(n.getTag()!=null && n.getTag().startsWith("budimas-activity-")) NotificationManagerCompat.from(c).cancel(n.getTag(),n.getId());
        }
        try{FirebaseMessaging.getInstance().setAutoInitEnabled(false);FirebaseMessaging.getInstance().deleteToken();}catch(Exception ignored){}
        IO.execute(()->{try{if(!auth.isEmpty())request("DELETE","push-notifications/devices/"+APP+"/"+id,auth,null);}catch(Exception ignored){}});
    }
    public static void received(Context c,java.util.Map<String,String> data) {
        SharedPreferences p=prefs(c);
        if(!PushBindingPolicy.allowed(p.getBoolean("allowed",false),hash(bearer(c)),p.getString("owner",""),
                p.getString("revision",""),data.get("binding_revision"),installation(c),data.get("installation_id")))return;
        if(!NotificationManagerCompat.from(c).areNotificationsEnabled())return;
        String id=data.get("notification_id");if(id==null || !id.matches("[0-9]+"))return;
        channel(c);
        Intent open=new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("budimas_notification",true);
        PendingIntent action=PendingIntent.getActivity(c,id.hashCode(),open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notice=new NotificationCompat.Builder(c,"budimas_activity")
            .setSmallIcon(R.drawable.ic_push_notification).setContentTitle("Budimas · Aktivitas sales")
            .setContentText("Ada aktivitas sales baru. Buka aplikasi untuk melihat rincian.")
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(action)
            .setPriority(NotificationCompat.PRIORITY_HIGH);
        try{NotificationManagerCompat.from(c).notify("budimas-activity-"+id,0,notice.build());}catch(SecurityException ignored){}
    }
    private static void channel(Context c) {
        if(Build.VERSION.SDK_INT>=26) {
            NotificationChannel channel=new NotificationChannel("budimas_activity","Aktivitas sales",NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Aktivitas sales sesuai penugasan akun");
            c.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
    public static void inbox(Activity a) {
        String auth=bearer(a);if(auth.isEmpty())return;
        IO.execute(()->{
            String message;
            try {
                JSONArray items=request("GET","supervisor-notifications/poll?limit=20&unread_only=1",auth,null).optJSONArray("items");
                StringBuilder lines=new StringBuilder();
                if(items!=null)for(int i=0;i<items.length();i++){
                    JSONObject item=items.getJSONObject(i);lines.append(item.optString("title")).append("\n").append(item.optString("message")).append("\n\n");
                }
                message=lines.length()>0?lines.toString().trim():"Belum ada notifikasi baru untuk akun ini.";
            } catch(Exception ignored){message="Notifikasi belum dapat dimuat. Periksa koneksi lalu coba kembali.";}
            String display=message;
            UI.post(()->{
                if(a.isFinishing() || !auth.equals(bearer(a)))return;
                new AlertDialog.Builder(a).setTitle("Notifikasi").setMessage(display).setPositiveButton("Tutup",null).show();
            });
        });
    }
    private static JSONObject request(String method,String path,String auth,JSONObject body)throws Exception {
        HttpURLConnection connection=(HttpURLConnection)new URL(BASE+path).openConnection();
        connection.setRequestMethod(method);connection.setConnectTimeout(10000);connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Authorization","Bearer "+auth);connection.setRequestProperty("Accept","application/json");
        try {
            if(body!=null){connection.setDoOutput(true);connection.setRequestProperty("Content-Type","application/json");try(java.io.OutputStream out=connection.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
            int status=connection.getResponseCode();if(status!=200)throw new java.io.IOException("Push request unavailable");
            try(java.io.InputStream in=connection.getInputStream();java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
                byte[] buffer=new byte[2048];int n,total=0;while((n=in.read(buffer))!=-1){total+=n;if(total>131072)throw new java.io.IOException("Response too large");out.write(buffer,0,n);}
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally {connection.disconnect();}
    }
}
