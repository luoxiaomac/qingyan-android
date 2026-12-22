// SPDX-License-Identifier: LicenseRef-MITNC-1.0
// Optional numerical regression using user-provided pinned weights.
#include "neural.h"
#include <cassert>
#include <cstdio>
#include <cstdlib>
namespace ink {
struct NeuralMathTest {
    static void check() {
#ifdef __ARM_NEON
        for(int i=0;i<100000;i+=4) {
            float x[4],e[4],f[4];
            for(int j=0;j<4;j++) x[j]=-(i+j)*.001f;
            vst1q_f32(e,NextChar::negExp(vld1q_f32(x)));
            for(int j=0;j<4;j++) {
                assert(fabsf(e[j]-expf(x[j]))<1e-4f);
                x[j]=x[j]*.2f+10;
            }
            vst1q_f32(f,NextChar::erf4(vld1q_f32(x)));
            for(int j=0;j<4;j++) assert(fabsf(f[j]-erff(x[j]))<1e-4f);
        }
#endif
    }
};
}

int main(int argc,char** argv) {
    ink::NeuralMathTest::check();
    if(argc!=2) return 2;
    FILE* in=fopen(argv[1],"rb");
    auto bytes=malloc(ink::NextChar::bytes);
    assert(in && bytes && fread(bytes,1,ink::NextChar::bytes,in)==ink::NextChar::bytes && fgetc(in)==EOF);
    fclose(in);
    ink::NextChar net(bytes);
    // Independent float32 matrix reference, logit(second) - logit(first).
    int cases[][7]={{2,4,55,248,1376},{2,316,100,4,47,150},{2,250,348,104,6},
        {2,243,23,13,383},{2,168,28,287,13,1785}};
    int lengths[]={5,6,5,5,6};
    float expected[]={-4.389526f,-5.1937866f,-3.0161042f,-4.7888913f,-3.608156f};
    for(int i=0;i<5;i++) {
        float d=net.delta(cases[i],lengths[i]);
        printf("%d %.6f\n",i,d);
        assert(fabsf(d-expected[i])<.002f);
    }
    int invalid[]={2,8192,0};
    assert(net.delta(invalid,3)==0);
    // Explicitly normalized next-token distributions for both branches.
    int pairs[][9]={{2,8,1515,13,13},{2,312,293,23,724,724},
        {2,312,293,724,649,68,852},{2,4,55,36,250,796,348,560},
        {2,4,168,28,36,23,671,189,617}};
    float ref[]={-9.131921f,-5.766167f,-6.549057f,-5.886816f,-7.245481f};
    for(int n=5;n<=9;n++) {
        int* seq=pairs[n-5];
        assert(fabsf(net.pairDelta(seq,n)-ref[n-5])<.002f);
        // Compare cached sibling contexts with independent full evaluations,
        // including the four-character sliding window boundary.
        int branches[]={seq[n-4],seq[n-2],seq[n-3],seq[n-1]};
        int tied[]={100,100};
        assert(net.rerank(seq+1,n-5,branches,tied,2,2,.7f)==0);
        int reversed[]={branches[2],branches[3],branches[0],branches[1]};
        assert(net.rerank(seq+1,n-5,reversed,tied,2,2,.7f)==1);
        for(int j=n-4;j<n;j+=2) {
            int tmp=seq[j]; seq[j]=seq[j+1]; seq[j+1]=tmp;
        }
        assert(fabsf(net.pairDelta(seq,n)+ref[n-5])<.002f);
    }
    int bad[]={2,4,5,6,8192};
    assert(net.pairDelta(bad,4)==0 && net.pairDelta(bad,5)==0 && net.pairDelta(bad,10)==0);
    // Full-sentence N-best rerank safety & consistency checks.
    int candTokens[]={4,55,248,  4,55,1376};
    int equalScores[]={100,100};
    int bestA=net.rerank(nullptr,0,candTokens,equalScores,2,3,0.7f);
    assert(bestA==0); // delta(2,4,55,248,1376) == -4.3895 < 0, so first candidate wins.
    int swappedTokens[]={4,55,1376,  4,55,248};
    int bestB=net.rerank(nullptr,0,swappedTokens,equalScores,2,3,0.7f);
    assert(bestB==1); // reversed order must promote index 1.
    int strongLead[]={200,100};
    assert(net.rerank(nullptr,0,swappedTokens,strongLead,2,3,0.7f)==0); // strong decoder lead protects rank 0.
    int oobTokens[]={4,55,8192,  4,55,248};
    assert(net.rerank(nullptr,0,oobTokens,equalScores,2,3,0.7f)==0);
    assert(net.rerank(nullptr,0,candTokens,equalScores,1,3,0.7f)==0);
    assert(net.rerank(nullptr,0,candTokens,equalScores,9,3,0.7f)==0);
    // Repeat warm queries, evict old windows and revisit the first prefix.
    unsigned char recent[ink::NextChar::cacheBytes]={};
    for(int i=0;i<=68;i++) {
        int left[]={4,55,248,1376+i%68};
        int options[]={12,55,248,4, 12,56,248,5};
        int cold=net.rerank(left,4,options,equalScores,2,4,.7f);
        for(int j=0;j<2;j++)
            assert(net.rerank(left,4,options,equalScores,2,4,.7f,28,recent)==cold);
    }
    free(bytes);
}
