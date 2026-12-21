// SPDX-License-Identifier: LicenseRef-MITNC-1.0
#pragma once
#include <stddef.h>
#include <stdint.h>

namespace ink {
// Strict standard UTF-8, not JNI modified UTF-8. Input need not be terminated.
// Return UTF-16 code units, or -1 for invalid, truncated or oversized text.
inline int utf16(const char* text,size_t bytes,uint16_t* out,size_t capacity) {
    auto p=reinterpret_cast<const unsigned char*>(text);
    size_t used=0;
    while(bytes) {
        uint32_t cp=*p++;
        --bytes;
        if(cp>=0x80) {
            if(cp<0xc2 || cp>0xf4) return -1;
            unsigned more=cp<0xe0 ? 1 : cp<0xf0 ? 2 : 3;
            if(bytes<more) return -1;
            cp&=0x7f>>(more+1);
            bytes-=more;
            for(unsigned j=0;j<more;++j) {
                if((*p&0xc0)!=0x80) return -1;
                cp=(cp<<6)|(*p++&63);
            }
            if((more==2 && cp<0x800) || (more==3 && cp<0x10000) ||
               (cp>=0xd800 && cp<=0xdfff) || cp>0x10ffff) return -1;
        }
        if(used==capacity) return -1;
        if(cp<0x10000) out[used++]=uint16_t(cp);
        else {
            if(capacity-used<2) return -1;
            cp-=0x10000;
            out[used++]=uint16_t(0xd800+(cp>>10));
            out[used++]=uint16_t(0xdc00+(cp&1023));
        }
    }
    return int(used);
}
}
