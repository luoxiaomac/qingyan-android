// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <algorithm>
#include <string>
#include <vector>
namespace live {
// Display only. The model and the verified final never see this editing.
inline std::string preview(const std::string& utf,const std::string& last){
    using namespace std;
    vector<size_t> pos;
    for(size_t i=0;i<utf.size();i++){
        if((utf[i]&0xc0)!=0x80)pos.push_back(i);
    }
    pos.push_back(utf.size());
    auto piece=[&](size_t k){return utf.substr(pos[k],pos[k+1]-pos[k]);};
    auto trailing=[&](size_t k){auto s=piece(k);return s==" "||s=="，"||s=="。"||s=="！"||s=="？"||s=="、"||s=="."||s==","||s=="?"||s=="!"||s=="…"||s=="："||s=="\xef\xbf\xbd";};
    auto word=[&](size_t k){unsigned c=(unsigned char)utf[pos[k]];return (c>='a'&&c<='z')||(c>='A'&&c<='Z')||c=='-'||c=='_';};
    size_t n=pos.size()-1;
    while(n&&trailing(n-1))--n;
    if(!n)return last;
    size_t keep=n;
    if(n>=3){
        if(word(n-1)){
            size_t start=n;
            while(start&&word(start-1))--start;
            if(start&&n-start<=3)keep=start;
        }else{
            --keep;
            if(keep&&word(keep-1)){
                size_t start=keep;
                while(start&&word(start-1))--start;
                if(start&&keep-start<=3)keep=start;
            }
        }
    }
    while(keep&&trailing(keep-1))--keep;
    string next=utf.substr(0,pos[keep]);
    if(next.empty()||(!last.empty()&&last.find(next)==0))return last;
    return next;
}
}
