#include "llama.h"
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <functional>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::mutex gate;
llama_model* cached=nullptr;
std::string cachedPath;
bool initialized=false;
std::atomic<int64_t> cancelledThrough{-1};
using Clock=std::chrono::steady_clock;
struct Deadline { Clock::time_point time; int64_t id; };
bool expired(void* data) {
    auto& d=*static_cast<Deadline*>(data);
    return Clock::now() >= d.time || d.id<=cancelledThrough.load(std::memory_order_relaxed);
}
llama_model* model(const std::string& path) {
    if(!initialized){llama_backend_init();initialized=true;}
    if(cached && cachedPath!=path) {llama_model_free(cached);cached=nullptr;}
    if(!cached){
        auto p=llama_model_default_params();
        p.n_gpu_layers=0; p.use_mmap=true; p.use_mlock=false;
        cached=llama_model_load_from_file(path.c_str(),p);
        if(cached) cachedPath=path;
    }
    return cached;
}
using Message=std::pair<std::string,std::string>;
std::string generate(const std::string& path,std::vector<Message> messages,int threads,int maxTokens,int64_t id,const std::function<void(int)>& progress={}) {
    std::lock_guard<std::mutex> lock(gate);
    Deadline deadline{Clock::now()+std::chrono::seconds(240), id};
    if(expired(&deadline)) return {};
    auto* m=model(path);
    if(!m || expired(&deadline)) return {};
    auto* vocab=llama_model_get_vocab(m);
    const char* tmpl=llama_model_chat_template(m,nullptr);
    if(!tmpl) return {};
    maxTokens=std::clamp(maxTokens,1,896);
    constexpr int maxContext=4096;
    std::vector<char> prompt;
    int count=0;
    int size=0;
    // Keep the system message and latest user message. If tokenization is over budget,
    // drop old complete pairs until it fits rather than truncating role markers.
    while(messages.size() >= 2){
        std::vector<llama_chat_message> msgs;
        size_t chars=0;
        for(auto& msg:messages){
            msgs.push_back({msg.first.c_str(),msg.second.c_str()});
            chars+=msg.second.size();
        }
        prompt.resize(chars*2+1024);
        size=llama_chat_apply_template(tmpl,msgs.data(),msgs.size(),true,prompt.data(),static_cast<int>(prompt.size()));
        if(size<0) return {};
        if(size>=static_cast<int>(prompt.size())){
            prompt.resize(size+1);
            size=llama_chat_apply_template(tmpl,msgs.data(),msgs.size(),true,prompt.data(),static_cast<int>(prompt.size()));
            if(size<0||size>=static_cast<int>(prompt.size())) return {};
        }
        count=-llama_tokenize(vocab,prompt.data(),size,nullptr,0,true,true);
        if(count>0 && count+maxTokens<=maxContext)break;
        if(messages.size()<4)return {};
        messages.erase(messages.begin()+1,messages.begin()+3);
    }
    if(count<=0||count+maxTokens>maxContext) return {};
    std::vector<llama_token> tokens(count);
    if(llama_tokenize(vocab,prompt.data(),size,tokens.data(),count,true,true)!=count) return {};
    const int needed=count+maxTokens;
    const int contextSize=needed<=1024?1024:needed<=2048?2048:4096;
    const int batchSize=contextSize<=1024?64:128;
    auto cp=llama_context_default_params();
    cp.n_ctx=contextSize;cp.n_batch=batchSize;cp.n_ubatch=batchSize;
    cp.n_threads=std::clamp(threads,1,4);cp.n_threads_batch=cp.n_threads;
    cp.offload_kqv=false;cp.abort_callback=expired;cp.abort_callback_data=&deadline;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(m,cp),llama_free);
    if(!ctx) return {};
    for(int offset=0;offset<count;offset+=batchSize) {
        if(expired(&deadline)) return {};
        auto batch=llama_batch_get_one(tokens.data()+offset,std::min(batchSize,count-offset));
        if(llama_decode(ctx.get(),batch)!=0) return {};
        if(progress)progress(-std::min(offset+batchSize,count));
    }
    auto sp=llama_sampler_chain_default_params();
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    if(!sampler) return {};
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_penalties(64,1.08f,0.f,0.f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_greedy());
    std::string output;
    bool complete=false;
    for(int i=0;i<maxTokens&&!expired(&deadline);++i){
        auto token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
        if(llama_vocab_is_eog(vocab,token)) {complete=true;break;}
        std::vector<char> piece(128);
        int n=llama_token_to_piece(vocab,token,piece.data(),static_cast<int>(piece.size()),0,false);
        if(n<0){piece.resize(-n);n=llama_token_to_piece(vocab,token,piece.data(),static_cast<int>(piece.size()),0,false);}
        if(n<0) break;
        output.append(piece.data(),n);
        if(progress&&(i==0||(i+1)%8==0))progress(i+1);
        if(i+1<maxTokens&&llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0) break;
    }
    if(id<=cancelledThrough.load(std::memory_order_relaxed)) return {};
    if(!complete && !output.empty()) {
        // Avoid silently passing a truncated answer as a complete one; user can ask to continue.
        output += "\n\n[Ответ прерван по лимиту. Можно попросить продолжить.]";
    }
    return output;
}
std::string bytes(JNIEnv* env,jbyteArray arr) {
    if(!arr)return {};
    const int n=env->GetArrayLength(arr);
    std::string result(n,'\0');
    if(n)env->GetByteArrayRegion(arr,0,n,reinterpret_cast<jbyte*>(result.data()));
    return result;
}
}
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ru_teacher_helper_LocalAi_generateNative(JNIEnv* env,jobject,jbyteArray path,jobjectArray roles,jobjectArray data,jint threads,jint maxTokens,jlong id,jobject listener) {
    try {
        auto p=bytes(env,path);
        if(!roles||!data||p.empty()||env->ExceptionCheck())return nullptr;
        auto n=env->GetArrayLength(roles);
        if(n<2||n>14||n!=env->GetArrayLength(data))return nullptr;
        std::vector<Message> messages;
        size_t total=0;
        for(int i=0;i<n;++i){
            auto ra=static_cast<jbyteArray>(env->GetObjectArrayElement(roles,i));
            auto da=static_cast<jbyteArray>(env->GetObjectArrayElement(data,i));
            if(env->ExceptionCheck()||!ra||!da)return nullptr;
            auto role=bytes(env,ra),text=bytes(env,da);
            env->DeleteLocalRef(ra);env->DeleteLocalRef(da);
            if(env->ExceptionCheck()||text.empty())return nullptr;
            if(role!=(i==0?"system":i%2?"user":"assistant"))return nullptr;
            total+=text.size();
            if(total>48000)return nullptr;
            messages.emplace_back(std::move(role),std::move(text));
        }
        if(messages.back().first!="user")return nullptr;
        jmethodID report=nullptr;
        if(listener){
            auto cls=env->GetObjectClass(listener);
            report=env->GetMethodID(cls,"onTokens","(I)V");
            env->DeleteLocalRef(cls);
            if(env->ExceptionCheck())return nullptr;
        }
        auto out=generate(p,std::move(messages),threads,maxTokens,id,[&](int count){
            if(report&&!env->ExceptionCheck())env->CallVoidMethod(listener,report,count);
            if(env->ExceptionCheck())env->ExceptionClear();
        });
        if(out.empty())return nullptr;
        auto result=env->NewByteArray(static_cast<jsize>(out.size()));
        if(result)env->SetByteArrayRegion(result,0,static_cast<jsize>(out.size()),reinterpret_cast<const jbyte*>(out.data()));
        return result;
    } catch(...) {return nullptr;}
}
extern "C" JNIEXPORT void JNICALL
Java_ru_teacher_helper_LocalAi_cancelNative(JNIEnv*,jobject,jlong id) {
    // Requests are issued in increasing order and only one chat can be active.
    // Invalidate queued stale requests too; an older cancel cannot affect a newer one.
    auto previous=cancelledThrough.load(std::memory_order_relaxed);
    while(previous<id&&!cancelledThrough.compare_exchange_weak(previous,id,std::memory_order_relaxed)) {}

}
extern "C" JNIEXPORT void JNICALL
Java_ru_teacher_helper_LocalAi_releaseNative(JNIEnv*,jobject) {
    std::unique_lock<std::mutex> lock(gate,std::try_to_lock);
    if(lock.owns_lock()&&cached){llama_model_free(cached);cached=nullptr;cachedPath.clear();}
}
#ifdef TEACHER_HOST_SMOKE
#include <iostream>
int main(int argc,char**argv){
    if(argc!=2)return 2;
    auto answer=generate(argv[1],{{"system","Ты помощник учителя. Ответь коротко на русском языке."},{"user","Как пишется: карова или корова?"}},4,32,1);
    std::cout<<"OUTPUT: "<<answer<<"\n";
    auto context=generate(argv[1],{{"system","Отвечай одним русским словом."},{"user","Меня зовут Анна."},{"assistant","Приятно познакомиться, Анна."},{"user","Как меня зовут?"}},4,32,2);
    std::cout<<"CONTEXT: "<<context<<"\n";
    cancelledThrough.store(3);
    auto stopped=generate(argv[1],{{"system","Ответь кратко."},{"user","Привет"}},4,32,3);
    return answer.find("орова")==std::string::npos||context.find("Анна")==std::string::npos||!stopped.empty()?1:0;
}
#endif
