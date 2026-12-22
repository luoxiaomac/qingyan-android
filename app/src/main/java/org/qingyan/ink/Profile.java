// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.*;
import java.util.*;

final class Profile {
    private static final int LIMIT=65536;
    private static final Set<String> FIELDS=new HashSet<>(Arrays.asList(
            "version","theme","height","symbolSwipe","ninePunctuation","style","custom","colors","phrases"));
    static final String[] PALETTE={"ink","muted","accent","paper","control","active","surface",
            "bar","rim","highlight","confirm","confirmDown","orbTop","orbBottom"};
    private final JSONObject data;
    private Profile(JSONObject data) { this.data=data; }

    static String export(SharedPreferences p,boolean includeText) throws Exception {
        // Never iterate over the cloud preferences or the learning store.
        int activeTheme=Appearance.theme(p);
        int exportTheme=activeTheme<Appearance.THEMES.length ? activeTheme : 1;
        String exportColors=p.getString("palette","{}");
        if(activeTheme>=Appearance.THEMES.length) {
            java.util.List<Appearance.CustomTheme> custom=Appearance.customThemes(p);
            int idx=activeTheme-Appearance.THEMES.length;
            if(idx>=0 && idx<custom.size()) {
                exportTheme=custom.get(idx).base;
                exportColors=custom.get(idx).colors.toString();
            }
        }
        JSONObject out=new JSONObject().put("version",1).put("theme",exportTheme)
                .put("height",p.getInt("height",100)).put("symbolSwipe",p.getInt("symbolSwipe",0))
                .put("colors",new JSONObject(exportColors));
        JSONArray marks=new JSONArray();
        for(String mark:p.getString("ninePunctuation","，\n。\n？\n！\n…\n、").split("\n")) marks.put(mark);
        out.put("ninePunctuation",marks);
        int style=p.getInt("style",0);
        if(style!=5 || includeText) out.put("style",style);
        if(includeText) {
            if(style==5) out.put("custom",p.getString("custom",""));
            out.put("phrases",new JSONObject(p.getString("phrases","{}")));
        }
        String json=out.toString(2);
        if(json.getBytes("UTF-8").length>LIMIT) throw new IOException();
        return json;
    }
    static Profile read(InputStream input) throws Exception {
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] block=new byte[4096];
        for(int n;(n=input.read(block))!=-1;) {
            if(bytes.size()+n>LIMIT) throw new IOException();
            bytes.write(block,0,n);
        }
        String text=bytes.toString("UTF-8");
        // The only collections allowed are the root and one level of fields.
        boolean quoted=false;
        int depth=0;
        for(int i=0;i<text.length();i++) {
            char c=text.charAt(i);
            if(quoted && c=='\\') { i++; continue; }
            if(c=='"') quoted=!quoted;
            if(quoted) continue;
            if(c=='/' || c=='\'' || c=='#') throw new IOException();
            if(c=='{' || c=='[') { if(++depth>2) throw new IOException(); }
            if(c=='}' || c==']') depth--;
        }
        JSONTokener parser=new JSONTokener(text);
        JSONObject d=new JSONObject(parser);
        if(parser.nextClean()!=0 || !Integer.valueOf(1).equals(d.get("version")) || d.length()<2) throw new IOException();
        for(Iterator<String> i=d.keys();i.hasNext();) if(!FIELDS.contains(i.next())) throw new IOException();
        range(d,"theme",0,Appearance.THEMES.length-1);
        range(d,"height",85,125);
        range(d,"symbolSwipe",0,2);
        range(d,"style",0,Cloud.STYLE.length-1);
        if(d.has("custom")!= (d.optInt("style")==5)) throw new IOException();
        if(d.has("custom")) {
            if(!(d.get("custom") instanceof String)) throw new IOException();
            String customText=d.getString("custom");
            if(customText.length()>2048 || customText.matches("(?s).*[\\p{Cf}\\p{Cc}&&[^\\n]].*")) throw new IOException();
        }
        if(d.has("ninePunctuation")) {
            JSONArray a=d.getJSONArray("ninePunctuation");
            if(a.length()<1 || a.length()>9) throw new IOException();
            Set<String> seen=new HashSet<>();
            for(int i=0;i<a.length();i++) {
                String s=a.getString(i);
                if(!(a.get(i) instanceof String) || !s.matches("[\\p{P}\\p{S}]{1,2}") || !seen.add(s)) throw new IOException();
            }
        }
        if(d.has("phrases")) {
            JSONObject phrases=d.getJSONObject("phrases");
            if(phrases.length()>128) throw new IOException();
            for(Iterator<String> i=phrases.keys();i.hasNext();) {
                String key=i.next();
                if(!key.matches("[a-z]{2,32}|[2-9]{2,32}") || !(phrases.get(key) instanceof String)
                        || !phrases.getString(key).matches("[^\\p{Cc}\\p{Cf}]{1,64}") || phrases.getString(key).trim().isEmpty())
                    throw new IOException();
            }
        }
        if(d.has("colors")) {
            JSONObject colors=d.getJSONObject("colors");
            for(Iterator<String> i=colors.keys();i.hasNext();) {
                String key=i.next();
                if(!Arrays.asList(PALETTE).contains(key) || !colors.getString(key).matches("#(?:[a-fA-F0-9]{6}|[a-fA-F0-9]{8})"))
                    throw new IOException();
            }
        }
        return new Profile(d);
    }
    private static void range(JSONObject d,String key,int min,int max) throws Exception {
        if(d.has(key) && (!(d.get(key) instanceof Integer) || d.getInt(key)<min || d.getInt(key)>max)) throw new IOException();
    }
    String preview() throws Exception { return data.toString(2); }
    boolean hasColors() { return data.has("colors") && data.optJSONObject("colors")!=null && data.optJSONObject("colors").length()>0; }
    int themeBase() { return data.optInt("theme",1); }
    JSONObject colors() { return data.optJSONObject("colors"); }
    boolean hasStyle() { return data.has("custom") || data.has("style"); }
    boolean hasPhrases() { return data.has("phrases"); }

    private static String normalizeHex(String raw) {
        if(raw==null) return null;
        String s=raw.trim();
        if(s.matches("#[a-fA-F0-9]{3}")) {
            return "#"+s.charAt(1)+s.charAt(1)+s.charAt(2)+s.charAt(2)+s.charAt(3)+s.charAt(3);
        }
        return s.matches("#(?:[a-fA-F0-9]{6}|[a-fA-F0-9]{8})") ? s : null;
    }

    /** Sanitizes LLM JSON output (filling version, dropping unknown keys, normalizing #RGB) then validates via read(). */
    static Profile fromAi(String raw,String[] nameOut) throws Exception {
        JSONObject src=new JSONObject(raw);
        if(nameOut!=null && nameOut.length>0 && src.opt("name") instanceof String) {
            nameOut[0]=src.optString("name","").trim();
        }
        JSONObject clean=new JSONObject();
        clean.put("version",1);
        if(src.has("theme") && src.opt("theme") instanceof Number) {
            int t=src.optInt("theme",1);
            if(t>=0 && t<Appearance.THEMES.length) clean.put("theme",t);
        }
        if(src.has("height") && src.opt("height") instanceof Number) {
            int h=src.optInt("height",100);
            if(h>=85 && h<=125) clean.put("height",h);
        }
        if(src.has("symbolSwipe") && src.opt("symbolSwipe") instanceof Number) {
            int sw=src.optInt("symbolSwipe",0);
            if(sw>=0 && sw<=2) clean.put("symbolSwipe",sw);
        }
        if(src.opt("custom") instanceof String && !src.optString("custom","").trim().isEmpty()) {
            clean.put("style",5);
            clean.put("custom",src.optString("custom","").trim());
        } else if(src.has("style") && src.opt("style") instanceof Number) {
            int st=src.optInt("style",0);
            if(st>=0 && st<Cloud.STYLE.length && st!=5) clean.put("style",st);
        }
        JSONObject rawColors=src.optJSONObject("colors");
        if(rawColors!=null) {
            JSONObject c=new JSONObject();
            Set<String> allowed=new HashSet<>(Arrays.asList(PALETTE));
            for(Iterator<String> it=rawColors.keys();it.hasNext();) {
                String k=it.next();
                if(!allowed.contains(k)) continue;
                String hex=normalizeHex(rawColors.optString(k,null));
                if(hex!=null) c.put(k,hex);
            }
            if(c.length()>0) {
                clean.put("colors",c);
                if(!clean.has("theme")) clean.put("theme",1);
            }
        }
        JSONObject rawPhrases=src.optJSONObject("phrases");
        if(rawPhrases!=null && rawPhrases.length()>0) {
            JSONObject ph=new JSONObject();
            for(Iterator<String> it=rawPhrases.keys();it.hasNext() && ph.length()<128;) {
                String k=it.next();
                String v=rawPhrases.optString(k,"").trim();
                if(k.matches("[a-z]{2,32}|[2-9]{2,32}") && v.matches("[^\\p{Cc}\\p{Cf}]{1,64}")) ph.put(k,v);
            }
            if(ph.length()>0) clean.put("phrases",ph);
        }
        JSONArray rawMarks=src.optJSONArray("ninePunctuation");
        if(rawMarks!=null && rawMarks.length()>=1) {
            JSONArray a=new JSONArray();
            Set<String> seen=new HashSet<>();
            for(int i=0;i<rawMarks.length() && a.length()<9;i++) {
                String s=rawMarks.optString(i,"");
                if(s.matches("[\\p{P}\\p{S}]{1,2}") && seen.add(s)) a.put(s);
            }
            if(a.length()>=1) clean.put("ninePunctuation",a);
        }
        byte[] bytes=clean.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return read(new ByteArrayInputStream(bytes));
    }
    void apply(SharedPreferences p) throws Exception {
        apply(p, false);
    }
    void apply(SharedPreferences p, boolean mergePhrases) throws Exception {
        SharedPreferences.Editor e=p.edit();
        for(String key:new String[]{"theme","height","symbolSwipe","style"}) if(data.has(key)) e.putInt(key,data.getInt(key));
        if(data.has("custom")) e.putString("custom",data.getString("custom"));
        if(data.has("ninePunctuation")) {
            JSONArray marks=data.getJSONArray("ninePunctuation");
            StringBuilder s=new StringBuilder();
            for(int i=0;i<marks.length();i++) { if(i>0) s.append('\n'); s.append(marks.getString(i)); }
            e.putString("ninePunctuation",s.toString());
        }
        if(data.has("phrases")) {
            JSONObject incoming=data.getJSONObject("phrases");
            if(mergePhrases) {
                JSONObject merged;
                try { merged=new JSONObject(p.getString("phrases","{}")); }
                catch(Exception ignored) { merged=new JSONObject(); }
                for(Iterator<String> it=incoming.keys();it.hasNext() && merged.length()<128;) {
                    String k=it.next();
                    merged.put(k,incoming.getString(k));
                }
                e.putString("phrases",merged.toString());
            } else {
                e.putString("phrases",incoming.toString());
            }
        }
        if(data.has("colors")) e.putString("palette",data.getJSONObject("colors").toString());
        else if(data.has("theme")) e.remove("palette");
        e.apply();
    }
}
