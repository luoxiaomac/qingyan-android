# SPDX-License-Identifier: LicenseRef-MITNC-1.0
"""A toy fixture for builds with no score file. Never modifies the real dictionary."""
from pathlib import Path
import tempfile
import sys
import struct
import subprocess
import hashlib
import json
import unittest

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "tools"))
from lexicon import read_words, index
import pack
import large
import shortwords


class StandalonePairs(unittest.TestCase):
    def test_alternatives(self):
        words = ('公式', '公示', '共识', '工时', '攻势', '公事', '工事')
        rows = [(w, "gong'shi", 70 if i == 0 else 49, 0) for i, w in enumerate(words)]
        # Equal evidence for the challengers leaves the original winner
        # untouched. Only the first four supported readings can close the gap.
        stats = ({}, {}, dict.fromkeys(words[1:], 100), {}, {}, {})
        lifts = shortwords.competitive_lifts(rows, stats, alternatives=True)
        self.assertEqual(list(lifts), [row[:2] for row in rows[1:5]])
        self.assertEqual(list(lifts.values()), [20, 19, 18, 17])
        self.assertEqual(shortwords.competitive_lifts(rows, stats), {})
        self.assertFalse(shortwords.competitive_lifts(rows, ({},)*6, alternatives=True))
        # A reading with strong evidence can already have won in v14.
        # Adding alternatives must preserve its score and strict lead.
        stats[2][words[2]] = 10000
        old = shortwords.competitive_lifts(rows, stats)
        new = shortwords.competitive_lifts(rows, stats, alternatives=True)
        winner = rows[2][:2]
        self.assertEqual(old[winner], new[winner])
        for w, p, v, bias in rows:
            if (w, p) != winner:
                self.assertLess(v + bias + new.get((w, p), 0), 49 + old[winner])

    def test_competition(self):
        # All three spellings map to the same digits. A fourth word, despite
        # overwhelming support, has no exact competitor.
        rows = [('公园', "gong'yuan", 69, 1), ('公元', "gong'yuan", 60, 0),
                ('贡院', "gong'yuan", 50, 0), ('西安', "xi'an", 60, 0)]

        def lifts(replies, source=rows):
            return shortwords.competitive_lifts(source, ({}, {}, replies, {}, {}, {}))

        self.assertFalse(lifts({'公元': 2, '西安': 5000}))
        self.assertFalse(lifts({'公元': 50, '公园': 50}, [(*s[:2], 50, 0) for s in rows]))
        result = lifts({'公元': 500, '公园': 60, '贡院': 15, '西安': 5000})
        self.assertNotIn(rows[3][:2], result)
        self.assertTrue(all(1 <= value <= 31 for value in result.values()))
        points = [v + b + result.get((w, p), 0) for w, p, v, b in rows[:3]]
        self.assertIn(points[1] - max(points[0], points[2]), range(4, 13))
        self.assertGreater(points[2], 50)
        # Cannot clear the leader by four points even with the full five bits.
        self.assertFalse(lifts({'公元': 500}, [('公园', "gong'yuan", 88, 0), rows[1]]))
        # Text-only statistics cannot justify the alternate reading in a collision.
        self.assertFalse(lifts({'还钱': 500}, [('还钱', "huan'qian", 66, 0),
                          ('海前', "hai'qian", 60, 0), ('还钱', "hai'qian", 55, 0)]))
        self.assertFalse(lifts({'公元': 500}, [('工院', "gong'yuan", 39, 0),
                          ('公元', "gong'yuan", 38, 0)]))


class SpokenOverlay(unittest.TestCase):
    def test_colloquial_readings(self):
        # Each syllable can be valid in isolation but wrong in the phrase.
        for overlay, expected in (
            ("colloquial-v28", {"走不了了": "zou'bu'liao'le", "替你着想": "ti'ni'zhuo'xiang",
                                 "一时语塞": "yi'shi'yu'se", "我得回家了": "wo'dei'hui'jia'le"}),
            ("routines-v29", {"系上安全带": "ji'shang'an'quan'dai", "不重样": "bu'chong'yang",
                               "进行微调": "jin'xing'wei'tiao", "小心扒手": "xiao'xin'pa'shou"}),
            ("collocations-v30", {"行业壁垒": "hang'ye'bi'lei", "重新洗牌": "chong'xin'xi'pai"}),
            ("verbs-v31", {"刷到": "shua'dao", "忘带": "wang'dai", "解绑": "jie'bang",
                           "嚼不动": "jiao'bu'dong", "接不了": "jie'bu'liao",
                           "藏着": "cang'zhe", "咽不下": "yan'bu'xia", "充完电": "chong'wan'dian",
                           "马斯克": "ma'si'ke", "黄仁勋": "huang'ren'xun", "扎克伯格": "zha'ke'bo'ge"}),
        ):
            readings = pack.load(root / "data" / f"large-{overlay}.tsv")
            for item in expected.items():
                self.assertIn(item, readings)

    def test_guarded_pairs(self):
        # shua and qi'ta share 7482. dao and dan share 326.
        base = [('刷','shua',70,0), ('到','dao',91,3), ('单','dan',60,0)]
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'pairs.tsv'
            def add(rows):
                large.append_spoken(rows, path, guard_keypad=True, max_score=54, pair_limit=52)
            path.write_text('刷到\tshua dao\t52\n')
            rows = base.copy()
            add(rows)
            self.assertEqual(rows[-1], ('刷到',"shua'dao",52,0))
            with self.assertRaises(ValueError):
                add(base + [('其他到',"qi'ta'dao",24,0)])
            for bad in ('刷到\tshua dao\t53\n', '刷到\tshua dao\t52\n刷单\tshua dan\t44\n'):
                path.write_text(bad)
                rows = base.copy()
                with self.assertRaises(ValueError):
                    add(rows)
                self.assertEqual(rows, base)

    def test_reweight_v32(self):
        weights = pack.load(root / "data" / "large-reweight-v32.tsv")
        for modern, archaic, py in (
            ("钱包", "欠曝", "qian'bao"),
            ("尺码", "斥骂", "chi'ma"),
            ("整体", "政体", "zheng'ti"),
            ("早饭", "造反", "zao'fan"),
            ("职场", "直肠", "zhi'chang"),
            ("开源", "开元", "kai'yuan"),
            ("卤味", "芦苇", "lu'wei"),
            ("医院", "亿元", "yi'yuan"),
            ("收到", "受到", "shou'dao"),
            ("卫衣", "惟一", "wei'yi"),
        ):
            self.assertGreater(weights[(modern, py)], weights[(archaic, py)])
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "rw.tsv"
            rows = [("欠曝", "qian'bao", 60, 0), ("钱包", "qian'bao", 58, 2)]
            path.write_text("钱包\tqian bao\t60\n欠曝\tqian bao\t52\n", encoding="utf8")
            large.reweight_existing(rows, path)
            self.assertEqual(rows, [("钱包", "qian'bao", 60, 2), ("欠曝", "qian'bao", 52, 0)])
            path.write_text("不存在\tbu cun zai\t50\n", encoding="utf8")
            with self.assertRaises(ValueError):
                large.reweight_existing(rows, path)

    def test_extended_phrase_limits(self):
        # Even a phrase with a higher ceiling cannot reuse a full T9 code.
        base = [('晚','wan',50,0), ('安','an',50,0), ('燕','yan',50,0)]
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'links.tsv'
            for cap in (56,60,64):
                rows = base.copy()
                path.write_text(f'晚安晚\twan an wan\t{cap+1}\n')
                with self.assertRaises(ValueError):
                    large.append_spoken(rows, path, guard_keypad=True, max_score=cap)
                path.write_text(f'晚安晚\twan an wan\t{cap}\n')
                large.append_spoken(rows, path, guard_keypad=True, max_score=cap)
                self.assertEqual(rows[0], ('晚安晚',"wan'an'wan",cap,0))
                path.write_text('燕安晚\tyan an wan\t8\n')
                with self.assertRaises(ValueError):
                    large.append_spoken(rows, path, guard_keypad=True, max_score=cap)

    def test_guarded_additions(self):
        # "wan" and "yan" both map to 926. Include collisions between new rows.
        base = [('晚','wan',50,0), ('安','an',45,0), ('燕','yan',40,0)]
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'spoken.tsv'
            for text in ('晚安晚\twan an wan\t12', '晚安\twan an\t12',
                         '晚安安\twan an an\t17', '晚安燕\twan an yang\t10',
                         '晚安安\twan an an\t12\n燕安安\tyan an an\t10'):
                rows = base + [('燕安晚',"yan'an'wan",30,0)]
                path.write_text(text+'\n')
                with self.assertRaises(ValueError):
                    large.append_spoken(rows, path, guard_keypad=True)
                self.assertEqual(len(rows), 4)
            path.write_text('晚安安\twan an an\t12\n')
            rows = base.copy()
            large.append_spoken(rows, path, guard_keypad=True)
            self.assertEqual(rows, base + [('晚安安',"wan'an'an",12,0)])


    def test_guardrails(self):
        base = [('西安',"xi'an",40,-1), ('露','lou',30,0), ('面','mian',30,0),
                ('露','lu',28,0), ('安','an',25,0), ('长','chang',25,0),
                ('人','ren',24,0), ('西','xi',20,0), ('岸','an',20,0),
                ('安溪',"an'xi",19,0), ('昂','ang',16,0), ('溪','xi',10,0)]
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'spoken.tsv'
            for invalid in ('西岸\txi an\t39', '西岸\txi ang\t10',
                            '西安\txi an\t20', '长安\tchang an\t61',
                            '西岸\txi an\t10\n西岸\txi an\t20',
                            '西安人\txi an ren\t57', '长安西岸\tchang an xi an\t53'):
                rows = base.copy()
                path.write_text(invalid+'\n')
                with self.assertRaises(ValueError):
                    large.append_spoken(rows, path)
                self.assertEqual(rows, base)
            path.write_text('西岸\txi an\t38\n露面\tlou mian\t30\n露面\tlu mian\t28\n')
            rows = base.copy()
            self.assertEqual(len(large.append_spoken(rows,path)),3)
            self.assertEqual([r for r in rows if r[0] not in ('西岸','露面')],base)
            self.assertEqual([r[0] for r in rows if r[2]==30], ['露','面','露面'])


class DataContract(unittest.TestCase):
    def test_shipped_candidates(self):
        expected={"yanshisheying":["延时摄影"],"fanqiejiang":["番茄酱"],"hangjianju":["行间距"],
                  "yincangwenjian":["隐藏文件"],"huabeihuankuan":["花呗还款"],"xx":["谢谢"],"943943":["这些","谢谢"],"zsyh":["招商银行"],
                  "zhaoshang":["招商","招商银行"],"942674264":["招商","招商银行"],
                  "9245426":["再见"],"92674264":["晚上","早上"],"qysrf":["轻言输入法"],"79773":["轻言输入法"],
                  "huankuan":["还款"],"shouhuodizhi":["收货地址"],
                  "denghuier":["等会儿"],"kuaidigui":["快递柜"]}
        output=subprocess.check_output([root/"build/core-test","--dictionary",root/"build/ink.qyd",*expected],text=True)
        for line,key in zip(output.splitlines(),expected,strict=True):
            self.assertEqual(line.split()[:1+len(expected[key])],[key,*expected[key]])

    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.data = Path(folder.name)
        (self.data/"han.txt").write_text("mi 米\nni 你\nhao 好\n", encoding="utf-8")
        (self.data/"phrases.txt").write_text("你好 ni'hao\n", encoding="utf-8")

    def test_optional_scores(self):
        words = read_words(self.data)
        self.assertEqual(words[-1], ("你好", "ni'hao", 80, 0))
        for numeric in [True, False]:
            self.assertGreater(len(index(words, numeric)[0]), 1)

    def test_data_override(self):
        (self.data/"scores.tsv").write_text("你 ni 62 5\n", encoding="utf-8")
        self.assertEqual(read_words(self.data)[1], ("你", "ni", 62, 5))

    def test_reject_stale_override(self):
        (self.data/"scores.tsv").write_text("你 mi 62 5\n", encoding="utf-8")
        with self.assertRaises(ValueError):
            read_words(self.data)

    def test_weight_ties(self):
        rows=pack.normalize({("米","mi"):10000, ("好","hao"):10001, ("你","ni"):10000})
        self.assertEqual([row[0] for row in rows], ["好","米","你"])
        self.assertEqual(rows[0][2], rows[1][2])

    def test_external(self):
        source=self.data/'mix.tsv'
        source.write_text("米好\tmi hao\t100\n米好\tmi'hao\t95\n你好\tni hao\t1\n")
        path=self.data/'mix.qyd'
        original=(root/'build/ink.qyd').read_bytes()
        records=pack.load(source)
        self.assertEqual(records[("米好","mi'hao")],100)
        pack.write(pack.normalize(records),path,{})
        meta=json.loads(path.with_suffix('.json').read_text())
        self.assertEqual(meta['records'],5)
        self.assertEqual(meta['sha256'],hashlib.sha256(path.read_bytes()).hexdigest())
        cmd=[root/'build/core-test','--dictionary',path]
        output=subprocess.check_output([*cmd,'mihao','64426'],text=True)
        self.assertEqual([line.split()[1] for line in output.splitlines()],['米好','米好'])
        self.assertEqual((root/'build/ink.qyd').read_bytes(),original)
        with self.assertRaises(ValueError):
            pack.write([],root/'build/ink.qyd',{})
        # A damaged pack may have its checksum recomputed. A cycle, a wrong
        # spelling or an out-of-range match still must not reach an IME.
        pristine=path.read_bytes()
        arc=struct.unpack_from('<I',pristine,16+4*8)[0]
        ids=struct.unpack_from('<I',pristine,16+5*8)[0]
        pool=struct.unpack_from('<I',pristine,16+9*8)[0]
        records=struct.unpack_from('<I',pristine,16)[0]
        text=pool+struct.unpack_from('<I',pristine,records)[0]
        for offset,value in [(arc+4,0),(arc,ord('z')),(ids,999999),
                             (text,int.from_bytes("𠀀".encode(),"little")),
                             (text,int.from_bytes("。".encode(),"little")),
                             (text,0x0080a0ed),(records,len(pristine)-pool-2)]:
            broken=bytearray(pristine)
            struct.pack_into('<I',broken,offset,value)
            checksum=2166136261
            for b in broken[16:]:
                checksum=((checksum^b)*16777619)&0xffffffff
            struct.pack_into('<I',broken,12,checksum)
            path.write_bytes(broken)
            self.assertEqual(subprocess.run(cmd).returncode,2)

    def test_import_contract(self):
        source=self.data/'invalid.tsv'
        for line in ('', '你好\tni\t60','你\tNi\t1','你\tni\t-1',
                     '你\tni\t2147483648','你\tni\t1\textra','a\ta\t2'):
            source.write_text(line)
            with self.assertRaises(ValueError):
                pack.load(source)


if __name__ == "__main__":
    unittest.main()
