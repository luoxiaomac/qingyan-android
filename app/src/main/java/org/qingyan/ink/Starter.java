// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.WindowManager;
import java.util.ArrayList;

final class Starter {
    private AlertDialog visible;

    void dismiss() {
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

    private static PackDownload chain(ArrayList<PackSources> list, int mirror) throws PackDownload.Failure {
        PackDownload head=null, tail=null;
        for(PackSources s:list) {
            PackDownload job=new PackDownload(s.urlsForMirror(mirror), s.sha256);
            if(head==null) head=tail=job;
            else { tail.next=job; tail=job; }
        }
        return head;
    }

    void choose(Context context) {
        if(visible!=null || !DictionaryStore.loaded()) return;
        int mirror=PackSources.mirror(context);
        boolean needNeural=!Cloud.prefs(context).getBoolean("neural",false);
        boolean needGram=!DictionaryStore.selected(DictionaryStore.GRAMMAR);

        ArrayList<PackSources> light=new ArrayList<>();
        ArrayList<PackSources> full=new ArrayList<>();
        if(needNeural) { light.add(PackSources.NEURAL); full.add(PackSources.NEURAL); }
        if(needGram) full.add(PackSources.GRAMMAR);

        if(full.isEmpty()) {
            android.widget.Toast.makeText(context,"两项长句增强都已启用",0).show();
            return;
        }

        boolean both=needNeural && needGram;
        String[] options=both
                ? new String[]{"仅下载"+PackSources.NEURAL.label, "句子排序和万象语法 · 共约 370 MiB"}
                : new String[]{"下载"+full.get(0).label};
        visible=DialogStyle.menu(context,"下载后自动启用，建议使用 Wi-Fi",options,
                i -> startBatch(context, both && i==0 ? light : full, mirror));
        visible.setOnDismissListener(d -> { if(visible==d) visible=null; });
        show(visible,null);
        if(visible!=null && !visible.isShowing()) visible=null;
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
