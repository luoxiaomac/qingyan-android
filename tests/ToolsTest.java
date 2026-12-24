// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

public final class ToolsTest {
    public static void main(String[] args) throws Exception {
        // While recording canSpeak() is false. UP must still reach the stop logic.
        assert SpaceHold.silent(new byte[32000*60]);
        assert SpaceHold.silent(new byte[]{31,0,-31,-1});
        assert !SpaceHold.silent(new byte[]{0,0,32,0});
        assert !SpaceHold.silent(new byte[]{0,-128});
        assert !SpaceHold.needsSetup(true,false);
        assert !SpaceHold.needsSetup(false,true);
        assert SpaceHold.needsSetup(false,false);
        assert !SpaceHold.finishPanel(false,false);
        assert SpaceHold.finishPanel(false,true);
        assert SpaceHold.finishPanel(true,false);
        assert SpaceHold.finishPanel(true,true);
        assert SpaceHold.delay(0,1000,0)==120 && SpaceHold.delay(0,1000,601)==320;
        assert SpaceHold.delay(1,1000,600)==220 && SpaceHold.delay(1,1000,999)==380;
        assert SpaceHold.delay(2,1000,0)==400 && SpaceHold.delay(2,1000,601)==500;
        assert Clips.hint("验证码 286492，手机号 13800001111")==null;
        assert Clips.hint("口令 13800001111")==null;
        assert Clips.hint("13800001111 或 13900002222")==null;
        assert Clips.hint("联系 13800001111").values[0].equals("13800001111");
        assert Clips.hint("运单号：SF123456789012").values[0].equals("SF123456789012");
        assert Clips.hint("看这里 https://example.org/a?q=1。").values[0].equals("https://example.org/a?q=1");
        assert Clips.hint("https://user@example.org/")==null;
        assert Clips.hint("2026年会议")==null;
        assert Clips.preview("明天\r\n\t 一起去吗？").equals("明天 一起去吗？");
        assert Clips.preview("Hola 👋\u2028你好").equals("Hola 👋 你好");
        SpeechText.Pauses pauses=new SpeechText.Pauses();
        pauses.meter(1600,""); pauses.meter(1400,"");
        for(int i=0;i<10;i++) pauses.meter(40,"我到楼下");
        assert pauses.format("我到楼下等你").equals("我到楼下，等你");
        assert pauses.format("我到楼下，等你").equals("我到楼下，等你");
        assert pauses.format("我在楼下等你").equals("我在楼下等你");
        assert SpeechText.clean("嗯，那个，我们开始吧").equals("我们开始吧");
        assert SpeechText.clean("那个文件，嗯，发给我").equals("那个文件，发给我");
        assert SpeechText.clean("嗯哼，那个文件").equals("嗯哼，那个文件");
        assert SpeechText.trimEnding("你好。今天，几点到？").equals("你好。今天，几点到");
        assert SpeechText.trimEnding("版本 3.14。").equals("版本 3.14");
        assert SpeechText.trimEnding("好！  ").equals("好  ");
        assert SpeechText.trimEnding("Done...").equals("Done");
        assert SpeechText.trimEnding("我说“好。”").equals("我说“好。”");
        assert SpeechText.trimEnding("。").equals("。");
        assert SpeechText.trimEnding("").isEmpty();
        assert SpeechText.punctuate("收到").equals("收到。");
        assert SpeechText.punctuate("回家了吗").equals("回家了吗？");
        assert SpeechText.punctuate("真的？").equals("真的？");
        assert SpeechText.cycle("好。").equals("好？");
        assert SpeechText.cycle("好，").equals("好");
        assert NextWord.suggest(null,"","","哈哈","哈哈",true,true)[0].equals("😄");
        assert NextWord.suggest(null,"","","笑死","笑死",true,false)[0].equals("🤣");
        assert NextWord.suggest(null,"","","谢谢","谢谢",true,false)[0].equals("🙏");
        assert NextWord.suggest(null,"朋友","","谢谢","谢谢",true,true)[1].equals("🙏");
        assert NextWord.suggest(null,"","","哈哈","哈哈",false,true)[0].equals("(≧ω≦)");
        assert NextWord.suggest(null,"","","哈哈","哈哈",false,false).length==0;
        assert EmojiSuggest.keywordCount()>=400;
        assert EmojiSuggest.afterCommit("谢谢你啦",true,false).equals(EmojiSuggest.afterCommit("谢谢",true,false));
        assert EmojiSuggest.afterCommit("早上好",false,false).isEmpty();
        String[] phrases=RepairPolicy.front(new String[]{"你好","ni'hao","您好","nin'hao"},"您好");
        assert phrases.length==4 && phrases[0].equals("您好") && phrases[2].equals("你好");
        System.out.println("Offline suggestion keys "+EmojiSuggest.keywordCount());
        Mixed.load(new java.io.FileInputStream("data/en_mixed.tsv"));
        Mixed.loadOrdinary(new java.io.FileInputStream("data/en_words.tsv"));
        assert SpeechText.restore("这个 a p i 现在还能用吗").equals("这个 API 现在还能用吗");
        assert SpeechText.restore("这个 p d f 打不开").equals("这个 PDF 打不开");
        assert SpeechText.restore("先连 wifi 再打开 t d f").equals("先连 WiFi 再打开 PDF");
        assert SpeechText.restore("我觉得他说的挺有道理").equals("我觉得他说得挺有道理");
        assert SpeechText.restore("你先吃，我的等手里的事忙完").equals("你先吃，我得等手里的事忙完");
        assert SpeechText.restore("这个项目的进度的再跟进一下").equals("这个项目的进度得再跟进一下");
        assert SpeechText.restore("真的挺好").equals("真的挺好");
        assert SpeechText.restore("我的东西在桌上").equals("我的东西在桌上");
        assert SpeechText.restore("他的做法我不太认同").equals("他的做法我不太认同");
        assert SpeechText.restore("你的看法可以再具体一点").equals("你的看法可以再具体一点");
        assert SpeechText.restore("她的走位很稳").equals("她的走位很稳");
        assert SpeechText.restore("你的等等我").equals("你的等等我");
        assert SpeechText.restore("我的走了回头聊").equals("我得走了回头聊");
        assert SpeechText.restore("你说的好我同意").equals("你说得好我同意");
        assert SpeechText.restore("他说的对没有问题").equals("他说得对没有问题");
        assert SpeechText.restore("我的先忙完手头的事").equals("我得先忙完手头的事");
        assert SpeechText.restore("你说的好话我记住了").equals("你说的好话我记住了");
        assert SpeechText.restore("他说的对联很好").equals("他说的对联很好");
        assert SpeechText.restore("我的先后顺序别改").equals("我的先后顺序别改");
        assert SpeechText.restore("我的先生还没到").equals("我的先生还没到");
        assert SpeechText.restore("我想让jai帮我改一下语气").equals("我想让jai帮我改一下语气");
        assert SpeechText.restore("让 jai 帮我看看这段代码").equals("让 jai 帮我看看这段代码");
        assert SpeechText.restore("把日志复制到termin。").equals("把日志复制到Terminal。");
        assert SpeechText.restore("把 github 上那个 issue 关了吗").equals("把 GitHub 上那个 issue 关了吗");
        assert SpeechText.restore("这段 prom 有点太长了").equals("这段 prompt 有点太长了");
        assert SpeechText.restore("这个版本用的是 deeps 吗").equals("这个版本用的是 DeepSeek 吗");
        assert SpeechText.restore("zom 会议改到下午四点四十").equals("Zoom 会议改到下午四点四十");
        assert SpeechText.restore("今天开会的既要麻烦发我一份").equals("今天开会的纪要麻烦发我一份");
        assert SpeechText.restore("我既要带电脑，又要带相机").equals("我既要带电脑，又要带相机");
        assert SpeechText.restore("航航行这次我真记住了").equals("行行行这次我真记住了");
        assert SpeechText.restore("请把TDF发到群里").equals("请把PDF发到群里");
        assert SpeechText.restore("你把jit上那个issue关了吗").equals("你把GitHub上那个issue关了吗");
        assert SpeechText.restore("明天再 mergege").equals("明天再 merge");
        assert SpeechText.restore("你把 jt 上那个 issue 关了吗").equals("你把 GitHub上那个 issue 关了吗");
        assert SpeechText.restore("我想让 ji 帮我改一下语气").equals("我想让 Gemini 帮我改一下语气");
        assert SpeechText.restore("这个 f 的 UI 做得挺舒服的").equals("这个 App 的 UI 做得挺舒服的");
        assert SpeechText.restore("这段 pro 有点太长了").equals("这段 prompt 有点太长了");
        assert SpeechText.restore("这个版本用的是 deep 吗").equals("这个版本用的是 DeepSeek 吗");
        assert SpeechText.restore("把 m 里的链接换一下").equals("把 README 里的链接换一下");
        assert SpeechText.restore("能不能先给我一个 d").equals("能不能先给我一个 demo");
        assert SpeechText.restore("一个 d").equals("一个 d");
        assert SpeechText.restore("你用 time script 写过这个功能吗").equals("你用 TypeScript 写过这个功能吗");
        assert SpeechText.restore("你把那个 cool request 再看一遍").equals("你把那个 pull request 再看一遍");
        assert SpeechText.restore("我想用 dore compos 好起来").equals("我想用 Docker Compose 跑起来");
        assert SpeechText.restore("开个 me 聊一下这个 bug 吧").equals("开个 meeting 聊一下这个 bug 吧");
        assert SpeechText.restore("你把sm链接发我").equals("你把 Zoom 链接发我");
        assert SpeechText.restore("你把GitHub上那个is关了吗").equals("你把GitHub上那个 issue 关了吗");
        assert SpeechText.restore("Android 上的 book 修一下").equals("Android 上的 bug 修一下");
        assert SpeechText.restore("android上的bo修一下").equals("Android上的 bug 修一下");
        assert SpeechText.restore("明天再 emerge").equals("明天再 merge");
        assert SpeechText.recoverLatin("今天先做review，明天再。","今天先做 review 明天再 emerge")
                .equals("今天先做review，明天再 merge。");
        assert SpeechText.recoverLatin("明天再 merge。","明天再 emerge").equals("明天再 merge。");
        assert SpeechText.recoverLatin("这个 PDF 打不开。","这个 p d f 打不开").equals("这个 PDF 打不开。");
        assert SpeechText.recoverLatin("你把GitHub上那个 issue 关了吗？","你把 github 上那个 issue 关了吗")
                .equals("你把GitHub上那个 issue 关了吗？");
        assert SpeechText.recoverLatin("你先把Android上的包修一下，等我晚上回去再把新的APK装上试试。",
                "你先把 android 上的 bug 修一下等我晚上回去再把新的 APK 装上试试")
                .equals("你先把Android上的包修一下，等我晚上回去再把新的APK装上试试。");
        assert SpeechText.recoverLatin("你把桌面上的截图发我一份。","你把桌面上的截图发我 even份")
                .equals("你把桌面上的截图发我一份。");
        assert SpeechText.recoverLatin("Slack上有人找你。","sck 上有人找你")
                .equals("Slack上有人找你。");
        assert SpeechText.recoverLatin("开个 Kling 聊一下新模型。","开个 clean聊一下新模型")
                .equals("开个 Kling 聊一下新模型。");
        assert SpeechText.recoverLatin("把日志复制到termin。","把日志复制到 terminal")
                .equals("把日志复制到Terminal。");
        assert SpeechText.restore("这段 pro 级代码").equals("这段 pro 级代码");
        assert SpeechText.restore("给我一个 d 盘").equals("给我一个 d 盘");
        assert SpeechText.restore("今天 deep 一点").equals("今天 deep 一点");
        assert SpeechText.restore("开个 Kling 聊一下").equals("开个 Kling 聊一下");
        assert SpeechText.restore("我在修 book").equals("我在修 book");
        assert RepairPolicy.strongPair(true,"46326542","........","ni'dao'jia",80);
        assert !RepairPolicy.strongPair(true,"46326542","........","ni'dao'jia",55);
        assert RepairPolicy.strongPair(true,"73326542","64......","ni'dao'jia",55);
        assert !RepairPolicy.strongPair(true,"73326542","64......","ni'dao'jia",20);
        assert !RepairPolicy.strongPair(true,"73326542","6.......","ni'dao'jia",55);
        assert !RepairPolicy.strongPair(true,"74336542","6..2....","ni'dao'jia",80);
        assert English.completion("Hello",true,"").equals("Hello ");
        assert English.completion("can't",true,"").equals("can't ");
        assert English.completion("hello",false,"").equals("hello");
        for(String next:new String[]{null," ",",","a","."})
            assert English.completion("hello",true,next).equals("hello");
        English en=new English(new java.io.FileInputStream("data/en_words.tsv"),
                new java.io.FileInputStream("data/en_shortcuts.tsv"));
        for(String line:java.nio.file.Files.readAllLines(java.nio.file.Paths.get("data/en_shortcuts.tsv"))) {
            if(line.startsWith("#")) continue;
            String[] fields=line.split("\t");
            assert en.suggest(fields[0])[0].equals(fields[1]):line;
        }
        for(String line:java.nio.file.Files.readAllLines(java.nio.file.Paths.get("data/en_mixed.tsv"))) {
            if(line.startsWith("#")) continue;
            String[] fields=line.split("\t");
            String[] candidates=Mixed.add(fields[0],new String[]{"中文","zhong'wen"});
            assert candidates[2*Integer.parseInt(fields[2])].equals(fields[1]):line;
        }
        assert en.suggest("github")[0].equals("GitHub");
        assert en.suggest("dont")[0].equals("don't");
        assert en.suggest("IM")[0].equals("I'M");
        assert en.suggest("g").length==0;
        assert en.suggest("teh")[0].equals("the");
        assert en.suggest("Thnaks")[0].equals("Thanks");
        assert en.suggest("THNAKS")[0].equals("THANKS");
        assert Mixed.add("tui",new String[]{"推","tui"})[0].equals("推");
        assert "6742".equals(CodeHint.find("验证码：6742，请勿转发"));
        assert "08392".equals(CodeHint.find("Your OTP is 08392"));
        assert "901276".equals(CodeHint.find("901276 is your verification code"));
        assert "0478".equals(CodeHint.find(" 0478 "));
        for(String invalid:new String[]{null,"","123","1234567","验证码 1234567","订单 123456",
                "OTP: a1234b","验证码 1234 或 4321","15555555555","code 3456","动态密码"+"1".repeat(450)})
            assert CodeHint.find(invalid)==null;
        Personal personal=new Personal();
        String[] bare={"这些","zhe'xie","谢谢","xie'xie"};
        assert !personal.select("1234","密码","");
        assert !personal.select("xx","secret","");
        assert personal.select("943943","谢谢","好的");
        assert personal.promote("943943",bare)==bare;
        String once=personal.save();
        assert once.isEmpty() && !personal.persistentEdit() && personal.words().length==0;
        assert personal.select("943943","谢谢","好的");
        assert personal.persistentEdit() && personal.lookup(">好的").equals("谢谢");
        assert personal.promote("943943",bare)[1].equals("xie'xie");
        assert bare[0].equals("这些");
        assert personal.promote("xiexie",bare)==bare;
        Personal pairs=new Personal();
        pairs.load(">好的 2:谢谢\n943943 2:这些\n");
        assert pairs.promote("943943",bare,"说好的")[0].equals("谢谢");
        assert pairs.promote("943943",bare,"看看")[0].equals("这些");
        assert pairs.promote("xiexie",bare,"好的")[0].equals("谢谢");
        assert pairs.promote("zhexie",bare,"好的")[0].equals("这些");
        assert pairs.promote("943",bare,"好的")==bare;
        assert !pairs.save().contains("说好的");
        assert pairs.pin("943943","这些");
        assert pairs.promote("943943",bare,"好的")[0].equals("这些");
        assert personal.undo() && !personal.undo() && personal.save().equals(once);
        assert personal.lookup(">好的").isEmpty();
        personal.load("");
        assert personal.save().isEmpty();
        Dictation speech=new Dictation();
        assert speech.revise("今天😀").equals("今天😀");
        assert speech.edit(null).equals("今天");
        assert speech.edit("，").equals("今天，");
        assert speech.revise("今天啊很好").equals("今天，很好");
        assert speech.edit("\n").equals("今天，很好\n");
        assert speech.revise("今天").equals("今天，很好\n");
        assert speech.revise("今天啊很好明天").equals("今天，很好\n明天");
        Clips history=new Clips();
        for(String ignored:new String[]{"123456","验证码 1234 或 4321","OTP: 654321",
                "密码：word","Bearer abc","login code 4231","口令 123","密钥 xxx"," ".repeat(8),"a".repeat(1025)}) history.add(ignored);
        assert history.list().length==0;
        for(int i=0;i<15;i++) history.add("项目"+i);
        history.add("项目5");
        assert history.list().length==12 && history.list()[0].equals("项目5");
        history.clear();
        for(String text:new String[]{"2026年方案","端口8080","房价1999","https://github.com/xx/issues/12345"})
            history.add(text);
        assert history.list().length==4;
        history.pin("端口8080");
        for(int i=0;i<20;i++) history.add("正文"+i);
        assert history.list()[0].equals("端口8080");
        history.remove("端口8080");
        assert !history.pinned("端口8080") && history.list().length==11;
        history.clear();
        assert Hotwords.offline("望舒书店，望舒书店、 轻言输入法,松桥公园").equals("望舒书店,松桥公园");
        assert Hotwords.offline(" ，").isEmpty();
        short[] sounds=new short[VoiceHints.SIZE];
        sounds['轻'-VoiceHints.BASE]=sounds['青'-VoiceHints.BASE]=1;
        sounds['言'-VoiceHints.BASE]=sounds['盐'-VoiceHints.BASE]=2;
        String rules=VoiceHints.normalize("轻言，轻言、会员 ＝ 混元,D C=DeepSeek");
        assert rules.equals("轻言,会员=混元,D C=DeepSeek");
        assert VoiceHints.find("打开青盐",rules,sounds).result.equals("打开轻言");
        assert VoiceHints.find("打开轻言",rules,sounds)==null;
        assert VoiceHints.find("会员和会员",rules,sounds)==null;
        assert VoiceHints.find("青盐会员",rules,sounds)==null;
        assert VoiceHints.find("听到青盐",rules,null)==null;
        assert VoiceHints.find("听到青盐","",sounds)==null;
        assert VoiceHints.find("会员","会员=混元,会员=会圆",sounds)==null;
        assert VoiceHints.find("用 d c 试试",rules,null).result.equals("用 DeepSeek 试试");
        assert VoiceHints.find("and cat",rules,null)==null;
        assert VoiceHints.find("甲乙","丙丁",sounds)==null;
        for(String value:new String[]{"新","a=","==","甲乙=丙=丁","会员=甲乙丙丁甲乙丙丁甲"}) {
            try { VoiceHints.normalize(value); throw new AssertionError(); }
            catch(IllegalArgumentException expected) {}
        }
        for(String value:new String[]{"小王","github","一二三四五六七八九十一"}) {
            try {Hotwords.offline(value);throw new AssertionError();}
            catch(IllegalArgumentException expected) {}
        }
        String words=Hotwords.normalize(" 轻言输入法，A  B,轻言输入法\r\n甲|乙, 丙｜9, | ,",true);
        assert Hotwords.tencent(words).equals("轻言输入法|5,A B|5,甲乙|5,丙|5");
        assert Hotwords.tencent(Hotwords.normalize(" ， ,\n|",true)).isEmpty();
        assert Hotwords.normalize("12345678901,ok",false).equals("ok");
        try { Hotwords.normalize("12345678901",true); throw new AssertionError(); }
        catch(IllegalArgumentException expected) {}
        String detail=ErrorText.clean("模型错误\nBearer aaa sk-bbb https://example.invalid/?key=ccc");
        assert detail.startsWith("模型错误 ") && !detail.matches(".*(aaa|bbb|ccc).*");
        assert ErrorText.clean("🙂".repeat(100)).equals("🙂".repeat(95)+"…");
        assert history.list().length==0;
        String[] original={"爱","ai","哎","ai"};
        assert Mixed.add("nihao",original)==original;
        String[] chinese={"爱","ai","唉","ai"};
        assert Mixed.addNine("24",chinese)[4].equals("AI");
        assert Mixed.addNine("9434",chinese)[4].equals("WiFi");
        assert Mixed.addNine("24",chinese)[0].equals("爱");
        String[] hello={"你好","ni'hao"};
        assert RepairPolicy.merge(false,"nihoa",".....",new String[]{"你","ni"},hello)[0].equals("你好");
        assert RepairPolicy.swapped("woxinagni","woxiangni");
        assert !RepairPolicy.swapped("nihao","nihao");
        assert !RepairPolicy.swapped("nihao","inoah");
        assert RepairPolicy.merge(false,"nohao",".i...",new String[]{"嗯哦好","n'o'hao"},hello)[0].equals("你好");
        assert RepairPolicy.merge(false,"niao","....",new String[]{"鸟","niao"},hello)[0].equals("鸟");
        assert RepairPolicy.merge(false,"nijhao","......",new String[]{"您好","nin'hao"},hello)[0].equals("你好");
        assert RepairPolicy.merge(false,"beijng","......",new String[]{"北京南个","bei'jing'nan'ge"},new String[]{"北京","bei'jing"})[0].equals("北京");
        assert RepairPolicy.merge(false,"xx","..",new String[]{"谢谢","xie'xie"},hello)[0].equals("谢谢");
        assert Mixed.add("ai",original)[0].equals("爱");
        assert Mixed.add("ai",original)[2].equals("AI");
        assert Mixed.add("okde",original)[0].equals("ok的");
        assert Mixed.add("wifimima",original)[0].equals("WiFi密码");
        assert Mixed.add("dakaiapp",original)[0].equals("打开App");
        assert Mixed.add("app",new String[0])[0].equals("App");
        for(String code:new String[]{"ps","pm","pc","bug","yes","bye"})
            assert Mixed.add(code,original)[0].equals(original[0]);
        assert Mixed.add("codex",original)[0].equals("Codex");
        assert Mixed.add("claudemoxing",original)[0].equals("Claude模型");
        // Arbitrary Han prefix/suffix via lookup callback, compound full-Han collision guard, & English prefix completion
        assert Mixed.add(py->"shiyong".equals(py)?"使用":null,"shiyongclaude",original)[0].equals("使用Claude");
        assert Mixed.add(py->"geini".equals(py)?"给你":null,"fagepdfgeini",original)[0].equals("发个PDF给你");
        assert Mixed.add(py->"ding".equals(py)?"定":null,"guiding",new String[]{"规定","gui'ding"})[0].equals("规定");
        assert Mixed.add(py->"kuan".equals(py)?"款":null,"tuikuan",new String[]{"退款","tui'kuan"})[0].equals("退款");
        assert Mixed.add(py->"tai".equals(py)?"太":null,"taigui",new String[]{"太贵","tai'gui"})[0].equals("太贵");
        assert Mixed.add("claud",new String[0])[0].equals("Claude");
        assert Mixed.add("term",new String[0]).length==0;
        assert Mixed.add("termin",new String[0])[0].equals("Terminal");
        assert Mixed.add("merg",new String[0])[0].equals("merge");
        assert Mixed.add("revi",new String[0])[0].equals("review");
        String[] strip={"一","二","三","四","五",null,null};
        String[] gramWords={"可以","不知道"};
        assert NextWord.appendModel(strip,5,gramWords,"","")==6 && strip[5].equals("不知道");
        assert NextWord.appendModel(strip,5,gramWords,"","不知道")==6 && strip[5].equals("可以");
        assert NextWord.appendModel(strip,0,gramWords,"","")==2 && strip[0].equals("可以");
        // Old counts remain readable. Multi-character segments still need confirmation.
        Personal dyn=new Personal();
        dyn.load("nihao 2你好\n");
        assert dyn.lookup("nihao").equals("你好");
        assert dyn.select("linmo","林默","");
        assert dyn.lookup("linmo").isEmpty() && !dyn.save().contains("林默");
        assert dyn.select("linmo","林默","");
        assert dyn.lookup("linmo").equals("林默");
        assert dyn.undo() && dyn.lookup("linmo").isEmpty();
        assert !dyn.select("abcdefgh","这是一次性长句","");

        // Same code, independent words, ties defer to the decoder.
        dyn.load("943943 2:谢谢\n");
        assert dyn.select("943943","这些","");
        assert dyn.lookup("943943").equals("谢谢");
        assert dyn.select("943943","这些","");
        assert dyn.promote("943943",bare)==bare;
        assert dyn.pin("943943","谢谢");
        for(int i=0;i<6;i++) dyn.select("943943","这些","好的");
        assert dyn.promote("943943",bare,"好的")[0].equals("谢谢");
        dyn.load(dyn.save());
        assert dyn.pinned("943943","谢谢");
        dyn.unpin("943943");
        assert dyn.lookup("943943").equals("这些");
        assert dyn.pin("xiexie","谢谢");
        assert dyn.select("nihao","你好","谢谢");
        assert dyn.select("943943","谢谢","好的");
        Personal frozen=dyn.snapshot();
        assert dyn.forgetWord("谢谢");
        assert !dyn.undo() && !dyn.known("谢谢");
        assert frozen.known("谢谢") && frozen.pinned("xiexie","谢谢");
        dyn.load(dyn.save());
        assert !dyn.save().contains("谢谢");
        assert dyn.lookup("943943").equals("这些");
        assert dyn.lookup(">好的").equals("这些");
        assert dyn.forgetWords(new java.util.HashSet<>(java.util.Arrays.asList("你好","好的")));
        assert !dyn.known("你好") && !dyn.known("好的") && dyn.known("这些");
        assert dyn.words().length==1;
        dyn.load(">好的 2:谢谢\n943943 2:谢谢\nxiexie 2:谢谢\n>星桥 2:墨雀\n");
        assert NextWord.suggest(null,NextWord.learned(dyn,true,"星桥"),"星桥","星桥","星桥",false,false)[0].equals("墨雀");
        assert !java.util.Arrays.asList(NextWord.suggest(null,NextWord.learned(dyn,false,"星桥"),"星桥","星桥","星桥",false,false)).contains("墨雀");
        assert dyn.forgetWord("墨雀");
        assert !java.util.Arrays.asList(NextWord.suggest(null,NextWord.learned(dyn,true,"星桥"),"星桥","星桥","星桥",false,false)).contains("墨雀");
        assert dyn.pin("943943","谢谢") && dyn.forgetWord("谢谢");
        assert dyn.save().isEmpty() && dyn.promote("943943",bare,"好的")==bare;
        assert dyn.pin("linmo","林默");
        for(int i=0;i<1400;i++) {
            String code="a"+(char)(97+i/676)+(char)(97+i/26%26)+(char)(97+i%26);
            dyn.select(code,"测试","");
            dyn.select(code,"测试","");
        }
        assert dyn.pinned("linmo","林默");
        assert dyn.save().split("\n").length==1025;
        assert dyn.lookup("aaaa").isEmpty();
        dyn.load("");
        assert dyn.select("linmo","林默","");
        assert dyn.undo() && dyn.select("linmo","林默","");
        assert dyn.save().isEmpty();
        dyn.clearTrials();
        assert dyn.select("linmo","林默","") && dyn.save().isEmpty();
        assert dyn.select("linmo","林默","");
        String[] list={"临摹","lin'mo","林某","lin'mou"};
        assert dyn.promote("linmo",list)[2].equals("林默");
        assert dyn.select("linmo","林默","");
        assert dyn.promote("linmo",list)[0].equals("林默");
        for(String code:new String[]{"linmo","54666"}) {
            dyn.load("");
            assert dyn.select(code,"林默","介绍",1) && dyn.persistentEdit();
            assert dyn.lookup(">介绍").isEmpty();
            assert dyn.promote(code,new String[]{"临摹","lin'mo"})[2].equals("林默");
            assert dyn.undo() && dyn.save().isEmpty();
            assert dyn.select(code,"林默","介绍",1);
            dyn.load(dyn.save());
            assert dyn.promote(code,list)[2].equals("林默");
            assert dyn.select(code,"林默","");
            assert dyn.promote(code,list)[0].equals("林默");
            assert dyn.forgetWord("林默") && !dyn.undo() && dyn.save().isEmpty();
        }
        assert dyn.select("linmoran","林默然","",1) && dyn.save().isEmpty();
        assert dyn.select("jintianqunaer","今天去哪儿","",4) && dyn.save().isEmpty();
        assert dyn.select("linmoran","林默然","",2) && dyn.lookup("linmoran").equals("林默然");
        assert new PackDownload("https://localhost/m.safetensors","").neural;
        PackDownload dictionary=new PackDownload("https://localhost/d.qyd","");
        PackDownload model=new PackDownload("https://localhost/m.gram","");
        dictionary.next=model;
        dictionary.cancel();
        assert model.cancelled() && dictionary.cancelled();
        System.out.println("Clipboard code and batch cancellation OK");
    }
}
