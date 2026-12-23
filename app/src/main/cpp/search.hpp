#pragma once
#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <string>
#include <string_view>
#include <unordered_set>
#include <utility>
#include <vector>

namespace teacher {
constexpr int MAX_WORD=40, MAX_QUERY=30;
using Word=std::u16string;
using Hits=std::vector<std::pair<Word,int>>;
struct Dictionary {
    const uint8_t* data;
    int size;
    int lineStart(int p) const {
        while(p>0 && data[p-1]!=10) --p;
        return p;
    }
    int next(int p) const {
        const auto* nl=static_cast<const uint8_t*>(std::memchr(data+p,10,size-p));
        return nl ? static_cast<int>(nl-data)+1 : size;
    }
    int cmp(int start, std::string_view key) const {
        for(int i=0;;++i) {
            unsigned b=(start+i<size)?data[start+i]:0;
            if(b==9||b==10) b=0;
            unsigned k=i<static_cast<int>(key.size())?static_cast<uint8_t>(key[i]):0;
            if(b!=k) return static_cast<int>(b)-static_cast<int>(k);
            if(!b) return 0;
        }
    }
    int lower(std::string_view key) const {
        int lo=0, hi=size;
        while(lo<hi) {
            int s=lineStart(lo+(hi-lo)/2);
            if(cmp(s,key)<0) lo=next(s); else hi=s;
        }
        return lo;
    }
    static std::string utf8(std::u16string_view word) {
        std::string out;
        out.reserve(word.size()*3);
        for(unsigned c:word) {
            if(c<0x80) out.push_back(static_cast<char>(c));
            else if(c<0x800) {
                out.push_back(static_cast<char>(0xc0|(c>>6)));
                out.push_back(static_cast<char>(0x80|(c&63)));
            } else {
                out.push_back(static_cast<char>(0xe0|(c>>12)));
                out.push_back(static_cast<char>(0x80|((c>>6)&63)));
                out.push_back(static_cast<char>(0x80|(c&63)));
            }
        }
        return out;
    }
    int prefixEnd(std::u16string_view prefix) const {
        std::string k=utf8(prefix); k.push_back(static_cast<char>(255)); return lower(k);
    }
    int read(int p, std::array<char16_t,MAX_WORD>& out) const {
        int n=0;
        while(p<size) {
            unsigned b=data[p];
            if(b==9||b==10) break;
            if(n==MAX_WORD) return -1;
            if(b<0x80) { out[n++]=static_cast<char16_t>(b); ++p; }
            else if(b<0xe0 && p+1<size) {
                out[n++]=static_cast<char16_t>(((b&31)<<6)|(data[p+1]&63)); p+=2;
            } else if(b<0xf0 && p+2<size) {
                out[n++]=static_cast<char16_t>(((b&15)<<12)|((data[p+1]&63)<<6)|(data[p+2]&63)); p+=3;
            } else { out[n++]=u'?'; p=std::min(p+4,size); }
        }
        return n;
    }
};
constexpr std::u16string_view CONFUSED=u"аоеиеяиыэееёоёзсдтбпвфгкжшъьчщшщий";
inline int sub(char16_t a,char16_t b) {
    if(a==b) return 0;
    for(size_t i=0;i<CONFUSED.size();i+=2)
        if((a==CONFUSED[i]&&b==CONFUSED[i+1])||(b==CONFUSED[i]&&a==CONFUSED[i+1])) return 1;
    return 2;
}
inline int cost(char16_t a,char16_t prev,bool hasPrev) {
    return ((hasPrev&&a==prev)||a==u'ь'||a==u'ъ')?1:2;
}
/* Same weighted Damerau recurrence, prefix reuse, scan order and candidate cap as Kotlin.
   All state is per invocation; mapped asset bytes are immutable and never copied. */
inline Hits fuzzy(Dictionary d,std::u16string_view q,int maxCost,int from,int to,
                  std::unordered_set<Word> existing,int cap) {
    Hits out;
    int n=static_cast<int>(q.size());
    if(n<1||n>MAX_QUERY||from<0||to>d.size||from>to||cap<=0) return out;
    std::array<int,MAX_QUERY+1> del{};
    std::array<std::array<int,MAX_QUERY+1>,MAX_WORD+1> rows{};
    std::array<int,MAX_WORD+1> minimum{};
    for(int j=1;j<=n;++j) {
        del[j]=cost(q[j-1],j>=2?q[j-2]:0,j>=2);
        rows[0][j]=rows[0][j-1]+del[j];
    }
    // Query substitution costs for Cyrillic: precompute once instead of a hash lookup for every cell.
    std::array<std::array<uint8_t,MAX_QUERY>,33> subs{};
    for(int c=0;c<33;++c){
        char16_t a=c==32?u'ё':static_cast<char16_t>(u'а'+c);
        for(int j=0;j<n;++j) subs[c][j]=static_cast<uint8_t>(sub(a,q[j]));
    }
    std::array<char16_t,MAX_WORD> cur{},prev{};
    int prevLen=0,pos=from;
    while(pos<to && static_cast<int>(existing.size())<cap) {
        int m=d.read(pos,cur);
        if(m<0) { pos=d.next(pos); prevLen=0; continue; }
        int cp=0;
        while(cp<m&&cp<prevLen&&cur[cp]==prev[cp]) ++cp;
        int pruneAt=-1;
        for(int i=cp+1;i<=m;++i) {
            auto& r=rows[i]; const auto& p=rows[i-1];
            int ins=cost(cur[i-1],i>=2?cur[i-2]:0,i>=2);
            r[0]=p[0]+ins;
            int mn=r[0];
            int ci=cur[i-1]==u'ё'?32:(cur[i-1]>=u'а'&&cur[i-1]<=u'я'?static_cast<int>(cur[i-1])-u'а':-1);
            const uint8_t* table=(ci>=0&&ci<33)?subs[ci].data():nullptr;
            for(int j=1;j<=n;++j) {
                int v=std::min({p[j-1]+(table?table[j-1]:sub(cur[i-1],q[j-1])),p[j]+ins,r[j-1]+del[j]});
                if(i>=2&&j>=2&&cur[i-1]==q[j-2]&&cur[i-2]==q[j-1])
                    v=std::min(v,rows[i-2][j-2]+2);
                r[j]=v; mn=std::min(mn,v);
            }
            minimum[i]=mn;
            if((i>=2?std::min(mn,minimum[i-1]):mn)>maxCost || i-n>maxCost) {
                pruneAt=i; break;
            }
        }
        if(pruneAt>0) {
            std::copy_n(cur.begin(),pruneAt,prev.begin()); prevLen=pruneAt;
            int jump=d.prefixEnd(std::u16string_view(cur.data(),pruneAt));
            pos=jump>pos?jump:d.next(pos); // defensive guard for malformed dictionaries
            continue;
        }
        if(rows[m][n]<=maxCost) {
            Word w(cur.data(),m); existing.insert(w); out.emplace_back(std::move(w),rows[m][n]);
        }
        std::copy_n(cur.begin(),m,prev.begin()); prevLen=m;
        pos=d.next(pos);
    }
    return out;
}
inline std::vector<Word> pattern(Dictionary d,std::u16string_view p,int from,int to) {
    std::vector<Word> out;
    if(p.empty()||p.size()>=MAX_WORD||from<0||to>d.size||from>to) return out;
    std::array<char16_t,MAX_WORD> buf{};
    for(int pos=from;pos<to&&out.size()<3000;pos=d.next(pos)) {
        int m=d.read(pos,buf);
        if(m!=static_cast<int>(p.size())) continue;
        bool ok=true;
        for(int i=0;i<m;++i) {
            char16_t c=buf[i];
            if(p[i]==u'?'? !((c>=u'а'&&c<=u'я')||c==u'ё') :c!=p[i]) { ok=false;break; }
        }
        if(ok) out.emplace_back(buf.data(),m);
    }
    return out;
}
/* Same integer mean and floating-point threshold, sliding window of column sums:
   O(width) auxiliary memory rather than O(width*height). */
inline std::vector<uint8_t> binarize(const uint8_t* src,int w,int h) {
    int r=std::max(16,std::min(w,h)/40);
    std::vector<int> cols(w);
    std::vector<uint8_t> out(static_cast<size_t>(w)*h);
    for(int y=0;y<std::min(h,r+1);++y)
        for(int x=0;x<w;++x) cols[x]+=src[static_cast<size_t>(y)*w+x];
    for(int y=0;y<h;++y) {
        if(y>0) {
            int top=y-r-1,bottom=y+r;
            for(int x=0;x<w;++x) {
                if(top>=0) cols[x]-=src[static_cast<size_t>(top)*w+x];
                if(bottom<h) cols[x]+=src[static_cast<size_t>(bottom)*w+x];
            }
        }
        int rows=std::min(h,y+r+1)-std::max(0,y-r);
        int sum=0;
        for(int x=0;x<std::min(w,r+1);++x) sum+=cols[x];
        for(int x=0;x<w;++x) {
            if(x>0) {
                if(x-r-1>=0) sum-=cols[x-r-1];
                if(x+r<w) sum+=cols[x+r];
            }
            int cnt=(std::min(w,x+r+1)-std::max(0,x-r))*rows;
            int mean=sum/cnt;
            size_t i=static_cast<size_t>(y)*w+x;
            out[i]=src[i]<mean*0.85f?0:255;
        }
    }
    return out;
}
} // namespace teacher
