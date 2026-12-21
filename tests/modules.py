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
