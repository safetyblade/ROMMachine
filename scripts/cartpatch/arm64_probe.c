// Narrow JNI test double for Android/Bionic exported method. Paths refer to synthetic fixtures only.
#include <jni.h>
extern int dprintf(int, const char *, ...);
extern void _exit(int);
extern void *dlopen(const char *,int), *dlsym(void *,const char*);
extern const char *dlerror(void);
static jclass cls(JNIEnv *env, jobject obj){return (jclass)1;}
static jmethodID method(JNIEnv *env, jclass c, const char *name, const char *type){return (jmethodID)2;}
static int proceed=1, calls=0;
static jboolean tick(JNIEnv *env,jobject self,jmethodID mid,...){calls++;return proceed;}
static jboolean error(JNIEnv *env){return 0;}
static const char *path(JNIEnv *env,jstring name,jboolean *copy){return (const char*)name;}
static void release(JNIEnv *env,jstring name,const char *data){}
static struct JNINativeInterface_ table={.GetObjectClass=cls,.GetMethodID=method,.CallBooleanMethod=tick,.ExceptionCheck=error,.GetStringUTFChars=path,.ReleaseStringUTFChars=release};
#ifndef TARGET_BYTES
#define TARGET_BYTES 3
#endif
void _start(void){
  JNIEnv env=&table;
  void *lib=dlopen("./libcartpatch.so",2);
  if(!lib){dprintf(2,"%s\n",dlerror());_exit(2);}
  jboolean (*apply)(JNIEnv*,jobject,jstring,jstring,jstring,jlong)=dlsym(lib,"Java_com_swordfish_lemuroid_app_mobile_feature_cartvault_Xdelta_apply");
  if(!apply) _exit(3);
  int a=apply(&env,0,(jstring)"base",(jstring)"delta",(jstring)"ok",TARGET_BYTES);
  int b=apply(&env,0,(jstring)"base",(jstring)"delta",(jstring)"limit",TARGET_BYTES-1);
  proceed=0;
  int c=apply(&env,0,(jstring)"base",(jstring)"delta",(jstring)"stopped",TARGET_BYTES);
  proceed=1;
  int d=apply(&env,0,(jstring)"base",(jstring)"bad",(jstring)"truncated",TARGET_BYTES);
  dprintf(1,"valid=%d limit=%d cancelled=%d truncated=%d callbacks=%d\n",a,b,c,d,calls);
  _exit(!a || b || c || d || !calls);
}
