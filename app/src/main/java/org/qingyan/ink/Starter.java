// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.WindowManager;
import java.util.ArrayList;

final class Starter {
    private AlertDialog visible;
    private View pending;
    private final Runnable retry=()->{
        View view=pending;
        pending=null;
        if(view!=null) keyboard(view.getContext(),view);
    };

    void dismiss() {
        if(pending!=null) pending.removeCallbacks(retry);
        pending=null;
        AlertDialog dialog=visible;
        visible=null;
        if(dialog!=null) dialog.dismiss();
    }
    static void show(AlertDialog dialog,View anchor) {
        if(anchor!=null) {
            if(!anchor.isAttachedToWindow()) return;
            WindowManager.LayoutParams params=dialog.getWindow().getAttributes();
            params.token=anchor.getWindowToken();
            params.type=WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
            dialog.getWindow().setAttributes(params);
        }
        try {
            dialog.show();
            DialogStyle.polish(dialog, anchor != null ? anchor.getContext() : dialog.getContext());
        } catch(WindowManager.BadTokenException ignored) {}
    }
    void keyboard(Context context,View view) {
        if(!PackSources.hasDictionary() || !view.isShown() || pending!=null) return;
        if(!DictionaryStore.loaded()) {
            pending=view;
            view.postDelayed(retry,400);
            return;
        }
        prompt(context,view);
    }
    void prompt(Context context,View anchor) {
        if(!PackSources.hasDictionary() || !DictionaryStore.loaded() || visible!=null || Cloud.prefs(context).getBoolean("offered",false)) return;
        offer(context,anchor,false);
    }
    void choose(Context context) {
        if(visible==null && DictionaryStore.loaded()) offer(context,null,true);
    }

    private static PackDownload chain(ArrayList<PackSources> list, int mirror) throws PackDownload.Failure {
        PackDownload head=null, tail=null;
        for(PackSources s:list) {
            PackDownload job=new PackDownload(s.urlsForMirror(mirror), s.sha256);
            if(head==null) head=tail=job;
            else { tail.next=job; tail=job; }
        }
        return head;
    }

    private void offer(Context context,View anchor,boolean manual) {
        int mirror=PackSources.mirror(context);
        boolean needDict=!DictionaryStore.selected(DictionaryStore.LEXICON);
        boolean needNeural=!Cloud.prefs(context).getBoolean("neural",false);
        boolean needGram=!DictionaryStore.selected(DictionaryStore.GRAMMAR);

        ArrayList<PackSources> light=new ArrayList<>();
        ArrayList<PackSources> full=new ArrayList<>();
        if(needDict) { light.add(PackSources.DICT); full.add(PackSources.DICT); }
        if(needNeural) { light.add(PackSources.NEURAL); full.add(PackSources.NEURAL); }
        if(needGram) full.add(PackSources.GRAMMAR);

        if(full.isEmpty()) {
            if(manual) android.widget.Toast.makeText(context,"大词典、4M 与万象语法已全部启用",0).show();
            return;
        }

        StringBuilder msg=new StringBuilder();
        msg.append("当前线路：").append(PackSources.MIRROR_LABELS[mirror]).append("\n\n");
        for(PackSources s:full) {
            msg.append("• ").append(s.label).append("\n");
        }
        msg.append("\n全部采用 SHA-256 校验，通过后自动启用。也可随时在「词典与模型」切换线路或单独下载。");

        AlertDialog.Builder b=new AlertDialog.Builder(context)
                .setTitle("一键下载离线增强包？")
                .setMessage(msg.toString())
                .setNegativeButton("稍后",null)
                .setOnDismissListener(d -> { if(visible==d) visible=null; });

        if(!light.isEmpty() && needGram) {
            b.setNeutralButton(needDict && needNeural ? "轻量增强 (~35MiB)" : "轻量增强", (d,w) -> startBatch(context, light, mirror));
            b.setPositiveButton("全部满血下载", (d,w) -> startBatch(context, full, mirror));
        } else {
            b.setPositiveButton("一键下载", (d,w) -> startBatch(context, full, mirror));
        }

        visible=b.create();
        show(visible,anchor);
        if(visible!=null && visible.isShowing()) Cloud.prefs(context).edit().putBoolean("offered",true).apply();
        else visible=null;
    }

    private static void startBatch(Context context, ArrayList<PackSources> list, int mirror) {
        try {
            PackDownload first=chain(list, mirror);
            if(first!=null) DictionaryStore.download(context, first);
        } catch(PackDownload.Failure | IllegalArgumentException err) {
            android.widget.Toast.makeText(context, err.getMessage()==null?"预设地址无效":err.getMessage(), 1).show();
        }
    }
}
