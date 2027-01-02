package com.athit.remotecontroller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** A lightweight, locally rendered companion character; no remote image is required. */
public final class AiAvatarView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    public AiAvatarView(Context context) { super(context); setLayerType(View.LAYER_TYPE_SOFTWARE, null); }

    private void fill(Canvas c, int color) { p.setColor(color); p.setStyle(Paint.Style.FILL); p.setShader(null); }
    private void oval(Canvas c, float l,float t,float r,float b,int color) { fill(c,color); c.drawOval(l,t,r,b,p); }
    private void round(Canvas c,float l,float t,float r,float b,float radius,int color) { fill(c,color); c.drawRoundRect(l,t,r,b,radius,radius,p); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float s=Math.min(getWidth(),getHeight())/230f;
        canvas.save(); canvas.translate((getWidth()-230*s)/2f,(getHeight()-230*s)/2f); canvas.scale(s,s);

        p.setShader(new LinearGradient(12,8,218,222,Color.rgb(67,87,151),Color.rgb(35,43,80),Shader.TileMode.CLAMP));
        canvas.drawCircle(115,115,108,p); p.setShader(null);
        fill(canvas,Color.argb(35,190,210,255)); canvas.drawCircle(115,105,88,p);
        oval(canvas,20,45,54,80,Color.rgb(124,154,222));
        oval(canvas,176,24,210,58,Color.rgb(124,154,222));

        // shoulders and outfit
        p.setShader(new LinearGradient(55,165,175,232,Color.rgb(150,171,239),Color.rgb(78,91,159),Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(48,166,182,245),58,58,p); p.setShader(null);
        round(canvas,91,169,139,220,20,Color.rgb(239,241,255));
        oval(canvas,102,170,128,200,Color.rgb(245,190,184));

        // hair behind face
        oval(canvas,54,27,176,177,Color.rgb(42,34,61));
        // face
        p.setShader(new LinearGradient(76,55,157,163,Color.rgb(255,230,218),Color.rgb(239,183,174),Shader.TileMode.CLAMP));
        canvas.drawOval(69,49,161,166,p); p.setShader(null);
        // ears
        oval(canvas,61,98,78,124,Color.rgb(245,190,180));
        oval(canvas,152,98,169,124,Color.rgb(245,190,180));
        // hair cap and bangs
        fill(canvas,Color.rgb(48,38,68));
        canvas.drawOval(62,24,169,112,p);
        PathHelper.drawBang(canvas,p);
        // eyes
        oval(canvas,88,105,101,122,Color.rgb(57,48,68));
        oval(canvas,130,105,143,122,Color.rgb(57,48,68));
        oval(canvas,91,107,95,112,Color.WHITE);
        oval(canvas,133,107,137,112,Color.WHITE);
        // blush and smile
        oval(canvas,78,128,96,136,Color.argb(95,230,112,130));
        oval(canvas,137,128,155,136,Color.argb(95,230,112,130));
        p.setColor(Color.rgb(174,91,111)); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.3f);
        canvas.drawArc(105,127,126,145,15,150,false,p); p.setStyle(Paint.Style.FILL);
        // hair shine
        p.setColor(Color.rgb(130,111,164)); p.setStrokeWidth(3); p.setStyle(Paint.Style.STROKE);
        canvas.drawArc(75,34,148,90,195,85,false,p); p.setStyle(Paint.Style.FILL);
        // small star accessory
        fill(canvas,Color.rgb(255,220,150));
        canvas.drawCircle(155,73,5,p); canvas.drawCircle(165,83,2.5f,p);
        canvas.restore();
    }

    private static final class PathHelper {
        static void drawBang(Canvas c, Paint p) {
            p.setColor(Color.rgb(48,38,68)); p.setStyle(Paint.Style.FILL);
            android.graphics.Path path=new android.graphics.Path();
            path.moveTo(68,79); path.quadTo(82,42,111,49); path.quadTo(139,35,163,73);
            path.quadTo(145,68,136,91); path.quadTo(128,78,119,99);
            path.quadTo(111,84,101,103); path.quadTo(94,87,83,104);
            path.quadTo(79,89,68,95); path.close(); c.drawPath(path,p);
        }
    }
}