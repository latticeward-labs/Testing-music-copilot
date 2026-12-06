/* SPDX-License-Identifier: GPL-3.0-or-later */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"
#define API(name) Java_com_latticeward_tinyasrprobe_MainActivity_##name
static jbyteArray result(JNIEnv *e,const char *s) {
    if(!s) return NULL;
    jsize n=(jsize)strlen(s);
    jbyteArray out=(*e)->NewByteArray(e,n);
    if(out) (*e)->SetByteArrayRegion(e,out,0,n,(const jbyte*)s);
    return out;
}
JNIEXPORT jlong JNICALL API(load)(JNIEnv *e,jclass c,jbyteArray a,jbyteArray v) {
    (void)c;
    jbyte *ap=(*e)->GetByteArrayElements(e,a,NULL), *vp=(*e)->GetByteArrayElements(e,v,NULL);
    char err[512]={0}; tinyasr_models *m=NULL;
    if(ap&&vp) m=tinyasr_load((uint8_t*)ap,(*e)->GetArrayLength(e,a),(uint8_t*)vp,(*e)->GetArrayLength(e,v),err,sizeof(err));
    if(ap) (*e)->ReleaseByteArrayElements(e,a,ap,JNI_ABORT);
    if(vp) (*e)->ReleaseByteArrayElements(e,v,vp,JNI_ABORT);
    if(!m && !(*e)->ExceptionCheck(e)) {
        jclass ex=(*e)->FindClass(e,"java/lang/IllegalStateException");
        if(ex) (*e)->ThrowNew(e,ex,err[0]?err:"TinyASR model load failed");
    }
    if(m) tinyasr_set_threads(m,2);
    return (jlong)(intptr_t)m;
}
JNIEXPORT jlong JNICALL API(start)(JNIEnv *e,jclass c,jlong m) {
    (void)e;(void)c;
    return (jlong)(intptr_t)tinyasr_session_new((tinyasr_models*)(intptr_t)m,"en","en",NULL,4,0);
}
JNIEXPORT jbyteArray JNICALL API(push)(JNIEnv *e,jclass c,jlong h,jshortArray a,jint n) {
    (void)c;
    if(n<=0 || n>(*e)->GetArrayLength(e,a)) return NULL;
    jshort *p=(*e)->GetShortArrayElements(e,a,NULL);
    if(!p) return NULL;
    float *f=malloc(sizeof(float)*(size_t)n);
    if(!f) { (*e)->ReleaseShortArrayElements(e,a,p,JNI_ABORT); return NULL; }
    for(int i=0;i<n;i++) f[i]=p[i]/32768.0f;
    (*e)->ReleaseShortArrayElements(e,a,p,JNI_ABORT);
    const char *s=tinyasr_session_push((tinyasr_session*)(intptr_t)h,f,(size_t)n);
    free(f); return result(e,s);
}
JNIEXPORT jbyteArray JNICALL API(finish)(JNIEnv *e,jclass c,jlong h) {
    (void)c; return result(e,tinyasr_session_finish((tinyasr_session*)(intptr_t)h));
}
JNIEXPORT void JNICALL API(freeSession)(JNIEnv *e,jclass c,jlong h) {
    (void)e;(void)c; tinyasr_session_free((tinyasr_session*)(intptr_t)h);
}
JNIEXPORT void JNICALL API(freeModel)(JNIEnv *e,jclass c,jlong h) {
    (void)e;(void)c; tinyasr_free((tinyasr_models*)(intptr_t)h);
}
