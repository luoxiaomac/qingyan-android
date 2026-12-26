// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

final class CompositionTest {
    static final String MAP = "22233344455566677778889999";
    static String code(String reading) {
        StringBuilder b = new StringBuilder();
        for (char ch : reading.toCharArray()) if (ch != 39) b.append(MAP.charAt(ch-'a'));
        return b.toString();
    }
    static boolean has(String[] pairs, String target) {
        for (int i=0; i<pairs.length; i+=2) if (pairs[i].equals(target)) return true;
        return false;
    }
    static void select(Readings r, String entry) {
        assert r.available() : entry;
        int index = Arrays.asList(r.menu()).indexOf(entry);
        assert index >= 0 : entry + " missing from " + Arrays.toString(r.menu());
        r.select(index);
    }
    static Composition input(Session s, String keys) {
        Composition c=new Composition();
        for(char key:keys.toCharArray()) assert c.append(key);
        c.update(true,s);
        return c;
    }
    static void choosePrefix(Composition c,Session s,String text) {
        for(int cursor=0;cursor>=0;) {
            Session.Page page=c.page(s,cursor);
            for(int i=0;i<page.count();i++) if(page.word(i).equals(text)) {
                assert c.lock(page,i);
                assert !c.valid(page,i);
                c.update(true,s);
                return;
            }
            cursor=page.next();
        }
        throw new AssertionError(c.tail()+" missing "+text);
    }
    static void cursorTests(Session s) {
        Composition c=new Composition();
        for(char k : "niho".toCharArray()) assert c.append(k);
        assert c.move(-1) && c.cursor()==3;
        assert c.append('a') && c.all().equals("nihao");
        assert c.update(false,s)[0].equals("你好");
        c.erase();
        assert c.all().equals("niho") && c.cursor()==3;
        assert c.move(-100) && !c.append((char)39);
        c.erase();
        assert c.all().equals("niho");
        c.clear();
        for(char k : "ni'h'ao".toCharArray()) assert c.append(k);
        c.move(-3);
        c.erase();
        assert c.all().equals("ni'ao");
        c=input(s,"64426943943");
        choosePrefix(c,s,"你好");
        assert c.move(-100) && c.cursor()==0;
        assert c.prefixCount()==1 && c.fixed().equals("你好") && !c.append((char)39);
        c.erase();
        assert c.prefixCount()==0 && c.fixed().isEmpty() && c.all().equals("64426943943");
        assert c.cursor()==5 && c.move(100) && !c.moving();
        System.out.println("Cursor, insertion, deletion, cuts, prefix rollback OK");
    }

    static void selectionTests(Session s) {
        String keys="9267426494264244";
        Composition c=input(s,keys);
        Session.Page stale=c.page(s,0);
        assert stale.next()==16;
        c.page(s,16);
        assert !c.valid(stale,1);
        choosePrefix(c,s,"晚上");
        assert c.fixed().equals("晚上") && c.tail().equals("94264244");
        assert c.update(true,s)[0].equals("想吃");
        assert c.append('7');
        c.update(true,s);
        c.erase();
        assert c.update(true,s)[0].equals("想吃");
        c.erase();
        assert c.fixed().isEmpty() && c.all().equals(keys) && c.update(true,s)[0].equals("早上想吃");
        c.readings.restore("wan'shang'xiang");
        c.update(true,s);
        choosePrefix(c,s,"晚上");
        assert c.readings.pin().equals("xiang");
        assert c.reselectPin().equals("wan'shang'xiang");
        Composition reopened=input(s,c.all());
        reopened.readings.restore(c.reselectPin());
        assert reopened.update(true,s)[0].startsWith("晚上");
        assert reopened.reselectPin().equals("wan'shang'xiang");
        reopened.clear();
        assert reopened.reselectPin()==null;
        c.erase();
        assert c.readings.pin().equals("wan'shang'xiang");
        c=input(s,"92674264'94264244");
        choosePrefix(c,s,"晚上");
        assert c.tail().equals("94264244");
        c.erase();
        assert c.tail().equals("92674264'94264244");
        c=input(s,"92674264942642");
        choosePrefix(c,s,"晚上");
        assert c.tail().equals("942642");
        c=input(s,"6442694394364426");
        choosePrefix(c,s,"你好");
        choosePrefix(c,s,"谢谢");
        assert c.fixed().equals("你好谢谢") && c.tail().equals("64426");
        c.erase();
        assert c.fixed().equals("你好") && c.tail().equals("94394364426");
        c.erase();
        assert c.fixed().isEmpty();
        c=input(s,"54326");
        String[] original=c.update(true,s);
        Session.Page filtered=c.page(s,0,"ji");
        assert filtered.count()>0;
        for(int i=0;i<filtered.count();i++) assert filtered.spelling(i).equals("ji");
        assert !c.readings.locked() && Arrays.equals(original,c.update(true,s));
        c.readings.restore("ji");
        c.update(true,s);
        choosePrefix(c,s,"鸡");
        assert c.tail().equals("326") && !c.readings.locked();
        stale=c.page(s,0);
        c.clear();
        assert !c.valid(stale,0) && !c.canSegment();
        for(int i=0;i<Composition.LIMIT;i++) assert c.append('2');
        assert c.length()==128 && !c.append('3') && c.length()==128;
        c.erase();
        assert c.append('4');
        System.out.println("Selection, undo, retry, pinned suffix, stale pages, limits OK");
    }

    // Diagnostic only: knowing the target, can the original keys yield it
    // using full candidates or explicitly selecting consecutive prefixes?
    static final int NO_PATH=10000;
    static int minPanels(Session s, boolean nine, String raw, String target,
                         java.util.Map<String,Integer> memo) {
        if(raw.isEmpty()) return target.isEmpty() ? 0 : NO_PATH;
        if(target.isEmpty()) return NO_PATH;
        String key=raw+"/"+target;
        if(memo.containsKey(key)) return memo.get(key);
        int result=NO_PATH;
        int split=raw.indexOf('_');
        String head=split<0 ? raw : raw.substring(0,split);
        String rest=split<0 ? "" : raw.substring(split+1);
        String[] pairs=s.suggest(nine,head,null);
        java.util.ArrayList<Session.Page> pages=new java.util.ArrayList<>();
        for(int offset=0;offset>=0;) {
            Session.Page page=s.page(offset);
            pages.add(page);
            offset=page.next();
        }
        for(int i=0;i<pairs.length;i+=2) {
            String w=pairs[i];
            if(target.startsWith(w)) result=Math.min(result,
                minPanels(s,nine,rest,target.substring(w.length()),memo));
        }
        for(Session.Page page:pages) for(int i=0;i<page.count();i++) {
            String w=page.word(i);
            if(!target.startsWith(w)) continue;
            String tail=page.length(i)==head.length() ? rest : raw.substring(page.length(i));
            result=Math.min(result,1+minPanels(s,nine,tail,target.substring(w.length()),memo));
        }
        memo.put(key,result);
        return result;
    }
    static void diagnostics(Session s) throws Exception {
        for(boolean nine:new boolean[]{false,true}) {
            int total=0, direct=0, withPanel=0;
            for(String line:Files.readAllLines(Path.of("tests/device/heldout.txt"))) {
                String[] fields=line.split(" ");
                StringBuilder keys=new StringBuilder();
                for(char k:fields[1].toCharArray()) {
                    if(k=='-') keys.setLength(keys.length()-1);
                    else keys.append(!nine || k=='_' ? k : MAP.charAt(k-'a'));
                }
                ++total;
                int count=minPanels(s,nine,keys.toString(),fields[2],new java.util.HashMap<>());
                if(count==0) ++direct;
                if(count<NO_PATH) ++withPanel;
                System.out.printf("PATH\t%d\t%s\t%s\t%s%n",nine ? 9 : 26,fields[2],keys,
                                  count==NO_PATH ? "unreachable" : Integer.toString(count));
            }
            System.out.printf("Known target %s direct list %d/%d with panel %d/%d%n",
                nine ? "9" : "26",direct,total,withPanel,total);
        }
    }

    static void grammarTests(String file) {
        try(Session s=new Session(null,file)) {
            assert s.ready() && s.hasModel();
            Composition c=input(s,"6442692674264");
            assert s.rank(s.request())[0].equals("你好晚上");
            choosePrefix(c,s,"你好");
            assert s.request().history==((((long)'你'-0x4dff)<<15)|('好'-0x4dff));
            assert c.refine(s.rank(s.request()))[0].equals("晚上");
            s.context("你好","");
            s.suggest(true,"29674264",null);
            Session.Request corrected=s.request();
            s.rankRepair(corrected,new String[]{"早上","zao'shang"});
            assert corrected.corrected!=null && corrected.corrected[0].equals("晚上");
            c.clearSeed();
            c.update(true,s);
            assert s.request().history==0;
            c.clear();
            c.update(true,s);
            assert s.request()==null;
            c=input(s,"64426'92674264");
            choosePrefix(c,s,"你好");
            assert s.request().history==0;
            assert s.rank(s.request())[0].equals("早上");
            c.clear();
            for(char k:"zhaosyh".toCharArray()) c.append(k);
            assert c.update(false,s)[0].equals("招商银行");
            assert s.rank(s.request())[0].equals("招商银行");
        }
        System.out.println("Grammar scoring, lock, explicit cut, reset and mixed initials OK");
    }

    static void keypadContext(String dictionary,String grammar) {
        try(Session s=new Session(dictionary,grammar)) {
            assert s.hasModel();
            String prefix=code("ni'hao'ni'hao");
            String same=code("zao'shang");
            assert same.equals(code("wan'shang"));
            for(int i=0;i<2;i++) {
                assert s.suggest(true,prefix+same,null)[0].equals("你好你好晚上");
                assert s.rank(s.request())[0].equals("你好你好晚上");
                s.suggest(true,prefix+"'"+same,null);
                assert s.rank(s.request())[0].equals("你好你好早上");
                s.suggest(true,code("ni'hao")+same,null);
                assert s.rank(s.request())[0].equals("你好早上");
                // A full-spelling homophone also needs all four prior Han.
                assert s.suggest(false,"nihaonihaowanshang",null)[0].equals("你好你好晚上");
                assert s.rank(s.request())[0].equals("你好你好晚上");
                s.suggest(false,"nihaonihao'wanshang",null);
                assert s.rank(s.request())[0].equals("你好你好完上");
                s.suggest(false,"nihaonihaozaoshang",null);
                assert s.rank(s.request())[0].equals("你好你好早上");
            }
        }
        System.out.println("Four-character context on both layouts and boundary reset OK");
    }

    static void ambiguousCut(String dictionary,String grammar) {
        try(Session s=new Session(dictionary,grammar)) {
            assert s.hasModel();
            assert code("xi'a").equals(code("xia"));
            s.suggest(true,"942",null);
            assert s.rank(s.request())[0].equals("洗啊");
            s.suggest(true,"94298",null);
            assert s.rank(s.request())[0].equals("下雨");
            s.suggest(true,"94298","xi'a");
            assert s.rank(s.request())[0].equals("洗啊雨");
            s.suggest(true,"942'98",null);
            assert s.rank(s.request())[0].equals("洗啊雨");
            s.suggest(true,"942",null);
            assert s.rank(s.request())[0].equals("洗啊");
        }
        System.out.println("Ambiguous one-key ending, explicit cut, pin and undo OK");
    }

    static void editOrder() {
        String[] raw={"晚wan","碗wan","早zao","造zao","要yao"};
        String[] pairs={"晚上","wan'shang","早饭","zao'fan","要上","yao'shang",
                        "枣上","zao'shang","早上","zao'shang","早上","zao'shang"};
        assert Revision.options(false,pairs,0,raw)==raw;
        assert Arrays.equals(Revision.options(true,pairs,0,raw),
                new String[]{"要yao","早zao","晚wan","碗wan","造zao"});
        String[] changed={"晚上","wan'shang","早上","zao'shang","要上","yao'shang"};
        assert Revision.options(true,changed,0,raw)[0].equals("早zao");
        String[] incompatible={"晚上","wan'shang","早上","zao'shan","造上","zao'shang"};
        assert Revision.options(true,incompatible,0,raw)[0].equals("造zao");
        assert raw[0].equals("晚wan");
        System.out.println("Keypad substitution order, inventory and layout isolation OK");
    }

    public static void main(String[] args) throws Exception {
        if(args.length==2 && args[0].equals("--association")) {
            try(Session s=new Session(null,args[1])) {
                assert s.hasModel();
                String[] words=s.predictNext("我");
                assert java.util.Arrays.equals(words,new String[]{"不知","不知道"}) : java.util.Arrays.toString(words);
                assert s.predictNext("。")==null;
                System.out.println("Two-character lead, verified triple and boundary OK");
            }
            return;
        }
        if(args.length==1 && args[0].equals("--builtin")) {
            try(Session s=new Session()) {
                assert s.size()>81000;
                for(String[] pair:new String[][]{{"nihao","你好"},{"64426","你好"},
                        {"huankuan","还款"},{"kuaidigui","快递柜"},{"79773","轻言输入法"}}) {
                    assert s.suggest(Character.isDigit(pair[0].charAt(0)),pair[0],null)[0].equals(pair[1]);
                }
                System.out.println("Builtin JNI OK "+s.size());
            }
            return;
        }
        editOrder();
        try (Session pending=Session.empty(); Session original=new Session()) {
            assert !pending.ready() && pending.suggest(false,"ni",null).length==0;
            assert pending.variants(true,"64")==null;
            for(String bad:new String[]{"𠀀","🙂","x\u0000","mi！","\ud800"}) {
                assert original.variants(false,bad)==null;
                assert original.variants(true,bad)==null;
                assert original.suggest(false,bad,null).length==0;
            }
            assert original.suggest(false,"nihao",null)[0].equals("你好");
        }
        if(args.length>1) grammarTests(args[1]);
        if(args.length>3) keypadContext(args[2],args[3]);
        if(args.length>4) ambiguousCut(args[4],args[3]);
        if(args.length>5) try(Session s=new Session(args[2],args[5])) {
            assert s.hasModel();
            assert s.suggest(true,code("wan'shang"),null)[0].equals("早上");
            // Preserve the standalone dictionary anchor. The next key
            // should extend the higher scoring initial path instead.
            assert s.rank(s.request())[0].equals("早上");
            s.suggest(true,code("wan'shang'hao"),null);
            assert s.rank(s.request())[0].equals("晚上好");
            s.suggest(true,code("ni'wan'shang"),null);
            assert s.rank(s.request())[0].equals("你早上");
            s.suggest(false,"wanshang",null);
            assert s.rank(s.request())[0].equals("完上");
        }
        if (args.length>0) {
            Path file=Path.of(args[0]);
            try (Session original=new Session(); Session custom=new Session(args[0])) {
                assert custom.size()==3 && original.size()>custom.size();
                assert original.suggest(true,"64426",null)[0].equals("你好");
                assert custom.suggest(true,"64426",null)[0].equals("米好");
                assert custom.suggest(false,"mihao",null)[0].equals("米好");
                assert custom.page(0).word(0).equals("米");
                assert Arrays.equals(Revision.variants(custom,true,"mi"),new String[]{"米mi"});
                // Simulate atomic replacement on disk while a selection is open.
                Files.delete(file);
                Files.writeString(file,"corrupt");
                try (Session invalid=new Session(args[0])) {
                    assert invalid.size()==0 && invalid.suggest(true,"64",null).length==0;
                }
                assert custom.suggest(true,"64426","mi")[0].equals("米好");
                assert original.suggest(false,"nihao",null)[0].equals("你好");
            }
            System.out.println("Concurrent packs, selection, invalid replacement and unlink OK");
        }
        try (Session s = new Session()) {
            assert s.alternative("nihoa",".....",false)[0].equals("你好");
            assert s.alternative("nihhao","......",false)[0].equals("你好");
            assert s.alternative("54426","6....",false)[0].equals("你好");
            assert s.alternative("54426",".....",false)==null;
            assert s.alternative("beijng","......",false)[0].equals("北京");
            assert s.alternative("nihao'","......",true)==null;
            assert s.alternative("nihao","",true)==null;
            assert s.alternative("nihao",".....",false)==null || s.alternative("nihao",".....",false).length==2;
            assert Session.tail("前文。今天下班").equals("今天下班");
            assert Session.tail("我想喝水。").isEmpty();
            assert Session.tail("你好世界再见").equals("世界再见");
            assert Session.tail("A😀一杯").equals("一杯");
            assert Session.tail(null).isEmpty();
            assert s.alternative("nihoa",".....",false)[0].equals("你好");
            assert s.alternative("bihao","n....",false)[0].equals("你好");
            assert s.alternative("lihao",".....",true)[0].equals("你好");
            // Fast neighbor graze deletion (nijhao/bnihao -> nihao) & 2-edit neighbor correction (kintiab -> jintian)
            assert s.alternative("nijhao","......",false)[0].equals("你好");
            assert s.alternative("bnihao","......",false)[0].equals("你好");
            assert s.alternative("kintian","j......",false)[0].equals("今天");
            assert s.alternative("kintiab","j.....n",false)[0].equals("今天");
            // Whole-sentence spatial repair: neighbor graze & multi-word edge typo
            assert s.repairSentence(false,"wonijhao","........",new int[]{0,200,150,150,45,120,120,120})[0].equals("我你好");
            assert s.repairSentence(false,"wokintianqu","..j........",new int[11])[0].equals("我今天去");
            assert s.repairSentence(false,"wokjntianqu","esji.......",new int[11])[0].equals("我今天去");
            assert s.repairSentence(false,"wojintainqu","...........",new int[11])[0].equals("我今天去");
            assert s.repairSentence(true,"46426",".....",new int[]{0,55,130,130,130})[0].equals("你好");
            assert s.repairSentence(true,"64'426","......",new int[6])==null;
            String[] missed=s.repairSentence(false,"wojintinqu","..........",new int[10]);
            assert missed!=null && missed[0].equals("我今天去");
            Readings rail=new Readings();
            rail.update(true,"64426",s);
            assert Readings.positions("64426","ni'hao")[1].equals("hao");
            assert Readings.positions("64426","ni'huo")==null;
            assert Readings.positions("64'426","ni'hao")==null;
            assert Readings.positions("64426","ni'42")==null;
            String[] order=rail.rail();
            assert order!=null && order.length>0 && order[0].equals("ni");
            rail.present(new String[]{"拟好","ni'hao"});
            assert rail.rail()==order;
            assert new java.util.HashSet<>(Arrays.asList(order)).equals(new java.util.HashSet<>(Arrays.asList(s.nextSyllables())));
            String[] tail={"我米好","wo'mi'hao"};
            assert Revision.tailRepair(s,true,"9654426","..6....".replace('.',(char)0),tail)[0].equals("我你好");
            assert Revision.tailRepair(s,false,"wobihao","..n....".replace('.',(char)0),new String[]{"我比好","wo'bi'hao"})[0].equals("我你好");
            assert Revision.tailRepair(s,true,"9354426","..6....",tail)==null;
            Composition touch=new Composition();
            touch.append('b','n'); touch.append('i','u'); touch.move(-1); touch.erase();
            assert touch.hints().equals("u");
            touch.clear();
            assert touch.hints().isEmpty();
            cursorTests(s);
            selectionTests(s);
            if(Arrays.asList(args).contains("--smoke")) return;
            diagnostics(s);
            Readings r = new Readings();
            Revision v = new Revision();
            int hits=0, words = 0, syllables = 0, prefixes = 0;
            for (String line : Files.readAllLines(Path.of("data/phrases.txt"))) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.split("\\s+");
                String py = parts[1];
                String key = code(py);
                String prefix = "";
                for (String bit : py.split("'")) {
                    String[] list = s.suggest(true, key, prefix);
                    for (int i=1; i<list.length; i+=2)
                        assert prefix.isEmpty() || list[i].startsWith(prefix+"'") : list[i];
                    assert Arrays.asList(s.nextSyllables()).contains(bit) : py;
                    prefix = prefix.isEmpty() ? bit : prefix + "'" + bit;
                    ++prefixes;
                }
                assert has(s.suggest(true,key,py),parts[0]) : py;
                ++words;
            }
            for (String line : Files.readAllLines(Path.of("data/han.txt"))) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.split("\\s+");
                String py = parts[0];
                String raw = code(py)+"64426";
                r.update(true,"",s);
                r.update(true,raw,s);
                String opt = py+" …";
                assert Arrays.asList(r.menu()).contains(opt) : py;
                for (boolean nine : new boolean[]{true,false}) {
                    String key=nine ? code(py) : py;
                    s.suggest(nine,key,null);
                    java.util.Set<String> all=new java.util.HashSet<>();
                    for(int offset=0;offset>=0;) {
                        Session.Page page=s.page(offset);
                        for(int j=0;j<page.count();j++) {
                            assert page.length(j)>0 && page.length(j)<=key.length();
                            if(page.spelling(j).equals(py)) {
                                assert page.length(j)==key.length();
                                assert all.add(page.word(j));
                            }
                        }
                        assert page.next()==-1 || page.next()==offset+16;
                        offset=page.next();
                    }
                    for(char ch:parts[1].toCharArray()) assert all.contains(""+ch) : py+ch;
                    hits+=all.size();
                    String[] options = Revision.variants(s,nine,py);
                    for (char ch : parts[1].toCharArray())
                        assert Arrays.asList(options).contains(ch+py) : ch+py;
                }
                ++syllables;
            }
            System.out.println("Paged character + reading pairs across layouts "+hits);
            System.out.printf("PIN %d phrases, %d prefix steps, %d syllables, both character pickers OK%n",words,prefixes,syllables);
            v.update(true,"",s,r);
            v.update(true,"92674264",s,r);
            select(r,"wan shang");
            String raw = "92674264";
            assert v.update(true,raw,s,r)[0].equals("晚上");
            for (char key : "94264244743663".toCharArray()) {
                raw += key;
                String[] items = v.update(true,raw,s,r);
                for (int i=1;i<items.length;i+=2) assert items[i].startsWith("wan'shang'");
                assert r.locked();
            }
            assert v.update(true,raw,s,r)[0].startsWith("晚上");
            assert v.update(true,"926",s,r)[1].equals("wan");
            v.update(true,"92",s,r);
            assert !r.locked();
            v.update(true,"",s,r);
            String[] pairs = v.update(true,"64426",s,r);
            v.replace(true,"64426",pairs,0,"米","mi");
            assert v.update(true,"64426",s,r)[0].equals("米好");
            assert v.update(true,"64426943943",s,r)[0].equals("米好谢谢");
            assert v.update(true,"6442",s,r)[0].startsWith("米");
            v.update(true,"",s,r);
            assert v.update(true,"64426",s,r)[0].equals("你好");
            v.update(false,"",s,r);
            pairs = v.update(false,"ni'hao",s,r);
            v.replace(false,"ni'hao",pairs,0,"泥","ni");
            assert v.update(false,"ni'hao",s,r)[0].equals("泥好");
            assert v.update(false,"ni'",s,r)[0].equals("泥");
            v.update(false,"",s,r);
            assert v.update(false,"nihao",s,r)[0].equals("你好");
            System.out.println("PIN continuation, rollback, revision, reset OK");

            // Revised-tail drawer: stale page rejection, trailing apostrophe boundary, and 9-key pin consumption.
            Composition comp=new Composition();
            for(char k:"ni'hao".toCharArray()) comp.append(k);
            String[] rp=comp.update(false,s);
            comp.replace(false,rp,0,"泥","ni");
            assert comp.update(false,s)[0].equals("泥好");
            for(char k:"'nihao".toCharArray()) comp.append(k);
            comp.update(false,s);
            Session.Page stalePage=comp.drawerPage(s,0,null);
            assert stalePage!=null && stalePage.count()>0;
            // Invalidate by changing composition length/calling update.
            comp.update(false,s);
            assert !comp.validRevisedTail(stalePage,0);
            assert !comp.lockRevisedTail(stalePage,0);
            // Trailing apostrophe boundary preserved on Revision.extend.
            Revision rev=new Revision();
            rev.replace(false,"ni'hao",rp,0,"泥","ni");
            String extRaw="ni'hao'ni'hao";
            rev.extend(extRaw,"你","ni'",3);
            assert rev.tailKeys(extRaw).equals("hao");
            assert extRaw.startsWith("'",extRaw.length()-rev.tailKeys(extRaw).length()-1);
            // 9-key revised tail consumes pinned reading when locking a tail segment.
            Composition c9=new Composition();
            for(char k:"64426".toCharArray()) c9.append(k);
            String[] p9=c9.update(true,s);
            c9.replace(true,p9,0,"米","mi");
            assert c9.update(true,s)[0].equals("米好");
            for(char k:"943943".toCharArray()) c9.append(k);
            assert c9.update(true,s)[0].equals("米好谢谢");
            String[] tailMenu=c9.readings.menu();
            boolean picked=false;
            for(int i=0;i<tailMenu.length;i++) {
                if(tailMenu[i].equals("xie xie")) { c9.readings.select(i); picked=true; break; }
            }
            assert picked;
            c9.update(true,s);
            Session.Page tp=c9.drawerPage(s,0,null);
            int lockIdx=-1;
            for(int i=0;tp!=null && i<tp.count();i++) {
                if(tp.length(i)>0 && tp.length(i)<6 && tp.spelling(i).equals("xie")) { lockIdx=i; break; }
            }
            assert lockIdx>=0;
            assert c9.lockRevisedTail(tp,lockIdx);
            assert "xie".equals(c9.readings.pin());
            String[] after=c9.update(true,s);
            assert after.length>=2 && after[0].startsWith("米好") && after[1].endsWith("'xie");
            System.out.println("Revised-tail drawer guards OK");
        }
    }
}
