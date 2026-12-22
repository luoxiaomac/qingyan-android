// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.HashMap;
import java.util.Map;

/** Offline Chinese keyword -> Emoji and Emoticon (kaomoji) candidate suggestions. */
final class EmojiSuggest {
    private static final class Entry {
        final String emoji;
        final String emoticon;
        Entry(String emoji, String emoticon) {
            this.emoji = emoji;
            this.emoticon = emoticon;
        }
    }

    private static final Map<String, Entry> TABLE = new HashMap<>(768);

    private static void add(String key, String emoji, String emoticon) {
        TABLE.put(key, new Entry(emoji, emoticon));
    }

    static {
        // Joy & Laughter
        add("哈哈", "😄", "(≧ω≦)");
        add("哈哈哈", "😂", "(≧▽≦)");
        add("哈哈哈哈", "🤣", "(≧∇≦)b");
        add("笑死", "🤣", "(*≧▽≦)");
        add("开心", "😊", "(｡•ᴗ•｡)");
        add("高兴", "😄", "٩(ˊᗜˋ*)و");
        add("快乐", "🥳", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧");
        add("偷笑", "🤭", "(￣y▽￣)╭");
        add("微笑", "🙂", "(◡‿◡)");
        add("嘿嘿", "😁", "(๑>ᴗ<๑)");
        add("嘻嘻", "😆", "(๑´ㅂ`๑)");
        add("耶", "✌️", "٩(˃̶͈̀௰˂̶͈́)و");

        // Love & Affection
        add("爱你", "❤️", "(♥ω♥*)");
        add("喜欢", "😍", "(´,,•ω•,,)♡");
        add("比心", "🫶", "(づ｡◕‿‿◕｡)づ♡");
        add("么么哒", "😘", "( ˘ ³˘)♥");
        add("亲亲", "😘", "(っ˘з(˘⌣˘ )");
        add("抱抱", "🤗", "(つ´∀`)つ");
        add("想你", "🥰", "(｡•́︿•̀｡)♡");
        add("心动", "💓", "(♡°▽°♡)");
        add("贴贴", "🥰", "(っ´ω`c)♡");
        add("晚安", "🌙", "(∪｡∪)｡｡｡zzZ");
        add("早安", "☀️", "(｡•̀ᴗ-)✧");
        add("早上好", "☀️", "ヾ(◍°∇°◍)ﾉﾞ");

        // Gratitude & Politeness
        add("谢谢", "🙏", "(人´∀`)♪");
        add("感谢", "🙏", "m(_ _)m");
        add("辛苦了", "💐", "(´･ω･`)ﾉ(._.`)");
        add("抱歉", "🙇", "m(_ _)m");
        add("对不起", "😔", "(｡•́︿•̀｡)");
        add("不好意思", "😅", "(*/ω＼*)");
        add("拜拜", "👋", "( ^_^)/~~");
        add("再见", "👋", "(*￣▽￣)ﾉ");
        add("欢迎", "🎉", "ヾ(≧▽≦*)o");

        // Agreement & Approval
        add("好的", "👌", "(•̀ᴗ•́)و");
        add("收到", "🫡", "(￣^￣)ゞ");
        add("可以", "👌", "(・∀・)b");
        add("没问题", "👌", "(•̀ω•́)✧");
        add("搞定", "✅", "٩(•̀ᴗ•́)و");
        add("完成", "✅", "(ง •̀_•́)ง");
        add("点赞", "👍", "(｡•̀ᴗ-)👍");
        add("棒", "👍", "d(d＇∀＇)");
        add("太棒了", "👏", "ヾ(✿ﾟ▽ﾟ)ノ");
        add("厉害", "🔥", "(๑•̀ㅂ•́)و✧");
        add("牛", "🐮", "( •̀ ω •́ )✧");
        add("绝了", "🔥", "∑(ﾟДﾟノ)ノ");
        add("加油", "💪", "(ง •̀_•́)ง");
        add("冲", "🚀", "ε=ε=ε=┏(゜ロ゜;)┛");
        add("鼓掌", "👏", "👏(ˊᗜˋ*)");
        add("稳", "💯", "(￣︶￣)b");

        // Sad, Cry & Comfort
        add("难过", "😢", "(´；ω；`)");
        add("哭了", "😭", "(T_T)");
        add("委屈", "🥺", "(｡•́︿•̀｡)");
        add("伤心", "💔", "(;´༎ຶД༎ຶ`)");
        add("叹气", "😮‍💨", "( ´Д`)y━･~~");
        add("心疼", "🫂", "(´･_･`)");
        add("崩溃", "🤯", "(╯°□°）╯︵ ┻━┻");
        add("裂开", "🫠", "(°ー°〃)");
        add("救命", "🆘", "∑(O_O;)");

        // Surprise, Speechless & Confusion
        add("震惊", "😱", "Σ(っ °Д °;)っ");
        add("惊讶", "😲", "(⊙_⊙;)");
        add("无语", "😑", "(ー_ー)!!");
        add("汗", "😅", "(￣▽￣;)");
        add("尴尬", "😅", "(;¬_¬)");
        add("疑惑", "🤔", "(・_・?)");
        add("问号", "❓", "(・◇・)?");
        add("什么", "❓", "(ﾟДﾟ≡ﾟДﾟ)?");
        add("不会吧", "😳", "(⊙o⊙)");
        add("真的吗", "🤨", "(・_・)ノ");
        add("吃瓜", "🍉", "( ´∀`)σ");

        // Anger & Playful Annoyance
        add("生气", "😠", "(╬ Ò﹏Ó)");
        add("气死", "😤", "(#`Д´)ﾉ");
        add("烦死了", "😩", "(；一_一)");
        add("哼", "😤", "(｀へ´)");
        add("讨厌", "😒", "(¬_¬)");

        // Work, Study & Daily Life
        add("摸鱼", "🐟", "┐(´ー｀)┌");
        add("上班", "💼", "(´-ω-`)");
        add("下班", "🏃", "ヾ(◍°∇°◍)ﾉﾞ");
        add("加班", "💻", "(x_x)");
        add("开会", "📊", "(・_・;)");
        add("周末", "🎈", "ヽ(✿ﾟ▽ﾟ)ノ");
        add("放假", "🏖️", "٩(ˊᗜˋ*)و");
        add("睡觉", "😴", "(∪｡∪)｡｡｡zzZ");
        add("困了", "🥱", "(´〜｀*) zzz");
        add("累了", "😫", "(:3_ヽ)_");
        add("打卡", "📌", "(•̀ᴗ•́)و");
        add("学习", "📚", "(ง •̀_•́)ง");
        add("思考", "🤔", "(・-・*)");
        add("灵感", "💡", "(*ﾟ∀ﾟ*)");

        // Food & Drink
        add("吃饭", "🍚", "(๑´ڡ`๑)");
        add("干饭", "🍜", "(っ˘ڡ˘ς)");
        add("饿了", "🤤", "(¯﹃¯)");
        add("好吃", "😋", "(๑´ڡ`๑)");
        add("咖啡", "☕", "( ´ ▽ ` )つ☕");
        add("奶茶", "🧋", "(｡•̀ᴗ-)✧🧋");
        add("火锅", "🍲", "(っ˘ڡ˘ς)");
        add("烧烤", "🍢", "(๑´ڡ`๑)");
        add("干杯", "🍻", "( ^_^)／▼☆▼＼(^_^ )");
        add("喝酒", "🍺", "ヽ(°◇° )ノ");
        add("蛋糕", "🎂", "♪(´▽｀)");

        // Celebration & Luck
        add("生日", "🎂", "🎉(≧▽≦)🎉");
        add("生日快乐", "🎂", "★⌒ヽ(●´ε`●)Chu♪");
        add("恭喜", "🎉", "ヾ(≧▽≦*)o");
        add("发财", "🧧", "💰(✧∀✧)💰");
        add("红包", "🧧", "(人´∀`)");
        add("好运", "🍀", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧");
        add("礼物", "🎁", "(つ≧▽≦)つ🎁");
        add("新年快乐", "🧨", "🎉(≧∇≦)ﾉ");

        // Weather, Nature & Pets
        add("下雨", "🌧️", "(´･_･`)☔");
        add("太阳", "☀️", "(｡•̀ᴗ-)✧");
        add("彩虹", "🌈", "✧*｡٩(ˊᗜˋ*)و✧*｡");
        add("下雪", "❄️", "(*ˊᗜˋ*)❄️");
        add("鲜花", "🌸", "(✿◡‿◡)");
        add("猫", "🐱", "(=^･ω･^=)");
        add("猫咪", "🐱", "(=^･ｪ･^=)");
        add("狗", "🐶", "▼・ᴥ・▼");
        add("狗狗", "🐶", "(U・x・U)");
        add("熊猫", "🐼", "ʕ •ᴥ•ʔ");
        add("兔子", "🐰", "(・x・)");
        add("星星", "⭐", "☆*:.｡.o(≧▽≦)o.｡.:*☆");
        add("月亮", "🌙", "(◡‿◡✿)");

        // Cool & Miscellaneous
        add("酷", "😎", "(▀̿Ĺ̯▀̿ ̿)");
        add("帅", "😎", "( •̀ ω •́ )y");
        add("美", "✨", "(✿◠‿◠)");
        add("可爱", "🥰", "(｡･ω･｡)ﾉ♡");
        add("害羞", "😳", "(*/ω＼*)");
        add("捂脸", "🤦", "(－‸ლ)");
        add("摊手", "🤷", "¯\\_(ツ)_/¯");
        add("沉默", "😶", "(・_・)");
        add("秘密", "🤫", "(￣b￣)");
        add("音乐", "🎵", "♪(´ε｀ )");
        add("运动", "🏃", "(ง •̀_•́)ง");
        add("旅行", "✈️", "ヽ(✿ﾟ▽ﾟ)ノ");
        add("开车", "🚗", "ε=ε=ε=(~￣▽￣)~");
        add("钱", "💰", "($ _ $)");
        aliases("哈哈 笑疯了 笑出声 哈哈哈哈哈 笑喷了 乐死了 哈哈嗝");
        aliases("笑死 笑死了 笑死我了 笑不活了 太搞笑了 笑晕了 绷不住了 蚌埠住了");
        aliases("开心 开心死了 好开心 真开心 太开心了 开心果 开心点");
        aliases("高兴 真高兴 很高兴 太高兴了 好高兴");
        aliases("偷笑 偷着乐 暗喜 偷乐");
        aliases("微笑 笑脸 笑一笑 笑了");
        aliases("耶 好耶 欧耶 好棒耶 赢了 成功啦");
        aliases("爱你 爱你哟 爱你哦 我爱你 我爱你们 爱了 爱啦 爱死了");
        aliases("喜欢 超喜欢 好喜欢 喜欢你 太喜欢了 很喜欢");
        aliases("比心 给你比心 小心心 爱心 送你花花");
        aliases("亲亲 亲一下 亲一个 么么 啵啵 亲爱的");
        aliases("抱抱 抱一个 抱一下 云抱抱 给你抱抱 拥抱");
        aliases("想你 想你了 好想你 想你们 有点想你 想念");
        aliases("心动 心动了 心跳 怦然心动");
        aliases("晚安 睡啦 睡了 晚安啦 晚安安 做个好梦 好梦 明天见");
        aliases("早安 早呀 早啊 早上好呀 早早早 早起");
        aliases("谢谢 谢啦 谢了 多谢 谢谢你 谢谢大家 太感谢了 谢谢你们");
        aliases("感谢 非常感谢 感恩 感激 真心感谢");
        aliases("辛苦了 辛苦啦 辛苦你了 大家辛苦了 辛苦辛苦");
        aliases("抱歉 真抱歉 非常抱歉 抱歉了 见谅");
        aliases("对不起 对不住 我的错 我错了 认错");
        aliases("拜拜 拜了 回头见 先走啦 再会 下次见 回见");
        aliases("欢迎 欢迎你 欢迎回来 欢迎光临 欢迎加入");
        aliases("好的 好呀 好嘞 好哒 好滴 好吧 行啊 好好好");
        aliases("收到 收到了 明白了 了解了 知道啦 收到啦");
        aliases("可以 可以啊 可以的 没毛病 行的 没问题的");
        aliases("搞定 搞定了 完事 大功告成 弄好了 解决了");
        aliases("点赞 赞一个 点个赞 赞同 同意 支持 支持你");
        aliases("太棒了 棒棒哒 真棒 真不错 好棒 很棒 太好了");
        aliases("厉害 好厉害 太厉害了 厉害了 真厉害 佩服 服了");
        aliases("牛 牛啊 牛逼 太牛了 牛哇 牛掰 真牛");
        aliases("绝了 太绝了 绝绝子 无敌了 神了");
        aliases("加油 加把劲 继续加油 加油呀 奥利给 努力 坚持住");
        aliases("冲 冲鸭 冲啊 冲冲冲 出发 开冲");
        aliases("鼓掌 掌声 掌声鼓励 拍手 热烈鼓掌");
        aliases("难过 不开心 难受 好难过 我好难过 难过了");
        aliases("哭了 哭哭 想哭 要哭了 哭死 呜呜 呜呜呜 泪目");
        aliases("委屈 好委屈 委屈死了 可怜 弱小可怜");
        aliases("伤心 伤心了 心碎 心碎了 好伤心 扎心");
        aliases("叹气 唉 哎呀 哎哟 叹息");
        aliases("崩溃 崩溃了 我崩溃了 疯了 要疯了");
        aliases("裂开 我裂开了 人麻了 麻了 破防了");
        aliases("震惊 震惊了 惊呆了 看呆了 目瞪口呆 天哪");
        aliases("无语 好无语 无语了 服气 无话可说");
        aliases("尴尬 好尴尬 尴尬了 社死 社死了");
        aliases("疑惑 不懂 没看懂 看不懂 迷惑 迷茫 不理解");
        aliases("真的吗 真的假的 认真的吗 真的吗你确定 真的假的啊");
        aliases("吃瓜 围观 看戏 搬好板凳 坐等 吃瓜群众");
        aliases("生气 生气了 气人 好气 气死了 气死我了");
        aliases("烦死了 烦人 心烦 好烦 烦躁 脾气");
        aliases("摸鱼 偷懒 划水 带薪摸鱼 摸会鱼");
        aliases("上班 开工 工作 赶工 上班了 搬砖 打工人");
        aliases("下班 下班了 下班啦 收工 收工了 下班回家");
        aliases("加班 加班中 熬夜 又加班了 加班了");
        aliases("开会 开会中 开个会 开会了 会议");
        aliases("放假 休假 假期 放假了 放假啦 休息日");
        aliases("睡觉 睡觉了 去睡觉 睡觉啦 去睡了 睡着了 午睡");
        aliases("困了 好困 困死了 犯困 好想睡觉 打瞌睡");
        aliases("累了 累死了 好累 心累 疲惫 累瘫了");
        aliases("学习 读书 看书 复习 考试 写作业");
        aliases("思考 想想 想一下 考虑一下 想一想 我想想");
        aliases("吃饭 开饭 午饭 晚饭 早餐 晚餐 吃饭了 吃饭啦");
        aliases("饿了 好饿 肚子饿了 饿死了 饿坏了");
        aliases("好吃 太好吃了 美味 美食 真的好吃 真香");
        aliases("咖啡 喝咖啡 冰美式 拿铁 来杯咖啡");
        aliases("奶茶 喝奶茶 珍珠奶茶 来杯奶茶");
        aliases("干杯 走一个 碰杯 庆祝");
        aliases("生日快乐 生快 生日快乐呀 祝你生日快乐");
        aliases("恭喜 恭喜你 恭喜恭喜 祝贺 祝福你");
        aliases("好运 好运来 祝你好运 好运连连 顺顺利利");
        aliases("下雨 下雨了 雨天 大雨 小雨 暴雨");
        aliases("下雪 下雪了 雪花 雪天 堆雪人");
        aliases("猫咪 小猫 猫猫 小猫咪 喵喵 喵星人");
        aliases("狗狗 小狗 狗子 修勾 汪汪 小狗狗");
        aliases("可爱 好可爱 超可爱 太可爱了 可可爱爱 萌萌哒");
        aliases("旅行 旅游 旅行中 出去玩 坐飞机 出差");
        aliases("音乐 听歌 唱歌 听音乐 好听");
        aliases("运动 健身 跑步 锻炼 走起");
    }

    private static void aliases(String group) {
        String[] keys=group.split(" ");
        Entry entry=TABLE.get(keys[0]);
        for(int i=1;i<keys.length;i++) TABLE.putIfAbsent(keys[i],entry);
    }
    static int keywordCount() { return TABLE.size(); }

    private static Entry find(String word) {
        if (word == null || word.isEmpty()) return null;
        Entry exact=TABLE.get(word);
        if(exact!=null || word.length()<3) return exact;
        int end=word.length();
        while(end>=3 && end>=word.length()-1 && "啊呀呢啦哇哦吧嘛哈了～".indexOf(word.charAt(end-1))>=0) {
            Entry stem=TABLE.get(word.substring(0,--end));
            if(stem!=null) return stem;
        }
        return null;
    }

    /** Insert matching Emoji and/or Emoticon candidates into [word, py, ...] pairs. */
    static String[] inject(String[] items, boolean emojiOn, boolean emoticonOn) {
        if ((!emojiOn && !emoticonOn) || items == null || items.length < 2) return items;
        Entry hit = find(items[0]);
        String py = items[1];
        if (hit == null && items.length >= 4) {
            hit = find(items[2]);
            py = items[3];
        }
        if (hit == null) return items;
        String e1 = (emojiOn && hit.emoji != null && !contains(items, hit.emoji)) ? hit.emoji : null;
        String e2 = (emoticonOn && hit.emoticon != null && !contains(items, hit.emoticon)) ? hit.emoticon : null;
        int extraCount = (e1 != null ? 1 : 0) + (e2 != null ? 1 : 0);
        if (extraCount == 0) return items;

        // Place right after top 2 text candidates (index 4), or at end if fewer.
        int insertAt = Math.min(4, items.length);
        int maxPairs = 32;
        int total = Math.min(maxPairs, items.length + extraCount * 2);
        String[] out = new String[total];
        System.arraycopy(items, 0, out, 0, insertAt);
        int pos = insertAt;
        if (e1 != null && pos + 2 <= total) { out[pos++] = e1; out[pos++] = py; }
        if (e2 != null && pos + 2 <= total) { out[pos++] = e2; out[pos++] = py; }
        int remain = total - pos;
        if (remain > 0 && insertAt < items.length) {
            System.arraycopy(items, insertAt, out, pos, Math.min(remain, items.length - insertAt));
        }
        return out;
    }

    /** Post-commit suggestion for the idle bar when no personal text prediction exists. */
    static String afterCommit(String tail, boolean emojiOn, boolean emoticonOn) {
        if ((!emojiOn && !emoticonOn) || tail == null || tail.isEmpty()) return "";
        int len = tail.length();
        for (int n = Math.min(7, len); n >= 1; n--) {
            Entry hit = find(tail.substring(len - n));
            if (hit != null) {
                if (emojiOn && hit.emoji != null) return hit.emoji;
                if (emoticonOn && hit.emoticon != null) return hit.emoticon;
            }
        }
        return "";
    }

    private static boolean contains(String[] items, String value) {
        for (int i = 0; i < items.length; i += 2) {
            if (value.equals(items[i])) return true;
        }
        return false;
    }
}
