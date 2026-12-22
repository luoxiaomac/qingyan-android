// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.IntConsumer;

/**
 * Unified modern card/sheet styling for all dialogs across Settings and the IME.
 * Adapts automatically to light/dark mode and the user's active keyboard accent palette.
 */
final class DialogStyle {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Object CUSTOM_TAG = new Object();

    static final class Palette {
        final boolean dark;
        final int card, field, ink, muted, accent, accentSoft, border, active;
        final float dp;

        Palette(Context ctx) {
            dp = ctx.getResources().getDisplayMetrics().density;
            dark = (ctx.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    == Configuration.UI_MODE_NIGHT_YES;
            Appearance a = Appearance.resolve(Cloud.prefs(ctx), dark);
            card = dark ? 0xff1b2321 : 0xffffffff;
            field = dark ? 0xff242f2c : 0xfff2f6f5;
            ink = dark ? 0xffeef5f2 : 0xff162622;
            muted = dark ? 0xff9ab0a9 : 0xff5a6f69;
            accent = a.accent;
            accentSoft = (a.accent & 0x00ffffff) | (dark ? 0x2a000000 : 0x18000000);
            border = dark ? 0x22ffffff : 0x18162622;
            active = dark ? 0x33ffffff : 0x16000000;
        }

        int px(int v) { return Math.round(v * dp); }
        int onAccent() { return Color.luminance(accent) > 0.45f ? 0xff10221d : Color.WHITE; }
    }

    static GradientDrawable round(int fill, float radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (strokeColor != 0 && strokePx > 0) d.setStroke(strokePx, strokeColor);
        return d;
    }

    static StateListDrawable pill(int normal, int pressed, float radiusPx, int strokeColor, int strokePx) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, round(pressed, radiusPx, 0, 0));
        s.addState(new int[]{}, round(normal, radiusPx, strokeColor, strokePx));
        return s;
    }

    /**
     * Styles any shown AlertDialog with rounded 24dp card background, subtle border,
     * soft dim backdrop, and modern pill action buttons.
     */
    static void polish(AlertDialog dialog, Context ctx) {
        if (dialog == null || ctx == null) return;
        Window w = dialog.getWindow();
        if (w == null) return;
        if (w.getDecorView().findViewWithTag(CUSTOM_TAG) != null) return;
        Palette pal = new Palette(ctx);
        int inset = pal.px(18);
        GradientDrawable bg = round(pal.card, pal.px(24), pal.border, Math.max(1, pal.px(1)));
        w.setBackgroundDrawable(new InsetDrawable(bg, inset, pal.px(12), inset, pal.px(12)));
        w.setDimAmount(pal.dark ? 0.56f : 0.36f);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);

        int padH = pal.px(14), padV = pal.px(8);
        Button pos = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        Button neg = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        Button neu = dialog.getButton(DialogInterface.BUTTON_NEUTRAL);
        styleButton(pos, pal, true, padH, padV);
        styleButton(neg, pal, false, padH, padV);
        if (neu != null && neu.getVisibility() == View.VISIBLE) {
            neu.setAllCaps(false);
            neu.setTypeface(MEDIUM);
            neu.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            neu.setTextColor(pal.accent);
            neu.setBackground(pill(pal.accentSoft, pal.active, pal.px(12), 0, 0));
            neu.setPadding(padH, padV, padH, padV);
        }

        TextView msg = dialog.findViewById(android.R.id.message);
        if (msg != null) {
            msg.setTextColor(pal.muted);
            msg.setLineSpacing(pal.px(3), 1f);
        }
        ListView list = dialog.getListView();
        if (list != null) {
            list.setDivider(new ColorDrawable(pal.border));
            list.setDividerHeight(1);
            list.setPadding(pal.px(8), pal.px(4), pal.px(8), pal.px(8));
        }
    }

    private static void styleButton(Button b, Palette pal, boolean primary, int padH, int padV) {
        if (b == null || b.getVisibility() != View.VISIBLE) return;
        b.setAllCaps(false);
        b.setTypeface(MEDIUM);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        if (primary) {
            b.setTextColor(pal.onAccent());
            int pressed = (pal.accent & 0x00ffffff) | 0xcc000000;
            b.setBackground(pill(pal.accent, pressed, pal.px(12), 0, 0));
        } else {
            b.setTextColor(pal.muted);
            b.setBackground(pill(pal.field, pal.active, pal.px(12), 0, 0));
        }
        b.setPadding(padH, padV, padH, padV);
        if (b.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.leftMargin = pal.px(8);
            b.setLayoutParams(lp);
        }
    }

    /** Creates a frameless AlertDialog hosting a custom modern card view. */
    static AlertDialog custom(Context ctx, View cardView) {
        cardView.setTag(CUSTOM_TAG);
        AlertDialog d = new AlertDialog.Builder(ctx).setView(cardView).create();
        d.setOnShowListener(dlg -> {
            Window w = d.getWindow();
            if (w == null) return;
            Palette pal = new Palette(ctx);
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(pal.dark ? 0.58f : 0.38f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.CENTER;
            w.setAttributes(lp);
        });
        return d;
    }

    /** Builds a sleek, bottom-anchored modern action sheet menu for IME pickers. */
    static AlertDialog menu(Context ctx, String title, String[] items, IntConsumer onPick) {
        Palette pal = new Palette(ctx);
        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(pal.px(14), pal.px(8), pal.px(14), pal.px(14));

        LinearLayout sheet = new LinearLayout(ctx);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(round(pal.card, pal.px(24), pal.border, Math.max(1, pal.px(1))));
        sheet.setPadding(pal.px(14), pal.px(10), pal.px(14), pal.px(14));
        sheet.setElevation(pal.px(12));

        // Subtle drag handle bar
        View handle = new View(ctx);
        handle.setBackground(round(pal.border, pal.px(3), 0, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(pal.px(36), pal.px(4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = pal.px(10);
        sheet.addView(handle, hlp);

        if (title != null && !title.isEmpty()) {
            TextView head = new TextView(ctx);
            head.setText(title);
            head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            head.setTypeface(MEDIUM);
            head.setTextColor(pal.ink);
            head.setGravity(Gravity.CENTER);
            head.setPadding(pal.px(6), pal.px(2), pal.px(6), pal.px(10));
            sheet.addView(head, -1, -2);
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, -1, -2);

        AlertDialog[] holder = new AlertDialog[1];
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView row = new TextView(ctx);
            row.setText(items[i]);
            row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            row.setTypeface(MEDIUM);
            row.setTextColor(pal.ink);
            row.setGravity(Gravity.CENTER);
            row.setPadding(pal.px(14), pal.px(12), pal.px(14), pal.px(12));
            row.setBackground(pill(pal.field, pal.accentSoft, pal.px(14), 0, 0));
            row.setOnClickListener(v -> {
                KeyGrid.feedback(v);
                if (holder[0] != null) holder[0].dismiss();
                onPick.accept(idx);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            if (i > 0) rlp.topMargin = pal.px(7);
            list.addView(row, rlp);
        }

        int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.42f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, items.length > 6 ? maxH : -2);
        sheet.addView(scroll, slp);

        TextView cancel = new TextView(ctx);
        cancel.setText("取消");
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        cancel.setTypeface(MEDIUM);
        cancel.setTextColor(pal.muted);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(pal.px(12), pal.px(11), pal.px(12), pal.px(11));
        cancel.setBackground(pill(0, pal.active, pal.px(14), pal.border, Math.max(1, pal.px(1))));
        cancel.setOnClickListener(v -> { if (holder[0] != null) holder[0].dismiss(); });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.topMargin = pal.px(10);
        sheet.addView(cancel, clp);

        outer.addView(sheet, -1, -2);
        outer.setTag(CUSTOM_TAG);
        AlertDialog d = new AlertDialog.Builder(ctx).setView(outer).create();
        holder[0] = d;
        d.setOnShowListener(dlg -> {
            Window w = d.getWindow();
            if (w == null) return;
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(pal.dark ? 0.52f : 0.32f);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.BOTTOM;
            w.setAttributes(lp);
        });
        return d;
    }
}
