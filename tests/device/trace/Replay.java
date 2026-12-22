// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package lab.qymit.trace;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.PointF;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputMethodManager;
import java.util.HashMap;
import org.json.JSONObject;

public final class Replay extends Instrumentation {
    private final HashMap<Character,PointF> keys = new HashMap<>();
    private Bundle args;
    private Editor editor;
    private UiAutomation robot;
    private final Rect ime = new Rect();
    private int ms, pre, post, gap;
    private boolean reset;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        args = b == null ? new Bundle() : b;
        start();
    }

    private int millis(String key, int fallback) {
        int value = Integer.parseInt(args.getString(key, "" + fallback));
        if (value < 0 || value > 60000) throw new IllegalArgumentException(key);
        return value;
    }

    private void row(String param, String letters) {
        String[] xyz = args.getString(param, "").split(",");
        if (xyz.length != (letters.length() == 1 ? 2 : 3))
            throw new IllegalArgumentException(param + " needs x,y" + (letters.length()==1 ? "" : ",dx"));
        float x = Float.parseFloat(xyz[0]), y = Float.parseFloat(xyz[1]);
        float dx = xyz.length == 3 ? Float.parseFloat(xyz[2]) : 0;
        for (int i=0; i<letters.length(); i++)
            keys.put(letters.charAt(i), new PointF(x + i*dx, y));
    }

    private String[] setup() {
        String mode = args.getString("mode", "26");
        if (!mode.equals("9") && !mode.equals("26")) throw new IllegalArgumentException("mode 9 or 26");
        boolean nine = mode.equals("9");
        row("r1", nine ? "123" : "qwertyuiop");
        row("r2", nine ? "456" : "asdfghjkl");
        row("r3", nine ? "789" : "zxcvbnm");
        row("space", "_");
        if (args.containsKey("del")) row("del", "-");
        ms = millis("ms", 80);
        pre = millis("pre", 100);
        post = millis("post", 220);
        gap = millis("gap", 90);
        reset = args.getString("reset", "0").equals("1");
        String[] words = args.getString("words", nine ? "64426,94664486,943943" : "nihao,zhongguo,xiexie").split(",", -1);
        for (String word : words) {
            if (word.isEmpty()) throw new IllegalArgumentException("empty word");
            for (char c : word.toCharArray()) if (!keys.containsKey(c))
                throw new IllegalArgumentException("missing coordinate for " + c);
        }
        return words;
    }

    // Limit taps to the region of the currently visible docked keyboard.
    private boolean focused() {
        runOnMainSync(() -> {
            ime.setEmpty();
            if (!editor.field.hasFocus() || !editor.field.hasWindowFocus()) return;
            WindowInsets insets = editor.field.getRootWindowInsets();
            if (insets == null || !insets.isVisible(WindowInsets.Type.ime())) return;
            Rect screen = editor.getWindowManager().getCurrentWindowMetrics().getBounds();
            int height = insets.getInsets(WindowInsets.Type.ime()).bottom;
            int nav = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
            ime.set(screen.left, screen.bottom - height, screen.right, screen.bottom - nav);
        });
        return !ime.isEmpty();
    }

    private void event(int action, long down, PointF pos) {
        MotionEvent ev = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, pos.x, pos.y, 0);
        ev.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            if (!robot.injectInputEvent(ev, true)) throw new IllegalStateException("touch rejected");
        } finally {
            ev.recycle();
        }
    }

    private void tap(char key) {
        tap(key,0);
    }
    private void tap(char key,float offset) {
        PointF p = keys.get(key);
        if(offset!=0) p=new PointF(p.x+offset,p.y);
        if (!focused() || !ime.contains((int)p.x, (int)p.y))
            throw new IllegalStateException("IME hidden or tap outside IME " + ime + " key=" + key + " " + p);
        long start = SystemClock.uptimeMillis();
        event(MotionEvent.ACTION_DOWN, start, p);
        SystemClock.sleep(10);
        event(MotionEvent.ACTION_UP, start, p);
        SystemClock.sleep(Math.max(0L, ms - (SystemClock.uptimeMillis() - start)));
    }

    private void replay(int index, String word) {
        long start = SystemClock.uptimeMillis();
        // Replay two consecutive slips at a fixed fraction of each layout's pitch.
        int slips=millis("slips",0);
        if(index<=slips && word.length()>=2) {
            int at=(index*7)%(word.length()-1);
            for(int pos=0;pos<word.length();pos++) {
                char key=word.charAt(pos);
                float dx=0;
                if(pos==at || pos==at+1) {
                    String row="23456789".indexOf(key)>=0 ? "369" : "plm";
                    float pitch=Float.parseFloat(args.getString("r1").split(",")[2]);
                    dx=(row.indexOf(key)>=0?-1:1)*pitch*.58f;
                }
                tap(key,dx);
            }
        } else for (char key : word.toCharArray()) tap(key);
        SystemClock.sleep(pre);
        long choose = SystemClock.uptimeMillis();
        tap('_');
        SystemClock.sleep(post);
        String[] result = new String[1];
        boolean[] composing = new boolean[1];
        runOnMainSync(() -> {
            Editable text = editor.field.getText();
            result[0] = text.toString();
            composing[0] = BaseInputConnection.getComposingSpanStart(text) >= 0;
            BaseInputConnection.removeComposingSpans(text);
            text.clear();
            editor.field.setSelection(0);
            if (reset || composing[0])
                editor.getSystemService(InputMethodManager.class).restartInput(editor.field);
        });
        Bundle b = new Bundle();
        b.putString("row", index + "\t" + word + "\t" + JSONObject.quote(result[0]) + "\t" +
            (composing[0] ? "composing" : "ok") + "\t" + (choose - start));
        sendStatus(1, b);
        SystemClock.sleep(gap);
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            String[] words = setup();
            robot = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            editor = (Editor)startActivitySync(new Intent(getTargetContext(), Editor.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            for (int i=0; i<100 && !focused(); i++) SystemClock.sleep(80);
            SystemClock.sleep(millis("warm", 1000));
            if (!focused()) throw new IllegalStateException("need a focused editor and a visible keyboard");
            for (int i=0; i<words.length; i++) replay(i+1, words[i]);
            result.putInt("count", words.length);
            status = Activity.RESULT_OK;
        } catch (Exception e) {
            result.putString("error", e.toString());
        } finally {
            finish(status, result);
        }
    }
}
