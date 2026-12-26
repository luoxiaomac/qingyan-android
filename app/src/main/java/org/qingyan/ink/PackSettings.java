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

/** Offline language model (4M neural reranker + Wanxiang grammar) management UI for MainActivity. */
final class PackSettings {
    private static volatile boolean neuralBusy;
    private final MainActivity ui;
    private final Starter starter;
    private TextView status, mirrorBtn, quickAllBtn, openPack, neuralImportBtn, restoreDictBtn;
    private TextView neuralBadge, gramBadge, neuralBtn, gramBtn;
    private TextView download, cancel, transfer;
    private LinearLayout links;
    private EditText address, hash;
    private ProgressBar progress;
    private boolean storeBusy;
    private boolean hasExternal, hasGrammar;

    PackSettings(MainActivity ui, Starter starter) {
        this.ui = ui;
        this.starter = starter;
    }

    private static void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : .45f);
    }

    private void refreshItem(TextView badge, TextView button, String name, boolean installed, boolean busy) {
        badge.setVisibility(installed ? View.VISIBLE : View.GONE);
        String action = installed ? "移除" : "下载";
        button.setText(action);
        button.setContentDescription(action + name);
        enable(button, !busy);
    }

    private void refreshRowStates() {
        if (restoreDictBtn == null) return;
        boolean hasNeural = Cloud.prefs(ui).getBoolean("neural", false);
        boolean busy = storeBusy || neuralBusy || DictionaryStore.downloading();

        restoreDictBtn.setVisibility(hasExternal ? View.VISIBLE : View.GONE);
        enable(restoreDictBtn, !busy);
        refreshItem(neuralBadge, neuralBtn, "句子排序", hasNeural, busy);
        refreshItem(gramBadge, gramBtn, "万象语法", hasGrammar, busy);
        quickAllBtn.setVisibility(hasNeural || hasGrammar || DictionaryStore.downloading() ? View.GONE : View.VISIBLE);
        enable(quickAllBtn, !busy);
        mirrorBtn.setText("下载线路 · " + PackSources.MIRROR_LABELS[PackSources.mirror(ui)] + "  ▾");
        enable(mirrorBtn, !busy);
        enable(openPack, !busy);
        enable(neuralImportBtn, !busy);
        enable(download, !busy);
        address.setEnabled(!busy);
        hash.setEnabled(!busy);
    }

    void refreshNeuralLabel() {
        refreshRowStates();
    }

    void refreshNeuralState() {
        refreshRowStates();
        if (!storeBusy && !DictionaryStore.downloading() && status != null) {
            status.setText(DictionaryStore.current());
            transfer.setVisibility(View.GONE);
        }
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
                if (ok) refreshNeuralState();
                else refreshRowStates();
                Toast.makeText(ui, ok ? (uri == null ? "已移除句子排序" : "句子排序已启用")
                        : "请确认文件可读且版本匹配", Toast.LENGTH_LONG).show();
            });
        }, "optional-model").start();
    }

    void importFiles(Uri[] files) {
        // The file picker can return before onResume reattaches our observer.
        if (DictionaryStore.change(ui, files, -1)) storeBusy = true;
        else
            Toast.makeText(ui, "请等待当前操作完成再导入", Toast.LENGTH_SHORT).show();
    }

    void onStatus(String text, boolean busy, boolean external, boolean grammar) {
        // The last message may be from an earlier voice download. Only show
        // progress and results for an operation observed on this screen.
        boolean showResult = busy || storeBusy;
        storeBusy = busy;
        hasExternal = external;
        hasGrammar = grammar;
        boolean fetching = DictionaryStore.downloading();
        String summary = DictionaryStore.current();
        if (status != null) status.setText(summary);
        refreshRowStates();

        if (transfer != null) {
            transfer.setVisibility(showResult && !text.equals(summary) ? View.VISIBLE : View.GONE);
            transfer.setText(text);
        }
        if (links != null) links.setVisibility(fetching ? View.GONE : View.VISIBLE);
        if (cancel != null) {
            cancel.setText(DictionaryStore.importing() ? "取消导入" : "取消下载");
            cancel.setVisibility(DictionaryStore.cancellable() ? View.VISIBLE : View.GONE);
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

    // Allow labels to wrap on small displays and at larger system font sizes.
    private void addWide(LinearLayout parent, TextView view, int gap) {
        view.setMinHeight(ui.dp(48));
        if (!(view instanceof EditText)) view.setPadding(ui.dp(10), ui.dp(8), ui.dp(10), ui.dp(8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = ui.dp(gap);
        parent.addView(view, params);
    }

    private TextView[] addPackRow(LinearLayout parent, PackSources preset, Runnable onAction) {
        LinearLayout row = new LinearLayout(ui);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, ui.dp(10), 0, ui.dp(10));

        LinearLayout info = new LinearLayout(ui);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(ui.label(preset.label, 15, ui.textColor, true));
        ui.note(info, preset.desc);
        TextView badge = ui.label("已启用", 13, ui.accentColor, true);
        badge.setPadding(0, ui.dp(2), 0, 0);
        info.addView(badge);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

        TextView btn = ui.action("下载", false, v -> onAction.run());
        btn.setTextSize(14);
        btn.setMinHeight(ui.dp(48));
        btn.setPadding(ui.dp(14), ui.dp(8), ui.dp(14), ui.dp(8));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.leftMargin = ui.dp(10);
        row.addView(btn, blp);

        parent.addView(row);
        return new TextView[]{ badge, btn };
    }

    void build(LinearLayout root) {
        LinearLayout dictionary = ui.card(root, "拼音词典");
        dictionary.addView(ui.label("全拼和九键都能直接用，无需下载。", 14, ui.textColor, false));
        status = ui.label("", 13, ui.subtleColor, false);
        status.setPadding(0, ui.dp(6), 0, 0);
        dictionary.addView(status);
        restoreDictBtn = ui.action("恢复内置词典", false, v ->
                confirmRemoval("恢复内置词典？", () -> DictionaryStore.change(ui, null, DictionaryStore.LEXICON)));
        addWide(dictionary, restoreDictBtn, 10);

        LinearLayout body = ui.card(root, "离线长句增强（可选）");
        ui.note(body, "可以只选一项，下载后自动启用。");

        TextView[] n = addPackRow(body, PackSources.NEURAL, () -> {
            if (Cloud.prefs(ui).getBoolean("neural", false)) confirmRemoval("移除句子排序？", () -> changeNeural(null));
            else downloadPreset(PackSources.NEURAL);
        });
        neuralBadge = n[0]; neuralBtn = n[1];

        TextView[] g = addPackRow(body, PackSources.GRAMMAR, () -> {
            if (hasGrammar) confirmRemoval("移除万象语法？", () -> DictionaryStore.change(ui, null, DictionaryStore.GRAMMAR));
            else downloadPreset(PackSources.GRAMMAR);
        });
        gramBadge = g[0]; gramBtn = g[1];

        quickAllBtn = ui.action("一起下载 · 约 370 MiB", false, v -> starter.choose(ui));
        addWide(body, quickAllBtn, 8);

        transfer = ui.label("", 13, ui.accentColor, true);
        transfer.setPadding(0, ui.dp(8), 0, 0);
        body.addView(transfer);
        progress = new ProgressBar(ui, null, android.R.attr.progressBarStyleHorizontal);
        body.addView(progress, -1, ui.dp(20));
        cancel = ui.action("取消下载", false, v -> DictionaryStore.cancel());
        addWide(body, cancel, 6);

        LinearLayout advanced = new LinearLayout(ui);
        advanced.setOrientation(LinearLayout.VERTICAL);
        advanced.setVisibility(View.GONE);
        String advancedLabel = "下载线路、本地导入与链接";
        TextView advancedToggle = ui.action(advancedLabel + "  ﹀", false, v -> {
            boolean show = advanced.getVisibility() != View.VISIBLE;
            ((TextView)v).setText(advancedLabel + (show ? "  ︿" : "  ﹀"));
            advanced.setVisibility(show ? View.VISIBLE : View.GONE);
        });
        addWide(root, advancedToggle, 14);
        root.addView(advanced, -1, -2);
        LinearLayout advancedWrap = ui.card(advanced, "高级选项");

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
        addWide(advancedWrap, mirrorBtn, 6);
        ui.note(advancedWrap, "连接失败时会自动换线路，可能使用第三方镜像。");

        openPack = ui.action("导入本地词典或语法", false, v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true).putExtra(Intent.EXTRA_LOCAL_ONLY, true);
            try { ui.startActivityForResult(pick, MainActivity.PICK_PACK); }
            catch (ActivityNotFoundException e) { Toast.makeText(ui, "找不到系统文件选择器", Toast.LENGTH_SHORT).show(); }
        });
        neuralImportBtn = ui.action("导入句子排序（4M）", false, v -> {
            try {
                ui.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true), MainActivity.PICK_NEURAL);
            } catch (ActivityNotFoundException ex) {
                Toast.makeText(ui, "找不到系统文件选择器", Toast.LENGTH_SHORT).show();
            }
        });
        addWide(advancedWrap, openPack, 12);
        addWide(advancedWrap, neuralImportBtn, 8);

        links = new LinearLayout(ui);
        links.setOrientation(LinearLayout.VERTICAL);
        links.setPadding(0, ui.dp(14), 0, 0);
        advancedWrap.addView(links);
        links.addView(ui.label("用链接下载", 15, ui.textColor, true));
        ui.note(links, "支持 .qyd、.gram 和 .safetensors 文件。");
        address = ui.field("HTTPS 直链", InputType.TYPE_TEXT_VARIATION_URI);
        hash = ui.field("SHA-256（可选）", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        addWide(links, address, 6);
        addWide(links, hash, 8);
        download = ui.action("下载并启用", true, v -> {
            try {
                PackDownload job = new PackDownload(address.getText().toString(), hash.getText().toString());
                ui.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(v.getWindowToken(), 0);
                advancedWrap.requestFocus();
                DictionaryStore.download(ui, job);
            } catch (PackDownload.Failure problem) {
                EditText input = problem.getMessage().startsWith("SHA") ? hash : address;
                input.requestFocus();
                input.setError(problem.getMessage());
            }
        });
        addWide(links, download, 8);
        refreshRowStates();
    }
}
