#include "search.hpp"
#include <jni.h>
#include <limits>
#include <new>

namespace {
using namespace teacher;
Word str(JNIEnv* env,jstring s) {
    if(!s) return {};
    const jchar* p=env->GetStringChars(s,nullptr);
    if(!p) return {};
    Word result;
    try {
        result.assign(reinterpret_cast<const char16_t*>(p),env->GetStringLength(s));
    } catch(...) { env->ReleaseStringChars(s,p); throw; }
    env->ReleaseStringChars(s,p);
    return result;
}
jstring jstr(JNIEnv* env,const Word& s) {
    return env->NewString(reinterpret_cast<const jchar*>(s.data()),static_cast<jsize>(s.size()));
}
Dictionary dict(JNIEnv* env,jobject buf) {
    if(!buf) return {nullptr,0};
    auto* data=static_cast<const uint8_t*>(env->GetDirectBufferAddress(buf));
    jlong size=env->GetDirectBufferCapacity(buf);
    if(!data||size<0||size>std::numeric_limits<int>::max()) return {nullptr,0};
    return {data,static_cast<int>(size)};
}
void failure(JNIEnv* env) {
    if(!env->ExceptionCheck()) {
        auto type=env->FindClass("java/lang/IllegalStateException");
        if(type) env->ThrowNew(type,"Native search failed");
    }
}
jobjectArray strings(JNIEnv* env,const std::vector<Word>& values) {
    auto cls=env->FindClass("java/lang/String");
    if(!cls) return nullptr;
    auto arr=env->NewObjectArray(static_cast<jsize>(values.size()),cls,nullptr);
    if(!arr) return nullptr;
    for(size_t i=0;i<values.size();++i) {
        auto s=jstr(env,values[i]); if(!s) return nullptr;
        env->SetObjectArrayElement(arr,static_cast<jsize>(i),s);
        env->DeleteLocalRef(s);
        if(env->ExceptionCheck()) return nullptr;
    }
    return arr;
}
}
extern "C" JNIEXPORT jobjectArray JNICALL
Java_ru_teacher_helper_NativeCore_fuzzyNative(JNIEnv* env,jobject,jobject buffer,jstring query,jint maxCost,jint from,jint to,jobjectArray prior,jint cap) {
    try {
        auto d=dict(env,buffer);
        if(!d.data || !prior || !query) return nullptr;
        Word q=str(env,query);
        if(env->ExceptionCheck()) return nullptr;
        std::unordered_set<Word> existing;
        for(jsize i=0;i<env->GetArrayLength(prior);++i) {
            auto p=static_cast<jstring>(env->GetObjectArrayElement(prior,i));
            if(env->ExceptionCheck()) return nullptr;
            existing.insert(str(env,p));
            env->DeleteLocalRef(p);
            if(env->ExceptionCheck()) return nullptr;
        }
        auto hits=fuzzy(d,q,maxCost,from,to,std::move(existing),cap);
        std::vector<Word> packed; packed.reserve(hits.size());
        for(auto& hit:hits) {
            hit.first.insert(hit.first.begin(),static_cast<char16_t>(hit.second+1));
            packed.push_back(std::move(hit.first));
        }
        return strings(env,packed);
    } catch(...) { failure(env); return nullptr; }
}
extern "C" JNIEXPORT jobjectArray JNICALL
Java_ru_teacher_helper_NativeCore_patternNative(JNIEnv* env,jobject,jobject buffer,jstring query,jint from,jint to) {
    try {
        auto d=dict(env,buffer);
        if(!d.data||!query) return nullptr;
        auto p=str(env,query);
        if(env->ExceptionCheck()) return nullptr;
        return strings(env,pattern(d,p,from,to));
    } catch(...) { failure(env);return nullptr; }
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ru_teacher_helper_NativeCore_binarizeNative(JNIEnv* env,jobject,jbyteArray source,jint w,jint h) {
    if(!source||w<=0||h<=0||static_cast<int64_t>(w)*h!=env->GetArrayLength(source)
        ||static_cast<int64_t>(w)*h>8000000) return nullptr;
    jbyte* p=env->GetByteArrayElements(source,nullptr);
    if(!p) return nullptr;
    std::vector<uint8_t> out;
    try { out=binarize(reinterpret_cast<const uint8_t*>(p),w,h); }
    catch(...) { env->ReleaseByteArrayElements(source,p,JNI_ABORT);failure(env);return nullptr; }
    env->ReleaseByteArrayElements(source,p,JNI_ABORT);
    auto result=env->NewByteArray(static_cast<jsize>(out.size()));
    if(result) env->SetByteArrayRegion(result,0,static_cast<jsize>(out.size()),reinterpret_cast<const jbyte*>(out.data()));
    return result;
}
