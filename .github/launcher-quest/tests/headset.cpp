// Runs xr.cpp's frame loop against a pretend headset that fails on purpose.
#include "xr.cpp"
static int nAcq[2],nWait[2],nRel[2],failAcq=-1,failWait=-1,begins,ends,layers,eyesOk=1;static bool orient=true,pos=true,failBegin=false,render=true,notFocused=false;static float trigV=0;static XrTime T0=1000000000;static int gap=1;static V3 headP{0,1.6f,0};static V3 sent[2];static int held[2];static bool wrong=false;static std::string calls;static double now=0;static XrResult rAcq=XR_ERROR_RUNTIME_FAILURE,rWait=(XrResult)XR_TIMEOUT_EXPIRED,rRel=XR_ERROR_RUNTIME_FAILURE,rEnd=XR_SUCCESS,rFw=XR_SUCCESS,rBegin=XR_ERROR_RUNTIME_FAILURE;static int failRel=-1,made=0,gone=0;static bool headPos=true,eyePos=true,tracked=true,blankMs=false;static GLuint shared[2];
static std::string id(XrSwapchain s){return std::to_string(((long)s-1)%2);}
static std::string evs,word,news;static int stops;
template<class F>static void jn(F&f,void*p){f=(F)p;}
static XrPosef hp(float dx){XrPosef p{};p.orientation.w=orient?1:0;if(pos&&(dx?eyePos:headPos))p.position={headP.x+dx,headP.y,headP.z};else p.position={NAN,NAN,NAN};return p;}
static JNINativeInterface_ tbl{};static JNIEnv_ je;
static void JNICALL vV(JNIEnv*,jclass,jmethodID m,va_list a){long id=(long)m;if(id==3){int t=va_arg(a,int),k=va_arg(a,int);if(k)evs+="p"+std::to_string(t)+"."+std::to_string(k)+" ";}if(id==6){int c=va_arg(a,int);if(c==7)news=word;else if(c!=5)evs+="say"+std::to_string(c)+(c==6?word:"")+" ";}}
static jboolean JNICALL bV(JNIEnv*,jclass,jmethodID,va_list){return 0;}
static jstring JNICALL ns(JNIEnv*,const char*t){word=t;return nullptr;}static void JNICALL dl(JNIEnv*,jobject){}static jboolean JNICALL ec(JNIEnv*){return 0;}
int main(int,char**arg){
  tbl.CallStaticVoidMethodV=vV;tbl.CallStaticBooleanMethodV=bV;tbl.NewStringUTF=ns;tbl.DeleteLocalRef=dl;tbl.ExceptionCheck=ec;je.functions=&tbl;
  Vr*v=V=new Vr;v->env=&je;v->mPointer=(jmethodID)3;v->mButton=(jmethodID)4;v->mStick=(jmethodID)5;v->mState=(jmethodID)6;v->run=true;v->wire();v->ses=(XrSession)1;v->set=(XrActionSet)1;v->aHap=(XrAction)9;v->aTrig=(XrAction)3;v->local=(XrSpace)1;v->head=(XrSpace)2;v->hand[1].aim=(XrSpace)4;v->hand[1].hold=(XrSpace)4;
  auto&x=v->x;
  x.WaitFrame=[](XrSession,const XrFrameWaitInfo*,XrFrameState*f){calls+="w ";now+=.0138889;if(XR_FAILED(rFw))return rFw;T0+=13888889LL*gap;f->predictedDisplayTime=T0;f->predictedDisplayPeriod=13888889;f->shouldRender=render;return XR_SUCCESS;};
  x.BeginFrame=[](XrSession,const XrFrameBeginInfo*){calls+="b ";if(failBegin)return rBegin;begins++;return XR_SUCCESS;};
  x.EndFrame=[](XrSession,const XrFrameEndInfo*e){calls+="e ";ends++;layers=e->layerCount;if(XR_FAILED(rEnd))return rEnd;if(layers){if(held[0]||held[1])wrong=true;auto*l=(const XrCompositionLayerProjection*)e->layers[0];for(int i=0;i<2;i++)sent[i]={l->views[i].pose.position.x,l->views[i].pose.position.y,l->views[i].pose.position.z};}return rEnd;};
  x.AcquireSwapchainImage=[](XrSwapchain s,const XrSwapchainImageAcquireInfo*,uint32_t*i){int k=((long)s-1)%2;calls+="A"+id(s)+" ";nAcq[k]++;if(failAcq==k)return rAcq;if(held[k])wrong=true;held[k]=1;*i=0;return XR_SUCCESS;};
  x.WaitSwapchainImage=[](XrSwapchain s,const XrSwapchainImageWaitInfo*){int k=((long)s-1)%2;calls+="W"+id(s)+" ";nWait[k]++;if(held[k]!=1)wrong=true;if(failWait==k)return rWait;held[k]=2;return XR_SUCCESS;};
  x.ReleaseSwapchainImage=[](XrSwapchain s,const XrSwapchainImageReleaseInfo*){int k=((long)s-1)%2;calls+="R"+id(s)+" ";if(held[k]!=2)wrong=true;if(failRel==k)return rRel;held[k]=0;nRel[k]++;return XR_SUCCESS;};
  x.LocateSpace=[](XrSpace s,XrSpace,XrTime,XrSpaceLocation*l){l->pose=hp(0);l->locationFlags=(orient?1:0)|(pos&&headPos?2:0)|(pos&&headPos&&tracked?8:0);if((long)s==4){l->pose.position={.2f,1.3f,-.25f};l->locationFlags=3;l->pose.orientation={0,0,0,1};}return XR_SUCCESS;};
  x.LocateViews=[](XrSession,const XrViewLocateInfo*,XrViewState*st,uint32_t,uint32_t*n,XrView*w){*n=2;st->viewStateFlags=(orient?1:0)|(pos&&eyePos?2:0)|(pos&&eyePos&&tracked?8:0);for(int i=0;i<2;i++){w[i].pose=hp(i?.032f:-.032f);w[i].fov={-.8f,.8f,.8f,-.8f};}return XR_SUCCESS;};
  x.SyncActions=[](XrSession,const XrActionsSyncInfo*){return notFocused?(XrResult)XR_SESSION_NOT_FOCUSED:XR_SUCCESS;};
  x.GetActionStateFloat=[](XrSession,const XrActionStateGetInfo*g,XrActionStateFloat*f){f->isActive=1;f->currentState=(long)g->action==3&&g->subactionPath==2?trigV:0;return XR_SUCCESS;};
  x.GetActionStateBoolean=[](XrSession,const XrActionStateGetInfo*,XrActionStateBoolean*){return XR_SUCCESS;};x.GetActionStateVector2f=[](XrSession,const XrActionStateGetInfo*,XrActionStateVector2f*){return XR_SUCCESS;};
  x.ApplyHapticFeedback=[](XrSession,const XrHapticActionInfo*,const XrHapticBaseHeader*){return XR_SUCCESS;};x.StopHapticFeedback=[](XrSession,const XrHapticActionInfo*){stops++;return XR_SUCCESS;};
  x.EnumerateViewConfigurationViews=[](XrInstance,XrSystemId,XrViewConfigurationType,uint32_t,uint32_t*n,XrViewConfigurationView*w){*n=2;for(int i=0;i<2;i++)w[i].recommendedImageRectWidth=w[i].recommendedImageRectHeight=128;return XR_SUCCESS;};
  x.EnumerateSwapchainFormats=[](XrSession,uint32_t,uint32_t*n,int64_t*f){*n=1;if(f)*f=GL_RGBA8;return XR_SUCCESS;};
  x.CreateSwapchain=[](XrSession,const XrSwapchainCreateInfo*,XrSwapchain*s){held[made%2]=0;*s=(XrSwapchain)(long)(++made);calls+="+ ";return XR_SUCCESS;};x.DestroySwapchain=[](XrSwapchain){gone++;calls+="- ";return XR_SUCCESS;};
  x.EnumerateSwapchainImages=[](XrSwapchain s,uint32_t c,uint32_t*n,XrSwapchainImageBaseHeader*h){*n=1;if(c)((XrSwapchainImageOpenGLESKHR*)h)->image=shared[((long)s-1)%2];return XR_SUCCESS;};
  v->hand[0].path=1;v->hand[1].path=2;
  // graphics, as test.cpp does it
  auto gp=(EGLDisplay(*)(EGLenum,void*,const EGLint*))eglGetProcAddress("eglGetPlatformDisplayEXT");EGLDisplay dp=gp(0x31DD,EGL_DEFAULT_DISPLAY,nullptr);eglInitialize(dp,0,0);eglBindAPI(EGL_OPENGL_ES_API);EGLint ca[]={EGL_RENDERABLE_TYPE,EGL_OPENGL_ES3_BIT,EGL_SURFACE_TYPE,0,EGL_NONE};EGLConfig cf;EGLint n;eglChooseConfig(dp,ca,&cf,1,&n);eglMakeCurrent(dp,0,0,eglCreateContext(dp,cf,0,CTX));
  if(!v->s.init()){puts(v->s.error.c_str());return 1;}
  for(GLuint&t:shared){glGenTextures(1,&t);glBindTexture(GL_TEXTURE_2D,t);glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,128,128);}
  if(!v->initSwap()){puts("no eyes");return 1;}v->clock=[]{return now;};
  FILE*f=fopen(arg[1],"rb");std::vector<uint8_t> b(3000000);size_t z=fread(b.data(),1,b.size(),f);v->s.loadRoom(b.data(),z,0);
  auto go=[&](int k){while(k--)v->frame();};int bad=0;auto ck=[&](const char*w,bool ok){printf("%s %s\n",ok?"ok  ":"BAD ",w);bad+=!ok;};
  auto at=[&](const char*w,const std::string&want){std::string g=calls;while(!g.empty()&&g.back()==' ')g.pop_back();bool ok=g==want;if(!ok)bad++;printf("%s %s%s\n",ok?"ok  ":"BAD ",w,ok?"":(": wanted ["+want+"], got ["+g+"]").c_str());calls.clear();};
  const std::string good="w b A0 W0 R0 A1 W1 R1 e";
  v->focused=true;v->state=XR_SESSION_STATE_FOCUSED;v->first=true;go(60);ck("normal frames: one layer, no trouble",layers==1&&!v->log.failed&&!wrong&&begins==ends);calls.clear();go(1);at("in the right order",good);
  puts("-- whose the eye images are");
  failWait=0;rWait=(XrResult)XR_TIMEOUT_EXPIRED;go(2);failWait=-1;go(1);at("not ready yet: waited for again, never drawn in, handed back or taken twice","w b A0 W0 e w b W0 e w b W0 R0 A1 W1 R1 e");ck("and the picture is back",layers==1&&!wrong);
  failWait=1;rWait=XR_ERROR_RUNTIME_FAILURE;go(3);failWait=-1;at("a real error while waiting: the eye is left alone, then made anew","w b A0 W0 R0 A1 W1 e w b - - + + A0 W0 R0 A1 W1 e w b A0 W0 R0 e");now+=1;calls.clear();go(1);at("no sooner than a second later again","w b - - + + A0 W0 R0 A1 W1 R1 e");
  now+=1;failRel=0;go(3);failRel=-1;at("handing back fails: no second try, no new take, no picture","w b A0 W0 R0 e w b - - + + A0 W0 R0 e w b e");ck("nothing was shown",layers==0);now+=1;go(1);ck("and it recovers",layers==1&&!wrong);calls.clear();
  {now+=1;v->fbMs=[](GLenum t,GLenum a,GLenum tt,GLuint x_,GLint l,GLsizei){static GLuint none=0;if(!none){glGenTextures(1,&none);glBindTexture(GL_TEXTURE_2D,none);}glFramebufferTexture2D(t,a,tt,blankMs&&x_==shared[1]?none:x_,l);};v->eye[1].good[0]=0;blankMs=true;go(1);ck("smooth edges fail on the second eye: both go on without them",layers==1&&!v->fbMs&&!wrong);calls.clear();go(1);at("from the next frame on as usual",good);}
  {now+=1;GLuint t;glGenTextures(1,&t);glBindTexture(GL_TEXTURE_2D,t);int had=v->log.failed;v->eye[1].img[0].image=t;v->eye[1].good[0]=0;failRel=1;calls.clear();go(2);failRel=-1;at("an image that can't be drawn in, and can't be handed back either","w b A0 W0 R0 A1 W1 R1 e w b - - + + A0 W0 R0 A1 W1 R1 e");ck("both faults were seen",v->log.failed-had>=3);now+=1;go(1);ck("and it recovers",layers==1);}
  puts("-- when to give up");
  auto fresh=[&]{now+=1;v->run=true;v->ended=v->gone=false;v->patience=Patience();evs.clear();go(3);calls.clear();evs.clear();};
  auto until=[&]{double a=now;for(int i=0;i<2000&&v->run;i++)v->frame();return now-a;};
  fresh();rEnd=XR_ERROR_RUNTIME_FAILURE;double d=until();ck("every finished frame is refused: it stops after five seconds",!v->run&&d>4.9&&d<5.1&&evs.find("say-1")!=std::string::npos);rEnd=XR_SUCCESS;
  fresh();rFw=XR_ERROR_RUNTIME_FAILURE;d=until();ck("waiting for a frame keeps failing: the same",!v->run&&d>4.9&&d<5.1);rFw=XR_SUCCESS;
  fresh();failBegin=true;int e0=ends;d=until();ck("starting one keeps failing: the same, and none is ended",!v->run&&d>4.9&&d<5.1&&ends==e0);failBegin=false;
  fresh();for(int i=0;i<2000&&v->run;i++){rEnd=i%3==0?XR_ERROR_RUNTIME_FAILURE:XR_SUCCESS;failWait=i%3?1:-1;v->frame();}ck("eye and end failures mixed: it stops too",!v->run);rEnd=XR_SUCCESS;failWait=-1;
  fresh();for(int k=0;k<4;k++){rEnd=XR_ERROR_RUNTIME_FAILURE;go(280);rEnd=XR_SUCCESS;go(1);}ck("one good frame between bursts starts the count again",v->run);
  fresh();render=false;go(3000);ck("hidden for long: no fault",v->run&&layers==0);render=true;go(2);orient=false;go(3000);ck("direction lost for long: no fault either",v->run);orient=true;go(2);ck("and the picture returns",layers==1);
  fresh();rEnd=XR_ERROR_SESSION_LOST;go(1);ck("the session is lost: it leaves at once",!v->run&&evs=="say2 ");rEnd=XR_SUCCESS;
  fresh();failAcq=0;rAcq=XR_ERROR_SESSION_LOST;go(1);at("lost in the middle of a frame: nothing more is asked","w b A0");ck("and it leaves",!v->run);failAcq=-1;rAcq=XR_ERROR_RUNTIME_FAILURE;
  fresh();rEnd=(XrResult)XR_SESSION_LOSS_PENDING;go(1);ck("the session is about to end: that frame is finished, then it leaves",!v->run&&evs=="say2 "&&calls==good+" ");rEnd=XR_SUCCESS;
  puts("-- finding its way");
  fresh();auto&L=v->log;L.place=L.turn=L.guess=Lapse();pos=false;go(5);ck("dark room, place lost: the film goes on from the same spot",layers==1&&fabsf(sent[0].y-1.6f)<.01f&&fabsf(sent[1].x-sent[0].x-.064f)<.001f);ck("no word about it yet",evs.empty());go(72*4);ck("after three seconds a word, once",evs=="say6dark ");
  go(72*116);ck("two minutes: still playing, one time, 120 seconds",layers==1&&v->run&&evs=="say6dark "&&L.place.times==1&&fabs(L.place.seconds-120)<1);evs.clear();pos=true;go(3);ck("back in the same spot: nothing to say",evs.empty()&&layers==1);
  pos=false;go(80);headP.x+=.6f;pos=true;go(3);ck("back somewhere else: how to face the screen",evs=="say6moved "&&L.place.times==2);headP.x-=.6f;go(2);evs.clear();
  headPos=false;headP.x=.1f;go(300);ck("only the head's place is missing: the eyes' own is used, no word",fabsf(sent[0].x-.068f)<.001f&&evs.empty()&&L.place.times==3);headPos=true;go(2);
  eyePos=false;headP.x=.2f;go(300);ck("only the eyes' place is missing: worked out from the head, and counted",fabsf(sent[0].x-.168f)<.001f&&evs.empty()&&L.place.times==4);eyePos=true;headP.x=0;go(2);
  double g0=L.guess.seconds;tracked=false;go(144);tracked=true;ck("a place the headset only estimates is counted apart",fabs(L.guess.seconds-g0-2)<.1&&L.place.times==4);
  orient=false;go(72);ck("direction lost: no picture from a wrong pose, one time, one second",layers==0&&L.turn.times==1&&fabs(L.turn.seconds-1)<.1);orient=true;go(3);ck("and it returns",layers==1);
  v->centered=false;v->lastHead=V3{};pos=false;go(5);ck("started in the dark: there is a picture",layers==1&&v->rough);evs.clear();headP.z=-1;pos=true;go(2);{M4 h=mul(v->base,poseM(hp(0)));ck("once the place is known the seat is put right, without a word",!v->rough&&fabsf(h.m[14])<.01f&&evs.empty());}headP.z=0;v->centered=false;go(3);
  puts("-- interruptions");stops=0;
  auto&tb=v->s.tab[0];tb.show=true;tb.w=.92f;tb.h=.69f;tb.m=trs(.2f,.9f,-1.2f,0,0);go(40);evs.clear();trigV=1;go(3);stops=0;bool down=evs.find("p0.1")!=std::string::npos;evs.clear();v->focused=false;v->release();go(5);ck("the system menu opens during a drag: cancelled at once, vibration stopped",down&&evs=="p0.4 "&&stops==2);
  v->focused=true;evs.clear();go(20);ck("back with the trigger still held: no click",evs.empty());trigV=0;go(3);trigV=1;go(2);ck("a new press counts",evs.find("p0.1")!=std::string::npos);trigV=0;go(3);
  trigV=1;go(3);evs.clear();notFocused=true;go(3);ck("controllers stop answering: the press is cancelled",evs=="p0.4 ");notFocused=false;trigV=0;go(3);
  v->s.fade=1;v->wantSteady=true;v->steady=Quality();auto eq=[&](int k,bool late){for(int i=0;i<k;i++){gap=late&&i%8==0?2:1;v->frame();}gap=1;};eq(150,true);ck("steady: late frames lower the room detail first",v->s.Q==0&&v->rs==1);eq(300,true);ck("then sharpness",v->rs<1);int lv=v->steady.level;eq(144*14,false);ck("and it comes back by itself",v->steady.level<lv);
  {int lv2=v->steady.level,fr=L.frames;v->focused=false;eq(400,true);ck("frames behind the headset's own menu don't count",v->steady.level==lv2&&L.frames==fr);v->focused=true;}
  puts("-- the 60-second check");
  for(int hz:{72,60,48}){Trial t;double n=100;t.start(1,n,0);int k=0;while(!t.done&&k<99999){n+=1./hz;t.step(n,true,true,false,false,false,100,1,0);k++;}char w[99];snprintf(w,sizeof w,"%d pictures a second: 60 seconds, %d pictures, no freeze",hz,t.frames);ck(w,fabs(t.active-60)<1e-9&&fabs(t.elapsed-60)<.05&&abs(t.frames-60*hz)<=1&&!t.freezes);}
  for(int hz:{72,60,48}){Trial t;double n=0;t.start(1,n,0);while(!t.done){n+=1./hz;t.step(n,n<20||n>=30,true,false,false,false,100,1,0);}char w[99];snprintf(w,sizeof w,"%d a second with a 10-second pause: 60 seconds in 70",hz);ck(w,t.active==60&&fabs(t.elapsed-70)<.1&&!t.freezes);}
  {Trial t;double n=0;t.start(1,n,0);while(!t.done){n+=1./72;t.step(n,true,false,false,false,false,100,1,0);}ck("no picture at all: it still ends, as one freeze of 60 seconds",!t.frames&&t.freezes==1&&fabs(t.frozen-60)<.1);}
  {Trial t;double n=0;t.start(1,n,0);for(int i=0;i<72*10;i++)t.step(n+=1./72,true,true,false,false,false,100,1,0);t.step(n+=3,true,true,true,false,false,100,1,0);ck("three seconds without a turn of the loop: a freeze, not a clean run",t.freezes==1&&fabs(t.frozen-3)<.02&&fabs(t.active-13)<.05);
   t.pause();t.step(n+=100,true,true,false,false,false,100,1,0);ck("headset off for 100 seconds: none of it counts",t.freezes==1&&t.active<13.1&&t.elapsed>112);}
  {Trial t;t.start(1,0,500);double n=0;auto st=[&](bool on,int f){t.step(n+=.1,on,true,false,false,false,100,1,f);};st(true,500);st(true,502);st(true,1);ck("the count of faults starts over: 2 and 1 are 3",t.failed==3);st(false,9);st(true,9);st(true,9);ck("faults while paused don't count",t.failed==3);}
  {Trial t;t.start(1,0,0);double n=0;auto st=[&](bool on,bool gone,int sharp){t.step(n+=.1,on,true,false,gone,false,sharp,1,0);};st(true,false,100);st(true,true,100);st(false,true,70);st(true,true,86);st(true,true,86);st(true,false,86);ck("lost places and sharpness only while it counts",t.place.times==2&&fabs(t.place.seconds-.2)<1e-6&&t.from==100&&t.to==86&&t.lowest==86&&t.changes==1);}
  {Trial t;t.start(1,0,0);ck("nothing measured yet: unavailable, not 0",t.drawing()<0&&t.thinking()<0);t.step(.1,true,true,false,false,false,100,1,0);t.sample(-1,4);t.sample(-1,-1);t.sample(-1,8);ck("processor 4, missing, 8 is 6 without the graphics chip",t.thinking()==6&&t.drawing()<0);}
  {fresh();go(2);v->s.fade=1;v->s.playing=true;v->focused=true;news.clear();int f0=v->log.frames;v->trial.start(7,now,v->log.failed);go(72*20);bool mid=news.rfind("7|0|",0)==0;v->s.playing=false;go(720);v->s.playing=true;int k=0;while(v->trial.on&&k++<9999)v->frame();
   ck("through the whole frame loop, with a 10-second pause",mid&&v->trial.done&&news.rfind("7|1|60.0|70.",0)==0&&abs(v->trial.frames-60*72)<4&&!v->trial.freezes);
   v->trial.start(8,now,v->log.failed);go(100);v->trial.cancel(7);ck("taking back an older check leaves this one",v->trial.on);rFw=XR_ERROR_RUNTIME_FAILURE;go(72);rFw=XR_SUCCESS;go(3);ck("a second of failed frames is a freeze with faults",v->trial.freezes==1&&v->trial.failed==72);v->trial.cancel(8);news.clear();go(100);ck("taken back: no more news",news.empty());}
  puts("-- friends' names and the film");
  {fresh();go(2);Scene&S=v->s;S.fade=1;std::vector<uint8_t> px(640*240*4,255);V3 me=S.room->seat(S.seat);float w,h,y,z,c;S.screenSize(w,h,y,z,c);
   auto put=[&](int i,V3 at){S.setGuest(i,true,-1,at,{1,1,1},0,0);S.setTag(i,640,240,px.data());};
   V3 eye=me+V3{0,1.2f,0},mid{0,y,z};put(0,me+V3{.75f,0,0});put(1,eye+(mid-eye)*.35f-V3{0,1.5f,0});
   auto settle=[&]{for(int i=0;i<200;i++)S.step(1/72.f);};S.tab[0].show=false;S.names=0;S.playing=true;settle();
   ck("beside the viewer: the name shows, in front of the film it doesn't",!S.overFilm(S.guest[0])&&S.overFilm(S.guest[1])&&S.guest[0].tagA>.3f&&S.guest[1].tagA<.01f);
   S.wave(1,false,99);settle();ck("not for a message either",S.guest[1].tagA<.01f);
   S.playing=false;settle();ck("between films it may",S.guest[1].tagA>.9f);
   S.names=2;S.wave(0,true,99);settle();ck("nothing means nothing, also for a wave",S.guest[0].tagA<.01f&&S.guest[1].tagA<.01f);
   S.names=1;S.fwd={0,0,-1};S.guest[0].shownTo=-9;settle();bool away=S.guest[0].tagA<.01f;S.wave(0,false,99);settle();ck("quiet: hidden, until they come or are looked at",away&&S.guest[0].tagA>.9f);}
  printf(bad?"%d BAD\n":"all good\n",bad);return bad;}
