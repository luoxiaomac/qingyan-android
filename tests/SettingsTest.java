// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.HashSet;
import static org.qingyan.ink.SettingsCatalog.*;

public final class SettingsTest {
    static void route(String query,int page,String tag) {
        assert find(query).stream().anyMatch(result -> result.page==page && tag.equals(result.anchor)):query;
    }

    public static void main(String[] args){
        assert HOME==0 && LOOK==1 && TRANSLATE==2 && SPEAK==3 && PACKS==4 && PRIVACY==5;
        HashSet<Integer> pages=new HashSet<>();
        assert HEADINGS.length==GROUPS.length;
        for(int[] group:GROUPS) for(int page:group){
            assert pages.add(page);
            assert page!=HOME && page!=FIND && !TITLES[page].isEmpty();
            assert find(TITLES[page]).stream().anyMatch(item -> item.page==page):TITLES[page];
        }
        assert pages.size()==TITLES.length-2;
        assert find(" ").size()==6;
        assert find("unrelated text").isEmpty();
        route(" 9 键 ",LOOK,"layout");
        route("jiu jian",LOOK,"layout");
        route("皮肤",LOOK,"theme");
        route("振动",TOUCH,"touch");
        route("键盘高度",TOUCH,"touch");
        route("长按语音",TOUCH,"space");
        route("Emoji",TYPING,"predict");
        route("错词",PRIVACY,"learning");
        route("剪切板",PRIVACY,"clip");
        route("API Key",TRANSLATE,"");
        route("QwEn",SPEAK,"");
        route("词库下载",PACKS,"");
        route("导出",MORE,"profile");
        System.out.println("Settings sections, IME links and local search aliases OK");
    }
}
