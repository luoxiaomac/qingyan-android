// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** Dictionary, grammar model, and 4M neural reranker management UI for MainActivity. */
final class PackSettings {
    private static volatile boolean neuralBusy;
    private final MainActivity ui;
    private final Starter starter;
    private TextView status, mirrorBtn, quickAllBtn, openPack, neuralImportBtn;
    private TextView dictBadge, neuralBadge, gramBadge, voiceBadge;
    private TextView dictBtn, neuralBtn, gramBtn, voiceBtn;
    private TextView download, cancel, transfer, customLink;
    private EditText address, hash;
    private ProgressBar progress;
    private boolean storeBusy, showResult;
    private boolean hasExternal, hasGrammar;

    PackSettings(MainActivity ui, Starter starter) {
        this.ui = ui;
        this.starter = starter;
    }

    private String packTitle(String summary) {
        return Cloud.prefs(ui).getBoolean("neural", false) ? summary + "  /  4M" : summary;
    }

    private void refreshRowStates() {
        boolean hasNeural = Cloud.prefs(ui).getBoolean("neural", false);
        boolean busy = storeBusy || neuralBusy || DictionaryStore.downloading();

        if (dictBadge != null) {
            dictBadge.setText(hasExternal ? "正在使用外部词典" : "内置 82,592 条词语与读音");
            dictBadge.setTextColor(hasExternal ? ui.accentColor : ui.subtleColor);
            dictBtn.setText(hasExternal ? "管理" : "下载");
            dictBtn.setEnabled(!busy);
            dictBtn.setAlpha(busy ? .45f : 1f);
        }
        if (neuralBadge != null) {
            neuralBadge.setText(hasNeural ? "已启用" : "未安装");
            neuralBadge.setTextColor(hasNeural ? ui.accentColor : ui.subtleColor);
            neuralBtn.setText(hasNeural ? "移除" : "下载");
            neuralBtn.setEnabled(!busy);
            neuralBtn.setAlpha(busy ? .45f : 1f);
        }
        if (gramBadge != null) {
            gramBadge.setText(hasGrammar ? "已启用" : "未安装");
            gramBadge.setTextColor(hasGrammar ? ui.accentColor : ui.subtleColor);
            gramBtn.setText(hasGrammar ? "移除" : "下载");
            gramBtn.setEnabled(!busy);
            gramBtn.setAlpha(busy ? .45f : 1f);
        }
        if (voiceBadge != null) {
            boolean hasLocalVoice = OfflineVoice.hasLocalModel(ui);
            boolean hasVoice = OfflineVoice.installed(ui);
            voiceBadge.setText(hasLocalVoice ? "已下载并就绪" : (hasVoice ? "已由扩展提供" : "未安装"));
            voiceBadge.setTextColor(hasVoice ? ui.accentColor : ui.subtleColor);
            voiceBtn.setText(hasLocalVoice ? "移除" : "下载");
            voiceBtn.setEnabled(!busy);
            voiceBtn.setAlpha(busy ? .45f : 1f);
        }
        if (quickAllBtn != null) {
            boolean allDone = hasExternal && hasNeural && hasGrammar;
            quickAllBtn.setText(allDone ? "大词典 · 4M · 万象已全部满血启用" : "一键补齐缺少的增强包");
            quickAllBtn.setEnabled(!busy && !allDone);
            quickAllBtn.setAlpha((!busy && !allDone) ? 1f : .5f);
        }
        if (mirrorBtn != null) {
            mirrorBtn.setText("下载线路：" + PackSources.MIRROR_LABELS[PackSources.mirror(ui)] + "  ▾");
            mirrorBtn.setEnabled(!busy);
            mirrorBtn.setAlpha(busy ? .5f : 1f);
        }
        if (openPack != null) {
            openPack.setEnabled(!busy);
            openPack.setAlpha(busy ? .5f : 1f);
        }
        if (neuralImportBtn != null) {
            neuralImportBtn.setEnabled(!busy);
            neuralImportBtn.setAlpha(busy ? .5f : 1f);
        }
    }

    void refreshNeuralLabel() {
        refreshRowStates();
    }

    void refreshNeuralState() {
        refreshRowStates();
        if (!storeBusy && !DictionaryStore.downloading() && status != null)
            status.setText(packTitle(DictionaryStore.current()));
    }

    void changeNeural(Uri uri) {
        if (neuralBusy || DictionaryStore.downloading()) {
            Toast.makeText(ui, "请等待当前操作完成再导入", Toast.LENGTH_SHORT).show();
            return;
        }
        neuralBusy = true;
        refreshRowStates();
        new Thread(() -> {
            boolean ok = Neural.change(ui.getApplicationContext(), uri);
            ui.runOnUiThread(() -> {
                neuralBusy = false;
                if (ui.isDestroyed()) return;
                refreshRowStates();
                if (ok && !storeBusy && !DictionaryStore.downloading() && status != null)
                    status.setText(packTitle(DictionaryStore.current()));
                Toast.makeText(ui, ok ? (uri == null ? "已移除 4M 模型" : "4M 模型已启用")
                        : "请确认文件可读且版本匹配", Toast.LENGTH_LONG).show();
            });
        }, "optional-model").start();
    }

    void importFiles(Uri[] files) {
        showResult = false;
        if (!DictionaryStore.change(ui, files, -1))
            Toast.makeText(ui, "请等待当前操作完成再导入", Toast.LENGTH_SHORT).show();
    }

    void onStatus(String text, boolean busy, boolean external, boolean grammar) {
        storeBusy = busy;
        hasExternal = external;
        hasGrammar = grammar;
        boolean fetching = DictionaryStore.downloading();
        if (fetching) showResult = true;
        else if (busy) showResult = false;

        String summary = fetching || showResult ? DictionaryStore.current() : text;
        if (status != null) status.setText(packTitle(summary));
        refreshRowStates();

        if (transfer != null) {
            transfer.setVisibility(showResult ? View.VISIBLE : View.GONE);
            transfer.setText(text);
        }
        if (download != null) {
            download.setVisibility(!fetching && customLink.isSelected() ? View.VISIBLE : View.GONE);
            download.setEnabled(!busy);
            download.setAlpha(busy ? .45f : 1f);
        }
        if (address != null) {
            address.setEnabled(!busy);
            hash.setEnabled(!busy);
            customLink.setVisibility(fetching ? View.GONE : View.VISIBLE);
            address.setVisibility(!fetching && customLink.isSelected() ? View.VISIBLE : View.GONE);
            hash.setVisibility(address.getVisibility());
        }
        if (cancel != null) {
            cancel.setVisibility(fetching ? View.VISIBLE : View.GONE);
            cancel.setEnabled(DictionaryStore.cancellable());
        }
        if (progress != null) {
            progress.setVisibility(fetching ? View.VISIBLE : View.GONE);
            progress.setIndeterminate(DictionaryStore.percent() < 0);
            progress.setProgress(DictionaryStore.percent());
        }
    }

    private void confirmRemoval(String title, Runnable remove) {
        ui.showDialog(new AlertDialog.Builder(ui).setTitle(title).setMessage("只移除轻言保存的副本，原文件不受影响。")
                .setNegativeButton("取消", null).setPositiveButton("移除", (d, i) -> remove.run()).create());
    }

    private void downloadPreset(PackSources preset) {
        int m = PackSources.mirror(ui);
        try { DictionaryStore.download(ui, new PackDownload(preset.urlsForMirror(m), preset.sha256)); }
        catch (PackDownload.Failure err) { Toast.makeText(ui, err.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private TextView[] addPackRow(LinearLayout parent, PackSources preset, Runnable onAction) {
        LinearLayout row = new LinearLayout(ui);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, ui.dp(10), 0, ui.dp(10));

        LinearLayout info = new LinearLayout(ui);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(ui.label(preset.label, 14, ui.textColor, true));
        info.addView(ui.label(preset.desc, 12, ui.subtleColor, false));
        TextView badge = ui.label("", 12, ui.subtleColor, true);
        badge.setPadding(0, ui.dp(2), 0, 0);
        info.addView(badge);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        TextView btn = ui.action("下载", false, v -> onAction.run());
        btn.setTextSize(13);
        btn.setPadding(ui.dp(14), 0, ui.dp(14), 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, ui.dp(38));
        blp.leftMargin = ui.dp(10);
        row.addView(btn, blp);

        parent.addView(row);
        return new TextView[]{ badge, btn };
    }

    void build(LinearLayout root) {
        LinearLayout body = ui.card(root, "离线增强包（一键满血）");
        status = ui.label("", 14, ui.textColor, true);
        status.setPadding(ui.dp(2), ui.dp(4), 0, ui.dp(8));
        body.addView(status);

        mirrorBtn = ui.action("", false, v -> {
            int cur = PackSources.mirror(ui);
            String[] opts = new String[PackSources.MIRROR_LABELS.length];
            for (int i = 0; i < opts.length; i++)
                opts[i] = PackSources.MIRROR_LABELS[i] + (i == cur ? "  ✓" : "");
            ui.showDialog(DialogStyle.menu(ui, "默认下载线路", opts, which -> {
                PackSources.setMirror(ui, which);
                refreshRowStates();
            }));
        });
        mirrorBtn.setTextSize(13);
        body.addView(mirrorBtn, -1, ui.dp(44));

        quickAllBtn = ui.action("一键补齐缺少的增强包", true, v -> starter.choose(ui));
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(-1, ui.dp(48));
        qlp.topMargin = ui.dp(10);
        body.addView(quickAllBtn, qlp);

        transfer = ui.label("", 13, ui.accentColor, true);
        transfer.setPadding(0, ui.dp(8), 0, 0);
        body.addView(transfer);
        progress = new ProgressBar(ui, null, android.R.attr.progressBarStyleHorizontal);
        body.addView(progress, -1, ui.dp(20));
        cancel = ui.action("取消下载", false, v -> DictionaryStore.cancel());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, ui.dp(44));
        clp.topMargin = ui.dp(6);
        body.addView(cancel, clp);

        TextView[] d = addPackRow(body, PackSources.DICT, () -> {
            if (!hasExternal) {
                downloadPreset(PackSources.DICT);
                return;
            }
            ui.showDialog(new AlertDialog.Builder(ui)
                    .setTitle("管理外部词典")
                    .setMessage("下载 v5 并校验成功后，会替换正在使用的外部词典。若为自定义词典，请先保留原文件。")
                    .setPositiveButton("下载 v5", (dialog, which) -> downloadPreset(PackSources.DICT))
                    .setNeutralButton("恢复内置", (dialog, which) ->
                            confirmRemoval("恢复内置词典？", () -> DictionaryStore.change(ui, null, DictionaryStore.LEXICON)))
                    .setNegativeButton("取消", null).create());
        });
        dictBadge = d[0]; dictBtn = d[1];

        TextView[] n = addPackRow(body, PackSources.NEURAL, () -> {
            if (Cloud.prefs(ui).getBoolean("neural", false)) confirmRemoval("移除 4M 模型？", () -> changeNeural(null));
            else downloadPreset(PackSources.NEURAL);
        });
        neuralBadge = n[0]; neuralBtn = n[1];

        TextView[] g = addPackRow(body, PackSources.GRAMMAR, () -> {
            if (hasGrammar) confirmRemoval("移除语法模型？", () -> DictionaryStore.change(ui, null, DictionaryStore.GRAMMAR));
            else downloadPreset(PackSources.GRAMMAR);
        });
        gramBadge = g[0]; gramBtn = g[1];

        TextView[] vo = addPackRow(body, PackSources.VOICE, () -> {
            if (OfflineVoice.hasLocalModel(ui)) confirmRemoval("移除离线语音模型？", () -> {
                OfflineVoice.removeLocalModel(ui);
                if (!OfflineVoice.hasExtension(ui))
                    Cloud.prefs(ui).edit().putBoolean(OfflineVoice.KEY, false).apply();
                refreshRowStates();
            });
            else downloadPreset(PackSources.VOICE);
        });
        voiceBadge = vo[0]; voiceBtn = vo[1];

        LinearLayout local = ui.card(root, "本地导入与自定义链接");
        local.addView(ui.label("也可从手机本地选择 .qyd / .gram / .safetensors 文件，或粘贴任意 HTTPS 直链。", 13, ui.subtleColor, false));
        LinearLayout row = new LinearLayout(ui);
        row.setPadding(0, ui.dp(12), 0, ui.dp(10));
        openPack = ui.action("导入词典 / 语法", false, v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true).putExtra(Intent.EXTRA_LOCAL_ONLY, true);
            try { ui.startActivityForResult(pick, MainActivity.PICK_PACK); }
            catch (ActivityNotFoundException e) { status.setText("找不到系统文件选择器"); }
        });
        openPack.setTextSize(13);
        neuralImportBtn = ui.action("导入 4M 模型", false, v -> {
            try {
                ui.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true), MainActivity.PICK_NEURAL);
            } catch (ActivityNotFoundException ex) {
                status.setText("找不到系统文件选择器");
            }
        });
        neuralImportBtn.setTextSize(13);
        row.addView(openPack, new LinearLayout.LayoutParams(0, ui.dp(46), 1));
        row.addView(new View(ui), ui.dp(10), 1);
        row.addView(neuralImportBtn, new LinearLayout.LayoutParams(0, ui.dp(46), 1));
        local.addView(row);

        address = ui.field(".qyd / .gram / .safetensors 的 HTTPS 直链", InputType.TYPE_TEXT_VARIATION_URI);
        hash = ui.field("SHA-256 校验值（可选）", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        customLink = ui.action("自定义下载链接  ﹀", false, v -> {
            boolean show = !v.isSelected();
            v.setSelected(show);
            customLink.setText(show ? "收起链接  ︿" : "自定义下载链接  ﹀");
            address.setVisibility(show ? View.VISIBLE : View.GONE);
            hash.setVisibility(address.getVisibility());
            download.setVisibility(address.getVisibility());
        });
        local.addView(customLink, -1, ui.dp(44));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, ui.dp(48));
        dlp.topMargin = ui.dp(8);
        local.addView(address, dlp);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, ui.dp(48));
        hlp.topMargin = ui.dp(8);
        local.addView(hash, hlp);
        download = ui.action("下载并启用", true, v -> {
            try {
                PackDownload job = new PackDownload(address.getText().toString(), hash.getText().toString());
                ui.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0);
                local.requestFocus();
                DictionaryStore.download(ui, job);
            } catch (PackDownload.Failure problem) {
                EditText input = problem.getMessage().startsWith("SHA") ? hash : address;
                input.requestFocus();
                input.setError(problem.getMessage());
            }
        });
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(-1, ui.dp(48));
        btnLp.topMargin = ui.dp(8);
        local.addView(download, btnLp);
        refreshRowStates();
    }
}
