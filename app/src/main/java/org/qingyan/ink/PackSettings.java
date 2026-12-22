// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/** Owns the Dictionary, Grammar, and 4M Neural pack management page in MainActivity. */
final class PackSettings {
    private static volatile boolean neuralBusy;
    private final MainActivity ui;
    private final Starter starter;
    private boolean storeBusy, showResult;
    private TextView status, openPack, resetPack, resetModel, neuralAction;
    private TextView download, cancel, transfer, customLink;
    private EditText address, hash;
    private ProgressBar progress;
    private LinearLayout presets, removals;

    PackSettings(MainActivity ui, Starter starter) {
        this.ui = ui;
        this.starter = starter;
    }

    private String packTitle(String summary) {
        return Cloud.prefs(ui).getBoolean("neural", false) ? summary + "  /  4M" : summary;
    }

    private String neuralLabel() {
        return Cloud.prefs(ui).getBoolean("neural", false) ? "移除 4M 模型" : "导入 4M 模型";
    }

    void refreshNeuralLabel() {
        if (neuralAction != null) {
            neuralAction.setText(neuralLabel());
            neuralAction.setEnabled(!storeBusy && !neuralBusy && !DictionaryStore.downloading());
        }
    }

    void refreshNeuralState() {
        refreshNeuralLabel();
        if (!storeBusy && !DictionaryStore.downloading() && status != null)
            status.setText(packTitle(DictionaryStore.current()));
    }

    void changeNeural(Uri uri) {
        if (neuralBusy || DictionaryStore.downloading()) {
            Toast.makeText(ui, "请等待当前操作完成再导入", Toast.LENGTH_SHORT).show();
            return;
        }
        neuralBusy = true;
        if (neuralAction != null) neuralAction.setEnabled(false);
        new Thread(() -> {
            boolean ok = Neural.change(ui.getApplicationContext(), uri);
            ui.runOnUiThread(() -> {
                neuralBusy = false;
                if (ui.isDestroyed()) return;
                refreshNeuralLabel();
                if (ok && !storeBusy && !DictionaryStore.downloading() && status != null)
                    status.setText(packTitle(DictionaryStore.current()));
                Toast.makeText(ui, ok ? (uri == null ? "已移除" : "4M 模型已启用")
                        : "请确认文件可读且版本匹配，或从「神经重排」手动导入", Toast.LENGTH_LONG).show();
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
        boolean fetching = DictionaryStore.downloading();
        if (fetching) showResult = true;
        else if (busy) showResult = false;
        if (neuralAction != null) {
            neuralAction.setText(neuralLabel());
            neuralAction.setEnabled(!busy && !neuralBusy);
        }
        String summary = fetching || showResult ? DictionaryStore.current() : text;
        status.setText(packTitle(summary));
        transfer.setVisibility(showResult ? View.VISIBLE : View.GONE);
        transfer.setText(text);
        download.setVisibility(!fetching && customLink.isSelected() ? View.VISIBLE : View.GONE);
        download.setEnabled(!busy);
        download.setAlpha(busy ? .45f : 1f);
        address.setEnabled(!busy);
        hash.setEnabled(!busy);

        customLink.setVisibility(fetching ? View.GONE : View.VISIBLE);
        address.setVisibility(!fetching && customLink.isSelected() ? View.VISIBLE : View.GONE);
        hash.setVisibility(address.getVisibility());
        for (int i = 0; i < presets.getChildCount(); i++) presets.getChildAt(i).setEnabled(!busy);
        cancel.setVisibility(fetching ? View.VISIBLE : View.GONE);
        cancel.setEnabled(DictionaryStore.cancellable());
        progress.setVisibility(fetching ? View.VISIBLE : View.GONE);
        progress.setIndeterminate(DictionaryStore.percent() < 0);
        progress.setProgress(DictionaryStore.percent());
        openPack.setEnabled(!busy);
        openPack.setAlpha(busy ? .5f : 1f);
        removals.setVisibility(grammar || external ? View.VISIBLE : View.GONE);
        removals.getChildAt(1).setVisibility(grammar && external ? View.VISIBLE : View.GONE);
        resetModel.setVisibility(grammar ? View.VISIBLE : View.GONE);
        resetPack.setVisibility(external ? View.VISIBLE : View.GONE);
        resetModel.setEnabled(!busy && grammar);
        resetModel.setAlpha(resetModel.isEnabled() ? 1f : .45f);
        resetPack.setEnabled(!busy && external);
        resetPack.setAlpha(resetPack.isEnabled() ? 1f : .45f);
    }

    private void confirmRemoval(String title, Runnable remove) {
        ui.showDialog(new AlertDialog.Builder(ui).setTitle(title).setMessage("只移除轻言保存的副本，原文件不受影响。")
                .setNegativeButton("取消", null).setPositiveButton("移除", (d, i) -> remove.run()).create());
    }

    void build(LinearLayout root) {
        LinearLayout body = ui.card(root, "当前使用");
        status = ui.label("", 15, ui.textColor, true);
        status.setPadding(ui.dp(2), ui.dp(6), 0, ui.dp(8));
        body.addView(status);
        body.addView(ui.label("可同时选择 .qyd 词典和 .gram 模型。", 13, ui.subtleColor, false));
        LinearLayout packs = new LinearLayout(ui);
        removals = packs;
        packs.setPadding(0, ui.dp(14), 0, 0);
        openPack = ui.action("导入词典或模型", true, v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true).putExtra(Intent.EXTRA_LOCAL_ONLY, true);
            try { ui.startActivityForResult(pick, MainActivity.PICK_PACK); }
            catch (ActivityNotFoundException e) { status.setText("找不到系统文件选择器"); }
        });
        body.addView(new View(ui), 1, ui.dp(12));
        body.addView(openPack, -1, ui.dp(48));
        resetPack = ui.action("恢复内置词典", false,
                v -> confirmRemoval("恢复内置词典？", () -> DictionaryStore.change(ui, null, DictionaryStore.LEXICON)));
        resetModel = ui.action("移除语法模型", false,
                v -> confirmRemoval("移除语法模型？", () -> DictionaryStore.change(ui, null, DictionaryStore.GRAMMAR)));
        packs.addView(resetPack, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        packs.addView(new View(ui), ui.dp(10), 1);
        packs.addView(resetModel, new LinearLayout.LayoutParams(0, ui.dp(48), 1));
        body.addView(packs);

        addDownloads(root);

        LinearLayout extra = ui.card(root, "神经重排");
        extra.addView(ui.label("用 4M 模型辅助选字，全程离线。", 13, ui.subtleColor, false));
        neuralAction = ui.action(neuralLabel(), false, v -> {
            if (Cloud.prefs(ui).getBoolean("neural", false)) {
                confirmRemoval("移除 4M 模型？", () -> changeNeural(null));
                return;
            }
            try {
                ui.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true), MainActivity.PICK_NEURAL);
            } catch (ActivityNotFoundException ex) {
                status.setText("找不到系统文件选择器");
            }
        });
        extra.addView(new View(ui), 1, ui.dp(12));
        extra.addView(neuralAction, -1, ui.dp(48));
    }

    private void addDownloads(LinearLayout body) {
        LinearLayout box = ui.card(body, "在线下载");
        address = ui.field(".qyd / .gram / .safetensors 的 HTTPS 直链", InputType.TYPE_TEXT_VARIATION_URI);
        hash = ui.field("SHA-256 校验值（可选）", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        presets = new LinearLayout(ui);
        presets.setOrientation(LinearLayout.VERTICAL);
        int sources = 0;
        for (PackSources source : PackSources.PRESETS) if (!source.url.isEmpty()) {
            sources++;
            TextView preset = ui.action(source.label, false, v ->
                    ui.showDialog(new AlertDialog.Builder(ui).setTitle("下载并启用？")
                            .setMessage(source.label + "\n" + Uri.parse(source.url).getHost() + "\n将替换当前同类文件。")
                            .setNegativeButton("取消", null).setPositiveButton("下载", (d, i) -> {
                                try { DictionaryStore.download(ui, new PackDownload(source.url, source.sha256)); }
                                catch (PackDownload.Failure error) {
                                    Toast.makeText(ui, error.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            }).create()));
            preset.setTextSize(14);
            presets.addView(preset, -1, ui.dp(48));
            presets.addView(new View(ui), 1, ui.dp(6));
        }
        if (sources > 1 && PackSources.hasDictionary())
            presets.addView(ui.action("补齐缺少的包", false, v -> starter.choose(ui)), -1, ui.dp(48));
        box.addView(presets);
        customLink = ui.action("自定义下载链接  ﹀", false, v -> {
            boolean show = !v.isSelected();
            v.setSelected(show);
            customLink.setText(show ? "收起链接  ︿" : "自定义下载链接  ﹀");
            address.setVisibility(show ? View.VISIBLE : View.GONE);
            hash.setVisibility(address.getVisibility());
            download.setVisibility(address.getVisibility());
        });
        box.addView(customLink, -1, ui.dp(46));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, ui.dp(48));
        dlp.topMargin = ui.dp(8);
        box.addView(address, dlp);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-1, ui.dp(48));
        hlp.topMargin = ui.dp(8);
        box.addView(hash, hlp);
        transfer = ui.label("", 14, ui.accentColor, true);
        transfer.setPadding(0, ui.dp(6), 0, 0);
        box.addView(transfer);
        progress = new ProgressBar(ui, null, android.R.attr.progressBarStyleHorizontal);
        box.addView(progress, -1, ui.dp(24));
        box.addView(new View(ui), 1, ui.dp(10));
        download = ui.action("下载并启用", true, v -> {
            try {
                PackDownload job = new PackDownload(address.getText().toString(), hash.getText().toString());
                ui.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0);
                body.requestFocus();
                DictionaryStore.download(ui, job);
            } catch (PackDownload.Failure problem) {
                EditText input = problem.getMessage().startsWith("SHA") ? hash : address;
                input.requestFocus();
                input.setError(problem.getMessage());
            }
        });
        cancel = ui.action("取消下载", false, v -> DictionaryStore.cancel());
        box.addView(download, -1, ui.dp(48));
        box.addView(cancel, -1, ui.dp(48));
    }
}
