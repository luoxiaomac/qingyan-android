// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Vertically scrollable, customizable 9-key left punctuation & syllable rail. */
final class NineRail extends LinearLayout {
    private static final String PREF_KEY = "ninePunctuation";
    private static final int MAX_MARKS = 9;
    private static final int VISIBLE_SLOTS = 4;
    private static final String[] DEFAULT_MARKS = {"，", "。", "？", "！", "…", "、"};
    private static final String[] PALETTE = {
        "，", "。", "？", "！", "…", "、",
        "：", "；", "～", "·", "“", "”",
        "（", "）", "—", "《", "》", "@"
    };

    private final QingyanService ime;
    private final Appearance theme;
    private final float unit;
    private final ScrollView scroll;
    private final LinearLayout list;
    private final Typeface medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private String[] sounds;
    private boolean locked;
    private int lastHeight;
    private PopupWindow editor;

    NineRail(QingyanService ime, Appearance theme) {
        super(ime);
        this.ime = ime;
        this.theme = theme;
        this.unit = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        int hPad = Math.round(unit * 2);
        int vPad = Math.round(unit * 3);
        setPadding(hPad, vPad, hPad, vPad);

        scroll = new ScrollView(ime);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        GradientDrawable card = new GradientDrawable();
        card.setColor(theme.control);
        card.setCornerRadius(unit * 6.5f);
        card.setStroke(Math.max(1, Math.round(unit * 0.6f)), theme.dark ? theme.highlight : theme.divider);
        scroll.setBackground(card);

        list = new LinearLayout(ime);
        list.setOrientation(VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        addView(scroll, new LayoutParams(-1, -1));
        rebuild();
    }

    private int dp(int n) { return Math.round(n * unit); }

    private List<String> loadMarks() {
        String raw = Cloud.prefs(ime).getString(PREF_KEY, null);
        if (raw == null || raw.isEmpty()) return new ArrayList<>(Arrays.asList(DEFAULT_MARKS));
        List<String> out = new ArrayList<>();
        for (String line : raw.split("\n")) {
            if (!line.isEmpty() && !out.contains(line)) out.add(line);
            if (out.size() >= MAX_MARKS) break;
        }
        return out.isEmpty() ? new ArrayList<>(Arrays.asList(DEFAULT_MARKS)) : out;
    }

    private void saveMarks(List<String> marks) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < marks.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(marks.get(i));
        }
        Cloud.prefs(ime).edit().putString(PREF_KEY, sb.toString()).apply();
    }

    // Build the slots before measuring children. Replacing them during layout
    // leaves the first visible rail unmeasured until the next key press.
    @Override protected void onMeasure(int widthSpec,int heightSpec) {
        int h=MeasureSpec.getSize(heightSpec);
        if (h > 0 && h != lastHeight) {
            lastHeight = h;
            rebuild();
        }
        super.onMeasure(widthSpec,heightSpec);
    }

    void showSounds(String[] next, boolean isLocked) {
        if (next != null && next.length == 0 && !isLocked) next = null;
        if (next != null) dismissEditor();
        if (Arrays.equals(next, sounds) && locked == isLocked) return;
        sounds = next == null ? null : next.clone();
        locked = isLocked;
        rebuild();
        scroll.scrollTo(0, 0);
    }

    void reloadMarks() {
        if (sounds == null) rebuild();
    }

    void dismissEditor() {
        if (editor != null) {
            try { editor.dismiss(); } catch (RuntimeException ignored) {}
            editor = null;
        }
    }

    @Override protected void onDetachedFromWindow() {
        dismissEditor();
        super.onDetachedFromWindow();
    }

    private int slotHeight() {
        int h = lastHeight - getPaddingTop() - getPaddingBottom();
        if (h <= 0) h = dp(136);
        int div = Math.max(1, dp(1));
        return Math.max(dp(28), (h - (VISIBLE_SLOTS - 1) * div) / VISIBLE_SLOTS);
    }

    private View divider() {
        View d = new View(ime);
        d.setBackgroundColor(theme.divider);
        LayoutParams lp = new LayoutParams(-1, Math.max(1, dp(1)));
        lp.leftMargin = dp(6);
        lp.rightMargin = dp(6);
        d.setLayoutParams(lp);
        return d;
    }

    private StateListDrawable itemBg(boolean accentFill) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable down = new GradientDrawable();
        down.setColor(theme.active);
        down.setCornerRadius(unit * 5f);
        GradientDrawable up = new GradientDrawable();
        up.setColor(accentFill ? theme.paper : 0);
        up.setCornerRadius(unit * 5f);
        s.addState(new int[]{android.R.attr.state_pressed}, down);
        s.addState(new int[]{}, up);
        return s;
    }

    private void addItem(String text, float sp, int color, boolean bold, boolean cardFill, OnClickListener onClick) {
        if (list.getChildCount() > 0) list.addView(divider());
        TextView v = new TextView(ime);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sp);
        v.setTextColor(color);
        v.setTypeface(bold ? medium : Typeface.DEFAULT);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        v.setBackground(itemBg(cardFill));
        v.setContentDescription(text);
        v.setOnClickListener(view -> {
            KeyGrid.feedback(view);
            onClick.onClick(view);
        });
        LayoutParams lp = new LayoutParams(-1, slotHeight());
        if (cardFill) {
            lp.leftMargin = dp(2);
            lp.rightMargin = dp(2);
        }
        list.addView(v, lp);
    }

    private void rebuild() {
        list.removeAllViews();
        if (sounds != null) {
            if (locked) {
                addItem("撤音", 13, theme.muted, false, false, v -> ime.rail(null));
            }
            for (String s : sounds) {
                float sp = s.length() > 4 ? 12 : 14;
                addItem(s, sp, theme.accent, true, true, v -> ime.rail(s));
            }
            return;
        }
        List<String> marks = loadMarks();
        for (String m : marks) {
            addItem(m, 17, theme.ink, false, false, v -> ime.key(m));
        }
        addItem("+", 18, theme.muted, true, false, v -> {
            if (ime.toolsAllowed()) showEditor();
        });
    }

    private GradientDrawable chipBg(int fill, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(9));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private void showEditor() {
        dismissEditor();
        if (!isAttachedToWindow() || !ime.toolsAllowed()) return;
        List<String> current = loadMarks();
        LinearLayout panel = new LinearLayout(ime);
        panel.setOrientation(VERTICAL);
        panel.setPadding(dp(12), dp(12), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(theme.paper);
        bg.setCornerRadius(dp(14));
        bg.setStroke(Math.max(1, dp(1)), theme.divider);
        panel.setBackground(bg);
        panel.setElevation(dp(10));

        TextView head = new TextView(ime);
        head.setText("自定义左侧标点（点下方移除，点候选添加）");
        head.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        head.setTextColor(theme.muted);
        head.setPadding(dp(2), 0, dp(2), dp(8));
        panel.addView(head);

        // Current marks row(s)
        addGrid(panel, current, true, mark -> {
            if (current.size() <= 1) return;
            current.remove(mark);
            saveMarks(current);
            rebuild();
            showEditor();
        });

        List<String> available = new ArrayList<>();
        for (String p : PALETTE) if (!current.contains(p)) available.add(p);
        if (!available.isEmpty() && current.size() < MAX_MARKS) {
            TextView addLabel = new TextView(ime);
            addLabel.setText("添加标点");
            addLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            addLabel.setTextColor(theme.muted);
            addLabel.setPadding(dp(2), dp(8), dp(2), dp(6));
            panel.addView(addLabel);
            addGrid(panel, available, false, mark -> {
                if (current.size() >= MAX_MARKS) return;
                current.add(mark);
                saveMarks(current);
                rebuild();
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                showEditor();
            });
        }

        LinearLayout footer = new LinearLayout(ime);
        footer.setOrientation(HORIZONTAL);
        footer.setPadding(0, dp(10), 0, 0);
        TextView reset = footerBtn("恢复默认", theme.muted, theme.control);
        reset.setOnClickListener(v -> {
            KeyGrid.feedback(v);
            Cloud.prefs(ime).edit().remove(PREF_KEY).apply();
            rebuild();
            dismissEditor();
        });
        TextView done = footerBtn("完成", theme.accent, theme.accentSoft);
        done.setTypeface(medium);
        done.setOnClickListener(v -> {
            KeyGrid.feedback(v);
            dismissEditor();
        });
        LayoutParams lp = new LayoutParams(0, dp(36), 1);
        lp.rightMargin = dp(6);
        footer.addView(reset, lp);
        footer.addView(done, new LayoutParams(0, dp(36), 1));
        panel.addView(footer);

        int width = Math.min(dp(276), getResources().getDisplayMetrics().widthPixels - dp(24));
        editor = new PopupWindow(panel, width, LayoutParams.WRAP_CONTENT, true);
        editor.setOutsideTouchable(true);
        editor.setElevation(dp(10));
        try {
            editor.showAtLocation(this, Gravity.BOTTOM | Gravity.START, dp(8), dp(64));
        } catch (RuntimeException ignored) {
            editor = null;
        }
    }

    private TextView footerBtn(String label, int color, int fill) {
        TextView b = new TextView(ime);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        b.setTextColor(color);
        b.setGravity(Gravity.CENTER);
        b.setBackground(chipBg(fill, 0));
        return b;
    }

    private interface Pick { void onPick(String mark); }

    private void addGrid(LinearLayout parent, List<String> items, boolean removable, Pick pick) {
        int cols = 5;
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(ime);
                row.setOrientation(HORIZONTAL);
                LayoutParams rlp = new LayoutParams(-1, dp(36));
                if (i > 0) rlp.topMargin = dp(5);
                parent.addView(row, rlp);
            }
            String mark = items.get(i);
            TextView chip = new TextView(ime);
            chip.setText(removable ? mark + "×" : mark);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, removable ? 14 : 16);
            chip.setTextColor(removable ? theme.accent : theme.ink);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(chipBg(removable ? theme.accentSoft : theme.surface, theme.divider));
            chip.setOnClickListener(v -> {
                KeyGrid.feedback(v);
                pick.onPick(mark);
            });
            LayoutParams clp = new LayoutParams(0, -1, 1);
            if (i % cols > 0) clp.leftMargin = dp(5);
            row.addView(chip, clp);
        }
        int rem = items.size() % cols;
        if (rem != 0 && row != null) {
            for (int k = rem; k < cols; k++) {
                LayoutParams clp = new LayoutParams(0, -1, 1);
                clp.leftMargin = dp(5);
                row.addView(new View(ime), clp);
            }
        }
    }
}
