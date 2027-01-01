// The headset side: OpenXR session, controllers, vibration, and the launcher's picture coming in as a texture.
// Everything runs on one thread of its own; the app talks to it through QuestNative (Kotlin).
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>
#include <GLES2/gl2ext.h>
#include <jni.h>
#ifdef __ANDROID__
#include <android/bitmap.h>
#include <android/log.h>
#else
#include "host_android.h"
#endif
#include <dlfcn.h>
#include <time.h>
#define XR_USE_PLATFORM_ANDROID 1
#define XR_USE_GRAPHICS_API_OPENGL_ES 1
#include "openxr/openxr.h"
#include "openxr/openxr_platform.h"
#include <atomic>
#include <functional>
#include <mutex>
#include <thread>
#include "control.h"
#include "quality.h"
#include "health.h"
#include "trial.h"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,"NuvioVR",__VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR,"NuvioVR",__VA_ARGS__)

#define XR_FNS(F) F(CreateInstance) F(DestroyInstance) F(GetInstanceProperties) F(PollEvent) F(GetSystem) F(GetSystemProperties) F(EnumerateViewConfigurationViews) F(CreateSession) F(DestroySession) F(BeginSession) F(EndSession) F(RequestExitSession) \
 F(CreateReferenceSpace) F(LocateSpace) F(DestroySpace) F(CreateSwapchain) F(DestroySwapchain) F(EnumerateSwapchainFormats) F(EnumerateSwapchainImages) F(AcquireSwapchainImage) F(WaitSwapchainImage) F(ReleaseSwapchainImage) \
 F(WaitFrame) F(BeginFrame) F(EndFrame) F(LocateViews) F(StringToPath) F(CreateActionSet) F(CreateAction) F(SuggestInteractionProfileBindings) F(AttachSessionActionSets) F(SyncActions) F(GetActionStateFloat) F(GetActionStateBoolean) F(GetActionStateVector2f) F(GetActionStatePose) F(CreateActionSpace) F(ApplyHapticFeedback) F(StopHapticFeedback) \
 F(GetOpenGLESGraphicsRequirementsKHR)
#define XR_OPT(F) F(PerfSettingsSetPerformanceLevelEXT) F(RequestDisplayRefreshRateFB) F(EnumerateDisplayRefreshRatesFB) F(CreateFoveationProfileFB) F(DestroyFoveationProfileFB) F(UpdateSwapchainFB) F(SetColorSpaceFB) F(SetPerformanceMetricsStateMETA) F(QueryPerformanceMetricsCounterMETA)
struct Fns{
#define D(n) PFN_xr##n n=nullptr;
  XR_FNS(D) XR_OPT(D)
#undef D
};

struct Eye{XrSwapchain sc=XR_NULL_HANDLE;std::vector<XrSwapchainImageOpenGLESKHR> img;GLuint fbo=0,depth=0;int w=0,h=0;std::vector<char> good;int held=0;uint32_t at=0;bool broken=false;}; // held: 1 an image was taken, 2 it is ready to draw in; broken: nobody knows whose the image is
struct Hand{XrPath path=0;XrSpace aim=XR_NULL_HANDLE,hold=XR_NULL_HANDLE;};

static double nowS(){timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec+t.tv_nsec*1e-9;}

struct Vr{
  JavaVM*vm=nullptr;jobject activity=nullptr;jclass cls=nullptr;JNIEnv*env=nullptr;
  jmethodID mSurface=nullptr,mFrame=nullptr,mPointer=nullptr,mButton=nullptr,mStick=nullptr,mState=nullptr;jfloatArray jmat=nullptr;
  std::thread th;std::atomic<bool> run{false};std::mutex mx;std::vector<std::function<void()>> q;
  std::atomic<float> bassL{0},bassR{0};std::atomic<int> wantTick{-1};std::atomic<bool> wantCenter{false},wantLie{false};
  void*lib=nullptr;PFN_xrGetInstanceProcAddr gpa=nullptr;Fns x;XrInstance inst=XR_NULL_HANDLE;XrSystemId sys=0;XrSession ses=XR_NULL_HANDLE;XrSpace local=XR_NULL_HANDLE,head=XR_NULL_HANDLE;
  XrSessionState state=XR_SESSION_STATE_UNKNOWN;bool running=false,focused=false;std::string device;
  EGLDisplay dpy=EGL_NO_DISPLAY;EGLContext ctx=EGL_NO_CONTEXT;EGLSurface pb=EGL_NO_SURFACE;EGLConfig cfg=nullptr;
  Eye eye[2];Hand hand[2];XrActionSet set=XR_NULL_HANDLE;XrAction aAim=0,aHold=0,aTrig=0,aGrip=0,aStick=0,aBtn=0,aBtn2=0,aClick=0,aMenu=0,aHap=0;
  Scene s;M4 base;bool centered=false;Controls ctl;float rs=1;int bad=0,cnt=0;double lastT=0,rumbleAt=0;int msaa=4;float lie=0;bool srgbCtl=false;V3 sit{0,0,0};float contrast=1,colour=1;GLint blitC=-1;
  GLuint oes=0,picFbo=0,blitP=0,blitV=0;GLint blitM=-1;bool hasPic=false;
  PFNGLFRAMEBUFFERTEXTURE2DMULTISAMPLEEXTPROC fbMs=nullptr;PFNGLRENDERBUFFERSTORAGEMULTISAMPLEEXTPROC rbMs=nullptr;
  bool fov=false,hadFocus=false,ticks=true;
  Quality steady;bool wantSteady=false,first=false;       // the original Quest only
  V3 lastHead;bool rough=false,told=false;float apart=.064f;Patience patience;bool ended=false,gone=false;double mendAt=0,blind=0;std::function<double()> clock=nowS;
                            // where the head was last seen, and how far the eyes are apart
  struct{int frames=0,late=0,failed=0;Lapse place,turn,guess;std::string problem;XrPath gpu=0,cpu=0,drop=0;}log;
  Trial trial;bool noPlace=false,noTurn=false;double reportAt=0;
  void post(std::function<void()> f){std::lock_guard<std::mutex> l(mx);q.push_back(std::move(f));}
  void drain(){std::vector<std::function<void()>> v;{std::lock_guard<std::mutex> l(mx);v.swap(q);}for(auto&f:v)f();}
  void say(int code,const char*t){jstring j=env->NewStringUTF(t);env->CallStaticVoidMethod(cls,mState,code,j);env->DeleteLocalRef(j);if(env->ExceptionCheck())env->ExceptionClear();}
  bool ck(XrResult r,const char*what){if(XR_SUCCEEDED(r))return true;LOGE("%s failed: %d",what,(int)r);return false;}
  bool openLoader(const char*name);bool createInstance();bool initGl();bool initSession();bool initSwap();bool initActions();void events();void frame();void input(XrTime t,V3 eye,float dt);void wire();void hands(const Pad p[2],V3 eye,float dt);void go(int i,float a,int ms);void rumble(double now);void center(const M4&h,bool lieDown);void release();void trouble(const char*what,int r);bool bindEye(Eye&e);bool openEye(Eye&e);bool closeEye(Eye&e);bool over(XrResult r);void mend();void settle(Frame f);void locate(XrTime t,XrPosef&hp,XrView v[2],bool&turn,bool&known,double dt);void adapt(bool late,bool drawn);void tally(Frame f,bool late);void tell();void report();void placeTablets();void posture(V3 p);void picture();void loop();void preview();void shutdown();std::string shots;void applyFoveation();
};
static Vr*V=nullptr;

bool Vr::openLoader(const char*name){
  lib=dlopen(name,RTLD_NOW|RTLD_LOCAL);if(!lib){LOGE("no %s: %s",name,dlerror());return false;}
  gpa=(PFN_xrGetInstanceProcAddr)dlsym(lib,"xrGetInstanceProcAddr");if(!gpa)return false;
  PFN_xrInitializeLoaderKHR init=nullptr;if(XR_SUCCEEDED(gpa(XR_NULL_HANDLE,"xrInitializeLoaderKHR",(PFN_xrVoidFunction*)&init))&&init){XrLoaderInitInfoAndroidKHR i{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};i.applicationVM=vm;i.applicationContext=activity;ck(init((XrLoaderInitInfoBaseHeaderKHR*)&i),"xrInitializeLoader");}
  if(createInstance()){LOGI("VR runtime opened with %s",name);return true;}
  gpa=nullptr;return false; // the library stays loaded: closing a loader that has started threads isn't safe
}
bool Vr::createInstance(){
  PFN_xrEnumerateInstanceExtensionProperties en=nullptr;gpa(XR_NULL_HANDLE,"xrEnumerateInstanceExtensionProperties",(PFN_xrVoidFunction*)&en);gpa(XR_NULL_HANDLE,"xrCreateInstance",(PFN_xrVoidFunction*)&x.CreateInstance);if(!en||!x.CreateInstance)return false;
  uint32_t n=0;if(!ck(en(nullptr,0,&n,nullptr),"extensions"))return false;std::vector<XrExtensionProperties> ep(n,{XR_TYPE_EXTENSION_PROPERTIES});en(nullptr,n,&n,ep.data());
  auto has=[&](const char*e){for(auto&p:ep)if(!strcmp(p.extensionName,e))return true;return false;};std::vector<const char*> ex{XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME,XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME};
  for(const char*e:{XR_EXT_PERFORMANCE_SETTINGS_EXTENSION_NAME,XR_FB_DISPLAY_REFRESH_RATE_EXTENSION_NAME,XR_FB_COLOR_SPACE_EXTENSION_NAME,XR_META_PERFORMANCE_METRICS_EXTENSION_NAME})if(has(e))ex.push_back(e);
  fov=has(XR_FB_FOVEATION_EXTENSION_NAME)&&has(XR_FB_FOVEATION_CONFIGURATION_EXTENSION_NAME)&&has(XR_FB_SWAPCHAIN_UPDATE_STATE_EXTENSION_NAME);
  if(fov){ex.push_back(XR_FB_FOVEATION_EXTENSION_NAME);ex.push_back(XR_FB_FOVEATION_CONFIGURATION_EXTENSION_NAME);ex.push_back(XR_FB_SWAPCHAIN_UPDATE_STATE_EXTENSION_NAME);}
  XrInstanceCreateInfoAndroidKHR a{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};a.applicationVM=vm;a.applicationActivity=activity;XrInstanceCreateInfo ci{XR_TYPE_INSTANCE_CREATE_INFO};ci.next=&a;strcpy(ci.applicationInfo.applicationName,"Nuvio VR");strcpy(ci.applicationInfo.engineName,"Nuvio");ci.applicationInfo.apiVersion=XR_MAKE_VERSION(1,0,0);
  ci.enabledExtensionCount=(uint32_t)ex.size();ci.enabledExtensionNames=ex.data();if(!ck(x.CreateInstance(&ci,&inst),"xrCreateInstance"))return false;
  bool ok=true;
#define G(n) if(XR_FAILED(gpa(inst,"xr" #n,(PFN_xrVoidFunction*)&x.n))){LOGE("missing xr" #n);ok=false;}
#define O(n) if(XR_FAILED(gpa(inst,"xr" #n,(PFN_xrVoidFunction*)&x.n)))x.n=nullptr;
  XR_FNS(G) XR_OPT(O)
#undef G
#undef O
  return ok;
}
static const EGLint CTX[]={EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE};
bool Vr::initGl(){
  dpy=eglGetDisplay(EGL_DEFAULT_DISPLAY);eglInitialize(dpy,nullptr,nullptr);
  // By hand: eglChooseConfig may add multisampling behind our back.
  EGLConfig all[256];EGLint n=0;eglGetConfigs(dpy,all,256,&n);cfg=nullptr;const EGLint need[]={EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_ALPHA_SIZE,8,EGL_DEPTH_SIZE,0,EGL_STENCIL_SIZE,0,EGL_SAMPLES,0};
  for(int i=0;i<n&&!cfg;i++){EGLint v=0;eglGetConfigAttrib(dpy,all[i],EGL_RENDERABLE_TYPE,&v);if(!(v&EGL_OPENGL_ES3_BIT))continue;eglGetConfigAttrib(dpy,all[i],EGL_SURFACE_TYPE,&v);if(!(v&EGL_PBUFFER_BIT))continue;bool ok=true;for(int k=0;k<14;k+=2){eglGetConfigAttrib(dpy,all[i],need[k],&v);if(v!=need[k+1])ok=false;}if(ok)cfg=all[i];}
  if(!cfg){const EGLint w[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_ES3_BIT,EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_NONE};EGLint c=0;if(!eglChooseConfig(dpy,w,&cfg,1,&c)||c<1)cfg=nullptr;LOGI("no exact EGL config of %d; took another: %d",n,c);}
  if(!cfg){LOGE("no EGL config");return false;}
  ctx=eglCreateContext(dpy,cfg,EGL_NO_CONTEXT,CTX);const EGLint ps[]={EGL_WIDTH,16,EGL_HEIGHT,16,EGL_NONE};pb=eglCreatePbufferSurface(dpy,cfg,ps);if(ctx==EGL_NO_CONTEXT||!eglMakeCurrent(dpy,pb,pb,ctx)){LOGE("EGL %x",eglGetError());return false;}
  const char*ex=(const char*)glGetString(GL_EXTENSIONS);if(!ex)ex="";srgbCtl=strstr(ex,"GL_EXT_sRGB_write_control")!=nullptr;
  if(strstr(ex,"GL_EXT_multisampled_render_to_texture")){fbMs=(PFNGLFRAMEBUFFERTEXTURE2DMULTISAMPLEEXTPROC)eglGetProcAddress("glFramebufferTexture2DMultisampleEXT");rbMs=(PFNGLRENDERBUFFERSTORAGEMULTISAMPLEEXTPROC)eglGetProcAddress("glRenderbufferStorageMultisampleEXT");}
  LOGI("GL %s, sRGB control %d, multisample %d",(const char*)glGetString(GL_RENDERER),srgbCtl,fbMs!=nullptr);
  if(!s.init()){LOGE("scene: %s",s.error.c_str());return false;}
  // The launcher's picture: an outside texture that Android fills, copied into the scene's own (with smaller copies of
  // it, for the glow, the reflections and the light it throws).
  auto sh=[&](GLenum k,const char*t){GLuint o=glCreateShader(k);glShaderSource(o,1,&t,nullptr);glCompileShader(o);GLint ok;glGetShaderiv(o,GL_COMPILE_STATUS,&ok);if(!ok){char b[512];glGetShaderInfoLog(o,512,nullptr,b);LOGE("blit: %s",b);}return o;};
  blitP=glCreateProgram();glAttachShader(blitP,sh(GL_VERTEX_SHADER,"#version 300 es\nlayout(location=0) in vec2 aP;uniform mat4 uM;out vec2 vU;void main(){vec2 u=aP*.5+.5;vU=(uM*vec4(u.x,1.-u.y,0.,1.)).xy;gl_Position=vec4(aP,0.,1.);}"));
  glAttachShader(blitP,sh(GL_FRAGMENT_SHADER,"#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\nprecision highp float;in vec2 vU;out vec4 o;uniform samplerExternalOES uT;uniform vec2 uC;void main(){vec3 c=texture(uT,vU).rgb;c=mix(vec3(dot(c,vec3(.2126,.7152,.0722))),c,uC.y);c=(c-.42)*uC.x+.42;o=vec4(clamp(c,0.,1.),1.);}"));glLinkProgram(blitP);blitM=glGetUniformLocation(blitP,"uM");blitC=glGetUniformLocation(blitP,"uC");
  static const float q4[]={-1,-1,1,-1,-1,1,1,1};GLuint b;glGenVertexArrays(1,&blitV);glBindVertexArray(blitV);glGenBuffers(1,&b);glBindBuffer(GL_ARRAY_BUFFER,b);glBufferData(GL_ARRAY_BUFFER,sizeof q4,q4,GL_STATIC_DRAW);glEnableVertexAttribArray(0);glVertexAttribPointer(0,2,GL_FLOAT,GL_FALSE,0,nullptr);glBindVertexArray(0);
  glGenTextures(1,&oes);glBindTexture(GL_TEXTURE_EXTERNAL_OES,oes);for(GLenum k:{GL_TEXTURE_MIN_FILTER,GL_TEXTURE_MAG_FILTER})glTexParameteri(GL_TEXTURE_EXTERNAL_OES,k,GL_LINEAR);for(GLenum k:{GL_TEXTURE_WRAP_S,GL_TEXTURE_WRAP_T})glTexParameteri(GL_TEXTURE_EXTERNAL_OES,k,GL_CLAMP_TO_EDGE);
  glGenFramebuffers(1,&picFbo);glBindFramebuffer(GL_FRAMEBUFFER,picFbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,s.picT,0);glBindFramebuffer(GL_FRAMEBUFFER,0);
  env->CallStaticVoidMethod(cls,mSurface,(jint)oes,(jint)s.picW,(jint)s.picH);if(env->ExceptionCheck()){env->ExceptionDescribe();env->ExceptionClear();}
  return true;
}
bool Vr::initSession(){
  XrSystemGetInfo si{XR_TYPE_SYSTEM_GET_INFO};si.formFactor=XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;if(!ck(x.GetSystem(inst,&si,&sys),"xrGetSystem"))return false;
  XrSystemProperties sp{XR_TYPE_SYSTEM_PROPERTIES};if(XR_SUCCEEDED(x.GetSystemProperties(inst,sys,&sp)))device=sp.systemName;LOGI("headset: %s",device.c_str());
  XrGraphicsRequirementsOpenGLESKHR gr{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};x.GetOpenGLESGraphicsRequirementsKHR(inst,sys,&gr);
  XrGraphicsBindingOpenGLESAndroidKHR gb{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};gb.display=dpy;gb.config=cfg;gb.context=ctx;XrSessionCreateInfo ci{XR_TYPE_SESSION_CREATE_INFO};ci.next=&gb;ci.systemId=sys;if(!ck(x.CreateSession(inst,&ci,&ses),"xrCreateSession"))return false;
  XrReferenceSpaceCreateInfo rc{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};rc.poseInReferenceSpace.orientation.w=1;rc.referenceSpaceType=XR_REFERENCE_SPACE_TYPE_LOCAL;if(!ck(x.CreateReferenceSpace(ses,&rc,&local),"local space"))return false;rc.referenceSpaceType=XR_REFERENCE_SPACE_TYPE_VIEW;if(!ck(x.CreateReferenceSpace(ses,&rc,&head),"head space"))return false;
  if(x.SetPerformanceMetricsStateMETA&&x.QueryPerformanceMetricsCounterMETA){XrPerformanceMetricsStateMETA st{XR_TYPE_PERFORMANCE_METRICS_STATE_META};st.enabled=XR_TRUE;x.SetPerformanceMetricsStateMETA(ses,&st);x.StringToPath(inst,"/perfmetrics_meta/app/gpu_frametime",&log.gpu);x.StringToPath(inst,"/perfmetrics_meta/app/cpu_frametime",&log.cpu);x.StringToPath(inst,"/perfmetrics_meta/compositor/dropped_frame_count",&log.drop);}
  return initSwap();
}
bool Vr::initSwap(){
  uint32_t n=0;XrViewConfigurationView vc[2]={{XR_TYPE_VIEW_CONFIGURATION_VIEW},{XR_TYPE_VIEW_CONFIGURATION_VIEW}};if(!ck(x.EnumerateViewConfigurationViews(inst,sys,XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO,2,&n,vc),"views"))return false;
  std::vector<int64_t> f;x.EnumerateSwapchainFormats(ses,0,&n,nullptr);f.resize(n);x.EnumerateSwapchainFormats(ses,n,&n,f.data());int64_t fmt=GL_RGBA8;
  // Our colours are already encoded for a screen: an sRGB image with the automatic encoding switched off keeps them as they are.
  if(srgbCtl)for(int64_t v:f)if(v==GL_SRGB8_ALPHA8)fmt=v;
  for(int i=0;i<2;i++){Eye&e=eye[i];e.w=vc[i].recommendedImageRectWidth;e.h=vc[i].recommendedImageRectHeight;
    XrSwapchainCreateInfo c{XR_TYPE_SWAPCHAIN_CREATE_INFO};XrSwapchainCreateInfoFoveationFB fc{XR_TYPE_SWAPCHAIN_CREATE_INFO_FOVEATION_FB};fc.flags=XR_SWAPCHAIN_CREATE_FOVEATION_SCALED_BIN_BIT_FB;
    c.usageFlags=XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT|XR_SWAPCHAIN_USAGE_SAMPLED_BIT;c.format=fmt;c.sampleCount=1;c.width=e.w;c.height=e.h;c.faceCount=1;c.arraySize=1;c.mipCount=1;if(fov)c.next=&fc;
    XrResult r=x.CreateSwapchain(ses,&c,&e.sc);if(XR_FAILED(r)&&fov){fov=false;c.next=nullptr;r=x.CreateSwapchain(ses,&c,&e.sc);}if(!ck(r,"swapchain"))return false;
    x.EnumerateSwapchainImages(e.sc,0,&n,nullptr);e.img.assign(n,{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR});x.EnumerateSwapchainImages(e.sc,n,&n,(XrSwapchainImageBaseHeader*)e.img.data());if(!n){LOGE("no eye images");return false;}e.good.assign(n,0);e.held=0;e.broken=false;
    glGenFramebuffers(1,&e.fbo);glGenRenderbuffers(1,&e.depth);glBindRenderbuffer(GL_RENDERBUFFER,e.depth);if(rbMs&&fbMs)rbMs(GL_RENDERBUFFER,msaa,GL_DEPTH_COMPONENT24,e.w,e.h);else glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,e.w,e.h);
    glBindFramebuffer(GL_FRAMEBUFFER,e.fbo);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,e.depth);glBindFramebuffer(GL_FRAMEBUFFER,0);}
  LOGI("eye %dx%d, format %x, foveation %d",eye[0].w,eye[0].h,(int)fmt,fov);applyFoveation();return true;
}
void Vr::applyFoveation(){
  if(!fov||!x.CreateFoveationProfileFB||!x.UpdateSwapchainFB)return;XrFoveationLevelProfileCreateInfoFB l{XR_TYPE_FOVEATION_LEVEL_PROFILE_CREATE_INFO_FB};l.level=s.Q>1?XR_FOVEATION_LEVEL_MEDIUM_FB:XR_FOVEATION_LEVEL_HIGH_FB;l.dynamic=XR_FOVEATION_DYNAMIC_DISABLED_FB;
  XrFoveationProfileCreateInfoFB c{XR_TYPE_FOVEATION_PROFILE_CREATE_INFO_FB};c.next=&l;XrFoveationProfileFB p=XR_NULL_HANDLE;if(XR_FAILED(x.CreateFoveationProfileFB(ses,&c,&p)))return;
  for(Eye&e:eye){XrSwapchainStateFoveationFB st{XR_TYPE_SWAPCHAIN_STATE_FOVEATION_FB};st.profile=p;x.UpdateSwapchainFB(e.sc,(XrSwapchainStateBaseHeaderFB*)&st);}x.DestroyFoveationProfileFB(p);
}
// Everything but the vibration has to work: a theater without controls would be a trap.
bool Vr::initActions(){
  bool ok=true;int known=0;
  XrActionSetCreateInfo ac{XR_TYPE_ACTION_SET_CREATE_INFO};strcpy(ac.actionSetName,"cinema");strcpy(ac.localizedActionSetName,"Cinema");if(!ck(x.CreateActionSet(inst,&ac,&set),"action set"))return false;
  x.StringToPath(inst,"/user/hand/left",&hand[0].path);x.StringToPath(inst,"/user/hand/right",&hand[1].path);XrPath sub[2]={hand[0].path,hand[1].path};
  auto mk=[&](XrAction&a,const char*n,const char*l,XrActionType t){XrActionCreateInfo c{XR_TYPE_ACTION_CREATE_INFO};strcpy(c.actionName,n);strcpy(c.localizedActionName,l);c.actionType=t;c.countSubactionPaths=2;c.subactionPaths=sub;if(!ck(x.CreateAction(set,&c,&a),n)){a=XR_NULL_HANDLE;if(t!=XR_ACTION_TYPE_VIBRATION_OUTPUT)ok=false;}};
  mk(aAim,"aim","Point",XR_ACTION_TYPE_POSE_INPUT);mk(aHold,"hold","Controller",XR_ACTION_TYPE_POSE_INPUT);mk(aTrig,"select","Select or drag",XR_ACTION_TYPE_FLOAT_INPUT);mk(aGrip,"grip","Tablets: show, hide, or move",XR_ACTION_TYPE_FLOAT_INPUT);mk(aStick,"stick","Scroll, skip, volume or seat",XR_ACTION_TYPE_VECTOR2F_INPUT);
  mk(aBtn,"lower","Play, pause or select",XR_ACTION_TYPE_BOOLEAN_INPUT);mk(aBtn2,"upper","Back; hold: home",XR_ACTION_TYPE_BOOLEAN_INPUT);mk(aClick,"stickclick","Hold: recenter",XR_ACTION_TYPE_BOOLEAN_INPUT);mk(aMenu,"menu","Tablets",XR_ACTION_TYPE_BOOLEAN_INPUT);mk(aHap,"rumble","Rumble",XR_ACTION_TYPE_VIBRATION_OUTPUT);if(!ok)return false;
  auto bind=[&](const char*prof,std::vector<std::pair<XrAction,const char*>> l){std::vector<XrActionSuggestedBinding> b;for(auto&p:l)if(p.first){XrPath q;x.StringToPath(inst,p.second,&q);b.push_back({p.first,q});}XrInteractionProfileSuggestedBinding s_{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};x.StringToPath(inst,prof,&s_.interactionProfile);s_.countSuggestedBindings=(uint32_t)b.size();s_.suggestedBindings=b.data();if(ck(x.SuggestInteractionProfileBindings(inst,&s_),prof))known++;};
  bind("/interaction_profiles/oculus/touch_controller",{{aHold,"/user/hand/left/input/grip/pose"},{aHold,"/user/hand/right/input/grip/pose"},{aAim,"/user/hand/left/input/aim/pose"},{aAim,"/user/hand/right/input/aim/pose"},{aTrig,"/user/hand/left/input/trigger/value"},{aTrig,"/user/hand/right/input/trigger/value"},{aGrip,"/user/hand/left/input/squeeze/value"},{aGrip,"/user/hand/right/input/squeeze/value"},
    {aStick,"/user/hand/left/input/thumbstick"},{aStick,"/user/hand/right/input/thumbstick"},{aBtn,"/user/hand/left/input/x/click"},{aBtn,"/user/hand/right/input/a/click"},{aBtn2,"/user/hand/left/input/y/click"},{aBtn2,"/user/hand/right/input/b/click"},{aClick,"/user/hand/left/input/thumbstick/click"},{aClick,"/user/hand/right/input/thumbstick/click"},{aMenu,"/user/hand/left/input/menu/click"},{aHap,"/user/hand/left/output/haptic"},{aHap,"/user/hand/right/output/haptic"}});
  bind("/interaction_profiles/khr/simple_controller",{{aHold,"/user/hand/left/input/grip/pose"},{aHold,"/user/hand/right/input/grip/pose"},{aAim,"/user/hand/left/input/aim/pose"},{aAim,"/user/hand/right/input/aim/pose"},{aTrig,"/user/hand/left/input/select/click"},{aTrig,"/user/hand/right/input/select/click"},{aMenu,"/user/hand/left/input/menu/click"},{aHap,"/user/hand/left/output/haptic"},{aHap,"/user/hand/right/output/haptic"}});
  for(Hand&h:hand)for(int k=0;k<2;k++){XrActionSpaceCreateInfo c{XR_TYPE_ACTION_SPACE_CREATE_INFO};c.action=k?aHold:aAim;c.subactionPath=h.path;c.poseInActionSpace.orientation.w=1;if(!ck(x.CreateActionSpace(ses,&c,k?&h.hold:&h.aim),"controller space")&&!k)ok=false;}
  XrSessionActionSetsAttachInfo at{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};at.countActionSets=1;at.actionSets=&set;return ck(x.AttachSessionActionSets(ses,&at),"attach actions")&&ok&&known>0;
}
void Vr::events(){
  XrEventDataBuffer e{XR_TYPE_EVENT_DATA_BUFFER};
  while(x.PollEvent(inst,&e)==XR_SUCCESS){
    if(e.type==XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED){auto*c=(XrEventDataSessionStateChanged*)&e;state=c->state;LOGI("session state %d",state);
      if(state==XR_SESSION_STATE_READY){XrSessionBeginInfo b{XR_TYPE_SESSION_BEGIN_INFO};b.primaryViewConfigurationType=XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;running=ck(x.BeginSession(ses,&b),"xrBeginSession");
        if(running&&x.PerfSettingsSetPerformanceLevelEXT){x.PerfSettingsSetPerformanceLevelEXT(ses,XR_PERF_SETTINGS_DOMAIN_CPU_EXT,XR_PERF_SETTINGS_LEVEL_SUSTAINED_HIGH_EXT);x.PerfSettingsSetPerformanceLevelEXT(ses,XR_PERF_SETTINGS_DOMAIN_GPU_EXT,XR_PERF_SETTINGS_LEVEL_SUSTAINED_HIGH_EXT);}
        if(running)say(1,device.c_str());}
      else if(state==XR_SESSION_STATE_STOPPING){running=false;lastT=0;x.EndSession(ses);}
      else if(state==XR_SESSION_STATE_EXITING||state==XR_SESSION_STATE_LOSS_PENDING){run=false;say(2,"");}
      bool f=state==XR_SESSION_STATE_FOCUSED;if(f!=focused){focused=f;if(!f)release();trial.pause();lastT=0;steady.pause();say(3,f?"1":"0");}
    }else if(e.type==XR_TYPE_EVENT_DATA_REFERENCE_SPACE_CHANGE_PENDING)centered=false;
    else if(e.type==XR_TYPE_EVENT_DATA_INSTANCE_LOSS_PENDING){run=false;say(2,"");}
    e={XR_TYPE_EVENT_DATA_BUFFER};
  }
}
static M4 poseM(const XrPosef&p){return fromQuat(p.orientation.x,p.orientation.y,p.orientation.z,p.orientation.w,{p.position.x,p.position.y,p.position.z});}
// Puts the viewer in the seat facing the screen; lying down, the whole room tips back so the screen is where they look.
void Vr::center(const M4&h,bool lieDown){
  V3 f=rot(h,{0,0,-1}),u=rot(h,{0,1,0});float pitch=asinf(std::max(-1.f,std::min(1.f,f.y)));V3 g=fabsf(f.y)>.75f?(f.y>0?u*-1:u):f;float yaw=atan2f(-g.x,-g.z);lie=lieDown?std::max(0.f,pitch-.04f):0;
  M4 r=trs(h.m[12],h.m[13],h.m[14],yaw,lie),seat;seat.m[13]=1.2f+sit.y;seat.m[14]=sit.z;base=mul(seat,rigidInv(r));centered=true;for(bool&m:ctl.moved)m=false;ctl.alone=false;placeTablets();
}
// How the viewer sits: upright, relaxed or leaning far back moves the eyes down and back, as a real seat does.
void Vr::posture(V3 p){V3 d=p-sit;sit=p;if(centered){base.m[12]+=d.x;base.m[13]+=d.y;base.m[14]+=d.z;}for(int i=0;i<3;i++)if(ctl.moved[i]){s.tab[i].m.m[13]+=d.y;s.tab[i].m.m[14]+=d.z;}placeTablets();}
void Vr::placeTablets(){
  // the main tablet, the side menu, the keyboard, the seat label, and the short notes about volume and skipping
  const M4 at[5]={trs(0,.74f,-.98f,0,-.62f),trs(-.80f,.74f,-.80f,.62f,-.62f),trs(0,.60f,-.72f,0,-.85f),trs(0,1.30f,-1.25f,0,0),trs(0,.86f,-1.20f,0,-.28f)};for(int i=0;i<5;i++)if(i>2||!ctl.moved[i]){Tablet&t=s.tab[i];t.m=at[i];t.m.m[13]+=sit.y;t.m.m[14]+=sit.z;}
}
void Vr::picture(){
  if(!mFrame)return;jboolean fresh=env->CallStaticBooleanMethod(cls,mFrame,jmat);if(env->ExceptionCheck()){static int told=0;if(told++<5){LOGE("the launcher's picture couldn't be read");env->ExceptionDescribe();}env->ExceptionClear();return;}if(fresh&&!shots.empty()){static int n=0;if(++n<8||n%25==0)LOGI("picture %d arrived",n);}
  if(!fresh){if(hasPic)s.picturePrepared();return;}
  float m[16];env->GetFloatArrayRegion(jmat,0,16,m);glBindFramebuffer(GL_FRAMEBUFFER,picFbo);glViewport(0,0,s.picW,s.picH);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);glDisable(GL_SCISSOR_TEST);glUseProgram(blitP);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_EXTERNAL_OES,oes);glUniformMatrix4fv(blitM,1,0,m);bool film=s.picture3d;glUniform2f(blitC,film?contrast:1,film?colour:1);glBindVertexArray(blitV);
  const GLenum at=GL_COLOR_ATTACHMENT0;glInvalidateFramebuffer(GL_FRAMEBUFFER,1,&at);glDrawArrays(GL_TRIANGLE_STRIP,0,4);glBindVertexArray(0);glBindFramebuffer(GL_FRAMEBUFFER,0);glBindTexture(GL_TEXTURE_2D,s.picT);glGenerateMipmap(GL_TEXTURE_2D);hasPic=true;s.picturePrepared();
}
// What the controls do with the app: all of it goes through the main thread there.
void Vr::wire(){
  auto done=[this]{if(env->ExceptionCheck())env->ExceptionClear();};
  ctl.pointer=[=](int t,int k,float u,float v){env->CallStaticVoidMethod(cls,mPointer,t,k,u,v);done();};
  ctl.button=[=](int h,int k,bool on){env->CallStaticVoidMethod(cls,mButton,h,k,(jboolean)on);done();};
  ctl.stick=[=](int h,float a,float b){env->CallStaticVoidMethod(cls,mStick,h,a,b);done();};
  ctl.buzz=[this](int h,float a,int ms){if(ticks)go(h,a,ms);};
}
void Vr::hands(const Pad p[2],V3 eye,float dt){
  // The short note hangs under the tablet in front, wherever that was opened or carried to; without one it is below the picture.
  s.tab[4].m=s.tab[0].show?mul(s.tab[0].m,trs(0,-s.tab[0].h*.5f-s.tab[4].h*.5f-.025f,.01f,0,0)):trs(0,.96f+sit.y,-1.24f+sit.z,0,-.2f);
  double now=nowS();ctl.step(s,p,eye,dt,now);
  for(int i=0;i<2;i++){auto&w=s.pad[i];const Pad&q=p[i];w.on=q.ok&&(s.tab[0].show||s.tab[2].show||now-ctl.h[i].lastMove<3.5);if(!q.ok)continue;w.aim=q.aim;w.hold=q.hold;w.trig=q.trig;w.grip=q.grip;w.sx=q.sx;w.sy=q.sy;w.raw=ctl.h[i].raw;}
}
// Not in front any more (the headset's own menu is open, or it came off), or the headset lost its way: nothing stays pressed.
void Vr::release(){
  if(!hadFocus)return;hadFocus=false;ctl.lost();for(auto&p:s.pad)p.on=false;s.rays.clear();
  if(aHap)for(Hand&h:hand){XrHapticActionInfo i{XR_TYPE_HAPTIC_ACTION_INFO};i.action=aHap;i.subactionPath=h.path;x.StopHapticFeedback(ses,&i);}
}
void Vr::input(XrTime t,V3 eye,float dt){
  XrActiveActionSet as{set,XR_NULL_PATH};XrActionsSyncInfo si{XR_TYPE_ACTIONS_SYNC_INFO};si.countActiveActionSets=1;si.activeActionSets=&as;
  XrResult sr=x.SyncActions(ses,&si);if(!focused||sr!=XR_SUCCESS){if(!over(sr)&&XR_FAILED(sr))trouble("controllers",sr);release();return;}hadFocus=true;
  auto get=[&](XrAction a,Hand&h){XrActionStateGetInfo g{XR_TYPE_ACTION_STATE_GET_INFO};g.action=a;g.subactionPath=h.path;return g;};
  auto fl=[&](XrAction a,Hand&h){auto g=get(a,h);XrActionStateFloat v{XR_TYPE_ACTION_STATE_FLOAT};x.GetActionStateFloat(ses,&g,&v);return v.isActive?v.currentState:0.f;};
  auto bo=[&](XrAction a,Hand&h){auto g=get(a,h);XrActionStateBoolean v{XR_TYPE_ACTION_STATE_BOOLEAN};x.GetActionStateBoolean(ses,&g,&v);return v.isActive&&v.currentState;};
  auto at=[&](XrSpace sp,M4&m){XrSpaceLocation l{XR_TYPE_SPACE_LOCATION};const XrSpaceLocationFlags need=XR_SPACE_LOCATION_ORIENTATION_VALID_BIT|XR_SPACE_LOCATION_POSITION_VALID_BIT;if(XR_FAILED(x.LocateSpace(sp,local,t,&l))||(l.locationFlags&need)!=need)return false;m=mul(base,poseM(l.pose));return true;};
  Pad p[2];for(int i=0;i<2;i++){Hand&h=hand[i];Pad&q=p[i];q.ok=at(h.aim,q.aim);if(q.ok){q.o={q.aim.m[12],q.aim.m[13],q.aim.m[14]};q.d=rot(q.aim,{0,0,-1});if(!at(h.hold,q.hold))q.hold=q.aim;}
    q.trig=fl(aTrig,h);q.grip=fl(aGrip,h);q.low=bo(aBtn,h);q.up=bo(aBtn2,h);q.click=bo(aClick,h);q.menu=!i&&bo(aMenu,h);
    auto g=get(aStick,h);XrActionStateVector2f v{XR_TYPE_ACTION_STATE_VECTOR2F};x.GetActionStateVector2f(ses,&g,&v);if(v.isActive){q.sx=v.currentState.x;q.sy=v.currentState.y;}}
  hands(p,eye,dt);
}
void Vr::go(int i,float a,int ms){if(!ses||!aHap)return;XrHapticVibration v{XR_TYPE_HAPTIC_VIBRATION};v.amplitude=std::min(1.f,a);v.duration=(XrDuration)ms*1000000;v.frequency=XR_FREQUENCY_UNSPECIFIED;XrHapticActionInfo h{XR_TYPE_HAPTIC_ACTION_INFO};h.action=aHap;h.subactionPath=hand[i].path;x.ApplyHapticFeedback(ses,&h,(XrHapticBaseHeader*)&v);}
void Vr::rumble(double now){
  int k=wantTick.exchange(-1);if(k>=0&&ticks){go(ctl.active,k?.55f:.18f,k?24:10);return;}
  if(!s.rumbleOn()||s.fx.level<=0||now-rumbleAt<.045)return;rumbleAt=now;for(int i=0;i<2;i++){float side=i?1.f:-1.f;go(i,std::max(.05f,s.fx.level*(1+std::min(0.f,side*s.fx.pan*1.2f))),70);}
}
// Something went wrong with a picture or the controllers: counted, and shown on the Headset test page.
void Vr::trouble(const char*what,int r){log.failed++;char b[96];snprintf(b,sizeof b,"%s (%d)",what,r);if(log.problem!=b){log.problem=b;LOGE("trouble: %s",b);}}
// The session is ending or gone: nothing that is tried from here on can work.
bool Vr::over(XrResult r){
  if(r==XR_ERROR_SESSION_LOST||r==XR_ERROR_INSTANCE_LOST)ended=gone=true;else if(r==XR_SESSION_LOSS_PENDING)ended=true;
  return ended;
}
// Gets an eye's next image. One that was taken but isn't ready yet is waited for again next time; it can't be handed back before.
// After any real error nobody can say whose the image is, so the eye is left alone until `mend` has made it anew.
bool Vr::openEye(Eye&e){
  if(e.broken||ended)return false;
  if(!e.held){XrResult r=x.AcquireSwapchainImage(e.sc,nullptr,&e.at);over(r);if(XR_FAILED(r)){trouble("eye image",r);e.broken=true;return false;}e.held=1;}
  if(e.held==1){XrSwapchainImageWaitInfo w{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};w.timeout=100000000;XrResult r=x.WaitSwapchainImage(e.sc,&w);over(r);
    if(r==XR_TIMEOUT_EXPIRED){trouble("eye image not ready",r);return false;}if(XR_FAILED(r)){trouble("eye image wait",r);e.broken=true;return false;}e.held=2;}
  if(e.at<e.img.size()&&bindEye(e))return true;
  glBindFramebuffer(GL_FRAMEBUFFER,0);closeEye(e);return false;
}
bool Vr::closeEye(Eye&e){
  XrResult r=x.ReleaseSwapchainImage(e.sc,nullptr);over(r);if(XR_FAILED(r)){trouble("eye image release",r);e.broken=true;return false;}
  e.held=0;return true;
}
// Makes both eyes' images anew after one broke; at most once a second.
void Vr::mend(){
  if(ended||!(eye[0].broken||eye[1].broken)||clock()<mendAt)return;mendAt=clock()+1;
  for(Eye&e:eye){if(e.sc)x.DestroySwapchain(e.sc);if(e.fbo)glDeleteFramebuffers(1,&e.fbo);if(e.depth)glDeleteRenderbuffers(1,&e.depth);e=Eye();e.broken=true;}
  LOGI("new eye images: %d",initSwap());
}
// How one try at a frame ended, once for each: after five seconds of nothing but failures the app says so and stops.
void Vr::settle(Frame f){
  if(ended){run=false;say(2,"");return;}
  if(patience.out(f,clock())){run=false;say(-1,("VR stopped: the headset couldn't show a picture. "+log.problem).c_str());}
}
bool Vr::bindEye(Eye&e){
  glBindFramebuffer(GL_FRAMEBUFFER,e.fbo);GLuint t=e.img[e.at].image;
  for(;;){
    if(fbMs)fbMs(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,t,0,msaa);else glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,t,0);
    if(e.good[e.at])return true;GLenum st=glCheckFramebufferStatus(GL_FRAMEBUFFER);if(st==GL_FRAMEBUFFER_COMPLETE)return e.good[e.at]=1;
    trouble("eye buffer",(int)st);if(!fbMs)return false;
    // Without the smooth edges, then: better than no picture
    fbMs=nullptr;for(Eye&o:eye){glBindRenderbuffer(GL_RENDERBUFFER,o.depth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,o.w,o.h);std::fill(o.good.begin(),o.good.end(),0);}
  }
}
// Too many late frames: a little less.
void Vr::adapt(bool late,bool drawn){
  if(!drawn||!focused||s.fade<=.9f){if(wantSteady)steady.pause();return;}
  log.frames++;log.late+=late;
  if(wantSteady){if(steady.sample(late)){int q=s.Q;s.Q=steady.detail();rs=steady.scale();if(q!=s.Q)applyFoveation();LOGI("steady: step %d, detail %d, scale %.2f",steady.level,s.Q,rs);}return;}
  cnt++;if(late)bad++;if(cnt>=216){if(bad>60){if(rs>.86f)rs-=.08f;else if(s.Q>0){s.Q--;applyFoveation();}else if(rs>.7f)rs-=.05f;LOGI("late frames %d: scale %.2f detail %d",bad,rs,s.Q);}cnt=bad=0;}
}
// The 60-second check goes on, or is finished.
void Vr::tally(Frame f,bool late){
  if(!trial.on)return;trial.step(clock(),focused&&s.playing&&s.fade>.9f&&f!=Frame::HIDDEN,f==Frame::SHOWN,late,noPlace,noTurn,(int)(rs*100+.5f),s.Q,log.failed);if(trial.done)tell();
}
void Vr::tell(){
  const Trial&t=trial;char b[420];snprintf(b,sizeof b,"%d|%d|%.1f|%.1f|%d|%d|%d|%.1f|%d|%d|%d|%d|%d|%d|%d|%d|%.1f|%d|%.1f|%d|%.1f|%.1f|%s",t.id,t.done,t.active,t.elapsed,t.frames,t.late,t.freezes,t.frozen,t.from,t.to,t.lowest,t.changes,t.detail,eye[0].w,eye[0].h,t.place.times,t.place.seconds,t.turn.times,t.turn.seconds,t.failed,t.drawing(),t.thinking(),t.failed?log.problem.c_str():"");say(7,b);
}
// For the Headset test page, once a second.
void Vr::report(){
  double now=clock();if(now<reportAt)return;reportAt=now+1;auto ask=[&](XrPath p){if(!p||!x.QueryPerformanceMetricsCounterMETA)return -1.f;XrPerformanceMetricsCounterMETA c{XR_TYPE_PERFORMANCE_METRICS_COUNTER_META};if(XR_FAILED(x.QueryPerformanceMetricsCounterMETA(ses,p,&c)))return -1.f;return c.counterFlags&XR_PERFORMANCE_METRICS_COUNTER_FLOAT_VALUE_VALID_BIT_META?c.floatValue:c.counterFlags&XR_PERFORMANCE_METRICS_COUNTER_UINT_VALUE_VALID_BIT_META?(float)c.uintValue:-1.f;};
  float g=ask(log.gpu),c=ask(log.cpu);trial.sample(g,c);if(trial.on)tell();
  char b[420];snprintf(b,sizeof b,"%s|%d|%d|%d|%d|%d|%d|%d|%d|%d|%d|%d|%d|%.1f|%.1f|%.0f|%d|%s",device.c_str(),eye[0].w,eye[0].h,s.Q,(int)(rs*100+.5f),log.frames,log.late,log.place.times,(int)log.place.seconds,(int)log.guess.seconds,log.turn.times,(int)log.turn.seconds,log.failed,g,c,ask(log.drop),first,log.problem.c_str());say(5,b);
}
// Where the head and the eyes are. In a dark room the headset can lose its place while it still knows which way it looks:
// the film goes on then, seen from where the head was last, instead of going black. [known]: the place is real.
void Vr::locate(XrTime t,XrPosef&hp,XrView v[2],bool&turn,bool&known,double dt){
  XrSpaceLocation hl{XR_TYPE_SPACE_LOCATION};XrViewState vs{XR_TYPE_VIEW_STATE};uint32_t n=0;XrViewLocateInfo li{XR_TYPE_VIEW_LOCATE_INFO};li.viewConfigurationType=XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;li.displayTime=t;li.space=local;
  XrResult hr=x.LocateSpace(head,local,t,&hl),vr=x.LocateViews(ses,&li,&vs,2,&n,v);if(!over(hr)&&XR_FAILED(hr))trouble("head",hr);if(!over(vr)&&XR_FAILED(vr))trouble("views",vr);
  bool seen=XR_SUCCEEDED(vr)&&n==2;auto hf=XR_SUCCEEDED(hr)?hl.locationFlags:0;auto vf=seen?vs.viewStateFlags:0;
  turn=(hf&XR_SPACE_LOCATION_ORIENTATION_VALID_BIT)&&(vf&XR_VIEW_STATE_ORIENTATION_VALID_BIT);bool headAt=turn&&(hf&XR_SPACE_LOCATION_POSITION_VALID_BIT),eyesAt=turn&&(vf&XR_VIEW_STATE_POSITION_VALID_BIT);known=headAt||eyesAt;
  noTurn=!turn;noPlace=turn&&(!headAt||!eyesAt);log.turn.step(!turn,dt);if(!turn)return;
  log.place.step(!headAt||!eyesAt,dt);log.guess.step(known&&(!(hf&XR_SPACE_LOCATION_POSITION_TRACKED_BIT)||!(vf&XR_VIEW_STATE_POSITION_TRACKED_BIT)),dt);
  hp=hl.pose;V3 was=lastHead;auto at=[](const XrVector3f&p){return V3{p.x,p.y,p.z};};
  if(eyesAt){V3 a=at(v[0].pose.position),b=at(v[1].pose.position);float d=len(b-a);if(d>.04f&&d<.09f)apart=d;if(!headAt)lastHead=(a+b)*.5f;}
  if(headAt)lastHead=at(hl.pose.position);
  hp.position={lastHead.x,lastHead.y,lastHead.z};
  if(!eyesAt)for(int i=0;i<2;i++){V3 p=lastHead+rot(poseM(hp),{(i?.5f:-.5f)*apart,0,0});v[i].pose.position={p.x,p.y,p.z};}
  // A few seconds without a place: a word about it. Back again, but somewhere else: how to face the screen.
  static const double WORD=3;if(!known){blind+=dt;if(blind>=WORD&&!told){told=true;say(6,"dark");}}
  else{if(blind>0&&centered&&!rough&&len(lastHead-was)>.3f)say(6,"moved");blind=0;told=false;}
}
void Vr::frame(){
  XrFrameWaitInfo wi{XR_TYPE_FRAME_WAIT_INFO};XrFrameState fs{XR_TYPE_FRAME_STATE};XrFrameBeginInfo bi{XR_TYPE_FRAME_BEGIN_INFO};
  XrResult r=x.WaitFrame(ses,&wi,&fs);over(r);const char*what="frame wait";if(XR_SUCCEEDED(r)){r=x.BeginFrame(ses,&bi);over(r);what="frame begin";}
  if(XR_FAILED(r)){trouble(what,r);lastT=0;steady.pause();drain();picture();tally(Frame::FAILED,false);settle(Frame::FAILED);if(run)std::this_thread::sleep_for(std::chrono::milliseconds(5));return;}
  double t=fs.predictedDisplayTime*1e-9,per=fs.predictedDisplayPeriod*1e-9;float dt=lastT>0?(float)std::min(.1,std::max(.001,t-lastT)):.014f;bool timed=lastT>0&&per>0,late=timed&&t-lastT>per*1.5;lastT=fs.shouldRender?t:0;
  XrCompositionLayerProjectionView pv[2];XrCompositionLayerProjection lay{XR_TYPE_COMPOSITION_LAYER_PROJECTION};const XrCompositionLayerBaseHeader*ls[1]={(XrCompositionLayerBaseHeader*)&lay};Frame f=Frame::HIDDEN;
  drain();s.bassL=bassL;s.bassR=bassR;picture();mend();
  if(fs.shouldRender){
    XrView v[2]={{XR_TYPE_VIEW},{XR_TYPE_VIEW}};XrPosef hp;bool turn=false,known=false;locate(fs.predictedDisplayTime,hp,v,turn,known,dt);
    if(!turn){f=Frame::LOST;release();s.step(dt);}
    else{
      bool w=wantCenter.exchange(false);if(!centered||w||(rough&&known)){center(poseM(hp),wantLie);rough=!known;}
      M4 hm=mul(base,poseM(hp));input(fs.predictedDisplayTime,{hm.m[12],hm.m[13],hm.m[14]},dt);if(focused)rumble(nowS());s.step(dt);
      f=Frame::SHOWN;
      for(int i=0;i<2&&f==Frame::SHOWN;i++){Eye&e=eye[i];if(!openEye(e)){f=Frame::FAILED;break;}
        int w=(int)(e.w*rs)&~1,h=(int)(e.h*rs)&~1;
        if(srgbCtl)glDisable(GL_FRAMEBUFFER_SRGB_EXT);glViewport(0,0,w,h);glEnable(GL_SCISSOR_TEST);glScissor(0,0,w,h);glDepthMask(GL_TRUE);glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);
        M4 em=mul(base,poseM(v[i].pose));auto&a=v[i].fov;M4 P=perspFov(a.angleLeft,a.angleRight,a.angleUp,a.angleDown,.05f,250);s.view(mul(P,rigidInv(em)),{em.m[12],em.m[13],em.m[14]},i,h*P.m[5]/2);
        const GLenum dz=GL_DEPTH_ATTACHMENT;glInvalidateFramebuffer(GL_FRAMEBUFFER,1,&dz);glDisable(GL_SCISSOR_TEST);glBindFramebuffer(GL_FRAMEBUFFER,0);if(!closeEye(e))f=Frame::FAILED;
        pv[i]={XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW};pv[i].pose=v[i].pose;pv[i].fov=v[i].fov;pv[i].subImage.swapchain=e.sc;pv[i].subImage.imageRect={{0,0},{w,h}};}
      lay.space=local;lay.viewCount=2;lay.views=pv;}
  }
  // Every frame that began is ended, unless the session is gone.
  bool show=f==Frame::SHOWN;XrFrameEndInfo ei{XR_TYPE_FRAME_END_INFO};ei.displayTime=fs.predictedDisplayTime;ei.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;ei.layerCount=show?1:0;ei.layers=show?ls:nullptr;
  if(!gone){XrResult er=x.EndFrame(ses,&ei);over(er);if(XR_FAILED(er)){trouble("frame end",er);f=Frame::FAILED;}}
  if(f!=Frame::SHOWN){lastT=0;steady.pause();}else if(timed)adapt(late,true);
  tally(f,late);report();settle(f);
}
void Vr::shutdown(){
  if(ses){x.DestroySession(ses);ses=XR_NULL_HANDLE;}if(inst){x.DestroyInstance(inst);inst=XR_NULL_HANDLE;}
  if(dpy!=EGL_NO_DISPLAY){eglMakeCurrent(dpy,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);if(pb)eglDestroySurface(dpy,pb);if(ctx)eglDestroyContext(dpy,ctx);}
}
// Pretend controllers for the preview, one line for each hand:
// hand x y z yaw pitch trigger grip stickX stickY buttons (1 A/X, 2 B/Y, 4 stick, 8 menu); the place is measured from the eyes.
static void readPads(FILE*f,Pad p[2],V3 eye){
  int i,b;float a[9];while(fscanf(f,"%d %f %f %f %f %f %f %f %f %f %d",&i,a,a+1,a+2,a+3,a+4,a+5,a+6,a+7,a+8,&b)==11){Pad&q=p[i&1];q.ok=true;q.aim=trs(eye.x+a[0],eye.y+a[1],eye.z+a[2],a[3],a[4]);q.hold=mul(q.aim,trs(0,-.05f,.09f,0,.9f));q.o={q.aim.m[12],q.aim.m[13],q.aim.m[14]};q.d=rot(q.aim,{0,0,-1});
    q.trig=a[5];q.grip=a[6];q.sx=a[7];q.sy=a[8];q.low=b&1;q.up=b&2;q.click=b&4;q.menu=b&8;}
}
// No headset: draws what one eye would see into a file now and then. For checking the app on an ordinary Android device.
void Vr::preview(){
  const int W=1280,H=800;GLuint f,rb[2];glGenFramebuffers(1,&f);glGenRenderbuffers(2,rb);glBindRenderbuffer(GL_RENDERBUFFER,rb[0]);glRenderbufferStorage(GL_RENDERBUFFER,GL_RGBA8,W,H);glBindRenderbuffer(GL_RENDERBUFFER,rb[1]);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,W,H);
  glBindFramebuffer(GL_FRAMEBUFFER,f);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,rb[0]);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,rb[1]);glBindFramebuffer(GL_FRAMEBUFFER,0);
  s.Q=1;first=focused=true;device="Preview";placeTablets();say(4,"");LOGI("preview without a headset");std::vector<uint8_t> px(W*H*4);double shot=0,last=nowS();float fy=1.35f;M4 cam=trs(-.12f,1.25f,.25f,.06f,-.24f);
  int n=0;double fed=nowS();while(run){double t0=nowS();drain();{Pad p[2];V3 e{cam.m[12],cam.m[13],cam.m[14]};if(FILE*hf=fopen((shots+"/hands.txt").c_str(),"r")){readPads(hf,p,e);fclose(hf);}hands(p,e,(float)std::min(.1,t0-fed));fed=t0;}if(FILE*lk=fopen((shots+"/look.txt").c_str(),"r")){float yy=.06f,pp=-.24f;if(fscanf(lk,"%f %f",&yy,&pp)==2)cam=trs(0,1.2f+sit.y,sit.z,yy,pp);fclose(lk);}s.bassL=bassL;s.bassR=bassR;picture();tally(Frame::SHOWN,false);report();double t=nowS();if(n++<5||n%50==0)LOGI("preview %d: prep %.2fs, room %d, picture %d, gl %x",n,t-t0,s.room!=nullptr,hasPic,glGetError());s.step((float)std::min(.1,t-last));last=t;
    if(t-shot>1.0&&s.room){shot=t;glBindFramebuffer(GL_FRAMEBUFFER,f);glViewport(0,0,W,H);glDepthMask(GL_TRUE);glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);s.view(mul(persp(fy,W/(float)H,.05f,250),rigidInv(cam)),{cam.m[12],cam.m[13],cam.m[14]},0,H/2/tanf(fy/2));
      glReadPixels(0,0,W,H,GL_RGBA,GL_UNSIGNED_BYTE,px.data());GLenum e=glGetError();if(e)LOGE("preview GL %x",e);glBindFramebuffer(GL_FRAMEBUFFER,0);std::string p=shots+"/eye.tmp";FILE*o=fopen(p.c_str(),"wb");LOGI("preview drew in %.2fs, file %d",nowS()-t,o!=nullptr);if(o){fwrite(px.data(),1,px.size(),o);fclose(o);rename(p.c_str(),(shots+"/eye.rgba").c_str());}}
    std::this_thread::sleep_for(std::chrono::milliseconds(30));}
}
void Vr::loop(){
  vm->AttachCurrentThread(
#ifdef __ANDROID__
    &env,nullptr);
#else
    (void**)&env,nullptr);
#endif
  jmat=(jfloatArray)env->NewGlobalRef(env->NewFloatArray(16));wire();
  bool ok=openLoader("libopenxr_loader_meta.so")||openLoader("libopenxr_loader.so");const char*why="VR didn't start: the headset's VR system wasn't found.";
  if(!ok&&!shots.empty()){if(initGl())preview();else say(-1,"preview: no graphics");run=false;shutdown();vm->DetachCurrentThread();return;}
  if(ok){ok=initGl();why="VR didn't start: the graphics couldn't be set up.";}if(ok){ok=initSession();why="VR didn't start: the headset refused the session.";}
  if(!ok){run=false;say(-1,why);}
  else if(!initActions()){run=false;say(-1,"VR didn't start: the controllers couldn't be set up.");}
  else{first=device=="Oculus Quest"||device=="Quest";say(4,"");s.Q=device.find("Quest 2")!=std::string::npos||device.find("Quest 3")!=std::string::npos||device.find("Pro")!=std::string::npos?2:1;applyFoveation();}
  while(run){events();if(!run)break;if(running)frame();else{trial.pause();drain();picture();std::this_thread::sleep_for(std::chrono::milliseconds(20));}}
  shutdown();env->DeleteGlobalRef(jmat);vm->DetachCurrentThread();
}

// ---- what the app calls ----
#define JN(r,n) extern "C" JNIEXPORT r JNICALL Java_com_nuvio_tv_quest_QuestNative_##n
static std::vector<uint8_t> bytes(JNIEnv*e,jbyteArray a){jsize n=e->GetArrayLength(a);std::vector<uint8_t> v(n);e->GetByteArrayRegion(a,0,n,(jbyte*)v.data());return v;}
JN(void,start)(JNIEnv*e,jclass c,jobject act,jstring dir){
  if(V)return;V=new Vr;if(dir){const char*p=e->GetStringUTFChars(dir,nullptr);V->shots=p;e->ReleaseStringUTFChars(dir,p);}e->GetJavaVM(&V->vm);V->activity=e->NewGlobalRef(act);V->cls=(jclass)e->NewGlobalRef(c);
  V->mSurface=e->GetStaticMethodID(c,"onTexture","(III)V");V->mFrame=e->GetStaticMethodID(c,"nextFrame","([F)Z");V->mPointer=e->GetStaticMethodID(c,"onPointer","(IIFF)V");V->mButton=e->GetStaticMethodID(c,"onButton","(IIZ)V");V->mStick=e->GetStaticMethodID(c,"onStick","(IFF)V");V->mState=e->GetStaticMethodID(c,"onState","(ILjava/lang/String;)V");
  V->run=true;V->th=std::thread([]{V->loop();});
}
JN(void,stop)(JNIEnv*e,jclass){if(!V)return;V->run=false;if(V->th.joinable())V->th.join();e->DeleteGlobalRef(V->activity);e->DeleteGlobalRef(V->cls);delete V;V=nullptr;}
JN(void,texture)(JNIEnv*e,jclass,jint which,jint layers,jint size,jbyteArray d){if(!V)return;auto b=std::make_shared<std::vector<uint8_t>>(bytes(e,d));V->post([=]{V->s.texArray(which,layers,size,b->data());});}
JN(void,seats)(JNIEnv*e,jclass,jbyteArray d){if(!V)return;auto b=std::make_shared<std::vector<uint8_t>>(bytes(e,d));V->post([=]{if(!V->s.loadSeats(b->data(),b->size()))LOGE("seat file");});}
JN(void,room)(JNIEnv*e,jclass,jbyteArray d,jint seat){if(!V)return;auto b=std::make_shared<std::vector<uint8_t>>(bytes(e,d));V->post([=]{if(!V->s.loadRoom(b->data(),b->size(),seat))LOGE("room file");V->cnt=V->bad=0;V->steady.newRoom();V->log.frames=V->log.late=0;});}
// The gentler way to keep up, for the original Quest: it starts from full quality each time it is switched on.
JN(void,steady)(JNIEnv*,jclass,jboolean on){if(V)V->post([=]{Vr&v=*V;if(!v.first||v.wantSteady==(bool)on)return;v.wantSteady=on;v.steady=Quality();v.rs=1;v.s.Q=1;v.cnt=v.bad=0;v.log.frames=v.log.late=0;v.applyFoveation();});}
JN(void,trial)(JNIEnv*,jclass,jint id,jboolean on){if(V)V->post([=]{if(on)V->trial.start(id,V->clock(),V->log.failed);else V->trial.cancel(id);});}
JN(void,seat)(JNIEnv*,jclass,jint i){if(V)V->post([=]{V->s.goSeat(i);});}
JN(void,tablet)(JNIEnv*e,jclass,jint i,jobject bmp,jfloat w){
  if(!V)return;AndroidBitmapInfo in;void*p=nullptr;if(AndroidBitmap_getInfo(e,bmp,&in)<0||AndroidBitmap_lockPixels(e,bmp,&p)<0)return;auto b=std::make_shared<std::vector<uint8_t>>(in.width*in.height*4);
  for(uint32_t y=0;y<in.height;y++)memcpy(&(*b)[y*in.width*4],(uint8_t*)p+y*in.stride,in.width*4);AndroidBitmap_unlockPixels(e,bmp);int W=in.width,H=in.height;V->post([=]{V->s.setTablet(i,W,H,b->data(),true);V->s.tab[i].w=w;V->s.tab[i].h=w*H/W;});}
JN(void,showTablet)(JNIEnv*,jclass,jint i,jboolean on){if(V)V->post([=]{V->s.tab[i].show=on;});}
JN(void,options)(JNIEnv*,jclass,jint size,jint mode,jint sides,jint rumble,jboolean autoLights,jfloat dim,jfloat room,jfloat warm,jboolean sharp){if(V)V->post([=]{Scene&s=V->s;s.size=size;s.mode=mode;s.sides=sides;s.rumble=rumble;s.autoLights=autoLights;s.dim=dim;s.roomDim=room;s.warm=warm;s.sharp=sharp;});}
JN(void,playing)(JNIEnv*,jclass,jboolean on,jboolean film){if(V)V->post([=]{V->s.playing=on;V->s.picture3d=film;});}
JN(void,sleepFade)(JNIEnv*,jclass,jfloat v){if(V)V->post([=]{V->s.sleep=v;});}
JN(void,bass)(JNIEnv*,jclass,jfloat l,jfloat r){if(V){V->bassL=l;V->bassR=r;}}
JN(void,recenter)(JNIEnv*,jclass,jboolean lie){if(V){V->wantLie=lie;V->wantCenter=true;}}
JN(void,tick)(JNIEnv*,jclass,jint strong){if(V)V->wantTick=strong;}
JN(void,guest)(JNIEnv*,jclass,jint i,jboolean on,jint seat,jfloat x,jfloat y,jfloat z,jfloat r,jfloat g,jfloat b,jint style,jint pose){if(V)V->post([=]{V->s.setGuest(i,on,seat,{x,y,z},{r,g,b},style,pose);});}
JN(void,guestTag)(JNIEnv*e,jclass,jint i,jobject bmp){
  if(!V)return;AndroidBitmapInfo in;void*p=nullptr;if(AndroidBitmap_getInfo(e,bmp,&in)<0||AndroidBitmap_lockPixels(e,bmp,&p)<0)return;auto b=std::make_shared<std::vector<uint8_t>>(in.width*in.height*4);
  for(uint32_t y=0;y<in.height;y++)memcpy(&(*b)[y*in.width*4],(uint8_t*)p+y*in.stride,in.width*4);AndroidBitmap_unlockPixels(e,bmp);int W=in.width,H=in.height;V->post([=]{V->s.setTag(i,W,H,b->data());});}
JN(void,guestSays)(JNIEnv*,jclass,jint i,jboolean arm,jfloat sec){if(V)V->post([=]{V->s.wave(i,arm,sec);});}
JN(void,guestBusy)(JNIEnv*,jclass,jint i,jboolean on){if(V)V->post([=]{if(i>=0&&i<Scene::GUESTS)V->s.guest[i].browsing=on;});}
JN(void,people)(JNIEnv*e,jclass,jbyteArray d){if(!V)return;auto b=std::make_shared<std::vector<uint8_t>>(bytes(e,d));V->post([=]{if(!V->s.loadPeople(b->data(),b->size()))LOGE("people file");});}
JN(void,crowd)(JNIEnv*,jclass,jint n){if(V)V->post([=]{V->s.crowd=n;});}
JN(void,posture)(JNIEnv*,jclass,jfloat up,jfloat back){if(V)V->post([=]{V->posture({0,up,back});});}
JN(void,look)(JNIEnv*,jclass,jfloat contrast,jfloat colour,jint curve,jfloat lift){if(V)V->post([=]{V->contrast=contrast;V->colour=colour;V->s.curveMode=curve;V->s.lift=lift;});}
JN(void,hoverSeat)(JNIEnv*,jclass,jint i){if(V)V->post([=]{V->s.hoverSeat=i;});}
JN(void,pointing)(JNIEnv*,jclass,jint hand,jboolean panel,jboolean ticks){if(V)V->post([=]{if(hand>=0)V->ctl.active=hand&1;V->ctl.panel=panel;V->ticks=ticks;});}
JN(void,noteButton)(JNIEnv*,jclass,jboolean on){if(V)V->post([=]{V->ctl.noteOn=on;});}
JN(void,tabletsHome)(JNIEnv*,jclass){if(V)V->post([=]{for(bool&m:V->ctl.moved)m=false;V->ctl.alone=false;V->placeTablets();});}
JN(void,names)(JNIEnv*,jclass,jint m){if(V)V->post([=]{V->s.names=m;});}
