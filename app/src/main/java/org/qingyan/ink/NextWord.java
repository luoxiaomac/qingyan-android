// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.HashMap;
import java.util.Map;

/**
 * Local offline next-word association engine:
 * 1) Personal UserLM follow-up (highest priority)
 * 2) Curated everyday Mandarin conversational follow-ups (works even without .gram)
 * 3) Wanxiang .gram continuations (up to one verified three-character term)
 * Emoji or emoticon appears before chat and model results when enabled.
 * Includes anti-repetition filtering so rapid tapping never loops.
 */
final class NextWord {
    private static final String[] EMPTY = new String[0];
    private static final Map<String, String[]> CHAT = new HashMap<>(160);

    private static void add(String key, String... next) {
        CHAT.put(key, next);
    }

    static {
        add("今天", "晚上", "下午", "天气", "怎么", "有空", "加班", "真好");
        add("明天", "早上", "下午", "晚上", "一起", "见面", "几点", "有空");
        add("后天", "上午", "下午", "晚上", "一起", "见面");
        add("昨天", "晚上", "下午", "说的", "去", "忘记");
        add("晚上", "一起", "吃饭", "有空", "几点", "回去", "见");
        add("早上", "好", "起来", "几点", "吃早饭", "出门");
        add("中午", "一起", "吃饭", "休息", "几点", "点外卖");
        add("下午", "有空", "开会", "过去", "几点", "茶");
        add("周末", "有空", "一起", "出去", "去哪", "休息", "见");
        add("现在", "有空", "方便", "过去", "出发", "在家", "忙吗");
        add("刚才", "说的", "发给你", "看了", "打给你", "忘说了");
        add("一会", "儿见", "发给你", "过去", "再说", "聊");
        add("一会儿", "见", "发给你", "过去", "再说", "聊");
        add("马上", "到", "回来", "发给你", "过去", "就好", "处理");
        add("我们", "一起", "明天", "先", "到了", "这边", "可以");
        add("你们", "那边", "一起", "什么时候", "几点", "先");
        add("他们", "已经", "还没", "说", "一起", "那边");
        add("自己", "注意", "看着办", "决定", "小心", "处理");
        add("大家", "好", "辛苦了", "注意", "一起", "看看");
        add("谢谢", "你", "大家", "老板", "哈", "啦", "支持");
        add("感谢", "大家", "支持", "你的", "理解", "配合");
        add("辛苦", "了", "啦", "大家", "你了");
        add("不好意思", "刚才", "久等了", "打扰了", "麻烦你", "哈");
        add("对不起", "刚才", "我错了", "让你", "久等了");
        add("没关系", "慢慢来", "没事", "不用客气", "理解");
        add("没事", "慢慢来", "不用担心", "没关系", "就好");
        add("不用", "客气", "谢", "担心", "麻烦", "急");
        add("好的", "收到", "马上", "没问题", "谢谢", "明白");
        add("收到", "谢谢", "马上处理", "好的", "明白");
        add("可以", "一起", "呀", "吗", "发给我", "试试");
        add("没问题", "马上", "交给我", "好的", "随时");
        add("怎么", "回事", "样", "办", "了", "说", "弄");
        add("什么", "时候", "意思", "情况", "地方", "东西");
        add("为什么", "这样", "这么", "没有", "会");
        add("哪里", "见", "吃饭", "买", "有", "去");
        add("几点", "开始", "出发", "见面", "下班", "到");
        add("多少", "钱", "个", "时间", "人", "次");
        add("有没有", "空", "时间", "推荐", "问题", "办法");
        add("不知道", "怎么", "为什么", "能不能", "什么时候");
        add("觉得", "怎么样", "不错", "可以", "有点", "挺好");
        add("感觉", "不错", "有点", "挺好", "还行", "奇怪");
        add("应该", "可以", "没问题", "不会", "差不多", "很快");
        add("可能", "会", "有点", "需要", "要", "来不及");
        add("已经", "到了", "发给你", "好了", "结束了", "开始");
        add("还没", "有", "吃饭", "下班", "到", "开始", "睡");
        add("准备", "出发", "吃饭", "回家", "睡觉", "开始");
        add("正在", "路上", "开会", "处理", "吃饭", "忙");
        add("一起", "吃饭", "去", "玩", "看看", "聊聊", "走");
        add("吃饭", "了吗", "去哪", "没有", "吧", "再说");
        add("下班", "了吗", "以后", "一起", "回家", "顺路");
        add("加班", "到几点", "辛苦了", "吗", "呢");
        add("回家", "路上", "注意安全", "了吗", "吃饭", "休息");
        add("到家", "了吗", "跟我说", "了", "报个平安");
        add("到了", "叫我", "跟我说", "等你", "楼下", "吗");
        add("路上", "注意安全", "小心", "有点堵", "慢慢开");
        add("注意", "安全", "休息", "身体", "保暖", "看");
        add("早点", "休息", "睡", "回去", "出发", "过来");
        add("晚安", "好梦", "早点睡", "明天见");
        add("早安", "加油", "开心", "今天");
        add("生日", "快乐", "开心", "礼物", "祝福");
        add("新年", "快乐", "好", "大吉", "顺利");
        add("恭喜", "发财", "你", "恭喜", "太棒了");
        add("帮我", "看看", "带一杯", "查一下", "拿一下", "发一下");
        add("麻烦", "你了", "帮我", "看一下", "发一下");
        add("发给", "我", "你", "大家", "老板");
        add("记得", "发给我", "带", "吃饭", "休息", "早点睡");
        add("别忘", "了", "带", "吃饭", "发给我");
        add("等一下", "马上", "我看下", "发给你", "就来");
        add("稍等", "一下", "片刻", "马上", "我看下");
        add("慢慢", "来", "吃", "走", "开", "看");
        add("有点", "累", "饿", "困", "忙", "堵", "贵");
        add("太", "好了", "棒了", "贵了", "离谱", "难了");
        add("真的", "吗", "假", "不错", "很棒", "可以");
        add("其实", "我也", "还好", "可以", "没必要", "挺好");
        add("不过", "还是", "确实", "可以", "我觉得", "还好");
        add("但是", "我觉得", "还是", "现在", "有点", "确实");
        add("如果", "有空", "可以", "需要", "方便", "没问题");
        add("因为", "今天", "最近", "时间", "有点", "太忙");
        add("所以", "还是", "我觉得", "我们", "先", "干脆");
        add("然后", "再", "我们", "一起", "去", "就");
        add("最近", "怎么样", "忙吗", "有点忙", "还好", "有空吗");
        add("天气", "真好", "不错", "很冷", "很热", "下雨");
        add("外面", "下雨了", "很冷", "很热", "风好大");
        add("手机", "没电了", "卡了", "信号", "充电");
        add("快递", "到了", "单号", "放门口", "驿站");
        add("外卖", "到了", "点什么", "还没到", "放门口");
        add("咖啡", "喝吗", "来一杯", "提神", "拿铁");
        add("电影", "好看吗", "一起看", "几点", "票");
        add("问题", "不大", "解决了", "在哪", "有点多");
        add("效果", "不错", "很好", "怎么样", "明显");
        add("功能", "不错", "好用", "完善", "上线");
        add("版本", "更新", "号", "发布", "体验");
    }

    // Resolve the only mutable input on the IME thread. Workers receive strings only.
    static String learned(Personal personal, boolean learning, String previousPick) {
        return learning && previousPick != null && !previousPick.isEmpty()
                ? personal.lookup(">" + previousPick) : "";
    }

    static String[] suggest(Session session, String learned,
                            String previousPick, String tail, String recentCommitted,
                            boolean emojiOn, boolean emoticonOn) {
        if (tail == null || tail.isEmpty()) return EMPTY;
        String[] out = new String[7];
        int n = 0;

        // Helper: deduplicate & prevent loops against recent 6 committed chars
        String recent = recentCommitted == null ? "" : recentCommitted;
        if (recent.length() > 6) recent = recent.substring(recent.length() - 6);

        // 1. Personal UserLM habitual follow-up
        if (!learned.isEmpty() && !learned.equals(previousPick) && !recent.contains(learned))
            out[n++] = learned;

        // Keep the reaction visible even if conversational suggestions fill the strip.
        String reaction=EmojiSuggest.afterCommit(tail,emojiOn,emoticonOn);
        if(!reaction.isEmpty() && !contains(out,n,reaction)) out[n++]=reaction;

        // 2. Curated everyday conversational follow-ups (clean, natural, zero latency)
        int maxLen = Math.min(4, tail.length());
        for (int len = maxLen; len >= 1 && n < 5; len--) {
            String key = tail.substring(tail.length() - len);
            String[] list = CHAT.get(key);
            if (list == null) continue;
            for (String w : list) {
                if (n >= 5) break;
                if (w.equals(previousPick) || recent.contains(w)) continue;
                if (!contains(out, n, w)) out[n++] = w;
            }
        }

        // 3. Keep the personal and curated leads when adding model suggestions.
        if (n < 6 && session != null && session.hasModel()) {
            String[] gram = session.predictNext(tail);
            if (gram != null) n=appendModel(out,n,gram,previousPick,recent);
        }

        if (n == 0) return EMPTY;
        String[] res = new String[n];
        System.arraycopy(out, 0, res, 0, n);
        return res;
    }

    private static boolean contains(String[] arr, int n, String val) {
        for (int i = 0; i < n; i++) if (val.equals(arr[i])) return true;
        return false;
    }

    static int appendModel(String[] out,int n,String[] gram,String previousPick,String recent) {
        // Five chat entries can leave just one slot. Give a verified triple
        // that slot only if we already have a lead and it is not a repeat.
        for (String word:gram) {
            if (n>=6) break;
            if (n==5) {
                for (String alt:gram) {
                    if (alt!=null && alt.length()==3 && !alt.equals(previousPick)
                            && !recent.contains(alt) && !contains(out,n,alt)) {
                        out[n++]=alt;
                        return n;
                    }
                }
            }
            if (word==null || word.isEmpty() || word.equals(previousPick)
                    || recent.contains(word) || contains(out,n,word)) continue;
            out[n++]=word;
        }
        return n;
    }
}
