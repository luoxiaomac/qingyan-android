// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;

final class Appearance {
    static final String[] THEMES={
        "跟随系统",
        "青玉白",
        "墨玉夜",
        "光核灰",
        "光核深",
        "拟态白",
        "拟态黑"
    };

    static final class CustomTheme {
        final String name;
        final int base;
        final org.json.JSONObject colors;
        CustomTheme(String name,int base,org.json.JSONObject colors) {
            this.name=name; this.base=base; this.colors=colors;
        }
    }

    static java.util.List<CustomTheme> customThemes(SharedPreferences p) {
        java.util.List<CustomTheme> out=new java.util.ArrayList<>();
        String raw=p.getString("customThemes","");
        if(raw.isEmpty()) return out;
        try {
            org.json.JSONArray arr=new org.json.JSONArray(raw);
            for(int i=0;i<arr.length() && out.size()<12;i++) {
                org.json.JSONObject o=arr.optJSONObject(i);
                if(o==null) continue;
                String name=o.optString("name","AI 主题").trim();
                int base=o.optInt("base",1);
                if(base<1 || base>=PRESETS.length) base=1;
                org.json.JSONObject colors=o.optJSONObject("colors");
                if(colors==null) colors=new org.json.JSONObject();
                out.add(new CustomTheme(name.isEmpty()?"AI 主题":name,base,colors));
            }
        } catch(Exception ignored) {}
        return out;
    }

    static int addCustomTheme(SharedPreferences p,String name,int base,org.json.JSONObject colors) {
        if(base<1 || base>=PRESETS.length) base=1;
        String clean=(name==null?"":name.replaceAll("[\\p{Cc}\\p{Cf}\\s]+","")).trim();
        if(clean.length()>7) clean=clean.substring(0,7);
        if(clean.isEmpty()) clean="AI 主题";
        final String label=clean;
        java.util.List<CustomTheme> list=customThemes(p);
        list.removeIf(t->t.name.equals(label));
        while(list.size()>=12) list.remove(list.size()-1);
        list.add(0,new CustomTheme(label,base,colors==null?new org.json.JSONObject():colors));
        saveCustomThemes(p,list);
        int id=THEMES.length;
        p.edit().putInt("theme",id).putString("palette",(colors==null?new org.json.JSONObject():colors).toString()).commit();
        return id;
    }

    static void removeCustomTheme(SharedPreferences p,int customIndex) {
        java.util.List<CustomTheme> list=customThemes(p);
        if(customIndex<0 || customIndex>=list.size()) return;
        list.remove(customIndex);
        saveCustomThemes(p,list);
        int cur=p.getInt("theme",0);
        int target=THEMES.length+customIndex;
        SharedPreferences.Editor e=p.edit();
        if(cur==target) e.putInt("theme",0).remove("palette");
        else if(cur>target) e.putInt("theme",cur-1);
        e.commit();
    }

    private static void saveCustomThemes(SharedPreferences p,java.util.List<CustomTheme> list) {
        org.json.JSONArray arr=new org.json.JSONArray();
        try {
            for(CustomTheme t:list) {
                arr.put(new org.json.JSONObject().put("name",t.name).put("base",t.base).put("colors",t.colors));
            }
        } catch(Exception ignored) {}
        p.edit().putString("customThemes",arr.toString()).commit();
    }

    static int theme(SharedPreferences p) {
        int id=p.getInt("theme",0);
        int total=THEMES.length+customThemes(p).size();
        return id>=0 && id<total ? id : 0;
    }

    static String themeName(SharedPreferences p) {
        int id=theme(p);
        if(id<THEMES.length) return THEMES[id];
        java.util.List<CustomTheme> list=customThemes(p);
        int idx=id-THEMES.length;
        return idx>=0 && idx<list.size() ? list.get(idx).name : THEMES[0];
    }

    // ARGB palette:
    // dark, neumorphic, ink, muted, accent, accentSoft, paper, control, active, surface, bar,
    // divider, rim, highlight, confirm, confirmDown, orbTop, orbBottom.
    static final Appearance JADE_LIGHT=new Appearance(false,false,
            0xff15221f,0xff56716a,0xff0f7b62,0x1a0f7b62,
            0xffffffff,0xffcddbd7,0xffb5dad0,0xffe3ece9,0xffeef4f2,
            0x1c18302b,0x331b332e,0x80ffffff,0xff127c63,0xff0d5e4b,0xff2aa98b,0xff0e745c);

    static final Appearance JADE_DARK=new Appearance(true,false,
            0xfff0f5f3,0xff9fb6af,0xff74e0c4,0x2474e0c4,
            0xff323f3b,0xff222c29,0xff4c665f,0xff141a18,0xff1b2320,
            0x1effffff,0xa6000000,0x18ffffff,0xff18876d,0xff116652,0xff31b293,0xff11735c);

    static final Appearance APPLE_LIGHT=new Appearance(false,false,
            0xff111418,0xff5a6370,0xff07a855,0x1807a855,
            0xffffffff,0xffb4bac4,0xffcfd5df,0xffd1d5dc,0xffe6e9ef,
            0x1a000000,0x456b7280,0x99ffffff,0xff07c160,0xff069e4e,0xff1ed173,0xff069f4f);

    static final Appearance APPLE_DARK=new Appearance(true,false,
            0xfff2f2f7,0xffa1a4ad,0xff34d37c,0x2234d37c,
            0xff525359,0xff34353a,0xff6c6d75,0xff232428,0xff2c2d32,
            0x1effffff,0xb00a0a0c,0x1cffffff,0xff07b85b,0xff059148,0xff24cf75,0xff06934a);

    static final Appearance NEU_LIGHT=new Appearance(false,true,
            0xff1e293b,0xff64748b,0xff0d9488,0x1c0d9488,
            0xffedf2f7,0xffdfe7f0,0xffd2dce7,0xffe5ebf2,0xffe9eff5,
            0x181e293b,0xffc0ccd9,0xdcffffff,0xff0f8c7e,0xff0b6d62,0xff2dd4bf,0xff0d9488);

    static final Appearance NEU_DARK=new Appearance(true,true,
            0xffeef2f6,0xff8b98ab,0xff2dd4bf,0x242dd4bf,
            0xff252c37,0xff1f252f,0xff171c24,0xff1b2028,0xff202630,
            0x1effffff,0xd80a0d12,0x20ffffff,0xff129b8b,0xff0c7569,0xff38e8d3,0xff0f8c7e);

    private static final Appearance[] PRESETS={
        JADE_LIGHT, JADE_LIGHT, JADE_DARK, APPLE_LIGHT, APPLE_DARK, NEU_LIGHT, NEU_DARK
    };

    static Appearance resolve(SharedPreferences p, boolean systemDark) {
        int id=theme(p);
        if(id>=THEMES.length) {
            java.util.List<CustomTheme> list=customThemes(p);
            int idx=id-THEMES.length;
            if(idx>=0 && idx<list.size()) {
                CustomTheme ct=list.get(idx);
                try { return preview(ct.base,systemDark).tint(ct.colors); }
                catch(Exception ignored) { return preview(ct.base,systemDark); }
            }
        }
        Appearance preset=preview(id,systemDark);
        if(!p.contains("palette")) return preset;
        try { return preset.tint(new org.json.JSONObject(p.getString("palette","{}"))); }
        catch(Exception ignored) { return preset; }
    }

    static Appearance previewCustom(CustomTheme ct,boolean systemDark) {
        try { return preview(ct.base,systemDark).tint(ct.colors); }
        catch(Exception ignored) { return preview(ct.base,systemDark); }
    }

    private static int color(org.json.JSONObject c,String key,int fallback) {
        return c.has(key)?android.graphics.Color.parseColor(c.optString(key)):fallback;
    }
    private Appearance tint(org.json.JSONObject c) {
        int newAccent=color(c,"accent",accent);
        int newSoft=(newAccent & 0x00ffffff) | ((accentSoft >>> 24) << 24);
        return new Appearance(dark,neumorphic,color(c,"ink",ink),color(c,"muted",muted),
                newAccent,newSoft,color(c,"paper",paper),color(c,"control",control),
                color(c,"active",active),color(c,"surface",surface),color(c,"bar",bar),divider,
                color(c,"rim",rim),color(c,"highlight",highlight),color(c,"confirm",confirm),
                color(c,"confirmDown",confirmDown),color(c,"orbTop",orbTop),color(c,"orbBottom",orbBottom));
    }

    static Appearance preview(int id, boolean systemDark) {
        if(id==0) return systemDark ? JADE_DARK : JADE_LIGHT;
        return id>0 && id<PRESETS.length ? PRESETS[id] : JADE_LIGHT;
    }

    final boolean dark, neumorphic;
    final int ink, muted, accent, accentSoft, paper, control, active, surface, bar;
    final int divider, rim, highlight, confirm, confirmDown, orbTop, orbBottom;

    private Appearance(boolean dark,boolean neumorphic,int ink,int muted,int accent,int accentSoft,
                       int paper,int control,int active,int surface,int bar,
                       int divider,int rim,int highlight,int confirm,int confirmDown,
                       int orbTop,int orbBottom) {
        this.dark=dark; this.neumorphic=neumorphic;
        this.ink=ink; this.muted=muted; this.accent=accent; this.accentSoft=accentSoft;
        this.paper=paper; this.control=control; this.active=active; this.surface=surface;
        this.bar=bar; this.divider=divider; this.rim=rim; this.highlight=highlight;
        this.confirm=confirm; this.confirmDown=confirmDown;
        this.orbTop=orbTop; this.orbBottom=orbBottom;
    }

    enum Shortcut {
        EMOJI("表情",true), CLIPS("剪贴板",true), EDIT("文本编辑",false),
        TRANSLATE("文A 翻译",true), VOICE("语音键盘",false), HIDE("收起键盘",true), LAYOUT("切换键盘",true);
        final String label;
        final boolean enabled;
        Shortcut(String label,boolean enabled) { this.label=label; this.enabled=enabled; }
        int bit() { return 1<<ordinal(); }
    }
    static int defaults() {
        int mask=0;
        for(Shortcut item:Shortcut.values()) if(item.enabled) mask|=item.bit();
        return mask;
    }
    static int toolbar(SharedPreferences prefs) {
        if(!prefs.contains("toolbarV2")) return defaults();
        return prefs.getInt("toolbar",defaults());
    }
    static AlertDialog customize(Context context) {
        SharedPreferences prefs=Cloud.prefs(context);
        Shortcut[] items=Shortcut.values();
        int mask=toolbar(prefs);
        String[] labels=new String[items.length];
        boolean[] checked=new boolean[items.length];
        for(Shortcut item:items) {
            labels[item.ordinal()]=item.label;
            checked[item.ordinal()]=(mask&item.bit())!=0;
        }
        return new AlertDialog.Builder(context).setTitle("工具栏快捷键")
            .setMultiChoiceItems(labels,checked,(d,i,on)->checked[i]=on)
            .setNeutralButton("恢复默认",(d,w)->prefs.edit().remove("toolbar").putBoolean("toolbarV2",true).apply())
            .setNegativeButton("取消",null).setPositiveButton("保存",(d,w)->{
                int value=0;
                for(Shortcut item:items) if(checked[item.ordinal()]) value|=item.bit();
                prefs.edit().putInt("toolbar",value).putBoolean("toolbarV2",true).putBoolean("layoutShortcutSet",true).apply();
            }).create();
    }
}
