#include "llama.h"
#include <jni.h>
#include <algorithm>
#include <chrono>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::mutex gate;
llama_model* cached=nullptr;
std::string cachedPath;
bool initialized=false;
using Clock=std::chrono::steady_clock;
bool expired(void* deadline) {return Clock::now() >= *static_cast<Clock::time_point*>(deadline);}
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
std::string generate(const std::string& path,std::string system,std::string question,int threads,int maxTokens) {
    std::lock_guard<std::mutex> lock(gate);
    auto* m=model(path);
    if(!m) return {};
    auto* vocab=llama_model_get_vocab(m);
    const char* tmpl=llama_model_chat_template(m,nullptr);
    if(!tmpl) return {};
    llama_chat_message msgs[]={{"system",system.c_str()},{"user",question.c_str()}};
    std::vector<char> prompt((system.size()+question.size())*2+512);
    int size=llama_chat_apply_template(tmpl,msgs,2,true,prompt.data(),static_cast<int>(prompt.size()));
    if(size<0) return {};
    if(size>=static_cast<int>(prompt.size())){
        prompt.resize(size+1);
        size=llama_chat_apply_template(tmpl,msgs,2,true,prompt.data(),static_cast<int>(prompt.size()));
        if(size<0||size>=static_cast<int>(prompt.size())) return {};
    }
    int count=-llama_tokenize(vocab,prompt.data(),size,nullptr,0,true,true);
    maxTokens=std::clamp(maxTokens,1,192);
    if(count<=0||count+maxTokens>2048) return {};
    std::vector<llama_token> tokens(count);
    if(llama_tokenize(vocab,prompt.data(),size,tokens.data(),count,true,true)!=count) return {};
    auto deadline=Clock::now()+std::chrono::seconds(90);
    auto cp=llama_context_default_params();
    cp.n_ctx=2048;cp.n_batch=256;cp.n_ubatch=256;
    cp.n_threads=std::clamp(threads,1,4);cp.n_threads_batch=cp.n_threads;
    cp.offload_kqv=false;cp.abort_callback=expired;cp.abort_callback_data=&deadline;
    std::unique_ptr<llama_context,decltype(&llama_free)> ctx(llama_init_from_model(m,cp),llama_free);
    if(!ctx) return {};
    for(int offset=0;offset<count;offset+=256) {
        auto batch=llama_batch_get_one(tokens.data()+offset,std::min(256,count-offset));
        if(llama_decode(ctx.get(),batch)!=0) return {};
    }
    auto sp=llama_sampler_chain_default_params();
    std::unique_ptr<llama_sampler,decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sp),llama_sampler_free);
    if(!sampler) return {};
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_penalties(64,1.08f,0.f,0.f));
    llama_sampler_chain_add(sampler.get(),llama_sampler_init_greedy());
    std::string output;
    for(int i=0;i<maxTokens&&!expired(&deadline);++i){
        auto token=llama_sampler_sample(sampler.get(),ctx.get(),-1);
        if(llama_vocab_is_eog(vocab,token)) break;
        std::vector<char> piece(128);
        int n=llama_token_to_piece(vocab,token,piece.data(),static_cast<int>(piece.size()),0,false);
        if(n<0){piece.resize(-n);n=llama_token_to_piece(vocab,token,piece.data(),static_cast<int>(piece.size()),0,false);}
        if(n<0) break;
        output.append(piece.data(),n);
        if(i+1<maxTokens&&llama_decode(ctx.get(),llama_batch_get_one(&token,1))!=0) break;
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
Java_ru_teacher_helper_LocalAi_generateNative(JNIEnv* env,jobject,jbyteArray path,jbyteArray system,jbyteArray question,jint threads,jint maxTokens) {
    try {
        auto p=bytes(env,path),s=bytes(env,system),q=bytes(env,question);
        if(env->ExceptionCheck()||p.empty()||q.empty()||q.size()>24000||s.size()>4000)return nullptr;
        auto out=generate(p,std::move(s),std::move(q),threads,maxTokens);
        if(out.empty())return nullptr;
        auto result=env->NewByteArray(static_cast<jsize>(out.size()));
        if(result)env->SetByteArrayRegion(result,0,static_cast<jsize>(out.size()),reinterpret_cast<const jbyte*>(out.data()));
        return result;
    } catch(...) {return nullptr;}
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
    auto answer=generate(argv[1],"Ты помощник учителя. Ответь коротко на русском языке.","Как пишется: карова или корова?",4,32);
    std::cout<<"OUTPUT: "<<answer<<"\n";
    return answer.empty()?1:0;
}
#endif
