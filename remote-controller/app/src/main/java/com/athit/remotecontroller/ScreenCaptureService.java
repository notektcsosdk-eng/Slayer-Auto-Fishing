package com.athit.remotecontroller;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ScreenCaptureService extends Service {
    public static final String ACTION_START="com.athit.remotecontroller.SCREEN_START";
    public static final String ACTION_STOP="com.athit.remotecontroller.SCREEN_STOP";
    private static final String API="https://remote-controller-relay-api-production.up.railway.app";
    private static final String CHANNEL="mira_screen_share";
    private static volatile boolean active=false;
    private static volatile Bitmap latestFrame;
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private HandlerThread captureThread;
    private Handler captureHandler;
    private final ExecutorService uploader=Executors.newSingleThreadExecutor();
    private long lastUpload=0;
    private int screenWidth=0, screenHeight=0;
    private String deviceId, token;

    public static boolean isActive(){return active;}
    public static boolean hasLatestFrame(){ Bitmap b=latestFrame; return b!=null&&!b.isRecycled();}
    /** Returns a caller-owned copy of the latest locally captured frame. */
    public static Bitmap getLatestFrame(){ Bitmap b=latestFrame; return b==null?null:b.copy(Bitmap.Config.ARGB_8888,false); }

    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null)return START_NOT_STICKY;
        if(ACTION_STOP.equals(intent.getAction())){stopCapture();stopSelf();return START_NOT_STICKY;}
        if(!ACTION_START.equals(intent.getAction()))return START_NOT_STICKY;
        deviceId=intent.getStringExtra("deviceId");
        token=intent.getStringExtra("deviceToken");
        int resultCode=intent.getIntExtra("resultCode",0);
        Intent grant=intent.getParcelableExtra("permissionData");
        if(deviceId==null||token==null||grant==null){stopSelf();return START_NOT_STICKY;}
        createChannel();
        Notification n=buildNotification();
        if(Build.VERSION.SDK_INT>=29)startForeground(41,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(41,n);
        try{
            MediaProjectionManager manager=(MediaProjectionManager)getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection=manager.getMediaProjection(resultCode,grant);
            if(projection==null)throw new IllegalStateException("MediaProjection unavailable");
            projection.registerCallback(new MediaProjection.Callback(){
                @Override public void onStop(){stopCapture();stopSelf();}
            },null);
            DisplayMetrics metrics=new DisplayMetrics();
            WindowManager wm=(WindowManager)getSystemService(WINDOW_SERVICE);
            if(Build.VERSION.SDK_INT>=30){android.view.Display d=wm.getDefaultDisplay();d.getRealMetrics(metrics);}
            else wm.getDefaultDisplay().getRealMetrics(metrics);
            int width=metrics.widthPixels,height=metrics.heightPixels,density=metrics.densityDpi;
            screenWidth=width; screenHeight=height;
            reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,3);
            captureThread=new HandlerThread("MiraScreenCapture");
            captureThread.start();
            captureHandler=new Handler(captureThread.getLooper());
            reader.setOnImageAvailableListener(this::onImage,captureHandler);
            display=projection.createVirtualDisplay("MiraScreenShare",width,height,density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,null);
            active=true;
            sendState(false,null);
        }catch(Exception e){active=false;stopCapture();stopSelf();}
        return START_NOT_STICKY;
    }

    private void onImage(ImageReader source){
        Image image=null;
        try{
            image=source.acquireLatestImage();
            if(image==null||System.currentTimeMillis()-lastUpload<900)return;
            lastUpload=System.currentTimeMillis();
            Image.Plane plane=image.getPlanes()[0];
            int pixelStride=plane.getPixelStride(),rowStride=plane.getRowStride();
            int paddedWidth=rowStride/pixelStride;
            Bitmap full=Bitmap.createBitmap(paddedWidth,image.getHeight(),Bitmap.Config.ARGB_8888);
            ByteBuffer buffer=plane.getBuffer(); full.copyPixelsFromBuffer(buffer);
            Bitmap cropped=Bitmap.createBitmap(full,0,0,image.getWidth(),image.getHeight());
            full.recycle();
            Bitmap old=latestFrame;
            latestFrame=cropped;
            if(old!=null&&!old.isRecycled())old.recycle();
            // Screen frames stay in app memory for future on-device vision. They are never uploaded.
        }catch(Exception ignored){}finally{if(image!=null)image.close();}
    }

    private void sendState(boolean sharing,String screenshot){
        HttpURLConnection c=null;
        try{
            boolean controlEnabled=getSharedPreferences("remote",MODE_PRIVATE).getBoolean("controlEnabled",false);
            JSONObject state=new JSONObject().put("controlEnabled",controlEnabled).put("screenSharing",sharing).put("screenWidth",screenWidth).put("screenHeight",screenHeight);
            JSONObject body=new JSONObject().put("deviceId",deviceId).put("state",state);
            c=(HttpURLConnection)new URL(API+"/api/device/state").openConnection();
            c.setRequestMethod("POST");c.setConnectTimeout(7000);c.setReadTimeout(7000);
            c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            c.setRequestProperty("Authorization","Bearer "+token);
            byte[] data=body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try(OutputStream os=c.getOutputStream()){os.write(data);}
            c.getResponseCode();
        }catch(Exception ignored){}finally{if(c!=null)c.disconnect();}
    }

    private void createChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch=new NotificationChannel(CHANNEL,"Mira screen sharing",NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("แสดงเมื่อมีการแชร์หน้าจอให้ผู้ช่วย AI");
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }
    private Notification buildNotification(){
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        return b.setContentTitle("มีร่ากำลังแชร์หน้าจอ")
            .setContentText("หยุดแชร์ได้จากแอปมีร่า")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true).build();
    }
    private void stopCapture(){
        active=false;
        Bitmap frame=latestFrame; latestFrame=null; if(frame!=null&&!frame.isRecycled())frame.recycle();
        getSharedPreferences("remote",MODE_PRIVATE).edit().putBoolean("controlEnabled",false).apply();
        if(display!=null){display.release();display=null;}
        if(reader!=null){reader.close();reader=null;}
        if(captureThread!=null){captureThread.quitSafely();captureThread=null;captureHandler=null;}
        if(projection!=null){MediaProjection oldProjection=projection;projection=null;oldProjection.stop();}
        if(token!=null)uploader.execute(()->sendState(false,null));
        stopForeground(true);
    }
    @Override public void onDestroy(){stopCapture();uploader.shutdown();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}