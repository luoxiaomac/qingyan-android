// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include "asr.h"
#include "pause.h"
#include "display.h"
#include "consistent.h"
#include <thread>
#include <mutex>
#include <condition_variable>
#include <atomic>
#include <cmath>
#include <stdexcept>
#include <sys/resource.h>
namespace live {
// Single-producer snapshots. The worker only sees the samples that have arrived.
struct Feed{
    mutex m;
    condition_variable cv;
    vector<float> samples;
    atomic<bool> done{false},cancel{false};
    void append(const int16_t* data,size_t length,bool last){
        lock_guard<mutex> guard(m);
        if(done||cancel)return;
        for(size_t j=0;j<length;j++)samples.push_back(data[j]/32768.f);
        if(last)done=true;
        cv.notify_one();
    }
    void abort(){
        lock_guard<mutex> guard(m);
        cancel=true;cv.notify_one();
    }
    bool next(int at,vector<float>& dst,bool& final){
        unique_lock<mutex> guard(m);
        cv.wait(guard,[&]{return cancel||done||int(samples.size())>=at;});
        if(cancel)return false;
        dst=samples;
        final=done;
        return true;
    }
};
struct Event{
    int samples;
    bool final;
    double start,end;
    Result r;
};
inline void decode(Inference& engine,Feed& feed,int mode,const function<void(const Event&)>& emit){
    engine.reset();
    bool final=false;
    vector<float> audio;
    string shown,confirmed;
    int base=0;
    int target=mode>=4?16320:mode==0?INT32_MAX:(mode>=3?13120:15360);
    const bool incremental=mode==7;
    int arm=target,known=0,warmed=-1;
    bool havePreview=false;
    while(feed.next(incremental?min(arm,target):target,audio,final)){
        const int pos=int(audio.size()), tail=pos-base;
        // Follow the actual input clock. Wake on newly complete one-second
        // convolution blocks, and scan for a pause more often near a break.
        arm=base+((tail-320)/16000+1)*16000+320;
        if(tail>=118400)arm=min(arm,pos+2560);
        if(base)audio.erase(audio.begin(),audio.begin()+base);
        int split=acousticBreak(audio);
        if(!split && tail>=acousticMin && tail<=acousticLast+acousticGuard)arm=min(arm,pos+3840);
        if(split>0){
            arm=min(arm,base+acousticLimit+1);
            int remaining=tail-split;
            arm=min(arm,base+split+((remaining-320)/16000+1)*16000+320);
        }
        if(incremental && known>base && !split){
            known=0;
            target=pos;
        }
        int cut=boundary(audio);
        const bool provisional=incremental&&!cut&&!final;
        if(provisional)cut=boundary(audio,true);
        // Fill the stable head exactly once, then schedule by the tail clock.
        if(incremental&&!final&&!cut&&split&&base+split!=known){
            known=base+split;
            target=pos;
        }
        if(incremental&&!final&&!cut&&pos<target){
            if(havePreview && split && tail>=7*16000+320 && warmed!=base){
                warmed=base;
                engine.prepare(audio,[&]{return feed.cancel||feed.done;},true);
            }else if(havePreview&&(tail-split)%16000<=3200){
                engine.prepare(audio,[&]{return feed.cancel||feed.done;});
            }
            continue;
        }
        double started=clockMs();
        if(cut){
            bool checked=false,discard=false;
            auto part=engine.pass(vector<float>(audio.begin(),audio.begin()+cut),mode,true,[&]{
                if(feed.cancel)return true;
                if(!provisional||!feed.done)return false;
                if(!checked){
                    // done publishes the only producer's last append. No more
                    // samples can arrive. Check at most once per tentative cut.
                    vector<float> end(feed.samples.begin()+base,feed.samples.end());
                    discard=boundary(end)!=cut;
                    checked=true;
                }
                return discard;
            });
            if(provisional&&!feed.cancel){
                // A pause can span many frames. Wait for the original boundary
                // condition before publishing anything or consuming samples.
                bool last=false;
                int check=base+cut+32000;
                do {
                    if(!feed.next(check,audio,last)){engine.reset();return;}
                    check=int(audio.size())+640;
                    if(base)audio.erase(audio.begin(),audio.begin()+base);
                }while(!last&&!boundary(audio));
                if(part.cut||boundary(audio)!=cut){
                    target=base+int(audio.size());
                    continue;
                }
            }
            if(feed.cancel)break;
            if(!part.text.empty()){
                confirmed=joinSpeech(confirmed,part.text);
                base+=cut;
                engine.reset();
                target=arm=base+16320;
                havePreview=false;
                // A completed clause remains provisional until release. Never
                // insert the previous clause into the editor a second time.
                if(!feed.done && (shown.empty()||shown.find(confirmed)!=0)){
                    shown=part.text=confirmed;
                    emit({base,false,started,clockMs(),std::move(part)});
                }
                continue;
            }
            engine.reset(); // no recognition: preserve all audio and retry as one
        }
#ifdef LAB_PROFILE
        struct rusage usage{};getrusage(RUSAGE_SELF,&usage);
#endif
        Result r=engine.pass(audio,mode,final,[&]{return feed.cancel||(!final&&feed.done);});
        if(feed.cancel)break;
        if(!final&&feed.done)r.cut=true;
        if(!r.cut){
            if(final && !confirmed.empty() && r.text.empty())throw runtime_error("unrecognized tail");
            r.text=joinSpeech(confirmed,r.text);
        }
        if(mode>=4&&!final&&!r.cut){
            string next=preview(r.text,shown);
            if(mode==7)next=consistent(next,shown);
            if(next==shown)r.text.clear();
            else r.text=shown=next;
        }
        double end=clockMs();
        emit({int(audio.size()),final,started,end,std::move(r)});
#ifdef LAB_PROFILE
        struct rusage done{};getrusage(RUSAGE_SELF,&done);
        auto ms=[](timeval v){return v.tv_sec*1000.+v.tv_usec/1000.;};
        fprintf(stderr,"pass %zu %d %.1f %.1f %ld %ld %ld\n",audio.size(),final,end-started,ms(done.ru_utime)-ms(usage.ru_utime)+ms(done.ru_stime)-ms(usage.ru_stime),done.ru_majflt-usage.ru_majflt,done.ru_minflt-usage.ru_minflt,done.ru_nivcsw-usage.ru_nivcsw);
#endif
        if(final)break;
        havePreview=true;
        if(mode>=4){
            int seconds=int((audio.size()-split)/16000);
            int step=seconds<4||seconds%8==0||seconds%8==1?1:2;
            // Conserve work when slow. Never jump past the next complete encoder window.
            if(end-started>1550&&step==1&&seconds>=2)step=2;
            if(incremental)step=2;
            int next=min(seconds+step,((seconds/8)+1)*8);
            target=base+max(int(audio.size())+12000,split+next*16000+320);
        }else if(mode>=3){
            // A completed second, with 20ms lookahead, makes reusable convolution blocks.
            int seconds=int((audio.size()-split)/16000);
            int next=seconds+(seconds<1?2:seconds<4?1:2);
            target=max(int(audio.size())+14400,next*16000+320);
        }else target=int(audio.size())+20160;
    }
    engine.reset();
}
}
