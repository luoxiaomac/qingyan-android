// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Scalable mist and ridgelines for the typing field. No bitmap assets. */
final class Landscape extends Drawable {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip=new Path(),hill=new Path();
    private final int radius;
    private LinearGradient sky;
    private final boolean dark;
    Landscape(int radius,boolean dark) { this.radius=radius; this.dark=dark; }
    @Override protected void onBoundsChange(Rect r) {
        clip.reset();
        clip.addRoundRect(new RectF(r),radius,radius,Path.Direction.CW);
        sky=new LinearGradient(0,0,r.width(),r.height(),dark?0xff183530:0xffe3f4ec,dark?0xff245048:0xffc1e7de,Shader.TileMode.CLAMP);
    }
    @Override public void draw(Canvas c) {
        int save=c.save();
        c.clipPath(clip);
        paint.setShader(sky);
        c.drawRect(getBounds(),paint);
        paint.setShader(null);
        c.translate(getBounds().left,getBounds().top);
        c.scale(getBounds().width()/360f,getBounds().height()/126f);
        paint.setColor(dark?0x4582dec6:0xaffffbea);
        c.drawCircle(294,49,19,paint);
        hill.reset();
        hill.moveTo(62,126);
        hill.cubicTo(172,122,198,61,244,78);
        hill.cubicTo(298,98,316,43,365,52);
        ridge(c,dark?0xff205e55:0xffb3dfd4);
        hill.moveTo(-4,106);
        hill.cubicTo(90,88,120,143,241,94);
        hill.cubicTo(275,78,325,103,365,69);
        ridge(c,dark?0xff1e504b:0xff99cfc1);
        hill.moveTo(55,128);
        hill.cubicTo(135,84,235,147,366,86);
        ridge(c,dark?0xff16413e:0xff73bcac);
        hill.moveTo(190,132);
        hill.cubicTo(277,109,324,130,366,101);
        ridge(c,dark?0xff103936:0xff56a794);
        c.restoreToCount(save);
    }
    private void ridge(Canvas c,int color) {
        hill.lineTo(366,130);
        hill.lineTo(-5,130);
        hill.close();
        paint.setColor(color);
        c.drawPath(hill,paint);
        hill.reset();
    }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
