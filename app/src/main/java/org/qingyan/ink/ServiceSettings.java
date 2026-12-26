// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Builds the Translation (文A) and Speech (语音输入) configuration pages. */
final class ServiceSettings {
    // Existing installations keep their active settings in the original keys.
    // Only inactive providers use a suffix. Move ciphertext without decrypting it.
    private static final class Slots {
        final SharedPreferences prefs;
        final String selector;
        final String[] fields;
        Slots(SharedPreferences prefs, boolean speech) {
            this.prefs = prefs;
            selector = speech ? "speech" : "provider";
            fields = speech ? new String[]{"voiceBase", "voiceModel", "voiceSecret", "speechId"}
                            : new String[]{"base", "model", "secret"};
        }
        String key(int index, String field) {
            return prefs.getInt(selector, 0) == index ? field : field + "." + index;
        }
        String read(int index, String field, String fallback) {
            return prefs.getString(key(index, field), fallback);
        }
        void activate(SharedPreferences.Editor edit, int index) {
            int active = prefs.getInt(selector, 0);
            if (active == index) return;
            for (String field : fields) {
                edit.putString(field + "." + active, prefs.getString(field, null));
                edit.remove(field + "." + index);
            }
        }
    }

    // Give controls a full tap target and let larger text grow beyond it.
    private static void addControl(MainActivity ui, LinearLayout parent, TextView field) {
        field.setMinimumHeight(ui.dp(48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = ui.dp(8);
        parent.addView(field, lp);
    }

    private static TextView explanation(MainActivity ui, LinearLayout parent) {
        TextView text = ui.label("", 13, ui.subtleColor, false);
        text.setLineSpacing(ui.dp(2), 1);
        text.setPadding(0, ui.dp(6), 0, ui.dp(2));
        parent.addView(text, -1, -2);
        return text;
    }

    static LinearLayout build(MainActivity ui, LinearLayout body, boolean speech) {
        SharedPreferences p = Cloud.prefs(ui);
        Slots slots = new Slots(p, speech);
        LinearLayout buttons = new LinearLayout(ui);
        TextView clear = ui.action("清除密钥", false, v -> {});
        View gap = new View(ui);
        String urlKey = speech ? "voiceBase" : "base";
        String modelKey = speech ? "voiceModel" : "model";
        String tokenKey = speech ? "voiceSecret" : "secret";
        LinearLayout translation = speech ? null : ui.card(body, "翻译偏好");
        Spinner lang = speech ? null : ui.preference(translation, "译成", Cloud.LANG, p.getInt("language", 1));
        Spinner style = speech ? null : ui.preference(translation, "语气", Cloud.STYLE, p.getInt("style", 0));
        EditText custom = ui.field("例如，像朋友聊天一样，简短一点", 0);
        if (!speech) {
            custom.setSingleLine(false);
            custom.setMinLines(2);
            custom.setMaxLines(4);
            custom.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
            custom.setText(p.getString("custom", ""));
            custom.setVisibility(style.getSelectedItemPosition() == 5 ? View.VISIBLE : View.GONE);
            addControl(ui, translation, custom);
            ui.select(style, i -> custom.setVisibility(i == 5 ? View.VISIBLE : View.GONE));
        }
        Switch auto = speech ? null : ui.option(translation, "停顿后自动翻译", p.getBoolean("autoTranslate", true));
        if (!speech) {
            TextView privacy = explanation(ui, translation);
            Runnable describe = () -> privacy.setText(auto.isChecked()
                    ? "点「文A」输入中文。停顿 1.2 秒后，草稿和语气要求会发给翻译服务。"
                    : "在键盘点「文A」打字，点「翻译」时才会把草稿和语气要求发给翻译服务。");
            describe.run();
            auto.setOnCheckedChangeListener((v, on) -> describe.run());
            ui.note(translation, "译文填进聊天框，由你点发送。");
        }
        LinearLayout card = ui.card(body, speech ? "选择听写服务" : "连接翻译服务");
        int[] languages = {p.getInt("speechLangs", 3)};
        int original = p.getInt("provider", 0);
        String[] modelNames = {"Gemini 3 Flash", "DeepSeek Flash", "OpenAI · GPT-4o mini"};
        if (!speech) {
            for (int i = 0; i < modelNames.length; i++) {
                if (!Cloud.BASES[i].equals(slots.read(i, urlKey, Cloud.BASES[i]))
                        || !Cloud.MODELS[i].equals(slots.read(i, modelKey, Cloud.MODELS[i]))) {
                    modelNames[i] = Cloud.PROVIDERS[i] + " · 自定义";
                }
            }
        }
        Spinner provider = speech ? null : ui.options(card, modelNames, original);
        // An existing Whisper setup can predate the speech selector.
        int initial = p.getInt("speech", p.contains("voiceSecret") ? 0 : 1);
        int[] order={1,2,0,3,4};
        String[] channels=new String[order.length];
        int selected=0;
        for(int i=0;i<order.length;i++){
            if(order[i]==initial)selected=i;
            channels[i]=LiveSpeech.TYPES[order[i]];
        }
        channels[0]="腾讯混元 · Hy-ASR";
        channels[1]="豆包 · Seed-ASR";
        Spinner channel = speech ? ui.options(card,channels,selected) : null;
        TextView sendInfo = speech ? explanation(ui, card) : null;
        Switch second = speech ? ui.option(card, "再识别一次整句话", p.getBoolean("secondPass", true)) : null;
        TextView warning = speech ? explanation(ui, card) : null;
        if (speech) warning.setText("开启后，符合时长要求的录音会再次上传，可能额外收费。");
        TextView offline = speech ? VoiceSettings.offlineShortcut(ui) : null;
        if (speech) addControl(ui, card, offline);
        TextView keyHelp = explanation(ui, card);
        TextView guide=KeyGuide.link(ui);
        card.addView(guide,-1,-2);
        EditText appId = ui.field("AppID（纯数字）", 0);
        appId.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText identity = ui.field("SecretId", 0);
        EditText words = ui.field("个人热词，用逗号隔开，可留空", 0);
        if (speech) {
            addControl(ui, card, appId);
            addControl(ui, card, identity);
        }
        EditText base = ui.field("HTTPS 基础地址", InputType.TYPE_TEXT_VARIATION_URI);
        EditText model = ui.field("模型名称", 0);
        EditText token = ui.field("API Key", InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addControl(ui, card, token);
        LinearLayout more = new LinearLayout(ui);
        more.setOrientation(LinearLayout.VERTICAL);
        TextView address = explanation(ui, more);
        address.setText("接口地址");
        addControl(ui, more, base);
        TextView modelTitle = explanation(ui, more);
        modelTitle.setText("模型名称");
        addControl(ui, more, model);
        TextView details = ui.action("接口与模型", false, v -> {});
        addControl(ui, card, details);
        card.addView(more);
        Consumer<Boolean> expand = open -> {
            more.setVisibility(open ? View.VISIBLE : View.GONE);
            details.setText(open ? "收起接口设置  ︿" : "接口与模型  ﹀");
        };
        details.setOnClickListener(v -> expand.accept(more.getVisibility() != View.VISIBLE));
        Spinner services = speech ? channel : provider;
        IntConsumer showKey = index -> {
            boolean own = p.contains(slots.key(index, tokenKey));
            boolean inheritedDoubao = speech && index == 3 && !own && p.contains(slots.key(2, tokenKey));
            boolean inheritedTencent = speech && index == 4 && !own && p.contains(slots.key(1, tokenKey));
            boolean stored = own || inheritedDoubao || inheritedTencent;
            boolean tencent = speech && (index == 1 || index == 4);
            if (speech) offline.setVisibility(stored ? View.GONE : View.VISIBLE);
            guide.setVisibility(stored?View.GONE:View.VISIBLE);
            guide.setOnClickListener(v->KeyGuide.show(ui,speech,index,base.getText().toString()));
            token.setError(null);
            token.setHint(inheritedDoubao ? "留空复用豆包密钥"
                    : inheritedTencent ? "留空复用腾讯密钥"
                    : stored ? "留空保留原密钥"
                    : tencent ? "SecretKey" : "API Key");
            String help;
            if (stored) {
                help = "密钥已加密保存在本机。更换接口或账号需重新填写。";
            } else if (tencent) {
                help = "在腾讯云控制台获取 AppID 和访问密钥。以下三项必填。";
            } else if (speech && (index == 2 || index == 3)) {
                help = "在豆包语音控制台获取 API Key。旧版在下方填 Access Key，在「接口与模型」填 App Key。";
            } else {
                help = "请填写自己的 API Key。";
            }
            keyHelp.setText(speech ? help : help + "翻译和 AI 功能可能按用量收费。");
            clear.setVisibility(own ? View.VISIBLE : View.GONE);
            gap.setVisibility(clear.getVisibility());
        };
        if (speech) {
            LinearLayout settings = VoiceSettings.advanced(ui, body, "听写偏好与热词");
            ui.toggle(settings, "精简独立的语气词", "speechClean", false);
            ui.toggle(settings, "中文停顿补标点", "speechPunctuation", false);
            ui.note(settings, "默认保留原话。上屏后 5 秒内可撤回、切换标点或精简。");
            LinearLayout.LayoutParams identityParams=(LinearLayout.LayoutParams)identity.getLayoutParams();
            words.setSingleLine(false);
            words.setMinLines(2);
            words.setMaxLines(3);
            words.setHint("用逗号或换行分隔，可清空");
            words.setText(p.getString("hotwords", LiveSpeech.DEFAULT_WORDS));
            TextView caption = ui.label("个人热词 · 最多 20 个", 13, ui.subtleColor, false);
            settings.addView(caption);
            addControl(ui, settings, words);
            TextView voiceLangBtn = ui.action("", false, v -> {});
            Runnable syncVoiceLangs = () -> {
                int cnt = Integer.bitCount(languages[0] & ((1 << (Cloud.LANG.length - 1)) - 1));
                voiceLangBtn.setText(cnt > 0 ? "语音翻译语言 · 已选 " + cnt + " 种" : "语音翻译语言");
            };
            syncVoiceLangs.run();
            voiceLangBtn.setOnClickListener(v -> {
                String[] names = Arrays.copyOf(Cloud.LANG, Cloud.LANG.length - 1);
                int[] mask = {languages[0]};
                boolean[] checked = new boolean[names.length];
                for (int i = 0; i < checked.length; i++) checked[i] = (mask[0] & (1 << i)) != 0;
                ui.showDialog(new AlertDialog.Builder(ui).setTitle("语音翻译语言")
                        .setMultiChoiceItems(names, checked, (d, i, on) -> mask[0] = on ? mask[0] | (1 << i) : mask[0] & ~(1 << i))
                        .setPositiveButton("完成", (d, i) -> { languages[0] = mask[0]; syncVoiceLangs.run(); })
                        .setNegativeButton("取消", null).create());
            });
            addControl(ui, settings, voiceLangBtn);
            ui.note(settings, "语音翻译需先设置「文A 翻译」。");
            int[] shown = {-1};
            IntConsumer choose = i -> {
                if (i == shown[0]) return;
                shown[0] = i;
                boolean isTencent = i == 1 || i == 4;
                sendInfo.setText(i == 0 ? "停止后将录音发给所选服务，可能收费。"
                        : i == 3 ? "停止后将录音和热词发给豆包，可能收费。"
                        : isTencent ? "录音和热词实时发给腾讯，可能收费。"
                        : "录音和热词实时发给豆包，可能收费。");
                second.setVisibility(isTencent ? View.VISIBLE : View.GONE);
                warning.setVisibility(second.getVisibility());
                appId.setVisibility(isTencent ? View.VISIBLE : View.GONE);
                ((LinearLayout)identity.getParent()).removeView(identity);
                if(isTencent)card.addView(identity,card.indexOfChild(token),identityParams);
                else more.addView(identity,identityParams);
                identity.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
                identity.setHint(isTencent ? "SecretId" : "旧版 App Key");
                model.setHint(i == 2 || i == 3 ? "资源 ID" : "模型名称");
                base.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
                address.setVisibility(base.getVisibility());
                modelTitle.setText(i == 2 || i == 3 ? "资源 ID" : "模型名称");
                caption.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
                words.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
                token.setText("");
                appId.setError(null);
                identity.setError(null);
                base.setError(null);
                model.setError(null);
                // Only inherit another mode's identifiers along with its key.
                // An empty App Key is a valid binding for newer Doubao accounts.
                String ident = slots.read(i, "speechId", "");
                if (ident.isEmpty() && !p.contains(slots.key(i, tokenKey))) {
                    if (i == 3 && p.contains(slots.key(2, tokenKey))) ident = slots.read(2, "speechId", "");
                    if (i == 4 && p.contains(slots.key(1, tokenKey))) ident = slots.read(1, "speechId", "");
                }
                int split = isTencent ? ident.indexOf(':') : -1;
                appId.setText(split < 0 ? "" : ident.substring(0, split));
                identity.setText(ident.substring(split + 1));
                model.setText(slots.read(i, modelKey, LiveSpeech.MODELS[i]));
                base.setText(i == 0 ? slots.read(i, urlKey, Cloud.BASES[2]) : Cloud.BASES[2]);
                expand.accept((!isTencent && i!=0 && identity.length()>0) || (i == 0 && !Cloud.BASES[2].contentEquals(base.getText()))
                        || !LiveSpeech.MODELS[i].contentEquals(model.getText()));
                showKey.accept(i);
            };
            choose.accept(initial);
            ui.select(channel, i -> choose.accept(order[i]));
        } else {
            int[] previous = {-1};
            IntConsumer choose = i -> {
                if (i == previous[0]) return;
                previous[0] = i;
                base.setError(null);
                model.setError(null);
                base.setText(slots.read(i, urlKey, Cloud.BASES[i]));
                model.setText(slots.read(i, modelKey, Cloud.MODELS[i]));
                expand.accept(!Cloud.BASES[i].contentEquals(base.getText())
                        || !Cloud.MODELS[i].contentEquals(model.getText()));
                token.setText("");
                showKey.accept(i);
            };
            choose.accept(original);
            ui.select(provider, choose);
            LinearLayout aiHub = ui.card(body, "更多 AI 功能");
            aiHub.setTag("reply");
            ui.toggle(aiHub, "选中或复制后显示「怎么回」", "aiReply", true);
            ui.note(aiHub, "点「怎么回」将这段话发给 AI，用对方的语言生成三条回复。选中文字也能润色、精简或翻译。");
            addControl(ui, aiHub, ui.action("AI 一句话定制", false, v -> ui.openAiCustomize()));
            ui.note(aiHub, "用已保存的翻译服务生成键盘皮肤、翻译语气或快捷短语。");
        }
        buttons.setBackgroundColor(ui.cardColor);
        buttons.setPadding(body.getPaddingLeft(), ui.dp(10), body.getPaddingRight(), ui.dp(12));
        TextView save = ui.action("保存并启用", true, v -> {});
        clear.setOnClickListener(v -> {
            int index = speech ? order[services.getSelectedItemPosition()] : services.getSelectedItemPosition();
            String label = speech ? LiveSpeech.TYPES[index] : Cloud.PROVIDERS[index];
            ui.showDialog(new AlertDialog.Builder(ui).setTitle("移除 " + label + " 的密钥？")
                    .setMessage("其他服务的密钥会保留。").setNegativeButton("取消", null)
                    .setPositiveButton("移除", (dialog, n) -> {
                        p.edit().remove(slots.key(index, tokenKey)).apply();
                        token.setText("");
                        showKey.accept(index);
                        Toast.makeText(ui, "已清除该服务的密钥", 0).show();
                    }).create());
        });
        save.setMinHeight(ui.dp(48));
        clear.setMinHeight(ui.dp(48));
        buttons.addView(save, new LinearLayout.LayoutParams(0, -2, 1));
        buttons.addView(gap, ui.dp(10), 1);
        buttons.addView(clear, new LinearLayout.LayoutParams(0, -2, 1));
        save.setOnClickListener(v -> {
            if(speech && DictionaryStore.downloading()){
                Toast.makeText(ui,"请先完成或取消下载",0).show();return;
            }
            int mode = speech ? order[channel.getSelectedItemPosition()] : 0;
            String id = mode == 0 ? "" : identity.getText().toString().trim();
            if (mode == 1 || mode == 4) {
                String number = appId.getText().toString().trim();
                if (!number.matches("[0-9]+")) {
                    appId.requestFocus();
                    appId.setError("请输入数字 AppID");
                    return;
                }
                if (!id.matches("[A-Za-z0-9_-]+")) {
                    identity.requestFocus();
                    identity.setError("请检查 SecretId");
                    return;
                }
                id = number + ":" + id;
            } else if ((mode == 2 || mode == 3) && !id.matches("[A-Za-z0-9._-]*")) {
                expand.accept(true);
                identity.requestFocus();
                identity.setError("请检查 App Key");
                return;
            }
            String url;
            try { url = mode == 0 ? Cloud.endpoint(base.getText().toString()) : "wss://" + LiveSpeech.HOSTS[mode] + "/" + id; }
            catch (Exception invalid) {
                expand.accept(true);
                base.requestFocus();
                base.setError("请输入 HTTPS 基础地址");
                return;
            }
            String key = token.getText().toString().trim();
            String name = model.getText().toString().trim();
            if (name.isEmpty() || name.contains("\n") || name.contains("\r")) {
                expand.accept(true);
                model.requestFocus();
                model.setError(mode == 2 || mode == 3 ? "请输入资源 ID" : "请输入模型名称");
                return;
            }
            if (!speech && provider.getSelectedItemPosition() == 0 && !name.matches("[A-Za-z0-9_.-]+")) {
                expand.accept(true);
                model.requestFocus();
                model.setError("请填写 Gemini 模型 ID，无需 models/ 前缀");
                return;
            }
            int index = speech ? order[services.getSelectedItemPosition()] : services.getSelectedItemPosition();
            String savedSecret = slots.read(index, tokenKey, null);
            String savedUrl = slots.read(index, urlKey, "");
            if (speech && mode == 3 && savedSecret == null) {
                savedSecret = slots.read(2, tokenKey, null);
                savedUrl = slots.read(2, urlKey, "");
            } else if (speech && mode == 4 && savedSecret == null) {
                savedSecret = slots.read(1, tokenKey, null);
                savedUrl = slots.read(1, urlKey, "");
            }
            final String stored = savedSecret;
            String keyName = mode == 1 || mode == 4 ? "SecretKey"
                    : (mode == 2 || mode == 3) && !id.isEmpty() ? "Access Key" : "API Key";
            if (key.isEmpty() && (stored == null || !url.equals(savedUrl))) {
                token.requestFocus();
                token.setError((stored == null ? "请填写 " : "接口或账号已更换，请重新填写 ") + keyName);
                return;
            }
            if (!key.isEmpty() && !key.matches("[!-~]+")) {
                token.requestFocus();
                token.setError(keyName + " 不能包含空格或非 ASCII 字符");
                return;
            }
            SharedPreferences.Editor editor = p.edit().putString(urlKey, url).putString(modelKey, name);
            if (speech) {
                if (mode > 0 && !name.matches("[A-Za-z0-9._-]+")) {
                    expand.accept(true);
                    model.requestFocus();
                    model.setError("请检查模型或资源 ID");
                    return;
                }
                if (mode != 0) {
                    try { editor.putString("hotwords", Hotwords.normalize(words.getText().toString(), true)); }
                    catch (IllegalArgumentException invalid) {
                        words.requestFocus();
                        words.setError(invalid.getMessage());
                        return;
                    }
                }
                editor.putBoolean(OfflineVoice.KEY,false).putBoolean("offlinePolish",false).putInt("speech", mode).putString("speechId", id).putInt("speechLangs", languages[0]);
                if (mode == 1 || mode == 4) editor.putBoolean("secondPass", second.isChecked());
            } else {
                editor.putInt("provider", provider.getSelectedItemPosition())
                        .putInt("language", lang.getSelectedItemPosition())
                        .putInt("style", style.getSelectedItemPosition())
                        .putString("custom", custom.getText().toString())
                        .putBoolean("autoTranslate", auto.isChecked());
            }
            slots.activate(editor, index);
            save.setEnabled(false);
            clear.setEnabled(false);
            new Thread(() -> {
                boolean success = false;
                try {
                    editor.putString(tokenKey, key.isEmpty() ? stored : Cloud.seal(key, url));
                    success = editor.commit();
                } catch (Exception ignored) {}
                boolean ok = success;
                ui.runOnUiThread(() -> {
                    if (ui.isDestroyed() || ui.isFinishing()) return;
                    save.setEnabled(true);
                    clear.setEnabled(true);
                    if (ok) { token.setText(""); ui.finish(); }
                    Toast.makeText(ui, ok ? (speech?"已保存，长按空格开始听写":"已保存，在键盘点「文A」试译") : "无法保存，请检查设备密钥库", 0).show();
                });
            }).start();
        });
        if(speech)ui.refreshOffline=()->save.setEnabled(!DictionaryStore.downloading());
        return buttons;
    }
}
