// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.graphics.Canvas;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.LinearLayout.LayoutParams;
import android.widget.ScrollView;
import android.widget.TextView;
import org.qingyan.ink.Appearance.Shortcut;

/** Builds the overlay deck panels (Edit, Clipboard, Emoji, Quick Menu, and Layout Switcher). */
final class DeckPanels {
    private static final String[] EMOJI_ROWS = {
        "😀 😂 🤣 🥹 😍 🥰 😘 😎", "🙂 🙃 🥲 🤔 🫡 🫠 😭 😅",
        "🥺 😳 😤 🤯 😴 🤫 🤗 😏", "👍 👏 🙏 🤝 💪 👌 ✌️ 🫶",
        "❤️ 💔 💕 🔥 🌟 ✨ 💯 🌹", "🎉 🎊 🎁 🎂 🎈 🎀 🧧 🏆",
        "🐶 🐱 🐼 🐧 🦊 🐰 🐻 🐸", "☕ 🧋 🍵 🍻 🍔 🍜 🍰 🍉",
        "☀️ 🌙 ⭐ 🌈 ⚡ ❄️ 🌸 🍀"
    };

    static LinearLayout build(Keyboard kb, int mode) {
        QingyanService ime = kb.ime;
        Appearance theme = kb.theme;
        LinearLayout deck = new LinearLayout(ime);
        deck.setOrientation(LinearLayout.VERTICAL);
        deck.setPadding(kb.dp(5), kb.dp(4), kb.dp(5), 0);

        int headHeight = kb.dp(kb.gridHeight < kb.dp(165) ? 30 : 40);
        int bodyHeight = Math.max(0, kb.gridHeight - headHeight - kb.dp(7));
        int rowHeight = bodyHeight / 3;
        LinearLayout header = row(kb, deck, headHeight);

        if (!ime.toolsAllowed()) {
            // No-personalization editors still need local layout switching.
            TextView back = kb.text("返回键盘", 15, theme.muted);
            kb.orderedTap(back, v -> kb.closePanel());
            header.addView(back, -1, -1);
            TextView change = kb.text(kb.isKeypad() ? "切到全拼" : "切到九键", 15, theme.accent);
            change.setTypeface(kb.medium);
            change.setBackground(kb.pillState(theme.paper, theme.active, 10, theme.divider));
            kb.orderedTap(change, v -> {
                kb.closePanel();
                if (ime.layoutAllowed()) ime.key("mode");
            });
            row(kb, deck, rowHeight).addView(change, -1, -1);
            return deck;
        }
        if (mode == 4) {
            layoutSwitcher(kb, deck, header, bodyHeight);
            return deck;
        }
        if (mode == 5) {
            aiReplyPanel(kb, deck, header, bodyHeight);
            return deck;
        }
        if (mode == 3) {
            quickMenu(kb, deck, header);
            return deck;
        }

        String[] labels = {"编辑", "剪贴板", "表情"};
        for (int i = 0; i < labels.length; i++) {
            int page = i;
            tile(kb, header, labels[i], mode == i, () -> kb.openPanel(page));
        }
        if (mode == 2) tile(kb, header, "⌫", false, () -> ime.key("delete")).setContentDescription("删除");
        tile(kb, header, "返回", false, kb::closePanel);
        deck.addView(new View(ime), 1, kb.dp(3));

        if (mode == 0) {
            editPanel(kb, deck, rowHeight);
            return deck;
        }
        ScrollView scroll = new ScrollView(ime);
        LinearLayout list = new LinearLayout(ime);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, -1, -2);
        deck.addView(scroll, -1, -1);
        if (mode == 1) clipboardPanel(kb, list);
        else emojiPanel(kb, list);
        return deck;
    }

    private static LinearLayout row(Keyboard kb, LinearLayout list, int height) {
        LinearLayout r = kb.line();
        list.addView(r, -1, height);
        return r;
    }

    private static TextView tile(Keyboard kb, LinearLayout row, String title, boolean selected, Runnable action) {
        Appearance theme = kb.theme;
        TextView button = kb.text(title, 15, selected ? theme.accent : theme.ink);
        if (selected) button.setTypeface(kb.medium);
        button.setBackground(new InsetDrawable(
                kb.pillState(selected ? theme.accentSoft : theme.paper, theme.active, 9,
                        selected ? theme.accent : theme.divider),
                kb.dp(2)));
        button.setPadding(kb.dp(6), 0, kb.dp(6), 0);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setOnClickListener(v -> {
            if (!kb.ime.toolsAllowed()) { kb.closePanel(); return; }
            KeyGrid.feedback(v);
            action.run();
        });
        row.addView(button, new LayoutParams(0, -1, 1));
        return button;
    }

    private static void shortcut(Keyboard kb, LinearLayout row, int glyph, String label, Runnable run) {
        Appearance theme = kb.theme;
        LinearLayout card = new LinearLayout(kb.ime);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(new InsetDrawable(
                kb.pillState(theme.paper, theme.active, 15, theme.dark ? theme.highlight : theme.divider),
                kb.dp(3)));
        card.setContentDescription(label);
        int badgeDp = kb.gridHeight < kb.dp(165) ? 28 : 34;
        int badgePx = kb.dp(badgeDp);
        View image = new View(kb.ime) {
            @Override protected void onDraw(Canvas c) {
                kb.art.icon(c, glyph, getWidth() / 2f, getHeight() / 2f, Math.min(getHeight(), kb.dp(20)), theme.accent);
            }
        };
        image.setBackground(kb.box(theme.accentSoft, badgeDp / 2));
        LayoutParams imgLp = new LayoutParams(badgePx, badgePx);
        imgLp.bottomMargin = kb.dp(4);
        card.addView(image, imgLp);
        TextView caption = kb.text(label, kb.narrow ? 11 : 12, theme.ink);
        caption.setTypeface(kb.medium);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(caption, -1, kb.dp(18));
        kb.orderedTap(card, v -> {
            if (!kb.ime.toolsAllowed()) { kb.closePanel(); return; }
            KeyGrid.feedback(v);
            kb.closePanel();
            run.run();
        });
        row.addView(card, new LayoutParams(0, -1, 1));
    }

    private static void quickMenu(Keyboard kb, LinearLayout deck, LinearLayout header) {
        Appearance theme = kb.theme;
        TextView title = kb.text("快捷设置", 15, theme.ink);
        title.setTypeface(kb.medium);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(kb.dp(10), 0, 0, 0);
        header.addView(title, new LayoutParams(0, -1, 1));
        TextView tradBtn = kb.text("", 13, theme.muted);
        tradBtn.setTypeface(kb.medium);
        Runnable syncTrad = () -> {
            boolean trad = kb.ime.traditional();
            tradBtn.setText(trad ? "繁" : "简");
            tradBtn.setTextColor(trad ? theme.accent : theme.muted);
            tradBtn.setContentDescription(trad ? "切换为简体中文" : "切换为繁体中文");
            tradBtn.setBackground(new InsetDrawable(
                    kb.pillState(trad ? theme.accentSoft : 0, theme.active, 10, 0), kb.dp(2), kb.dp(5), kb.dp(2), kb.dp(5)));
        };
        syncTrad.run();
        kb.orderedTap(tradBtn, v -> {
            KeyGrid.feedback(v);
            kb.ime.toggleTraditional();
            syncTrad.run();
        });
        header.addView(tradBtn, kb.dp(36), -1);
        TextView handBtn = kb.text("", 12, theme.muted);
        handBtn.setTypeface(kb.medium);
        handBtn.setContentDescription("切换单手模式");
        Runnable syncHand = () -> {
            int oneHand = kb.ime.oneHandMode();
            handBtn.setText(oneHand == 0 ? "单手" : (oneHand == 1 ? "左手" : "右手"));
            handBtn.setTextColor(oneHand != 0 ? theme.accent : theme.muted);
            handBtn.setBackground(new InsetDrawable(
                    kb.pillState(oneHand != 0 ? theme.accentSoft : 0, theme.active, 10, 0), kb.dp(2), kb.dp(5), kb.dp(2), kb.dp(5)));
        };
        syncHand.run();
        kb.orderedTap(handBtn, v -> {
            KeyGrid.feedback(v);
            kb.ime.cycleOneHand();
            syncHand.run();
        });
        header.addView(handBtn, kb.dp(44), -1);
        int mask = kb.shortcutMask();
        if ((mask & Shortcut.TRANSLATE.bit()) == 0) {
            TextView translation = kb.text("文A", 13, theme.accent);
            translation.setContentDescription("翻译");
            kb.orderedTap(translation, v -> { kb.closePanel(); kb.ime.tool("new"); });
            header.addView(translation, kb.dp(44), -1);
        }
        if ((mask & Shortcut.VOICE.bit()) == 0) {
            TextView voice = kb.toolIcon(KeyArt.MIC, "语音输入", theme.accent);
            kb.orderedTap(voice, v -> kb.openVoice());
            header.addView(voice, kb.dp(42), -1);
        }
        if ((mask & Shortcut.HIDE.bit()) == 0) {
            TextView hide = kb.toolIcon(KeyArt.HIDE, "收起键盘", theme.muted);
            kb.orderedTap(hide, v -> kb.ime.requestHideSelf(0));
            header.addView(hide, kb.dp(38), -1);
        }
        TextView done = kb.text("返回", 14, theme.accent);
        kb.orderedTap(done, v -> kb.closePanel());
        header.addView(done, kb.dp(54), -1);
        int room = kb.gridHeight - kb.dp(4) - header.getLayoutParams().height;
        LinearLayout first = row(kb, deck, room / 2);
        shortcut(kb, first, KeyArt.KEYS, kb.isKeypad() ? "切到全拼" : "切到九键", () -> kb.ime.key("mode"));
        shortcut(kb, first, KeyArt.CLIP, "剪贴板", () -> kb.openPanel(1));
        shortcut(kb, first, KeyArt.SMILE, "表情", () -> kb.openPanel(2));
        shortcut(kb, first, KeyArt.EDIT, "编辑", () -> kb.openPanel(0));
        LinearLayout last = row(kb, deck, room - room / 2);
        shortcut(kb, last, KeyArt.PALETTE, "外观手感", () -> kb.settings(MainActivity.LOOK));
        shortcut(kb, last, KeyArt.TOOLS, "工具栏", kb.ime::customize);
        shortcut(kb, last, KeyArt.SWAP, "切输入法", () -> kb.ime.key("picker"));
        shortcut(kb, last, KeyArt.SLIDERS, "全部设置", () -> kb.settings(MainActivity.HOME));
    }

    private static void layoutSwitcher(Keyboard kb, LinearLayout deck, LinearLayout header, int bodyHeight) {
        Appearance theme = kb.theme;
        TextView title = kb.text("切换键盘", 15, theme.ink);
        title.setTypeface(kb.medium);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(kb.dp(10), 0, 0, 0);
        header.addView(title, new LayoutParams(0, -1, 1));
        TextView done = kb.text("返回", 14, theme.accent);
        done.setTypeface(kb.medium);
        kb.orderedTap(done, v -> kb.closePanel());
        header.addView(done, kb.dp(68), -1);

        int bottomH = Math.min(bodyHeight / 2, Math.max(kb.dp(34), bodyHeight - Math.round(bodyHeight * 0.66f)));
        int cardsH = Math.max(0, bodyHeight - bottomH);
        boolean compact = cardsH < kb.dp(78);
        LinearLayout cards = row(kb, deck, cardsH);
        String[] names = {"全拼", "九键", "语音键盘"};
        String[] subs = {"字母键盘", "单手输入", "点按或长按"};
        String[] badges = {"26", "9"};
        for (int i = 0; i < names.length; i++) {
            int choice = i;
            boolean current = i == (kb.isKeypad() ? 1 : 0);
            LinearLayout card = new LinearLayout(kb.ime);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setBackground(new InsetDrawable(
                    kb.pillState(current ? theme.accentSoft : theme.paper, theme.active, 16,
                            current ? theme.accent : (theme.dark ? theme.highlight : theme.divider)),
                    kb.dp(4)));
            int onAccent = android.graphics.Color.luminance(theme.accent) > 0.45f ? 0xff10221d : 0xffffffff;
            TextView badge = i == 2 ? kb.toolIcon(KeyArt.MIC, "语音键盘", theme.accent)
                    : kb.text(badges[i], compact ? 16 : 20, current ? onAccent : theme.accent);
            badge.setTypeface(kb.medium);
            badge.setBackground(kb.box(current ? theme.accent : theme.accentSoft, compact ? 11 : 14));
            LayoutParams blp = new LayoutParams(kb.dp(compact ? 38 : 44), kb.dp(compact ? 22 : 28));
            blp.bottomMargin = kb.dp(compact ? 2 : 6);
            card.addView(badge, blp);
            TextView name = kb.text(names[i] + (current ? " ✓" : ""), compact ? 13 : 15, current ? theme.accent : theme.ink);
            name.setTypeface(kb.medium);
            card.addView(name, -1, kb.dp(compact ? 18 : 22));
            if (!compact) {
                TextView sub = kb.text(subs[i], 11, theme.muted);
                card.addView(sub, -1, kb.dp(16));
            }
            kb.orderedTap(card, v -> {
                KeyGrid.feedback(v);
                kb.closePanel();
                if (choice == 2) kb.openVoice();
                else kb.ime.key(choice == 0 ? "qwerty" : "nine");
            });
            cards.addView(card, new LayoutParams(0, -1, 1));
        }
        LinearLayout bottom = row(kb, deck, bottomH);
        tile(kb, bottom, "数字键盘", false, () -> { kb.closePanel(); kb.ime.key("num"); });
        tile(kb, bottom, "符号键盘", false, () -> { kb.closePanel(); kb.ime.key("sym"); });
        tile(kb, bottom, "外观与皮肤", false, () -> kb.settings(MainActivity.LOOK));
    }

    private static void repeatTile(Keyboard kb, LinearLayout row, String label, Runnable action) {
        TextView v = tile(kb, row, label, false, action);
        Runnable tick = new Runnable() {
            @Override public void run() {
                if (!v.isPressed() || !v.isShown()) return;
                action.run();
                v.postDelayed(this, 70);
            }
        };
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) {
                view.removeCallbacks(tick);
                view.setPressed(false);
            }
        });
        v.setOnTouchListener((view, e) -> {
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                view.removeCallbacks(tick);
                view.setPressed(true);
                KeyGrid.feedback(view);
                action.run();
                view.postDelayed(tick, 340);
                return true;
            }
            if (a == android.view.MotionEvent.ACTION_MOVE) {
                if (e.getX() < 0 || e.getX() >= view.getWidth() || e.getY() < 0 || e.getY() >= view.getHeight()) {
                    view.setPressed(false);
                    view.removeCallbacks(tick);
                }
                return true;
            }
            if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                view.setPressed(false);
                view.removeCallbacks(tick);
                return true;
            }
            return false;
        });
    }

    private static void editPanel(Keyboard kb, LinearLayout deck, int height) {
        QingyanService ime = kb.ime;
        LinearLayout r = row(kb, deck, height);
        tile(kb, r, "全选", false, () -> ime.edit(android.R.id.selectAll));
        tile(kb, r, "复制", false, () -> ime.edit(android.R.id.copy));
        tile(kb, r, "粘贴", false, () -> ime.edit(android.R.id.paste));
        r = row(kb, deck, height);
        repeatTile(kb, r, "←", () -> ime.moveCursor(-1));
        repeatTile(kb, r, "↑", () -> ime.vertical(true));
        repeatTile(kb, r, "→", () -> ime.moveCursor(1));
        r = row(kb, deck, height);
        tile(kb, r, "空格", false, () -> ime.insert(" "));
        repeatTile(kb, r, "↓", () -> ime.vertical(false));
        repeatTile(kb, r, "删除", () -> ime.key("delete"));
    }

    private static void clipboardPanel(Keyboard kb, LinearLayout list) {
        QingyanService ime = kb.ime;
        int rowH = kb.dp(46);
        boolean hasAi = Cloud.prefs(ime).contains("secret");
        if (hasAi) {
            tile(kb, row(kb, list, rowH), "AI 怎么回 · 读取当前剪贴板", true, () -> {
                kb.closePanel();
                ime.openAiReplyFromClipboard();
            });
        }
        if (!ime.historyEnabled()) {
            tile(kb, row(kb, list, rowH), "开启本机历史 · 仅保留最近 12 条", false, () -> {
                Cloud.prefs(ime).edit().putBoolean("clips", true).apply();
                kb.openPanel(1);
            });
        } else {
            String[] items = ime.clips.list();
            if (items.length == 0) list.addView(kb.text("还没有复制记录", 14, kb.theme.muted), -1, rowH);
            for (String item : items) {
                LinearLayout r = row(kb, list, rowH);
                TextView entry = tile(kb, r, item, false, () -> { ime.insert(item); kb.closePanel(); });
                entry.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                entry.setPadding(kb.dp(12), 0, kb.dp(12), 0);
                if (hasAi) {
                    TextView replyBtn = tile(kb, r, "怎么回", true, () -> {
                        kb.closePanel();
                        ime.openAiReplyFor(item);
                    });
                    replyBtn.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 13);
                    replyBtn.setPadding(kb.dp(3), 0, kb.dp(3), 0);
                    replyBtn.setLayoutParams(new LayoutParams(kb.dp(60), -1));
                }
                boolean pinned = ime.clips.pinned(item);
                tile(kb, r, pinned ? "取消" : "置顶", pinned, () -> {
                    ime.clips.pin(item);
                    kb.openPanel(1);
                }).setLayoutParams(new LayoutParams(kb.dp(50), -1));
                tile(kb, r, "删", false, () -> {
                    ime.clips.remove(item);
                    kb.openPanel(1);
                }).setLayoutParams(new LayoutParams(kb.dp(40), -1));
            }
            if (items.length > 0) tile(kb, row(kb, list, rowH), "清空历史", false, () -> {
                android.app.AlertDialog d = new android.app.AlertDialog.Builder(ime)
                        .setTitle("清空剪贴板历史？")
                        .setMessage("包含已置顶的记录，清空后无法恢复。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("清空", (dlg, w) -> {
                            ime.clips.clear();
                            if (kb.isAttachedToWindow()) kb.openPanel(1);
                        }).create();
                kb.showMenuDialog(d);
            });
        }
        tile(kb, row(kb, list, rowH), "粘贴当前剪贴板", false, () -> {
            ime.edit(android.R.id.paste);
            kb.closePanel();
        });
    }

    private static void aiReplyPanel(Keyboard kb, LinearLayout deck, LinearLayout header, int bodyHeight) {
        Appearance theme = kb.theme;
        TextView title = kb.text("AI 怎么回", 15, theme.ink);
        title.setTypeface(kb.medium);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setPadding(kb.dp(10), 0, 0, 0);
        header.addView(title, new LayoutParams(0, -1, 1));
        TextView retry = kb.text("换一批", 13, theme.accent);
        retry.setTypeface(kb.medium);
        header.addView(retry, kb.dp(58), -1);
        TextView done = kb.text("返回", 14, theme.muted);
        kb.orderedTap(done, v -> kb.closePanel());
        header.addView(done, kb.dp(54), -1);

        ScrollView scroll = new ScrollView(kb.ime);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = new LinearLayout(kb.ime);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(kb.dp(6), kb.dp(4), kb.dp(6), kb.dp(6));
        scroll.addView(list, -1, -2);
        deck.addView(scroll, -1, Math.max(kb.dp(80), bodyHeight));

        String[] tags = {"简短", "幽默", "礼貌"};
        Runnable fetch = () -> {
            list.removeAllViews();
            TextView loading = kb.text("正在生成 3 条回复…", 14, theme.muted);
            list.addView(loading, -1, Math.max(kb.dp(72), bodyHeight - kb.dp(12)));
            kb.ime.requestAiReplies((replies, err) -> {
                if (!deck.isAttachedToWindow()) return;
                list.removeAllViews();
                if (replies == null || replies.length == 0) {
                    TextView fail = kb.text(err != null && !err.isEmpty() ? err : "生成失败，点右上角重试", 13, theme.muted);
                    fail.setSingleLine(false);
                    fail.setPadding(kb.dp(12), kb.dp(16), kb.dp(12), kb.dp(16));
                    list.addView(fail, -1, -2);
                    return;
                }
                for (int i = 0; i < replies.length; i++) {
                    String text = replies[i];
                    String tag = i < tags.length ? tags[i] : "回复";
                    LinearLayout card = new LinearLayout(kb.ime);
                    card.setOrientation(LinearLayout.HORIZONTAL);
                    card.setGravity(Gravity.CENTER_VERTICAL);
                    card.setPadding(kb.dp(10), kb.dp(9), kb.dp(10), kb.dp(9));
                    card.setBackground(kb.pillState(theme.paper, theme.active, 12,
                            theme.dark ? theme.highlight : theme.divider));
                    TextView badge = kb.text(tag, 11, theme.accent);
                    badge.setTypeface(kb.medium);
                    badge.setBackground(kb.box(theme.accentSoft, 8));
                    badge.setPadding(kb.dp(6), kb.dp(3), kb.dp(6), kb.dp(3));
                    LayoutParams blp = new LayoutParams(-2, -2);
                    blp.rightMargin = kb.dp(8);
                    card.addView(badge, blp);
                    TextView body = kb.text(text, 14, theme.ink);
                    body.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    body.setSingleLine(false);
                    body.setMaxLines(3);
                    body.setEllipsize(TextUtils.TruncateAt.END);
                    card.addView(body, new LayoutParams(0, -2, 1));
                    kb.orderedTap(card, v -> {
                        KeyGrid.feedback(v);
                        kb.closePanel();
                        kb.ime.commitDirect(text);
                    });
                    LayoutParams clp = new LayoutParams(-1, -2);
                    if (i > 0) clp.topMargin = kb.dp(6);
                    list.addView(card, clp);
                }
            });
        };
        kb.orderedTap(retry, v -> { KeyGrid.feedback(v); fetch.run(); });
        deck.post(fetch);
    }

    private static void emojiPanel(Keyboard kb, LinearLayout list) {
        Appearance theme = kb.theme;
        int emojiH = kb.dp(44);
        String[] recent = kb.ime.recentEmojis();
        if (recent.length > 0) {
            TextView hdr = kb.text("最近使用", 12, theme.muted);
            hdr.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            hdr.setPadding(kb.dp(8), kb.dp(2), 0, kb.dp(2));
            list.addView(hdr, -1, kb.dp(22));
            for (int start = 0; start < recent.length; start += 8) {
                LinearLayout r = row(kb, list, emojiH);
                for (int i = 0; i < 8; i++) {
                    if (start + i < recent.length) {
                        String emoji = recent[start + i];
                        TextView cell = kb.text(emoji, 22, theme.ink);
                        cell.setBackground(new InsetDrawable(kb.pillState(0, theme.accentSoft, 10, 0), kb.dp(2)));
                        cell.setOnClickListener(v -> {
                            if (!kb.ime.toolsAllowed()) { kb.closePanel(); return; }
                            KeyGrid.feedback(v);
                            kb.ime.recordRecentEmoji(emoji);
                            kb.ime.insert(emoji);
                        });
                        r.addView(cell, new LayoutParams(0, -1, 1));
                    } else {
                        r.addView(new View(kb.ime), new LayoutParams(0, -1, 1));
                    }
                }
            }
            TextView allHdr = kb.text("全部表情", 12, theme.muted);
            allHdr.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            allHdr.setPadding(kb.dp(8), kb.dp(4), 0, kb.dp(2));
            list.addView(allHdr, -1, kb.dp(24));
        }
        for (String line : EMOJI_ROWS) {
            LinearLayout r = row(kb, list, emojiH);
            for (String emoji : line.split(" ")) {
                TextView cell = kb.text(emoji, 22, theme.ink);
                cell.setBackground(new InsetDrawable(kb.pillState(0, theme.accentSoft, 10, 0), kb.dp(2)));
                cell.setOnClickListener(v -> {
                    if (!kb.ime.toolsAllowed()) { kb.closePanel(); return; }
                    KeyGrid.feedback(v);
                    kb.ime.recordRecentEmoji(emoji);
                    kb.ime.insert(emoji);
                });
                r.addView(cell, new LayoutParams(0, -1, 1));
            }
        }
    }
}
