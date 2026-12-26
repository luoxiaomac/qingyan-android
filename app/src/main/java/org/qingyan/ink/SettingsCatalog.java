// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.ArrayList;
import java.util.Locale;

/** Stable section IDs are also used by the IME shortcuts. Append new pages, never renumber them. */
final class SettingsCatalog {
    static final int HOME=0, LOOK=1, TRANSLATE=2, SPEAK=3, PACKS=4, PRIVACY=5,
            TOUCH=6, TYPING=7, MORE=8, FIND=9;
    static final String[] TITLES={"轻言","键盘外观","文A 翻译","语音输入","词典与增强","学习与隐私",
            "按键手感","打字与联想","更多设置","搜索设置"};
    static final int[][] GROUPS={{LOOK,TOUCH,TYPING},{SPEAK,TRANSLATE},{PACKS,PRIVACY,MORE}};
    static final String[] HEADINGS={"我的键盘","语音与翻译","管理"};

    // Search only this public list. Never inspect clipboard, learned words, personal phrases or credentials.
    static final class Link {
        final int page;
        final String anchor,title,terms;
        Link(int page,String anchor,String title,String aliases){
            this.page=page;
            this.anchor=anchor;
            this.title=title;
            terms=normalize(title)+" "+aliases.toLowerCase(Locale.ROOT);
        }
    }

    private static final Link[] LINKS={
        new Link(LOOK,"layout","全拼与九键","拼音布局 键盘切换 9键 九宫格 9宫格 九宫键盘 9键拼音 切换九键 全键盘 26键 二十六键 T9 pinyin quanpin jiujian"),
        new Link(LOOK,"theme","键盘主题","皮肤 颜色 深色 浅色 夜间 黑色 跟随系统 青玉白 墨玉夜 拟态 马卡龙 光核 AI生成 pifu theme skin"),
        new Link(TOUCH,"touch","键盘高度与震动","大小 高低 键盘太大 键盘太小 按键手感 震动强度 振动反馈 键盘声音 按键声音 音效 按键音 反馈 zhendong shengyin vibration sound"),
        new Link(SPEAK,"","语音输入","录音 听写 麦克风 说话 语音转文字 豆包 腾讯 混元 DeepSeek 智能整理 完全离线 免密钥 不用联网 APIKey Qwen Paraformer 热词 yuyin tingxie voice"),
        new Link(TRANSLATE,"","文A 翻译","翻译语言 跨语种 目标语言 英语 日语 日文 韩语 西班牙语 外语 风格 自定义提示词 prompt Gemini OpenAI DeepSeek 密钥 APIKey 润色 fanyi translate"),
        new Link(PRIVACY,"learning","管理已学词","忘记 删除 词频 学习 个人词库 错词 删词 记住"),
        new Link(LOOK,"font","键盘和候选字号","字体大小 字号 放大 缩小 看不清 大字 zihao font"),
        new Link(LOOK,"tools","工具栏快捷键","自定义 图标 常用按钮"),
        new Link(LOOK,"device","单手与折叠屏","分体 左手 右手 布局"),
        new Link(TOUCH,"space","长按空格听写","录音 长按语音 空格语音 预录 开麦 防误触 触发时间"),
        new Link(TOUCH,"feedback","按键动画与气泡","微弹 点击提示"),
        new Link(TYPING,"input","拼音与输入习惯","简体 繁体 拼音预览 自动空格 中英 英文加空格 英文空格 标点 成对符号 上滑 下滑 上标 手势 日期 算式 计算"),
        new Link(TYPING,"predict","词语和表情联想","颜文字 emoji 推荐 表情包 表情联想"),
        new Link(TYPING,"phrases","快捷短语","缩写 短句 文本替换 自定义 常用语"),
        new Link(TYPING,"fuzzy","模糊音","平翘舌 前后鼻音 n/l f/h"),
        new Link(TRANSLATE,"reply","怎么回与 AI 定制","生成皮肤 一句话定制 AI回复 润色"),
        new Link(PRIVACY,"clip","剪贴板与验证码","剪切板 复制 粘贴 历史 clipboard jiantieban 短信 手机号 单号 链接"),
        new Link(PRIVACY,"learning","本机学习和前文","上下文 光标 隐私 privacy yinsi 热区 触点 纠偏"),
        new Link(PRIVACY,"online","什么时候会联网？","流量 上传 数据安全 麦克风权限"),
        new Link(PRIVACY,"clear","清空学习记录","清理记录 清空记录"),
        new Link(PACKS,"","词典与增强","词库 下载 导入 模型 万象 cidian ciku dictionary 4M 选词 长句 语法 镜像 线路 词库下载"),
        new Link(MORE,"profile","导入和分享设置","配置 导出 备份 JSON"),
        new Link(MORE,"help","启用、切换和使用技巧","怎么用 切回原来的键盘 换回原键盘 切换输入法 教程 帮助 版本")
    };
    private static String normalize(String text){
        return text.trim().toLowerCase(Locale.ROOT).replace(" ","");
    }
    static ArrayList<Link> find(String text){
        String query=normalize(text);
        ArrayList<Link> results=new ArrayList<>();
        for(Link item:LINKS){
            if(query.isEmpty() && results.size()==6)break;
            if(item.terms.contains(query) || normalize(TITLES[item.page]).equals(query))results.add(item);
        }
        return results;
    }
}
