package app.splayer.mobile;

import android.graphics.*;
import android.graphics.drawable.Drawable;

// Scalable fallback sleeves. No lookup or artwork upload is necessary.
final class Artwork extends Drawable {
    static final int[][] colors={
        {0xff36447a,0xfff39a93,0xffffe1a3,0xff142d47},
        {0xffe96456,0xffffb781,0xffffedbd,0xff792331},
        {0xff294867,0xff80d6c8,0xffffe5b0,0xff112d39},
        {0xff31254d,0xffae8fd3,0xfffcdfc2,0xff302041},
        {0xffe8875f,0xffebbe85,0xfffff2cc,0xff293944},
        {0xff162b57,0xfff08178,0xfffee6a5,0xff122148},
        {0xff334356,0xffcde3bb,0xfffff5dc,0xff153332},
        {0xff4a3157,0xfffb96b1,0xffffdfca,0xff341c37},
        {0xff142850,0xff93b9eb,0xfffdf2db,0xff101a38},
        {0xff7b5478,0xfff6b79c,0xffffefd3,0xff512943},
        {0xff183d50,0xffa4e2c1,0xffffeac3,0xff183849}
    };
    final int seed;
    final int[] pal;
    final boolean hero;
    final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    Artwork(String text){this(text,false);}
    Artwork(String text,boolean welcome){
        int h = text.hashCode();
        seed=(h ^ (h >>> 16)) & 0x7fffffff;
        pal=colors[welcome?1:seed%colors.length];hero=welcome;
    }
    static int blend(int a,int b,float t){
        return Color.rgb(Math.round(Color.red(a)*(1-t)+Color.red(b)*t),
            Math.round(Color.green(a)*(1-t)+Color.green(b)*t),Math.round(Color.blue(a)*(1-t)+Color.blue(b)*t));
    }
    public int getIntrinsicWidth(){return hero?320:240;}
    public int getIntrinsicHeight(){return 240;}
    void fill(int color){p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(color);}
    public void draw(Canvas c){
        Rect b=getBounds();
        c.save();c.translate(b.left,b.top);c.scale(b.width()/(hero?320f:240f),b.height()/240f);
        if(hero){
            fill(0x13000000);c.drawOval(42,207,282,222,p);
            c.save();c.translate(198,116);
            fill(0xff16141b);c.drawCircle(0,0,90,p);
            p.setShader(new SweepGradient(0,0,new int[]{0xff15151b,0xff494953,0xff16151a,0xff0b0b12,
                0xff41414b,0xff101018,0xff15151b},null));
            c.drawCircle(0,0,88,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.7f);p.setColor(0x30dddddd);
            for(int i=36;i<88;i+=3)c.drawCircle(0,0,i,p);
            fill(0xfff85f57);c.drawCircle(0,0,33,p);
            fill(0xffffdbbe);c.drawCircle(0,0,7,p);c.restore();
            c.translate(30,37);c.rotate(-8,82,82);c.scale(.711f,.711f);
        }
        Path clip=new Path();clip.addRoundRect(new RectF(0,0,240,240),hero?14:0,hero?14:0,Path.Direction.CW);
        c.clipPath(clip);
        fill(Color.WHITE);p.setShader(new LinearGradient(0,0,0,205,pal[0],pal[1],Shader.TileMode.CLAMP));
        c.drawRect(0,0,240,240,p);
        float x=hero?143:70+seed%105,y=hero?103:72+seed%38;
        fill(pal[2]);c.drawCircle(x,y,hero?45:30+seed%18,p);
        for(int layer=0;layer<5;layer++){
            fill(blend(pal[1],pal[3],.23f+layer*.19f));
            Path wave=new Path();wave.moveTo(-4,246);
            for(int i=-4;i<246;i+=2){
                float arg=i*.024f+layer*2.3f+(seed%6)*1.54f;
                float height=119+layer*23+(float)Math.sin(arg)*14+(float)Math.sin(i*.052+layer)*6;
                wave.lineTo(i,height);
            }
            wave.lineTo(246,246);wave.close();c.drawPath(wave,p);
        }
        fill(0xdefef3db);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStyle(Paint.Style.STROKE);
        for(int i=0;i<3;i++){
            float bx=x>110?48:173,by=68;
            bx+=i*16;by-=i==1?18:i*4;
            Path birds=new Path();birds.moveTo(bx-7,by-3);birds.quadTo(bx-1,by-3,bx,by+2);
            birds.quadTo(bx+2,by-2,bx+7,by-1);c.drawPath(birds,p);
        }
        c.restore();
    }
    public void setAlpha(int alpha){p.setAlpha(alpha);}
    public void setColorFilter(ColorFilter filter){p.setColorFilter(filter);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
