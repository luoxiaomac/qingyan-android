// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

public final class ToolsTest {
    public static void main(String[] args) throws Exception {
        assert SpaceHold.delay(0,1000,0)==220 && SpaceHold.delay(0,1000,601)==340;
        assert SpaceHold.delay(1,1000,600)==300 && SpaceHold.delay(1,1000,999)==400;
        assert SpaceHold.delay(2,1000,0)==400 && SpaceHold.delay(2,1000,601)==500;
        Mixed.load(new java.io.FileInputStream("data/en_mixed.tsv"));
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
        personal.load(once);
        assert personal.select("943943","谢谢","好的");
        assert personal.lookup(">好的").equals("谢谢");
        assert personal.promote("943943",bare)[1].equals("xie'xie");
        assert bare[0].equals("这些");
        assert personal.promote("xiexie",bare)==bare;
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
        assert new PackDownload("https://localhost/m.safetensors","").neural;
        PackDownload dictionary=new PackDownload("https://localhost/d.qyd","");
        PackDownload model=new PackDownload("https://localhost/m.gram","");
        dictionary.next=model;
        dictionary.cancel();
        assert model.cancelled() && dictionary.cancelled();
        System.out.println("Clipboard code and batch cancellation OK");
    }
}
