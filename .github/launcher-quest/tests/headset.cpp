// Runs xr.cpp's frame loop against a pretend headset that fails on purpose.
#include "xr.cpp"
static int nAcq[2],nWait[2],nRel[2],failAcq=-1,failWait=-1,begins,ends,layers,eyesOk=1;static bool orient=true,pos=true,failBegin=false,render=true,notFocused=false;static float trigV=0;static XrTime T0=1000000000;static int gap=1;static V3 headP{0,1.6f,0};static V3 sent[2];static int held[2];static bool wrong=false;
static std::string evs;static int stops;
template<class F>static void jn(F&f,void*p){f=(F)p;}
static XrPosef hp(float dx){XrPosef p{};p.orientation.w=orient?1:0;if(pos)p.position={headP.x+dx,headP.y,headP.z};else p.position={NAN,NAN,NAN};return p;}
static JNINativeInterface_ tbl{};static JNIEnv_ je;
static void JNICALL vV(JNIEnv*,jclass,jmethodID m,va_list a){long id=(long)m;if(id==3){int t=va_arg(a,int),k=va_arg(a,int);if(k)evs+="p"+std::to_string(t)+"."+std::to_string(k)+" ";}if(id==6){int c=va_arg(a,int);if(c!=5)evs+="say"+std::to_string(c)+" ";}}
static jboolean JNICALL bV(JNIEnv*,jclass,jmethodID,va_list){return 0;}
static jstring JNICALL ns(JNIEnv*,const char*){return nullptr;}static void JNICALL dl(JNIEnv*,jobject){}static jboolean JNICALL ec(JNIEnv*){return 0;}
int main(int,char**arg){
  tbl.CallStaticVoidMethodV=vV;tbl.CallStaticBooleanMethodV=bV;tbl.NewStringUTF=ns;tbl.DeleteLocalRef=dl;tbl.ExceptionCheck=ec;je.functions=&tbl;
  Vr*v=V=new Vr;v->env=&je;v->mPointer=(jmethodID)3;v->mButton=(jmethodID)4;v->mStick=(jmethodID)5;v->mState=(jmethodID)6;v->run=true;v->wire();v->ses=(XrSession)1;v->set=(XrActionSet)1;v->aHap=(XrAction)9;v->aTrig=(XrAction)3;v->local=(XrSpace)1;v->head=(XrSpace)2;v->hand[1].aim=(XrSpace)4;v->hand[1].hold=(XrSpace)4;
  auto&x=v->x;
  x.WaitFrame=[](XrSession,const XrFrameWaitInfo*,XrFrameState*f){T0+=13888889LL*gap;f->predictedDisplayTime=T0;f->predictedDisplayPeriod=13888889;f->shouldRender=render;return XR_SUCCESS;};
  x.BeginFrame=[](XrSession,const XrFrameBeginInfo*){if(failBegin)return XR_ERROR_RUNTIME_FAILURE;begins++;return XR_SUCCESS;};
  x.EndFrame=[](XrSession,const XrFrameEndInfo*e){ends++;layers=e->layerCount;if(layers){if(held[0]||held[1])wrong=true;auto*l=(const XrCompositionLayerProjection*)e->layers[0];for(int i=0;i<2;i++)sent[i]={l->views[i].pose.position.x,l->views[i].pose.position.y,l->views[i].pose.position.z};}return XR_SUCCESS;};
  x.AcquireSwapchainImage=[](XrSwapchain s,const XrSwapchainImageAcquireInfo*,uint32_t*i){int k=(long)s-1;nAcq[k]++;if(failAcq==k)return XR_ERROR_RUNTIME_FAILURE;if(held[k])wrong=true;held[k]=1;*i=0;return XR_SUCCESS;};
  x.WaitSwapchainImage=[](XrSwapchain s,const XrSwapchainImageWaitInfo*){int k=(long)s-1;nWait[k]++;if(held[k]!=1)wrong=true;if(failWait==k){return (XrResult)XR_TIMEOUT_EXPIRED;}held[k]=2;return XR_SUCCESS;};
  x.ReleaseSwapchainImage=[](XrSwapchain s,const XrSwapchainImageReleaseInfo*){int k=(long)s-1;if(held[k]!=2)wrong=true;held[k]=0;nRel[k]++;return XR_SUCCESS;};
  x.LocateSpace=[](XrSpace s,XrSpace,XrTime,XrSpaceLocation*l){l->pose=hp(0);l->locationFlags=(orient?1:0)|(pos?2:0);if((long)s==4){l->pose.position={.2f,1.3f,-.25f};l->locationFlags=3;l->pose.orientation={0,0,0,1};}return XR_SUCCESS;};
  x.LocateViews=[](XrSession,const XrViewLocateInfo*,XrViewState*st,uint32_t,uint32_t*n,XrView*w){*n=2;st->viewStateFlags=(orient?1:0)|(pos?2:0);for(int i=0;i<2;i++){w[i].pose=hp(i?.032f:-.032f);w[i].fov={-.8f,.8f,.8f,-.8f};}return XR_SUCCESS;};
  x.SyncActions=[](XrSession,const XrActionsSyncInfo*){return notFocused?(XrResult)XR_SESSION_NOT_FOCUSED:XR_SUCCESS;};
  x.GetActionStateFloat=[](XrSession,const XrActionStateGetInfo*g,XrActionStateFloat*f){f->isActive=1;f->currentState=(long)g->action==3&&g->subactionPath==2?trigV:0;return XR_SUCCESS;};
  x.GetActionStateBoolean=[](XrSession,const XrActionStateGetInfo*,XrActionStateBoolean*){return XR_SUCCESS;};x.GetActionStateVector2f=[](XrSession,const XrActionStateGetInfo*,XrActionStateVector2f*){return XR_SUCCESS;};
  x.ApplyHapticFeedback=[](XrSession,const XrHapticActionInfo*,const XrHapticBaseHeader*){return XR_SUCCESS;};x.StopHapticFeedback=[](XrSession,const XrHapticActionInfo*){stops++;return XR_SUCCESS;};
  v->hand[0].path=1;v->hand[1].path=2;
  // graphics, as test.cpp does it
  auto gp=(EGLDisplay(*)(EGLenum,void*,const EGLint*))eglGetProcAddress("eglGetPlatformDisplayEXT");EGLDisplay d=gp(0x31DD,EGL_DEFAULT_DISPLAY,nullptr);eglInitialize(d,0,0);eglBindAPI(EGL_OPENGL_ES_API);EGLint ca[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_ES3_BIT,EGL_SURFACE_TYPE,0,EGL_NONE};EGLConfig cf;EGLint n;eglChooseConfig(d,ca,&cf,1,&n);eglMakeCurrent(d,0,0,eglCreateContext(d,cf,0,CTX));
  if(!v->s.init()){puts(v->s.error.c_str());return 1;}
  for(int i=0;i<2;i++){Eye&e=v->eye[i];e.sc=(XrSwapchain)(long)(i+1);e.w=e.h=128;e.img.assign(1,{});GLuint t;glGenTextures(1,&t);glBindTexture(GL_TEXTURE_2D,t);glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,128,128);e.img[0].image=t;e.good.assign(1,0);glGenFramebuffers(1,&e.fbo);glGenRenderbuffers(1,&e.depth);glBindRenderbuffer(GL_RENDERBUFFER,e.depth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,128,128);glBindFramebuffer(GL_FRAMEBUFFER,e.fbo);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,e.depth);}
  FILE*f=fopen(arg[1],"rb");std::vector<uint8_t> b(3000000);size_t z=fread(b.data(),1,b.size(),f);v->s.loadRoom(b.data(),z,0);
  auto go=[&](int k){while(k--)v->frame();};int bad=0;auto ck=[&](const char*w,bool ok){printf("%s %s\n",ok?"ok  ":"BAD ",w);bad+=!ok;};
  v->focused=true;v->state=XR_SESSION_STATE_FOCUSED;v->first=true;go(60);ck("normal frames: one layer, no trouble",layers==1&&!v->log.failed&&!wrong&&begins==ends);
  failAcq=1;go(5);ck("the right eye's image fails: nothing is shown rather than one eye",layers==0&&!wrong&&v->log.failed==5);failAcq=-1;go(3);ck("and it recovers",layers==1&&!wrong);
  failWait=0;int a0=nAcq[0];go(5);ck("an image that isn't ready is waited for again, not taken twice",layers==0&&!wrong&&nAcq[0]-a0==1);failWait=-1;go(2);ck("and it recovers",layers==1);
  pos=false;go(5);ck("dark room, position lost: the film goes on from the same spot",layers==1&&fabsf(sent[0].y-1.6f)<.01f&&fabsf(sent[1].x-sent[0].x-.064f)<.001f);pos=true;
  orient=false;go(3);ck("direction lost: no picture from a wrong pose",layers==0);orient=true;go(3);ck("and it returns",layers==1);
  auto&tb=v->s.tab[0];tb.show=true;tb.w=.92f;tb.h=.69f;tb.m=trs(.2f,.9f,-1.2f,0,0);go(40);evs.clear();trigV=1;go(3);stops=0;bool down=evs.find("p0.1")!=std::string::npos;evs.clear();v->focused=false;v->release();go(5);ck("the system menu opens during a drag: cancelled at once, vibration stopped",down&&evs=="p0.4 "&&stops==2);
  v->focused=true;evs.clear();go(20);ck("back with the trigger still held: no click",evs.empty());trigV=0;go(3);trigV=1;go(2);ck("a new press counts",evs.find("p0.1")!=std::string::npos);trigV=0;go(3);
  trigV=1;go(3);evs.clear();notFocused=true;go(3);ck("controllers stop answering: the press is cancelled",evs=="p0.4 ");notFocused=false;trigV=0;go(3);
  failBegin=true;int e0=ends;go(3);ck("a frame that didn't begin isn't ended",ends==e0);failBegin=false;go(2);ck("and it recovers",layers==1);
  v->s.fade=1;v->wantSteady=true;v->steady=Quality();auto eq=[&](int k,bool late){for(int i=0;i<k;i++){gap=late&&i%8==0?2:1;v->frame();}gap=1;};eq(150,true);ck("steady: late frames lower the room detail first",v->s.Q==0&&v->rs==1);eq(300,true);ck("then sharpness",v->rs<1);int lv=v->steady.level;eq(144*14,false);ck("and it comes back by itself",v->steady.level<lv);
  failAcq=0;evs.clear();go(400);ck("no picture for five seconds: it says so and stops",!v->run&&evs.find("say-1")!=std::string::npos);
  printf(bad?"%d BAD\n":"all good\n",bad);return bad;}
