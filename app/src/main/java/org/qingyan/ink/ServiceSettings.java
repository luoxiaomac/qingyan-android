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

    static LinearLayout build(MainActivity ui, LinearLayout body, boolean speech) {
        SharedPreferences p = Cloud.prefs(ui);
        Slots slots = new Slots(p, speech);
        LinearLayout buttons = new LinearLayout(ui);
        String urlKey = speech ? "voiceBase" : "base";
        String modelKey = speech ? "voiceModel" : "model";
        String tokenKey = speech ? "voiceSecret" : "secret";
        if (!speech) {
            LinearLayout aiHub = ui.card(body, "AI 快捷能力");
            LinearLayout.LayoutParams aiBtnLp = new LinearLayout.LayoutParams(-1, ui.dp(46));
            aiBtnLp.topMargin = ui.dp(4);
            aiHub.addView(ui.action("AI 一句话定制（皮肤 / 人设 / 短语）", true, v -> ui.openAiCustomize()), aiBtnLp);
            ui.toggle(aiHub, "选中 / 复制 · AI 怎么回", "aiReply", true);
            ui.note(aiHub, "配置下方大模型后自动解锁：选中润色/精简/翻译、语音 5 秒一键润色、刷 X 复制推文或选字出 3 条回复。");
        }
        if (speech) {
            LinearLayout local = ui.card(body, "离线听写");
            Switch offline = ui.option(local, "使用离线中文", OfflineVoice.enabled(p));
            TextView status = ui.label("", 13, ui.subtleColor, false);
            local.addView(status);
            android.widget.ProgressBar voiceProg = new android.widget.ProgressBar(ui, null, android.R.attr.progressBarStyleHorizontal);
            local.addView(voiceProg, -1, ui.dp(18));
            TextView voiceAction = ui.action("一键下载离线语音模型（约 228 MiB）", true, v -> {
                if (DictionaryStore.downloading()) return;
                if (OfflineVoice.hasLocalModel(ui)) {
                    ui.showDialog(new AlertDialog.Builder(ui).setTitle("移除离线语音模型？")
                            .setMessage("只删除已下载的模型文件，可随时重新下载。")
                            .setNegativeButton("取消", null)
                            .setPositiveButton("移除", (d, w) -> {
                                OfflineVoice.removeLocalModel(ui);
                                if (!OfflineVoice.hasExtension(ui))
                                    p.edit().putBoolean(OfflineVoice.KEY, false).apply();
                                ui.recreate();
                            }).create());
                    return;
                }
                int m = PackSources.mirror(ui);
                try {
                    DictionaryStore.download(ui, new PackDownload(PackSources.VOICE.urlsForMirror(m), PackSources.VOICE.sha256));
                } catch (PackDownload.Failure err) {
                    Toast.makeText(ui, err.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
            LinearLayout.LayoutParams valp = new LinearLayout.LayoutParams(-1, ui.dp(46));
            valp.topMargin = ui.dp(8);
            local.addView(voiceAction, valp);
            TextView voiceCancel = ui.action("取消下载", false, v -> DictionaryStore.cancel());
            LinearLayout.LayoutParams vclp = new LinearLayout.LayoutParams(-1, ui.dp(42));
            vclp.topMargin = ui.dp(6);
            local.addView(voiceCancel, vclp);
            TextView probeBtn = ui.action("离线自检（不使用麦克风）",false,v->{
                v.setEnabled(false);
                status.setText("正在测试离线模型…");
                OfflineVoice.probe(ui,result->{status.setText(result);v.setEnabled(true);});
            });
            LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(-1, ui.dp(44));
            pblp.topMargin = ui.dp(8);
            local.addView(probeBtn, pblp);
            boolean[] wasLocal = {OfflineVoice.installed(ui)};
            ui.refreshOffline = () -> {
                boolean installed = OfflineVoice.installed(ui);
                boolean hasLocal = OfflineVoice.hasLocalModel(ui);
                boolean fetching = DictionaryStore.downloading();
                offline.setEnabled(installed || offline.isChecked());
                voiceProg.setVisibility(fetching ? View.VISIBLE : View.GONE);
                voiceCancel.setVisibility(fetching ? View.VISIBLE : View.GONE);
                voiceCancel.setEnabled(DictionaryStore.cancellable());
                if (fetching) {
                    int pct = DictionaryStore.percent();
                    voiceProg.setIndeterminate(pct < 0);
                    voiceProg.setProgress(pct);
                    status.setText(DictionaryStore.progress());
                    voiceAction.setVisibility(View.GONE);
                    probeBtn.setVisibility(View.GONE);
                } else {
                    if (!wasLocal[0] && installed && OfflineVoice.enabled(p)) {
                        wasLocal[0] = true;
                        ui.recreate();
                        return;
                    }
                    wasLocal[0] = installed;
                    voiceAction.setVisibility(View.VISIBLE);
                    voiceAction.setText(hasLocal ? "移除已下载的离线语音模型"
                            : "一键下载离线语音模型（约 228 MiB）");
                    voiceAction.setEnabled(true);
                    probeBtn.setVisibility(installed ? View.VISIBLE : View.GONE);
                    status.setText(installed && !OfflineVoice.supportsTerms(ui)
                            ? "离线听写已安装，更新扩展至第 2 版或下载内置模型后可使用离线热词。"
                            : installed ? "已就绪 · 最长 60 秒，边说边预览，停止后定稿。无需密钥，不自动转云端。"
                            : "未安装 · 点击下方按钮自动选择国内镜像（hf-mirror）下载，失败自动切官方源，SHA-256 校验。");
                }
            };
            offline.setOnCheckedChangeListener((v, checked) -> {
                p.edit().putBoolean(OfflineVoice.KEY, checked).apply();
                ui.recreate();
            });
            ui.refreshOffline.run();
            if (OfflineVoice.enabled(p)) {
                ui.toggle(local, "自动标点与数字规整", "offlineItn", true);
                ui.note(local, "预览保持原样，定稿时补逗号、句号和数字写法。句尾标点仍由下面的开关处理。");
                ui.toggle(local, "优先识别「轻言输入法」", "offlineName", true);
                ui.toggle(local, "听写去掉末尾标点", "trimSpeechEnd", true);
                EditText hints = ui.field("离线热词，例如公司名、地名", 0);
                hints.setText(p.getString("offlineTerms", ""));
                local.addView(hints);
                ui.note(local, "仅本机使用，逗号分隔，最多 20 个词，每个 3–10 个汉字。生僻字和多音字可能不生效。");
                local.addView(ui.action("保存离线热词", false, v -> {
                    try {
                        String value=Hotwords.offline(hints.getText().toString());
                        p.edit().putString("offlineTerms",value).apply();
                        hints.setText(value);
                        Toast.makeText(ui,value.isEmpty()?"已清空离线热词":"已保存，下次听写生效",0).show();
                    } catch(IllegalArgumentException invalid) {
                        hints.setError(invalid.getMessage());
                    }
                }));
                EditText choices = ui.field("点选改词，例如 轻言，会员=混元", 0);
                choices.setText(p.getString("offlineChoices", ""));
                local.addView(choices);
                ui.note(local, "两字专名按同音提示，也可填 原词=目标词。逗号分隔，听写后点选才替换。");
                local.addView(ui.action("保存改词提示", false, v -> {
                    try {
                        String value=VoiceHints.normalize(choices.getText().toString());
                        p.edit().putString("offlineChoices",value).apply();
                        choices.setText(value);
                        Toast.makeText(ui,value.isEmpty()?"已清空提示":"已保存，下次听写生效",0).show();
                    } catch(IllegalArgumentException invalid) {
                        choices.setError(invalid.getMessage());
                    }
                }));
                ui.note(local, "关闭离线听写可回到原来的云端设置。");
                return null;
            }
        }
        LinearLayout card = ui.card(body, speech ? "识别服务" : "大模型与翻译接口");
        Switch auto = speech ? null : new Switch(ui);
        Switch second = speech ? new Switch(ui) : null;
        int[] languages = {p.getInt("speechLangs", 3)};
        int original = p.getInt("provider", 0);
        String[] modelNames = {"Gemini 3 Flash", "DeepSeek Flash", "OpenAI · GPT-4o mini"};
        boolean customModel = !speech && (!Cloud.BASES[original].equals(p.getString("base", Cloud.BASES[original]))
                || !Cloud.MODELS[original].equals(p.getString("model", Cloud.MODELS[original])));
        if (customModel) modelNames[original] = Cloud.PROVIDERS[original] + " · 自定义";
        Spinner provider = speech ? null : ui.options(card, modelNames, original);
        int initial = p.getInt("speech", 0);
        Spinner channel = speech ? ui.options(card, LiveSpeech.TYPES, initial) : null;
        EditText appId = ui.field("AppID", 0);
        appId.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText identity = ui.field("SecretId", 0);
        // Preserve the existing AppID:SecretId binding used for encrypted keys.
        String savedId = p.getString("speechId", "");
        int colon = initial == 1 ? savedId.indexOf(':') : -1;
        String savedApp = colon < 0 ? "" : savedId.substring(0, colon);
        String savedIdentity = savedId.substring(colon + 1);
        EditText words = ui.field("个人热词，用逗号隔开，可留空", 0);
        if (speech) {
            appId.setText(savedApp);
            identity.setText(savedIdentity);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, ui.dp(48));
            fp.topMargin = ui.dp(8);
            card.addView(appId, new LinearLayout.LayoutParams(fp));
            card.addView(identity, fp);
        }
        EditText base = ui.field("HTTPS 基础地址", InputType.TYPE_TEXT_VARIATION_URI);
        base.setText(p.getString(urlKey, Cloud.BASES[speech ? 2 : original]));
        EditText model = ui.field("模型名称", 0);
        model.setText(p.getString(modelKey, speech ? "whisper-1" : Cloud.MODELS[original]));
        EditText token = ui.field(p.contains(tokenKey) ? "已加密保存 · 留空保留" : "API Key",
                InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout more = new LinearLayout(ui);
        more.setOrientation(LinearLayout.VERTICAL);
        for (EditText e : new EditText[]{token, base, model}) {
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, ui.dp(48));
            fp.topMargin = ui.dp(8);
            (e == token ? card : more).addView(e, fp);
        }
        LinearLayout settings = ui.card(body, speech ? "语音偏好" : "翻译偏好");
        if (speech) {
            ui.toggle(settings, "精简独立的语气词", "speechClean", false);
            ui.toggle(settings, "听写去掉末尾标点", "trimSpeechEnd", true);
            ui.toggle(settings, "中文停顿补标点", "speechPunctuation", false);
            ui.note(settings, "默认保留原话。上屏后 3 秒内可撤回、切换标点或精简。");
        }
        TextView details = ui.action("接口与模型", false, v -> {});
        card.addView(new View(ui), 1, ui.dp(8));
        card.addView(details, -1, ui.dp(46));
        card.addView(more);
        Consumer<Boolean> expand = open -> {
            more.setVisibility(open ? View.VISIBLE : View.GONE);
            details.setText(open ? "收起接口设置  ︿" : "接口与模型  ﹀");
        };
        details.setOnClickListener(v -> expand.accept(more.getVisibility() != View.VISIBLE));
        Spinner services = speech ? channel : provider;
        IntConsumer showKey = index -> {
            boolean stored = p.contains(slots.key(index, tokenKey));
            token.setHint(stored ? "已加密保存 · 留空保留" : speech && index == 1 ? "SecretKey" : "API Key");
            for (int n = 1; n < buttons.getChildCount(); n++)
                buttons.getChildAt(n).setVisibility(stored ? View.VISIBLE : View.GONE);
        };
        if (speech) {
            TextView address = ui.label("接口地址", 13, ui.subtleColor, true);
            TextView modelTitle = ui.label("模型名称", 13, ui.subtleColor, true);
            address.setPadding(0, ui.dp(12), 0, 0);
            modelTitle.setPadding(0, ui.dp(12), 0, 0);
            more.addView(address, 0);
            more.addView(modelTitle, 2);
            TextView sendInfo = ui.label("", 13, ui.subtleColor, false);
            sendInfo.setPadding(0, ui.dp(10), 0, ui.dp(12));
            card.addView(sendInfo);
            words.setSingleLine(false);
            words.setMaxLines(3);
            words.setHint("用逗号或换行分隔，可清空");
            words.setText(p.getString("hotwords", LiveSpeech.DEFAULT_WORDS));
            TextView caption = ui.label("个人热词 · 最多 20 个", 13, ui.subtleColor, false);
            settings.addView(caption);
            LinearLayout.LayoutParams wordParams = new LinearLayout.LayoutParams(-1, ui.dp(68));
            wordParams.setMargins(0, ui.dp(6), 0, ui.dp(12));
            settings.addView(words, wordParams);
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
                ui.showDialog(new AlertDialog.Builder(ui).setTitle("语音翻译 · 需配置 AI 与翻译")
                        .setMultiChoiceItems(names, checked, (d, i, on) -> mask[0] = on ? mask[0] | (1 << i) : mask[0] & ~(1 << i))
                        .setPositiveButton("完成", (d, i) -> { languages[0] = mask[0]; syncVoiceLangs.run(); })
                        .setNegativeButton("取消", null).create());
            });
            settings.addView(voiceLangBtn, -1, ui.dp(48));

            second.setText("整句复识");
            second.setTextSize(15);
            second.setTextColor(ui.textColor);
            second.setChecked(p.getBoolean("secondPass", true));
            settings.addView(second, -1, ui.dp(48));
            TextView warning = ui.label("额外上传一次录音，可能产生费用。", 13, ui.subtleColor, false);
            settings.addView(warning);
            int[] shown = {initial};
            IntConsumer choose = i -> {
                sendInfo.setText(i == 0 ? "停止后上传录音。" : "录音时实时发送音频。");
                second.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
                warning.setVisibility(second.getVisibility());
                appId.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
                identity.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
                identity.setHint(i == 1 ? "SecretId" : "旧版 App Key · 新版留空");
                model.setHint(i == 2 ? "资源 ID" : "模型名称");
                base.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
                address.setVisibility(base.getVisibility());
                modelTitle.setText(i == 2 ? "资源 ID" : "模型名称");
                caption.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
                words.setVisibility(i == 0 ? View.GONE : View.VISIBLE);
                if (i != shown[0]) {
                    token.setText("");
                    String ident = slots.read(i, "speechId", "");
                    int split = i == 1 ? ident.indexOf(':') : -1;
                    appId.setText(split < 0 ? "" : ident.substring(0, split));
                    identity.setText(ident.substring(split + 1));
                    model.setText(slots.read(i, modelKey, LiveSpeech.MODELS[i]));
                    base.setText(i == 0 ? slots.read(i, urlKey, Cloud.BASES[2]) : Cloud.BASES[2]);
                    shown[0] = i;
                }
                expand.accept((i == 0 && !Cloud.BASES[2].contentEquals(base.getText()))
                        || !LiveSpeech.MODELS[i].contentEquals(model.getText()));
                showKey.accept(i);
            };
            choose.accept(initial);
            ui.select(channel, i -> { if (i != shown[0]) choose.accept(i); });
        }
        Spinner lang = speech ? null : ui.preference(settings, "目标语言", Cloud.LANG, p.getInt("language", 1));
        Spinner style = speech ? null : ui.preference(settings, "翻译风格", Cloud.STYLE, p.getInt("style", 0));
        EditText custom = ui.field("自定义风格说明", 0);
        if (!speech) {
            for (int i = 0; i < 2; i++) {
                TextView title = ui.label(i == 0 ? "接口地址" : "模型名称", 13, ui.subtleColor, true);
                title.setPadding(0, ui.dp(12), 0, 0);
                more.addView(title, i * 2);
            }
            expand.accept(customModel);
            auto.setText("停顿后自动翻译上屏");
            auto.setTextSize(15);
            auto.setTextColor(ui.textColor);
            auto.setChecked(p.getBoolean("autoTranslate", true));
            settings.addView(auto, -1, ui.dp(48));
            TextView privacy = ui.label("文A 中停顿 1.2 秒后，草稿会发给翻译服务。", 13, ui.subtleColor, false);
            settings.addView(privacy);
            Runnable describe = () -> privacy.setText(auto.isChecked()
                    ? "文A 中停顿 1.2 秒后，草稿会发给翻译服务。"
                    : "仅点翻译时发送草稿给所选服务。");
            describe.run();
            auto.setOnCheckedChangeListener((v, on) -> describe.run());
            custom.setSingleLine(false);
            custom.setMaxLines(4);
            custom.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
            custom.setText(p.getString("custom", ""));
            custom.setVisibility(style.getSelectedItemPosition() == 5 ? View.VISIBLE : View.GONE);
            settings.addView(custom, settings.indexOfChild(auto), new LinearLayout.LayoutParams(-1, ui.dp(92)));
            ui.select(style, i -> custom.setVisibility(i == 5 ? View.VISIBLE : View.GONE));
            int[] previous = {original};
            ui.select(provider, i -> {
                if (i == previous[0]) return;
                previous[0] = i;
                base.setText(slots.read(i, urlKey, Cloud.BASES[i]));
                model.setText(slots.read(i, modelKey, Cloud.MODELS[i]));
                expand.accept(!Cloud.BASES[i].contentEquals(base.getText())
                        || !Cloud.MODELS[i].contentEquals(model.getText()));
                token.setText("");
                showKey.accept(i);
            });
        }
        buttons.setBackgroundColor(ui.cardColor);
        buttons.setPadding(body.getPaddingLeft(), ui.dp(10), body.getPaddingRight(), ui.dp(12));
        TextView save = ui.action("保存并启用", true, v -> {});
        TextView clear = ui.action("清除密钥", false, v -> {
            int index = services.getSelectedItemPosition();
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
        buttons.addView(save, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        buttons.addView(new View(ui), ui.dp(10), 1);
        buttons.addView(clear, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        clear.setVisibility(p.contains(tokenKey) ? View.VISIBLE : View.GONE);
        buttons.getChildAt(1).setVisibility(clear.getVisibility());
        save.setOnClickListener(v -> {
            int mode = speech ? channel.getSelectedItemPosition() : 0;
            String id = mode == 0 ? "" : identity.getText().toString().trim();
            if (mode == 1) {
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
            } else if (mode == 2 && !id.matches("[A-Za-z0-9._-]*")) {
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
                model.setError("请输入模型名称");
                return;
            }
            if (!speech && provider.getSelectedItemPosition() == 0 && !name.matches("[A-Za-z0-9_.-]+")) {
                expand.accept(true);
                model.requestFocus();
                model.setError("请填写 Gemini 模型 ID，无需 models/ 前缀");
                return;
            }
            int index = services.getSelectedItemPosition();
            String stored = slots.read(index, tokenKey, null);
            if (key.isEmpty() && (stored == null || !url.equals(slots.read(index, urlKey, "")))) {
                token.requestFocus();
                token.setError(mode == 1 ? "请填写 SecretKey" : "请填写该接口的 API Key");
                return;
            }
            if (!key.isEmpty() && !key.matches("[!-~]+")) {
                token.requestFocus();
                token.setError(mode == 1 ? "SecretKey 不能包含空格或非 ASCII 字符" : "API Key 不能包含空格或非 ASCII 字符");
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
                editor.putInt("speech", mode).putString("speechId", id).putInt("speechLangs", languages[0]);
                if (mode == 1) editor.putBoolean("secondPass", second.isChecked());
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
                    Toast.makeText(ui, ok ? "配置已保存" : "无法保存，请检查设备密钥库", 0).show();
                });
            }).start();
        });
        return buttons;
    }
}
