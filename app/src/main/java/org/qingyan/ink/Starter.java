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
    private void offer(Context context,View anchor,boolean manual) {
        ArrayList<PackDownload> jobs=new ArrayList<>();
        StringBuilder description=new StringBuilder();
        boolean[] included={false,false};
        for(PackSources source:PackSources.PRESETS) {
            if(source.url.isEmpty()) continue;
            try {
                PackDownload job=new PackDownload(source.url,source.sha256);
                if(job.neural) continue; // Optional and independently installed.
                int kind=job.grammar?1:0;
                if(included[kind] || DictionaryStore.selected(kind)) continue;
                included[kind]=true;
                jobs.add(job);
                description.append(source.label).append(" · ").append(java.net.URI.create(source.url.trim()).getHost()).append("\n");
            } catch(IllegalArgumentException | PackDownload.Failure invalid) {
                if(manual) android.widget.Toast.makeText(context,"预设地址或校验值无效",0).show();
                return;
            }
        }
        if(jobs.isEmpty()) {
            if(manual) android.widget.Toast.makeText(context,"已安装所有预设包",0).show();
            return;
        }
        PackDownload first=jobs.get(0);
        if(jobs.size()==2) first.next=jobs.get(1);
        visible=new AlertDialog.Builder(context).setTitle("下载缺少的输入数据？")
            .setMessage(description+"\n下载会使用网络流量，校验通过后一起启用。也可以先用内置词典。")
            .setNegativeButton("稍后",null)
            .setPositiveButton("全部下载",(d,w) -> DictionaryStore.download(context,first))
            .setOnDismissListener(d -> { if(visible==d) visible=null; }).create();
        show(visible,anchor);
        if(visible!=null && visible.isShowing()) Cloud.prefs(context).edit().putBoolean("offered",true).apply();
        else visible=null;
    }
}
