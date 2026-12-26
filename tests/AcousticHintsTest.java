// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.offline;

import java.nio.file.Files;
import java.nio.file.Paths;

public class AcousticHintsTest {
    private static int alt(int id,int cost) { return (cost<<16)|id; }
    public static void main(String[] args) throws Exception {
        String[] tokens={"","","","T","D","F","P","n"," notion","d","ker","do","cker","都","可","UI","URI","去","看"};
        assert VoiceModel.verified("")==null && VoiceModel.verified(null)==null;
        for(VoiceModel m:VoiceModel.values()) assert VoiceModel.verified(m.sha)==m;
        assert !VoiceModel.PARA.file.equals(VoiceModel.SENSE.file);
        String[] bpe={"","我","看","gi@@","th@@","ub","issue","了","don't","stop","'s","𫖯"};
        assert VoiceModel.text(bpe,new int[]{1,2,2,3,4,5,6,7},true).equals("我看看 github issue 了");
        assert VoiceModel.text(bpe,new int[]{8,9,9,10,11},true).equals("don't stop stop's 𫖯");
        assert VoiceModel.text(bpe,new int[]{1,3,4,5,7},false).equals("我gi@@th@@ub了");
        assert VoiceModel.text(bpe,new int[]{},true).isEmpty();
        AcousticHints a;
        try(var in=Files.newBufferedReader(Paths.get("data/en_mixed.tsv"))) {
            a=new AcousticHints(tokens,in);
        }
        int[] packed=new int[18];
        packed[0]=alt(6,392);
        assert a.collect(new int[]{3,4,5},packed).equals("TDF≈PDF");
        assert a.collect(new int[]{3,4,5},null).isEmpty();
        assert a.collect(new int[]{3,4,5},new int[17]).isEmpty();
        packed[0]=alt(8,95);
        assert a.collect(new int[]{7},packed).equals("n≈Notion");
        packed[0]=alt(8,160);
        assert a.collect(new int[]{7},packed).isEmpty();
        packed[0]=alt(16,10);
        assert a.collect(new int[]{15},packed).isEmpty();
        packed[0]=alt(11,50); packed[6]=alt(12,340);
        assert a.collect(new int[]{9,10},packed).equals("dker≈Docker");
        assert a.collect(new int[]{13,14},packed).equals("都可≈Docker");
        packed[0]=alt(11,200);
        assert a.collect(new int[]{13,14},packed).isEmpty();
        packed[6]=alt(12,425);
        assert a.collect(new int[]{9,10},packed).isEmpty();
        String[] pieces={"","","","do@@","k@@","er","ck@@","do","ck","re@@","ad","act",
                "ki@@","son","g@@","er@@","i","ge@@","min@@","app","用","ap@@","b","p","mi@@","c","ma@@"};
        AcousticHints para;
        try(var in=Files.newBufferedReader(Paths.get("data/en_mixed.tsv"));
            var common=Files.newBufferedReader(Paths.get("data/en_words.tsv"))) {
            para=new AcousticHints(pieces,in,true);
            para.protect(common);
        }
        int[] slots=new int[6*6];
        slots[6]=alt(6,300);
        assert para.collect(new int[]{3,4,5,19},slots).equals("doker≈Docker");
        assert para.collect(new int[]{3,4,5,20,12,13},slots).isEmpty();
        assert para.collect(new int[]{7,4,5},slots).isEmpty(); // never fuse two words
        assert para.collect(new int[]{3,4},slots).isEmpty();
        slots[6]=alt(8,50);
        assert para.collect(new int[]{3,4,5},slots).isEmpty(); // wrong word boundary
        slots[6]=alt(11,80);
        assert para.collect(new int[]{9,10},slots).isEmpty(); // read is already a word
        slots[6]=alt(23,201);
        assert para.collect(new int[]{21,22},slots).equals("apb≈App");
        slots[0]=alt(26,121);
        slots[6]=0;
        assert para.collect(new int[]{24,25},slots).isEmpty();
        slots[0]=alt(17,450);
        slots[6]=alt(18,470);
        assert para.collect(new int[]{14,15,16},slots).equals("geri≈Gemini");
        slots[7]=slots[6]; slots[6]=alt(9,200);
        assert para.collect(new int[]{14,15,16},slots).isEmpty();
        assert para.collect(new int[]{14,15,16},null).isEmpty();
        System.out.println("acoustic alternatives OK");
    }
}
