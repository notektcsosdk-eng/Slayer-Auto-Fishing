package com.athit.remotecontroller;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.media.projection.MediaProjectionManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.*;
import org.json.JSONObject;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String API = "https://remote-controller-relay-api-production.up.railway.app";
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private TextToSpeech tts;
    private TextView serviceStatus, pairingStatus;
    private EditText pairingCode;
    private boolean ttsReady;
    private static final int SCREEN_CAPTURE_REQUEST=7201;
    private TextView screenStatus, controlStatus;
    private final LocalMiraBrain miraBrain = new LocalMiraBrain();
    private LinearLayout chatMessages;
    private EditText chatInput;
    private ScrollView chatScroll;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(16,20,35));
        getWindow().setNavigationBarColor(Color.rgb(16,20,35));
        tts = new TextToSpeech(this, status -> {
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) tts.setLanguage(new Locale("th","TH"));
        });
        buildScreen();
    }
    @Override protected void onResume() { super.onResume(); refreshServiceStatus(); }

    private GradientDrawable panel(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(radius); return d;
    }
    private TextView label(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); return t;
    }
    private Button action(String s) { Button b = new Button(this); b.setText(s); b.setAllCaps(false); return b; }

    private void buildScreen() {
        final int ink=Color.rgb(239,242,255), muted=Color.rgb(165,174,201), panelColor=Color.rgb(31,38,61);
        LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setPadding(20,18,20,24);
        root.setBackgroundColor(Color.rgb(16,20,35));
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this); body.setOrientation(1); scroll.addView(body);

        LinearLayout top=new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView brand=label("MIRA",26,ink,true); top.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        top.addView(label("AI COMPANION  •  BETA",10,muted,true)); body.addView(top);
        body.addView(label("ผู้ช่วยส่วนตัวของคุณ",14,muted,false));

        LinearLayout hero=new LinearLayout(this); hero.setOrientation(1); hero.setGravity(Gravity.CENTER);
        hero.setPadding(12,18,12,18); hero.setBackground(panel(panelColor,28));
        hero.addView(new AiAvatarView(this),new LinearLayout.LayoutParams(230,230));
        TextView name=label("มีร่า",24,ink,true); name.setGravity(Gravity.CENTER); hero.addView(name);
        TextView tagline=label("อยู่ตรงนี้ พร้อมช่วยคุณเสมอ",14,muted,false); tagline.setGravity(Gravity.CENTER); hero.addView(tagline);
        Button hello=action("ฟังเสียงทักทาย");
        hello.setOnClickListener(v->{ if(ttsReady) tts.speak("สวัสดีค่ะ ฉันชื่อมีร่า ยินดีที่ได้ช่วยคุณนะคะ",TextToSpeech.QUEUE_FLUSH,null,"mira-hello"); else Toast.makeText(this,"กำลังเตรียมระบบเสียง",Toast.LENGTH_SHORT).show(); });
        LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,-2); hp.topMargin=12; hero.addView(hello,hp);
        LinearLayout.LayoutParams heroLp=new LinearLayout.LayoutParams(-1,-2); heroLp.topMargin=16; body.addView(hero,heroLp);

        Button showMira=action("ให้มีร่าลอยบนหน้าจอ");
        showMira.setOnClickListener(v->enableMiraOverlay());
        LinearLayout.LayoutParams overlayLp=new LinearLayout.LayoutParams(-1,-2); overlayLp.topMargin=12; body.addView(showMira,overlayLp);
        Button hideMira=action("ซ่อนตัวละครมีร่า");
        hideMira.setOnClickListener(v->stopService(new Intent(this,MiraOverlayService.class)));
        body.addView(hideMira);

        TextView chatTitle=label("คุยกับมีร่า • ออฟไลน์ทดลอง",18,ink,true);
        LinearLayout.LayoutParams chatTitleLp=new LinearLayout.LayoutParams(-1,-2); chatTitleLp.topMargin=22; body.addView(chatTitle,chatTitleLp);
        TextView chatDisclaimer=label("รุ่นนี้ใช้ชุดตอบสนองพื้นฐานในเครื่อง ยังไม่ใช่โมเดลภาษา AI เต็มรูปแบบ",12,muted,false); body.addView(chatDisclaimer);
        chatScroll=new ScrollView(this); chatScroll.setFillViewport(false);
        chatMessages=new LinearLayout(this); chatMessages.setOrientation(1); chatMessages.setPadding(12,10,12,10);
        chatMessages.setBackground(panel(panelColor,18));
        chatScroll.addView(chatMessages);
        LinearLayout.LayoutParams chatBoxLp=new LinearLayout.LayoutParams(-1,220); chatBoxLp.topMargin=8; body.addView(chatScroll,chatBoxLp);
        addChatLine("มีร่า","สวัสดีค่ะ ฉันพร้อมคุยแบบออฟไลน์รุ่นทดลองแล้ว");
        LinearLayout chatEntry=new LinearLayout(this); chatEntry.setGravity(Gravity.CENTER_VERTICAL);
        chatInput=new EditText(this); chatInput.setSingleLine(true); chatInput.setHint("พิมพ์คุยกับมีร่า...");
        chatInput.setTextColor(ink); chatInput.setHintTextColor(muted); chatInput.setPadding(12,6,12,6);
        chatInput.setBackground(panel(Color.rgb(43,51,77),14));
        chatEntry.addView(chatInput,new LinearLayout.LayoutParams(0,-2,1));
        Button sendChat=action("ส่ง"); sendChat.setOnClickListener(v->sendLocalChat());
        chatEntry.addView(sendChat); LinearLayout.LayoutParams chatEntryLp=new LinearLayout.LayoutParams(-1,-2); chatEntryLp.topMargin=6; body.addView(chatEntry,chatEntryLp);

        TextView ai=label("● ระบบ AI ยังไม่ได้เชื่อมต่อ",14,Color.rgb(255,204,120),true);
        LinearLayout.LayoutParams aip=new LinearLayout.LayoutParams(-1,-2); aip.topMargin=16; body.addView(ai,aip);
        TextView note=label("ตัวละครและเสียงทักทายเป็นส่วนแรกของแอป ส่วนสมอง AI การมองเห็นหน้าจอ และระบบช่วยเล่นเกมกำลังพัฒนาต่อ โดยจะไม่แสดงว่าทำงานสำเร็จจนกว่าจะทดสอบได้จริง",13,muted,false);
        body.addView(note);

        TextView section=label("เชื่อมต่อกับมือถือ",18,ink,true);
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2); sp.topMargin=22; sp.bottomMargin=8; body.addView(section,sp);
        Button accessibility=action("ตั้งค่าการควบคุมหน้าจอ");
        accessibility.setOnClickListener(v->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))); body.addView(accessibility);
        serviceStatus=label("",13,muted,false); body.addView(serviceStatus);
        Button share=action("อนุญาตให้มีร่ามองเห็นหน้าจอ");
        share.setOnClickListener(v->requestScreenShare()); body.addView(share);
        Button stopShare=action("หยุดแชร์หน้าจอ");
        stopShare.setOnClickListener(v->stopScreenShare()); body.addView(stopShare);
        screenStatus=label("",13,muted,false); body.addView(screenStatus);
        Button enableControl=action("เปิดโหมดช่วยเล่น");
        enableControl.setOnClickListener(v->setControlSession(true)); body.addView(enableControl);
        Button disableControl=action("หยุดให้มีร่าควบคุม");
        disableControl.setOnClickListener(v->setControlSession(false)); body.addView(disableControl);
        controlStatus=label("",13,muted,false); body.addView(controlStatus);

        TextView pinLabel=label("รหัสจับคู่ Relay",14,ink,true);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(-1,-2); pp.topMargin=14; body.addView(pinLabel,pp);
        pairingCode=new EditText(this); pairingCode.setSingleLine(true); pairingCode.setInputType(2);
        pairingCode.setHint("กรอกรหัส PIN 6 หลัก"); pairingCode.setTextColor(ink); pairingCode.setHintTextColor(muted);
        pairingCode.setPadding(14,8,14,8); pairingCode.setBackground(panel(Color.rgb(43,51,77),14)); body.addView(pairingCode);
        Button pair=action("จับคู่กับ Relay Server"); pair.setOnClickListener(v->pairDevice()); body.addView(pair);
        pairingStatus=label("ยังไม่ได้จับคู่",13,muted,false); body.addView(pairingStatus);
        TextView footer=label("การควบคุมเกมและแชร์ภาพหน้าจอจะเปิดได้เมื่อผู้ใช้อนุญาต session บนมือถือเท่านั้น",12,muted,false);
        LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,-2); fp.topMargin=18; body.addView(footer,fp);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,-1)); setContentView(root);
    }

    private void addChatLine(String who,String message) {
        TextView line=label(who+": "+message,14,Color.rgb(239,242,255),false);
        line.setPadding(4,6,4,6); chatMessages.addView(line);
        if(chatScroll!=null) chatScroll.post(()->chatScroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void sendLocalChat() {
        if(chatInput==null)return;
        String question=chatInput.getText().toString().trim();
        if(question.isEmpty())return;
        chatInput.setText("");
        addChatLine("คุณ",question);
        String answer=miraBrain.reply(question);
        addChatLine("มีร่า",answer);
        if(ttsReady) tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"mira-reply");
    }

    private void enableMiraOverlay() {
        if (android.os.Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            Intent permission = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:" + getPackageName()));
            startActivity(permission);
            Toast.makeText(this,"อนุญาตให้ MIRA แสดงทับแอปอื่น แล้วกลับมากดปุ่มอีกครั้ง",Toast.LENGTH_LONG).show();
            return;
        }
        Intent service = new Intent(this, MiraOverlayService.class);
        startService(service);
        Toast.makeText(this,"กำลังแสดงตัวละคร MIRA",Toast.LENGTH_SHORT).show();
    }

    private void refreshServiceStatus() {
        if(serviceStatus!=null) serviceStatus.setText(RemoteAccessibilityService.isAvailable()?"● Accessibility เปิดใช้งานแล้ว":"○ ยังไม่ได้เปิด Accessibility");
        if(screenStatus!=null) screenStatus.setText(ScreenCaptureService.isActive()?"● กำลังแชร์หน้าจอ":"○ ยังไม่ได้แชร์หน้าจอ");
        if(controlStatus!=null) controlStatus.setText(getSharedPreferences("remote",MODE_PRIVATE).getBoolean("controlEnabled",false)?"● เปิดโหมดช่วยเล่นอยู่":"○ ปิดการควบคุมระยะไกล");
    }
    private void setControlSession(boolean enabled) {
        if(enabled) {
            String token=getSharedPreferences("remote",MODE_PRIVATE).getString("deviceToken",null);
            if(token==null){Toast.makeText(this,"กรุณาจับคู่มือถือก่อน",Toast.LENGTH_LONG).show();return;}
            if(!RemoteAccessibilityService.isAvailable()){Toast.makeText(this,"กรุณาเปิด Accessibility ก่อน",Toast.LENGTH_LONG).show();return;}
            if(!ScreenCaptureService.isActive()){Toast.makeText(this,"กรุณาอนุญาตแชร์หน้าจอก่อน",Toast.LENGTH_LONG).show();return;}
        }
        getSharedPreferences("remote",MODE_PRIVATE).edit().putBoolean("controlEnabled",enabled).apply();
        refreshServiceStatus();
        Toast.makeText(this,enabled?"เปิดโหมดช่วยเล่นแล้ว":"หยุดการควบคุมแล้ว",Toast.LENGTH_SHORT).show();
    }

    private void requestScreenShare() {
        String deviceId=getSharedPreferences("remote",MODE_PRIVATE).getString("deviceId",null);
        String token=getSharedPreferences("remote",MODE_PRIVATE).getString("deviceToken",null);
        if(deviceId==null||token==null){Toast.makeText(this,"กรุณาจับคู่มือถือก่อน",Toast.LENGTH_LONG).show();return;}
        MediaProjectionManager manager=(MediaProjectionManager)getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        startActivityForResult(manager.createScreenCaptureIntent(),SCREEN_CAPTURE_REQUEST);
    }
    private void stopScreenShare() {
        Intent stop=new Intent(this,ScreenCaptureService.class); stop.setAction(ScreenCaptureService.ACTION_STOP);
        startService(stop); refreshServiceStatus();
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==SCREEN_CAPTURE_REQUEST) {
            if(resultCode!=RESULT_OK||data==null){Toast.makeText(this,"คุณยังไม่ได้อนุญาตแชร์หน้าจอ",Toast.LENGTH_SHORT).show();return;}
            Intent start=new Intent(this,ScreenCaptureService.class);
            start.setAction(ScreenCaptureService.ACTION_START);
            start.putExtra("resultCode",resultCode);
            start.putExtra("permissionData",data);
            start.putExtra("deviceId",getSharedPreferences("remote",MODE_PRIVATE).getString("deviceId",null));
            start.putExtra("deviceToken",getSharedPreferences("remote",MODE_PRIVATE).getString("deviceToken",null));
            if(android.os.Build.VERSION.SDK_INT>=26) startForegroundService(start); else startService(start);
            screenStatus.setText("กำลังเริ่มแชร์หน้าจอ...");
        }
    }
    private void pairDevice() {
        String code=pairingCode.getText().toString().trim();
        if(code.length()!=6){pairingStatus.setText("กรุณากรอกรหัส 6 หลัก");return;}
        pairingStatus.setText("กำลังจับคู่...");
        network.execute(()->{
            HttpURLConnection c=null;
            try {
                c=(HttpURLConnection)new URL(API+"/api/device/pair-with-pin").openConnection();
                c.setRequestMethod("POST"); c.setConnectTimeout(10000); c.setReadTimeout(10000);
                c.setDoOutput(true); c.setRequestProperty("Content-Type","application/json");
                byte[] data=new JSONObject().put("pin",code).toString().getBytes(StandardCharsets.UTF_8);
                try(OutputStream os=c.getOutputStream()){os.write(data);}
                int status=c.getResponseCode();
                java.io.InputStream in=status<400?c.getInputStream():c.getErrorStream();
                JSONObject result=new JSONObject(new String(in.readAllBytes(),StandardCharsets.UTF_8));
                if(status>=200&&status<300){
                    getSharedPreferences("remote",MODE_PRIVATE).edit().putString("deviceId",result.getString("deviceId")).putString("deviceToken",result.getString("deviceToken")).apply();
                    runOnUiThread(()->pairingStatus.setText("จับคู่แล้ว • "+result.optString("deviceId")));
                } else runOnUiThread(()->pairingStatus.setText("จับคู่ไม่สำเร็จ กรุณาตรวจสอบรหัส"));
            } catch(Exception e){runOnUiThread(()->pairingStatus.setText("เชื่อมต่อไม่ได้: "+e.getClass().getSimpleName()));}
            finally{if(c!=null)c.disconnect();}
        });
    }
    @Override protected void onDestroy(){if(tts!=null){tts.stop();tts.shutdown();}network.shutdownNow();super.onDestroy();}
}