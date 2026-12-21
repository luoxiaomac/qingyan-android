// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package lab.qymit.multi;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.widget.LinearLayout;

public final class Editor extends Activity {
    final class Field extends EditText {
        volatile int connections;

        Field() { super(Editor.this); }

        @Override public InputConnection onCreateInputConnection(EditorInfo info) {
            InputConnection connection = super.onCreateInputConnection(info);
            if (connection != null) ++connections;
            return connection;
        }
    }

    Field a, b, password;

    Field create(int id, int flags) {
        Field f = new Field();
        f.setId(id);
        f.setHint("Field " + id);
        f.setInputType(InputType.TYPE_CLASS_TEXT | flags);
        f.setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        f.setSaveEnabled(false);
        f.setImportantForAutofill(EditText.IMPORTANT_FOR_AUTOFILL_NO);
        return f;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 140, 32, 32);
        layout.addView(a = create(1001, InputType.TYPE_TEXT_FLAG_MULTI_LINE), -1, 300);
        layout.addView(b = create(1002, InputType.TYPE_TEXT_FLAG_MULTI_LINE), -1, 300);
        layout.addView(password = create(1003, InputType.TYPE_TEXT_VARIATION_PASSWORD), -1, 200);
        setContentView(layout);
        a.requestFocus();
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && a != null)
            a.post(() -> getWindow().getInsetsController().show(WindowInsets.Type.ime()));
    }
}
