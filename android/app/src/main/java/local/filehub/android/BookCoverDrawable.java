package local.filehub.android;

import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;

/** Typographic placeholder for unavailable artwork; it never invents a cover or an author. */
final class BookCoverDrawable extends Drawable {
    private final String title;
    private final boolean collection;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final int[] COLORS={0xff31576a,0xff6b4a4d,0xff476155,0xff665879,0xff7a6047,0xff3c6273};
    BookCoverDrawable(String title,boolean collection){this.title=title;this.collection=collection;}
    // Layout's API-23 constant is the same value as the SDK-29 LineBreaker constant in newer annotations.
    @android.annotation.SuppressLint("WrongConstant")
    @Override public void draw(Canvas canvas){
        Rect b=getBounds();float w=b.width(),h=b.height();if(w<=0||h<=0)return;
        int color=COLORS[Math.floorMod(title.hashCode(),COLORS.length)];
        canvas.save();canvas.translate(b.left,b.top);
        paint.setShader(new LinearGradient(0,0,w,h,new int[]{color,shade(color,.72f)},null,Shader.TileMode.CLAMP));canvas.drawRect(0,0,w,h,paint);paint.setShader(null);
        paint.setColor(0x18ffffff);canvas.drawCircle(w*1.1f,h*.2f,w*.8f,paint);canvas.drawCircle(-w*.3f,h*.9f,w*.8f,paint);
        paint.setColor(0x30ffffff);canvas.drawRect(w*.11f,h*.12f,w*.38f,h*.13f,paint);
        TextPaint text=new TextPaint(Paint.ANTI_ALIAS_FLAG);text.setColor(0xfff5efe4);text.setTypeface(Typeface.create(Typeface.SERIF,Typeface.BOLD));text.setTextSize(w*.135f);
        StaticLayout layout=StaticLayout.Builder.obtain(title,0,title.length(),text,Math.max(1,(int)(w*.72f))).setAlignment(Layout.Alignment.ALIGN_NORMAL).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).setMaxLines(5).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build();
        canvas.translate(w*.13f,h*.27f);layout.draw(canvas);canvas.translate(-w*.13f,-h*.27f);
        text.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));text.setTextSize(w*.058f);text.setColor(0xccf5efe4);
        canvas.drawText(collection?"COLLECTION":"FILNIO",w*.13f,h*.88f,text);
        paint.setColor(0x30000000);canvas.drawRect(0,0,Math.max(2,w*.04f),h,paint);paint.setColor(0x28ffffff);canvas.drawRect(w*.04f,0,w*.05f,h,paint);canvas.restore();
    }
    private static int shade(int color,float factor){return Color.rgb((int)(Color.red(color)*factor),(int)(Color.green(color)*factor),(int)(Color.blue(color)*factor));}
    @Override public void setAlpha(int alpha){}
    @Override public void setColorFilter(ColorFilter filter){}
    @Override public int getOpacity(){return PixelFormat.OPAQUE;}
}
