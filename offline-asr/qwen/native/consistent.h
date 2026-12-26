// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <string>
namespace live {
// A provisional clause chooses the first visible Han/Latin spacing style.
// Do not touch English word breaks, numbers, punctuation or final model text.
inline std::string consistent(const std::string& raw, const std::string& last) {
    auto latin=[](unsigned char c){return (c>='a'&&c<='z')||(c>='A'&&c<='Z');};
    auto han=[](const std::string& s,size_t p){
        if(p>=s.size()||s.size()-p<3)return false;
        unsigned a=(unsigned char)s[p],b=(unsigned char)s[p+1],c=(unsigned char)s[p+2];
        if((a&0xf0)!=0xe0||(b&0xc0)!=0x80||(c&0xc0)!=0x80)return false;
        unsigned u=((a&15)<<12)|((b&63)<<6)|(c&63);
        return u>=0x3400&&u<=0x9fff;
    };
    std::string out;
    int style=-1;
    bool shared=true;
    for(size_t i=0;i<raw.size();i++){
        if(i&&((latin(raw[i-1])&&han(raw,i))||(latin(raw[i])&&i>=3&&han(raw,i-3))||
          (raw[i]==' '&&i+1<raw.size()&&((latin(raw[i-1])&&han(raw,i+1))||(latin(raw[i+1])&&i>=3&&han(raw,i-3)))))){
            bool gap=raw[i]==' ';
            if(gap)i++;
            size_t p=out.size();
            if(style<0){
                style=gap;
                if(shared&&p<last.size()){
                    bool oldSpace=last[p]==' ';
                    size_t from=p+oldSpace;
                    size_t len=latin(raw[i])?1:3;
                    if(from<last.size()&&last.compare(from,len,raw,i,len)==0)style=oldSpace;
                }
            }
            if(style)out.push_back(' ');
        }
        if(raw[i]=='\n'||raw[i]=='!'||raw[i]=='?'||raw[i]=='.'||raw.compare(i,3,"。")==0||raw.compare(i,3,"？")==0||raw.compare(i,3,"！")==0)style=-1;
        if(shared&&(out.size()>=last.size()||last[out.size()]!=raw[i]))shared=false;
        out.push_back(raw[i]);
    }
    return out;
}
}
