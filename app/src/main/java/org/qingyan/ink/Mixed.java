// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.util.HashMap;


// Small offline codebook. Never feed Latin letters back into the Han decoder.
final class Mixed {
    private static final class Book {
        final HashMap<String,String> terms=new HashMap<>();
        final java.util.HashSet<String> ambiguous=new java.util.HashSet<>();
    }
    private static volatile Book active=new Book();
    static void load(java.io.InputStream source) throws java.io.IOException {
        Book book=new Book();
        English.rows(source,3,row->{
            book.terms.put(row[0],row[1]);
            if(row[2].equals("1")) book.ambiguous.add(row[0]);
        });
        active=book;
    }
    private static final HashMap<String,String> parts=new HashMap<>();
    static {
        for(String pair:("de的 le了 ma吗 ba吧 ne呢 hao好 shi是 zai在 you有 wo我 ni你 yong用 kai开 "+
                "mima密码 zhanghao账号 lianjie链接 xiazai下载 gengxin更新 banben版本 wenjian文件 dizhi地址 "+
                "denglu登录 ruanjian软件 kaifa开发 jiekou接口 wangluo网络 xinhao信号 shouji手机 "+
                "dakai打开 guanbi关闭 anzhuang安装 ceshi测试 fasheng发生 moxing模型 shuru输入 "+
                "shenme什么 shishenme是什么 duoshao多少 shiduoshao是多少 keyi可以 zhege这个 "+
                "fage发个 mingzi名字 shoudao收到 huifu回复 youdian有点 zaima在吗 meiwenti没问题 "+
                "bangwo帮我 fanyi翻译 shipin视频 tupian图片 jiaocheng教程 zhanghu账户 gongju工具 wendang文档").split(" ")) {
            int i=0;
            while(i<pair.length() && pair.charAt(i)<128) i++;
            if(i<pair.length()) parts.put(pair.substring(0,i),pair.substring(i));
        }
    }
    static String[] add(String raw,String[] pairs) {
        if(raw.length()<2 || raw.length()>36) return pairs;
        Book book=active;
        HashMap<String,String> terms=book.terms;
        String word=terms.get(raw);
        boolean ambiguous=word!=null && (book.ambiguous.contains(raw) ||
                (pairs.length>1 && raw.equals(pairs[1].replace("'",""))));
        if(word==null) {
            for(int i=0;i+2<=raw.length() && word==null;i++) {
                String before=i==0?"":parts.get(raw.substring(0,i));
                if(before==null) continue;
                for(int j=Math.min(i+13,raw.length());j>=i+2;j--) {
                    String term=terms.get(raw.substring(i,j));
                    if(term==null) continue;
                    String after=j==raw.length()?"":parts.get(raw.substring(j));
                    if(after!=null) {
                        word=before+term+after;
                        ambiguous=book.ambiguous.contains(raw.substring(i,j));
                        break;
                    }
                }
            }
        }
        if(word==null) return pairs;
        int at=ambiguous && pairs.length>0 ? 2:0;
        String[] out=new String[Math.min(32,pairs.length+2)];
        System.arraycopy(pairs,0,out,0,at);
        out[at]=word;
        out[at+1]="";
        System.arraycopy(pairs,at,out,at+2,out.length-at-2);
        return out;
    }
}
