// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

/**
 * Probability-driven invisible key hitbox expansion for 26-key Mandarin pinyin.
 * Computes valid next-letter bitmasks from the trailing syllable prefix in O(1)
 * with zero heap allocations on the touch path.
 */
final class Hitbox {
    private static final String[] SYLLABLES = {
        "a","ai","an","ang","ao",
        "ba","bai","ban","bang","bao","bei","ben","beng","bi","bian","biao","bie","bin","bing","bo","bu",
        "ca","cai","can","cang","cao","ce","cen","ceng","cha","chai","chan","chang","chao","che","chen","cheng",
        "chi","chong","chou","chu","chua","chuai","chuan","chuang","chui","chun","chuo","ci","cong","cou","cu",
        "cuan","cui","cun","cuo",
        "da","dai","dan","dang","dao","de","dei","den","deng","di","dia","dian","diao","die","ding","diu",
        "dong","dou","du","duan","dui","dun","duo",
        "e","ei","en","eng","er",
        "fa","fan","fang","fei","fen","feng","fo","fou","fu",
        "ga","gai","gan","gang","gao","ge","gei","gen","geng","gong","gou","gu","gua","guai","guan","guang",
        "gui","gun","guo",
        "ha","hai","han","hang","hao","he","hei","hen","heng","hong","hou","hu","hua","huai","huan","huang",
        "hui","hun","huo",
        "ji","jia","jian","jiang","jiao","jie","jin","jing","jiong","jiu","ju","juan","jue","jun",
        "ka","kai","kan","kang","kao","ke","kei","ken","keng","kong","kou","ku","kua","kuai","kuan","kuang",
        "kui","kun","kuo",
        "la","lai","lan","lang","lao","le","lei","leng","li","lia","lian","liang","liao","lie","lin","ling",
        "liu","lo","long","lou","lu","luan","lue","lun","luo","lv","lve",
        "ma","mai","man","mang","mao","me","mei","men","meng","mi","mian","miao","mie","min","ming","miu",
        "mo","mou","mu",
        "na","nai","nan","nang","nao","ne","nei","nen","neng","ni","nian","niang","niao","nie","nin","ning",
        "niu","nong","nou","nu","nuan","nue","nuo","nv","nve",
        "o","ou",
        "pa","pai","pan","pang","pao","pei","pen","peng","pi","pian","piao","pie","pin","ping","po","pou","pu",
        "qi","qia","qian","qiang","qiao","qie","qin","qing","qiong","qiu","qu","quan","que","qun",
        "ran","rang","rao","re","ren","reng","ri","rong","rou","ru","rua","ruan","rui","run","ruo",
        "sa","sai","san","sang","sao","se","sen","seng","sha","shai","shan","shang","shao","she","shei","shen",
        "sheng","shi","shou","shu","shua","shuai","shuan","shuang","shui","shun","shuo","si","song","sou","su",
        "suan","sui","sun","suo",
        "ta","tai","tan","tang","tao","te","tei","teng","ti","tian","tiao","tie","ting","tong","tou","tu",
        "tuan","tui","tun","tuo",
        "wa","wai","wan","wang","wei","wen","weng","wo","wu",
        "xi","xia","xian","xiang","xiao","xie","xin","xing","xiong","xiu","xu","xuan","xue","xun",
        "ya","yan","yang","yao","ye","yi","yin","ying","yo","yong","you","yu","yuan","yue","yun",
        "za","zai","zan","zang","zao","ze","zei","zen","zeng","zha","zhai","zhan","zhang","zhao","zhe","zhei",
        "zhen","zheng","zhi","zhong","zhou","zhu","zhua","zhuai","zhuan","zhuang","zhui","zhun","zhuo","zi",
        "zong","zou","zu","zuan","zui","zun","zuo"
    };

    // Compact trie over SYLLABLES: 26 children per node + end flag + next-char bitmask.
    private static final int MAX_NODES = 1024;
    private static final short[][] NEXT = new short[MAX_NODES][26];
    private static final boolean[] END = new boolean[MAX_NODES];
    private static final int[] CHILD_MASK = new int[MAX_NODES];
    private static final int STARTER_MASK;

    static {
        int count = 1;
        for (String s : SYLLABLES) {
            int node = 0;
            for (int i = 0; i < s.length(); i++) {
                int c = s.charAt(i) - 'a';
                CHILD_MASK[node] |= 1 << c;
                int next = NEXT[node][c];
                if (next == 0) {
                    next = count++;
                    NEXT[node][c] = (short) next;
                }
                node = next;
            }
            END[node] = true;
        }
        STARTER_MASK = CHILD_MASK[0];
    }

    /**
     * Returns packed bitmasks for the next pinyin key after {@code tail}:
     * low 26 bits = strict continuation mask (continuing an incomplete syllable),
     * bit 26 = whether the trailing segment is currently incomplete (must continue),
     * high 26 bits (shifted << 32) = all valid next letters (continuation + new syllable if complete).
     */
    static long masks(String tail) {
        if (tail == null || tail.isEmpty()) {
            return (((long) STARTER_MASK) << 32) | STARTER_MASK;
        }
        int lastQuote = tail.lastIndexOf('\'');
        int start = lastQuote + 1;
        int len = tail.length();
        if (start >= len) {
            return (((long) STARTER_MASK) << 32) | STARTER_MASK;
        }
        // Walk from the longest valid trailing prefix of the active syllable.
        int bestStrict = 0;
        boolean anyComplete = false;
        int minStart = Math.max(start, len - 6);
        for (int s = minStart; s < len; s++) {
            int node = 0;
            boolean ok = true;
            for (int i = s; i < len; i++) {
                char ch = tail.charAt(i);
                if (ch < 'a' || ch > 'z') { ok = false; break; }
                int next = NEXT[node][ch - 'a'];
                if (next == 0) { ok = false; break; }
                node = next;
            }
            if (!ok) continue;
            // Only accept a suffix boundary if the prefix before s can end a syllable
            // (or s == start). Check cheaply: allow s == start or previous char is vowel/n/g/r.
            if (s > start) {
                char prev = tail.charAt(s - 1);
                if (prev != 'a' && prev != 'e' && prev != 'i' && prev != 'o' && prev != 'u'
                        && prev != 'v' && prev != 'n' && prev != 'g' && prev != 'r') continue;
            }
            bestStrict |= CHILD_MASK[node];
            if (END[node]) anyComplete = true;
        }
        int valid = bestStrict | (anyComplete ? STARTER_MASK : 0);
        if (valid == 0) valid = STARTER_MASK;
        boolean mustContinue = !anyComplete && bestStrict != 0;
        return (((long) valid) << 32) | (mustContinue ? (1L << 26) : 0L) | bestStrict;
    }

    private static boolean isInitialPrefix(String tail, int start, int len) {
        int sub = len - start;
        if (sub == 1) {
            char c = tail.charAt(start);
            return c != 'a' && c != 'e' && c != 'i' && c != 'o' && c != 'u' && c != 'v';
        }
        if (sub == 2) {
            char a = tail.charAt(start), b = tail.charAt(start + 1);
            return b == 'h' && (a == 'z' || a == 'c' || a == 's');
        }
        return false;
    }

    /**
     * Decides whether an off-center tap on {@code hit} near neighbor {@code adj}
     * should invisibly snap to {@code adj} based on pinyin transition probabilities.
     * Never snaps on empty tail (preserves i/u/v English) and preserves 简拼 (initial-only).
     */
    static boolean shouldSnap(String tail, char hit, char adj, float absDx, float absDy) {
        if (tail == null || tail.isEmpty()) return false;
        if (hit < 'a' || hit > 'z' || adj < 'a' || adj > 'z' || hit == adj) return false;
        float edge = Math.max(absDx, absDy);
        if (edge < 0.30f) return false;
        int lastQuote = tail.lastIndexOf('\'');
        int start = lastQuote + 1;
        if (start >= tail.length()) return false;
        long packed = masks(tail);
        int valid = (int) (packed >>> 32);
        // Preserve 简拼 (e.g. nh=你好, rq=日期, sj=时间, zhj=直接): a consonant initial can be followed by any starter.
        if (isInitialPrefix(tail, start, tail.length())) valid |= STARTER_MASK;
        int hitBit = 1 << (hit - 'a');
        int adjBit = 1 << (adj - 'a');
        return (valid & hitBit) == 0 && (valid & adjBit) != 0;
    }
}
