// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

// Symbols use one 24-unit coordinate system across fonts and screen densities.
final class KeyArt {
    static final int ERASE=1, RETURN=2, SHIFT=3, CAPS=4, TOOLS=5, SMILE=6, MIC=7,
            CLIP=8, EDIT=9, HIDE=10, EXPAND=11, COLLAPSE=12, CLOSE=13,
            KEYS=14, SLIDERS=15, TRANSLATE=16, PRIVACY=17, BOOK=18, PALETTE=19, SWAP=20, BACK=21, SEARCH=22;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path erase=new Path(),shift=new Path();
    KeyArt() {
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        erase.moveTo(2.4f,12); erase.lineTo(8.2f,5); erase.lineTo(19.6f,5);
        erase.quadTo(21.6f,5,21.6f,7); erase.lineTo(21.6f,17);
        erase.quadTo(21.6f,19,19.6f,19); erase.lineTo(8.2f,19); erase.close();
        shift.moveTo(12,3.5f); shift.lineTo(21.2f,12.8f); shift.lineTo(16.6f,12.8f);
        shift.lineTo(16.6f,20.5f); shift.lineTo(7.4f,20.5f); shift.lineTo(7.4f,12.8f);
        shift.lineTo(2.8f,12.8f); shift.close();
    }
    void icon(Canvas c,int kind,float x,float y,float size,int color) {
        int save=c.save();
        c.translate(x-size*.5f,y-size*.5f);
        c.scale(size/24,size/24);
        pen.setColor(color);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeWidth(1.8f);
        switch(kind) {
            case SEARCH:
                c.drawCircle(10,10,6.5f,pen);
                c.drawLine(15,15,21,21,pen);
                break;
            case ERASE:
                c.drawPath(erase,pen);
                c.drawLine(11.4f,9.2f,16.8f,14.8f,pen); c.drawLine(11.4f,14.8f,16.8f,9.2f,pen);
                break;
            case RETURN:
                pen.setStrokeWidth(2.05f);
                c.drawLine(19.5f,6,19.5f,14,pen); c.drawLine(19.5f,14,4.8f,14,pen);
                c.drawLine(4.8f,14,9.4f,9.4f,pen); c.drawLine(4.8f,14,9.4f,18.6f,pen);
                break;
            case CAPS:
            case SHIFT:
                if(kind==CAPS) pen.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(shift,pen);
                break;
            case TOOLS:
                for(int i=3;i<=13;i+=10) for(int j=3;j<=13;j+=10)
                    c.drawRoundRect(i+.5f,j+.5f,i+7.5f,j+7.5f,2.2f,2.2f,pen);
                break;
            case SMILE:
                c.drawCircle(12,12,9.2f,pen);
                c.drawArc(7.2f,7.2f,16.8f,16.8f,30,120,false,pen);
                pen.setStrokeWidth(2.4f);
                c.drawPoint(9,10,pen); c.drawPoint(15,10,pen);
                break;
            case CLIP:
                c.drawRoundRect(4.5f,4.5f,19.5f,21.5f,2.8f,2.8f,pen);
                c.drawRoundRect(9,2.5f,15,6.2f,1.2f,1.2f,pen);
                c.drawLine(8.2f,11.2f,15.8f,11.2f,pen); c.drawLine(8.2f,15.8f,13.2f,15.8f,pen);
                break;
            case EDIT:
                c.drawLine(4.5f,5.5f,19.5f,5.5f,pen); c.drawLine(12,5.5f,12,18.5f,pen);
                c.drawLine(9,18.5f,15,18.5f,pen);
                break;
            case HIDE:
            case EXPAND:
                pen.setStrokeWidth(1.9f);
                c.drawLine(5.5f,9.2f,12,15.6f,pen); c.drawLine(12,15.6f,18.5f,9.2f,pen);
                break;
            case COLLAPSE:
                pen.setStrokeWidth(1.9f);
                c.drawLine(5.5f,15.2f,12,8.8f,pen); c.drawLine(12,8.8f,18.5f,15.2f,pen);
                break;
            case CLOSE:
                pen.setStrokeWidth(1.9f);
                c.drawLine(6.5f,6.5f,17.5f,17.5f,pen); c.drawLine(17.5f,6.5f,6.5f,17.5f,pen);
                break;
            case KEYS:
                c.drawRoundRect(2,5,22,19,3,3,pen);
                c.drawLine(8,16,16,16,pen);
                for(int i=6;i<=18;i+=4) { c.drawPoint(i,9,pen); c.drawPoint(i,12,pen); }
                break;
            case SLIDERS:
                for(int i=0;i<3;i++) {
                    float cy=5+7*i,cx=i==1?15:9;
                    c.drawLine(3,cy,cx-2,cy,pen); c.drawLine(cx+2,cy,21,cy,pen);
                    c.drawCircle(cx,cy,2,pen);
                }
                break;
            case TRANSLATE:
                c.drawLine(2,6,14,6,pen); c.drawLine(8,3,8,6,pen);
                c.drawArc(-9,-5,13,18,0,65,false,pen);
                c.drawLine(5,9,11,15,pen);
                c.drawLine(12,21,17,9,pen); c.drawLine(17,9,22,21,pen);
                c.drawLine(14,17,20,17,pen);
                break;
            case PRIVACY:
                c.drawRoundRect(4,10,20,21,3,3,pen);
                c.drawArc(7,3,17,16,180,180,false,pen);
                c.drawLine(12,14,12,17,pen);
                break;
            case BOOK:
                c.drawRoundRect(4,3,20,21,2.5f,2.5f,pen);
                c.drawLine(4,16,20,16,pen);c.drawLine(9,8,15,8,pen);
                break;
            case PALETTE:
                c.drawCircle(9,9,6,pen);c.drawCircle(15,15,6,pen);
                break;
            case SWAP:
                c.drawLine(3,8,20,8,pen);c.drawLine(16,4,20,8,pen);
                c.drawLine(4,16,21,16,pen);c.drawLine(4,16,8,20,pen);
                break;
            case BACK:
                c.drawLine(15,5,8,12,pen);c.drawLine(8,12,15,19,pen);
                break;
            case MIC:
                c.drawRoundRect(9,2.5f,15,13.8f,3,3,pen);
                c.drawArc(5.2f,5.2f,18.8f,18.8f,0,180,false,pen); c.drawLine(12,18.8f,12,21.8f,pen);
                break;
        }
        c.restoreToCount(save);
    }
}
