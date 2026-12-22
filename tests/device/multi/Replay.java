// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package lab.qymit.multi;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.InputDevice;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.EditorInfo;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.InputMethodManager;
import org.json.JSONObject;
import static android.os.SystemClock.sleep;
import static android.os.SystemClock.uptimeMillis;
import static android.view.MotionEvent.*;

public final class Replay extends Instrumentation {
    private UiAutomation robot;
    private Bundle args;
    private Editor editor;
    private final Rect keyboard = new Rect();
    private final float[][] rows = new float[3][];
    private float[] space, lang, shift, del, layout;
    private long down;
    private int passed, failed;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        args = b == null ? new Bundle() : b;
        start();
    }

    private float[] coords(String name, float... defaults) {
        if (!args.containsKey(name)) return defaults;
        String[] parts = args.getString(name).split(",", -1);
        if (parts.length != defaults.length) throw new IllegalArgumentException(name);
        for (int i=0; i<parts.length; ++i) {
            defaults[i] = Float.parseFloat(parts[i]);
            if (!Float.isFinite(defaults[i])) throw new IllegalArgumentException(name);
        }
        return defaults;
    }

    private void geometry() {
        float[] y = coords("rows",1562,1698,1834);
        rows[0] = coords("r1",66,y[0],105.4f);
        rows[1] = coords("r2",118,y[1],105.4f);
        rows[2] = coords("r3",224,y[2],105.4f);
        space = coords("space",530,1965);
        lang = coords("lang",819,space[1]);
        shift = coords("shift",82,rows[2][1]);
        del = coords("del",998,rows[2][1]);
        layout = coords("layout",70,rows[0][1]-(rows[1][1]-rows[0][1])/2-53);
    }

    private float[] key(char letter) {
        String[] labels = {"qwertyuiop","asdfghjkl","zxcvbnm"};
        for (int i=0; i<3; ++i) {
            int col = labels[i].indexOf(letter);
            if (col >= 0) return new float[]{rows[i][0]+col*rows[i][2], rows[i][1]};
        }
        throw new IllegalArgumentException("unknown key " + letter);
    }

    private boolean ready() {
        runOnMainSync(() -> {
            keyboard.setEmpty();
            if (!editor.hasWindowFocus() || !(editor.getCurrentFocus() instanceof Editor.Field)) return;
            Editor.Field field = (Editor.Field)editor.getCurrentFocus();
            if (!editor.getSystemService(InputMethodManager.class).isActive(field)) return;
            WindowInsets w = field.getRootWindowInsets();
            if (w == null || !w.isVisible(WindowInsets.Type.ime())) return;
            Rect full = editor.getWindowManager().getCurrentWindowMetrics().getBounds();
            if (full.width() != 1080 || full.height() != 2184) return;
            keyboard.set(0, full.bottom-w.getInsets(WindowInsets.Type.ime()).bottom,
                full.right, full.bottom-w.getInsets(WindowInsets.Type.navigationBars()).bottom);
        });
        return !keyboard.isEmpty();
    }

    // The editor must actually acquire a new InputConnection, including on restart.
    private void connect(Editor.Field target, boolean restart) throws Exception {
        int previous = target.connections;
        runOnMainSync(() -> {
            if (restart) editor.getSystemService(InputMethodManager.class).restartInput(target);
            else target.requestFocus();
        });
        long deadline = uptimeMillis()+6000;
        while (target.connections <= previous || !ready()) {
            if (uptimeMillis() >= deadline) throw new IllegalStateException("no input connection for " + target.getId());
            sleep(20);
        }
        robot.waitForIdle(80,2000);
    }

    private float pressure=1f;
    private void inject(int action, int firstId, float[]... pts) {
        if (action == ACTION_DOWN) {
            if (!ready()) throw new IllegalStateException("need 1080x2184, focused field, visible docked IME");
            down = uptimeMillis();
        }
        PointerCoords[] cc = new PointerCoords[pts.length];
        PointerProperties[] pp = new PointerProperties[pts.length];
        int masked = action & ACTION_MASK;
        for (int i=0;i<pts.length;i++) {
            if (!keyboard.contains((int)pts[i][0], (int)pts[i][1]))
                throw new IllegalStateException("out of IME bounds " + keyboard);
            pp[i] = new PointerProperties();
            pp[i].id = firstId + i;
            pp[i].toolType = TOOL_TYPE_FINGER;
            cc[i] = new PointerCoords();
            cc[i].x = pts[i][0];
            cc[i].y = pts[i][1];
            cc[i].size = 0.08f;
            cc[i].pressure = (masked == ACTION_UP || masked == ACTION_CANCEL ||
                (masked == ACTION_POINTER_UP && (action >> ACTION_POINTER_INDEX_SHIFT) == i)) ? 0 : pressure;
        }
        MotionEvent me = MotionEvent.obtain(down, uptimeMillis(), action, pts.length, pp, cc,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            if (!robot.injectInputEvent(me, true)) throw new IllegalStateException("injection failed: " + action);
        } finally { me.recycle(); }
    }

    private void changeLayout() {
        tap(layout);
        sleep(95);
        tap(new float[]{540,rows[1][1]-16});
    }

    private void tap(float[] pt) {
        inject(ACTION_DOWN,0,pt);
        sleep(22);
        inject(ACTION_UP,0,pt);
        sleep(55);
    }

    private void chord(char second, boolean bFirst) {
        chord(key('a'),key(second),bFirst);
    }

    private void chord(float[] ax, float[] bx, boolean bFirst) {
        inject(ACTION_DOWN,0,ax);
        sleep(35);
        inject(ACTION_POINTER_DOWN | (1<<ACTION_POINTER_INDEX_SHIFT),0,ax,bx);
        sleep(50);
        inject(ACTION_POINTER_UP | ((bFirst?1:0)<<ACTION_POINTER_INDEX_SHIFT),0,ax,bx);
        sleep(35);
        if (bFirst) inject(ACTION_UP,0,ax); else inject(ACTION_UP,1,bx);
    }

    private void slowChord(float[] first, float[] second) {
        inject(ACTION_DOWN,0,first);
        inject(ACTION_POINTER_DOWN | (1<<ACTION_POINTER_INDEX_SHIFT),0,first,second);
        inject(ACTION_POINTER_UP,0,first,second);
        sleep(android.view.ViewConfiguration.getLongPressTimeout()+80);
        inject(ACTION_UP,1,second);
    }

    private void check(String step, boolean ok, String detail) {
        if (ok) ++passed; else ++failed;
        Bundle status = new Bundle();
        status.putString("row",(ok ? "PASS " : "FAIL ") + step + "  " + detail);
        sendStatus(1,status);
    }

    private static boolean committed(Editable text, String expected) {
        return expected.contentEquals(text) && BaseInputConnection.getComposingSpanStart(text) < 0;
    }

    private void expect(String step, Editor.Field focus, String a, String b, String password) throws Exception {
        robot.waitForIdle(80,2000);
        runOnMainSync(() -> {
            Editable av = editor.a.getText(), bv = editor.b.getText(), pv = editor.password.getText();
            boolean ok = focus.hasFocus() && committed(av,a) && committed(bv,b) && committed(pv,password);
            String detail = "A=" + JSONObject.quote(av.toString()) + " B=" + JSONObject.quote(bv.toString())
                + " passwordLength=" + pv.length() + " focused=" + focus.hasFocus()
                + " composing=" + BaseInputConnection.getComposingSpanStart(focus.getText());
            if (!ok) detail += " expected A=" + JSONObject.quote(a) + " B=" + JSONObject.quote(b)
                + " passwordLength=" + password.length() + " focus=" + focus.getId();
            check(step,ok,detail);
        });
    }

    private void fill(String s) {
        runOnMainSync(() -> {
            Editable e = editor.a.getText();
            BaseInputConnection.removeComposingSpans(e);
            e.replace(0,e.length(),s);
            editor.a.setSelection(s.length());
        });
        waitForIdleSync();
    }

    private void drift(float step, boolean returnToStart, String expected) throws Exception {
        fill("");
        float[] start = key('a'), end = {start[0]+step*rows[1][2],start[1]};
        inject(ACTION_DOWN,0,start);
        sleep(30);
        inject(ACTION_MOVE,0,end);
        sleep(30);
        inject(ACTION_UP,0,returnToStart ? start : end);
        expect("drift " + step + " key widths" + (returnToStart ? " and back" : ""),
            editor.a,expected,"","");
    }

    private String value() {
        String[] result = new String[1];
        runOnMainSync(() -> result[0] = editor.a.getText().toString());
        return result[0];
    }

    private void holdDelete(int duration, int action, int minimum) {
        String seed = "abcdefghijklmnopqrstuvwxyz0123456789";
        fill(seed);
        StringBuffer events = new StringBuffer();
        TextWatcher watch = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                events.append(uptimeMillis()-down).append("ms=").append(s.length()).append(' ');
            }
        };
        runOnMainSync(() -> editor.a.addTextChangedListener(watch));
        inject(ACTION_DOWN,0,del);
        try {
            sleep(Math.max(0L,duration-(uptimeMillis()-down)));
        } finally {
            inject(action,0,del);
        }
        long elapsed = uptimeMillis()-down;
        // Snapshot immediately, then monitor past both the initial delay and several repeats.
        String after = value();
        int stoppedAt = events.length();
        sleep(850);
        runOnMainSync(() -> editor.a.removeTextChangedListener(watch));
        String later = value();
        int removed = seed.length()-after.length();
        String label = (action == ACTION_CANCEL ? "cancel" : "release") + " delete @" + elapsed + "ms";
        check(label, seed.startsWith(after) && !after.isEmpty() && (minimum==0 ? removed==0 : removed>=minimum),
            "removed=" + removed + " events=" + events);
        check(label+" stays stopped",after.equals(later) && stoppedAt==events.length(),
            "length=" + after.length() + " later=" + later.length());
    }

    private void english() throws Exception {
        pressure=.015f;
        inject(ACTION_DOWN,0,key('a'));
        inject(ACTION_UP,0,key('a'));
        pressure=1f;
        expect("brief light contact",editor.a,"a","","");
        fill("");
        chord('b',true);
        expect("A down B down B up A up",editor.a,"ab","","");
        fill("");
        tap(shift);
        chord('b',false);
        expect("Shift A down B down A up B up",editor.a,"Ab","","");
        fill("");
        slowChord(key('a'),key('b'));
        expect("delayed second thumb stays a letter",editor.a,"ab","","");
        fill("");
        chord('a',true);
        expect("two thumbs on same key",editor.a,"aa","","");
        drift(.60f,false,"a");
        drift(2f,false,"");
        drift(2f,true,"");
        fill("");
        inject(ACTION_DOWN,0,key('a'));
        inject(ACTION_POINTER_DOWN | (1<<ACTION_POINTER_INDEX_SHIFT),0,key('a'),key('b'));
        inject(ACTION_CANCEL,0,key('a'),key('b'));
        expect("cancel both thumbs",editor.a,"","","");
        fill("abc");
        inject(ACTION_DOWN,0,del);
        inject(ACTION_UP,0,key('b'));
        expect("release outside delete without MOVE",editor.a,"abc","","");
        tap(del);
        expect("single delete",editor.a,"ab","","");
        holdDelete(85,ACTION_CANCEL,0);
        holdDelete(480,ACTION_CANCEL,1);
        holdDelete(900,ACTION_UP,2);
        fill("");
    }

    private AccessibilityNodeInfo actionNode(String title) {
        for(AccessibilityWindowInfo window:robot.getWindows()) {
            if(window.getType()!=AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            AccessibilityNodeInfo root=window.getRoot();
            if(root==null) continue;
            for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(title)) {
                if(node.isVisibleToUser() && node.isClickable() && title.equals(node.getContentDescription())) return node;
            }
        }
        return null;
    }

    private void actions() throws Exception {
        AccessibilityServiceInfo service=robot.getServiceInfo();
        service.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        robot.setServiceInfo(service);
        int[] actions={EditorInfo.IME_ACTION_SEND,EditorInfo.IME_ACTION_SEARCH,EditorInfo.IME_ACTION_NONE};
        String[] titles={"发送","搜索","换行"};
        AccessibilityNodeInfo first=null;
        for(int i=0;i<actions.length;i++) {
            int action=actions[i];
            runOnMainSync(()->{
                editor.a.setSingleLine(true);
                editor.a.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|action);
            });
            connect(editor.a,true);
            long deadline=uptimeMillis()+2400;
            AccessibilityNodeInfo found;
            while((found=actionNode(titles[i]))==null && uptimeMillis()<deadline) sleep(100);
            if(i==0) first=found;
            check("same action node "+titles[i], first!=null && first.equals(found),
                    found==null?"not found":"node "+found.hashCode());
        }
    }

    private void nihao() {
        for (char c : "nihao".toCharArray()) tap(key(c));
    }

    private void keypad() throws Exception {
        float[] six={771,1682}, four={282,1682}, two={527,1546}, zero={527,1953};
        float[] erase={975,1546}, reset={975,1682};
        changeLayout();
        fill("");
        inject(ACTION_DOWN,0,six);
        connect(editor.a,true);
        inject(ACTION_UP,0,six);
        tap(four);
        tap(zero);
        expect("9 input restart during the first tap",editor.a,"你","","");
        fill("");
        chord(six,four,true);
        tap(zero);
        expect("9 reverse release",editor.a,"你","","");
        fill("");
        slowChord(six,four);
        tap(zero);
        expect("9 delayed second thumb stays in pinyin",editor.a,"你","","");
        fill("");
        tap(six);
        chord(four,four,false);
        tap(two);
        tap(six);
        tap(zero);
        expect("9 same key twice",editor.a,"你好","","");
        tap(six);
        tap(four);
        inject(ACTION_DOWN,0,erase);
        sleep(Math.max(0L,900-(uptimeMillis()-down)));
        inject(ACTION_UP,0,erase);
        expect("9 hold stops at preedit boundary",editor.a,"你好","","");
        tap(six);
        tap(two);
        tap(erase);
        tap(four);
        tap(zero);
        expect("9 correct a digit",editor.a,"你好你","","");
        tap(six);
        tap(four);
        tap(reset);
        tap(two);
        tap(six);
        // Spelling controls float above the stable IME insets.
        AccessibilityServiceInfo service=robot.getServiceInfo();
        service.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        robot.setServiceInfo(service);
        robot.waitForIdle(100,1000);
        AccessibilityNodeInfo raw=actionNode("输入原始数字 26");
        if(raw==null || !raw.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            throw new IllegalStateException("missing raw digits control");
        expect("9 reset and literal digits",editor.a,"你好你26","","");
        fill("");
        inject(ACTION_DOWN,0,six);
        inject(ACTION_POINTER_DOWN | (1<<ACTION_POINTER_INDEX_SHIFT),0,six,four);
        inject(ACTION_CANCEL,0,six,four);
        tap(zero);
        expect("9 cancel both thumbs",editor.a," ","","");
        fill("");
        tap(six);
        tap(four);
        tap(lang);
        expect("9 language switch commits Chinese not digits",editor.a,"你","","");
        tap(lang);
        fill("");
        changeLayout();
    }

    private void dragDelete(int dx,int dy,int action,boolean back) {
        float[] end={del[0]+dx,del[1]+dy};
        sleep(100);
        inject(ACTION_DOWN,0,del);
        sleep(30);
        inject(ACTION_MOVE,0,end);
        sleep(55);
        inject(action,0,back?del:end);
        sleep(100);
    }

    // Synthetic data only. Opt in on an isolated emulator.
    private void testWordGestures() throws Exception {
        int original=editor.a.getImeOptions();
        runOnMainSync(()->editor.a.setImeOptions(original & ~EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING));
        connect(editor.a,true);
        try {
            fill("你好 hello");
            dragDelete(-80,0,ACTION_UP,false);
            expect("delete Latin word",editor.a,"你好 ","","");
            dragDelete(0,-150,ACTION_UP,false);
            expect("undo by upward swipe",editor.a,"你好 hello","","");
            dragDelete(-80,0,ACTION_CANCEL,false);
            expect("cancel selection",editor.a,"你好 hello","","");
            dragDelete(-80,0,ACTION_UP,true);
            expect("drag back before release",editor.a,"你好 hello","","");
            fill("文字👩‍💻");
            dragDelete(-80,0,ACTION_UP,false);
            expect("do not split emoji",editor.a,"文字","","");
            nihao();
            dragDelete(-110,0,ACTION_UP,false);
            tap(space);
            expect("clear only composition",editor.a,"文字 ","","");
        } finally {
            runOnMainSync(()->editor.a.setImeOptions(original));
            connect(editor.a,true);
        }
    }

    private void chinese() throws Exception {
        fill("");
        tap(key('n'));
        float[] nearI=key('o');
        nearI[0]-=.42f*rows[0][2];
        tap(nearI);
        for(char c:"hao".toCharArray()) tap(key(c));
        tap(space);
        expect("edge touch nohao",editor.a,"你好","","");
        fill("");
        for(char c:"nijhao".toCharArray()) tap(key(c));
        tap(space);
        expect("extra neighbor nijhao",editor.a,"你好","","");
        fill("");
        for(char c:"beijng".toCharArray()) tap(key(c));
        tap(space);
        expect("missing i in beijng",editor.a,"北京","","");
        fill("保留");
        dragDelete(-80,0,ACTION_UP,false);
        expect("private editor blocks word drag",editor.a,"保留","","");
        if("1".equals(args.getString("gestures","0"))) testWordGestures();
        fill("abc");
        tap(key('n'));
        tap(key('i'));
        inject(ACTION_DOWN,0,del);
        sleep(Math.max(0L,900-(uptimeMillis()-down)));
        inject(ACTION_UP,0,del);
        expect("holding delete stops at preedit boundary",editor.a,"abc","","");
        tap(space);
        expect("holding delete cleared preedit",editor.a,"abc ","","");
        tap(del);
        expect("new delete removes committed space",editor.a,"abc","","");
        fill("");
        nihao();
        expect("pending before restart",editor.a,"","","");
        connect(editor.a,true);
        expect("restart no early commit",editor.a,"","","");
        tap(space);
        expect("restart preserves preedit",editor.a,"你好","","");
        fill("");
        nihao();
        expect("pending before switch",editor.a,"","","");
        connect(editor.b,false);
        expect("switch clears old preedit",editor.b,"","","");
        tap(space);
        expect("B gets literal space",editor.b,""," ","");
        nihao();
        expect("B pending before password",editor.b,""," ","");
        connect(editor.password,false);
        expect("password starts empty",editor.password,""," ","");
        String literal = "nihao";
        for (int i=0; i<literal.length(); ++i) {
            tap(key(literal.charAt(i)));
            expect("password direct key " + (i+1),editor.password,""," ",literal.substring(0,i+1));
        }
        tap(space);
        expect("password literal space",editor.password,""," ",literal+" ");
        connect(editor.a,false);
        nihao();
        tap(space);
        expect("Chinese restored after password",editor.a,"你好"," ",literal+" ");
    }

    // Optional synthetic editor suite. Requires the full Wanxiang model and
    // default context setting, no neural reranker or prior personal learning.
    private void water(boolean nine) {
        if(nine) {
            tap(new float[]{290,1828});
            tap(new float[]{290,1682});
            tap(new float[]{530,1828});
            tap(new float[]{290,1682});
        } else for(char c:"shui".toCharArray()) tap(key(c));
        sleep(280);
        tap(space);
    }
    private void context() throws Exception {
        for(boolean nine:new boolean[]{false,true}) {
            if(nine) changeLayout();
            String layout=nine?"9 ":"26 ";
            fill("一杯");
            connect(editor.a,true);
            water(nine);
            expect(layout+"incognito ignores prior text",editor.a,"一杯睡","","");
            fill("一杯");
            runOnMainSync(()->editor.a.setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN));
            connect(editor.a,true);
            sleep(220);
            water(nine);
            expect(layout+"ordinary editor uses prior text",editor.a,"一杯水","","");
            fill("一杯。");
            sleep(250);
            water(nine);
            expect(layout+"punctuation cuts context",editor.a,"一杯。睡","","");
            fill("一杯茶");
            runOnMainSync(()->editor.a.setSelection(2));
            sleep(250);
            water(nine);
            expect(layout+"move into existing sentence",editor.a,"一杯水茶","","");
            fill("");
            sleep(180);
            if(nine) {
                float[] four={290,1682}, six={771,1682}, two={527,1546};
                tap(four); tap(six); tap(four); tap(two); tap(six);
            } else for(char c:"nihoa".toCharArray()) tap(key(c));
            sleep(180);
            tap(space);
            expect(layout+"adjacent swap",editor.a,"你好","","");
            runOnMainSync(()->editor.a.setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN |
                    EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING));
            connect(editor.a,true);
            if(nine) changeLayout();
        }
    }

    @Override public void onStart() {
        int code = Activity.RESULT_CANCELED;
        Bundle out = new Bundle();
        try {
            geometry();
            String suite = args.getString("suite","all");
            if (!suite.equals("context") && !suite.equals("actions") && !suite.equals("all") && !suite.equals("zh") && !suite.equals("en"))
                throw new IllegalArgumentException("suite must be all, zh, en, context or actions");
            robot = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            editor = (Editor)startActivitySync(new Intent(getTargetContext(),Editor.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            long deadline = uptimeMillis()+8000;
            while (!ready() || editor.a.connections==0) {
                if (uptimeMillis() >= deadline) throw new IllegalStateException("need focused editor and visible 1080x2184 docked IME");
                sleep(40);
            }
            robot.waitForIdle(120,3000);
            if(suite.equals("context")) {
                context();
            } else if(suite.equals("actions")) {
                actions();
            } else {
                boolean english = "1".equals(args.getString("english","0"));
                boolean nine = "1".equals(args.getString("nine","0"));
                if (nine) {
                    if (english) tap(lang);
                    changeLayout();
                    english = false;
                }
                if (!suite.equals("zh")) {
                    if (!english) tap(lang);
                    english = true;
                    english();
                }
                if (english) tap(lang);
                if (!suite.equals("en")) { keypad(); chinese(); }
                if (nine) changeLayout();
            }
            if (failed == 0) code = Activity.RESULT_OK;
        } catch (Exception e) {
            out.putString("error",e.toString());
        } finally {
            out.putString("run",(code==Activity.RESULT_OK ? "PASS" : "FAIL") + " passed=" + passed + " failed=" + failed);
            finish(code,out);
        }
    }
}
