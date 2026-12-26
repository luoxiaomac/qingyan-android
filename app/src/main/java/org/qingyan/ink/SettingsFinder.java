// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** Search navigation. No search history, file access or network requests. */
final class SettingsFinder {
    private final MainActivity ui;
    SettingsFinder(MainActivity ui){this.ui=ui;}
    private boolean inline;
    void build(LinearLayout body,LinearLayout shortHeader){
        inline=shortHeader!=null;
        EditText query=ui.field("搜九键、震动、皮肤、语音…",0);
        query.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        query.setContentDescription("搜索设置");
        query.setMinHeight(ui.dp(50));
        if(inline){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            lp.leftMargin=ui.dp(12);
            shortHeader.addView(query,lp);
        }else{
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.topMargin=ui.dp(12);
            body.addView(query,lp);
        }
        LinearLayout results=new LinearLayout(ui);
        results.setOrientation(LinearLayout.VERTICAL);
        body.addView(results,-1,-2);
        query.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int a,int b,int c){}
            public void onTextChanged(CharSequence t,int a,int b,int c){show(results,t.toString());}
            public void afterTextChanged(Editable t){}
        });
        show(results,"");
        query.post(()->{
            if(ui.isFinishing()||ui.isDestroyed())return;
            query.requestFocus();
            ui.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(query,0);
        });
    }
    private void show(LinearLayout results,String text){
        results.removeAllViews();
        java.util.List<SettingsCatalog.Link> links=SettingsCatalog.find(text);
        LinearLayout card=inline?results:ui.card(results,links.isEmpty()?"没有找到相关设置":text.trim().isEmpty()?"常用设置":"搜索结果");
        if(links.isEmpty())ui.note(card,(inline?"没找到。":"")+"换个短一点的词试试，比如「空格」或「声音」。");
        for(SettingsCatalog.Link item:links){
            LinearLayout row=new LinearLayout(ui);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(ui.dp(inline?48:58));
            row.setPadding(0,ui.dp(7),0,ui.dp(7));
            LinearLayout labels=new LinearLayout(ui);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.addView(ui.label(item.title,15,ui.textColor,false));
            String page=SettingsCatalog.TITLES[item.page];
            if(!inline && !page.equals(item.title))labels.addView(ui.label(page,12,ui.subtleColor,false));
            row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            row.addView(ui.label("›",21,ui.accentColor,true));
            row.setBackground(DialogStyle.pill(0,ui.tintColor,ui.dp(10),0,0));
            row.setOnClickListener(v->ui.open(item.page,item.anchor));
            card.addView(row,-1,-2);
        }
    }
}
