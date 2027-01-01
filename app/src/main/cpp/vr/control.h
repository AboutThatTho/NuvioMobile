// The two Touch controllers: what they point at, press, scroll and grab. Nothing here talks to the headset, so it can be
// tried out on any computer (test_control.cpp).
#pragma once
#include <functional>
#include "scene.h"

// One controller as the headset reports it, in the room's own space.
struct Pad{
  bool ok=false;V3 o,d{0,0,-1};M4 aim,hold;              // where it points from and to; its pose for pointing and in the hand
  float trig=0,grip=0,sx=0,sy=0;                         // trigger, side button, thumbstick
  bool low=false,up=false,click=false,menu=false;        // A or X, B or Y, thumbstick pressed, menu
};

struct Controls{
  enum{HOVER,DOWN,MOVE,UP,LEAVE};
  // Buttons the app hears about. A, B and MENU when pressed; RECENTER and HOME after holding the thumbstick or B; TAP is the side button.
  enum{A,B,RECENTER,TAP,MENU,HOME,HAND,RAW=10};
  static const int SCREEN=10,SEAT=11;
  std::function<void(int,int,float,float)> pointer;      // what is pointed at, what happens, where on it
  std::function<void(int,int,bool)> button;
  std::function<void(int,float,float)> stick;            // hand 0 or 1; 2 or 3 with the side button held
  std::function<void(int,float,int)> buzz;               // hand, strength, milliseconds
  bool noteOn=false;                                     // the short note below the screen can be pressed (Undo)
  bool panel=false;                                      // a film plays, but A picks things on its screen (a list is open there)
  int active=1;

  struct Hand{
    bool ok=false,trig=false,sel=false,low=false,up=false,click=false,menu=false,grip=false,drag=false,used=false,homed=false,centred=false,stale=false;
    V3 o,d{0,0,-1},pressD,lastD{0,0,-1};int target=-1,axis=0,grab=-1;float u=0,v=0,sx=0,sy=0,t=1.5f,grabT=1;V3 off;
    double lastMove=-99,upAt=0,clickAt=0,gripAt=0,lostAt=0,stickAt=0,hoverAt=0;int raw=0;
  }h[2];
  bool moved[4]={},alone=false;M4 rel[3];               // tablets that were put somewhere else; the side menu was moved by itself

  // The system took over (its own menu, or the headset came off): let go of everything without pressing anything.
  // What is still held when it comes back doesn't count until it has been let go of.
  void lost(){
    for(int i=0;i<2;i++){Hand&k=h[i];if(k.sel&&k.target>=0)pointer(k.target,LEAVE,k.u,k.v);if(k.sx||k.sy){stick(i,0,0);stick(i+2,0,0);}
      for(int b=0;b<6;b++)if(k.raw>>b&1)button(i,RAW+b,false);V3 o=k.o,d=k.d;k=Hand();k.o=o;k.d=d;k.stale=true;}
  }
  void use(int i){if(i==active)return;Hand&k=h[active];if(k.target>=0)pointer(k.target,LEAVE,k.u,k.v);k.sel=k.drag=false;k.target=-1;active=i;h[i].lastMove=0;button(i,HAND,true);}

  // How fast the hand moves decides how much of its trembling is taken out: steady when aiming, immediate when swinging.
  // While the trigger is being squeezed the pointer holds on tighter, since squeezing tips the controller.
  static void steady(Hand&k,const Pad&p,float dt){
    if(!k.ok){k.o=p.o;k.d=p.d;return;}
    float turn=len(p.d-k.d)/std::max(dt,.001f),go=len(p.o-k.o)/std::max(dt,.001f);bool sq=!k.trig&&p.trig>.08f;
    auto a=[&](float hz){return 1-expf(-6.2832f*hz*dt);};
    k.d=nrm(k.d+(p.d-k.d)*a(sq?.7f+4*turn:1.8f+14*turn));k.o=k.o+(p.o-k.o)*a(4+30*go);
  }
  static bool plane(const Tablet&t,V3 o,V3 d,float&u,float&v,float&far){
    V3 X{t.m.m[0],t.m.m[1],t.m.m[2]},Y{t.m.m[4],t.m.m[5],t.m.m[6]},Z{t.m.m[8],t.m.m[9],t.m.m[10]},C{t.m.m[12],t.m.m[13],t.m.m[14]};
    float k=dot(d,Z);if(k>-.02f)return false;far=dot(C-o,Z)/k;if(far<=0)return false;V3 q=o+d*far-C;u=.5f+dot(q,X)/t.w;v=.5f-dot(q,Y)/t.h;return true;
  }
  static float clamp01(float v){return std::min(1.f,std::max(0.f,v));}

  void step(Scene&s,const Pad raw[2],V3 eye,float dt,double now){
    s.rays.clear();Pad in[2]={raw[0],raw[1]};
    for(int i=0;i<2;i++)if(h[i].stale&&in[i].ok){Pad&p=in[i];h[i].stale=p.trig>.1f||p.grip>.1f||p.low||p.up||p.click||p.menu||p.sx*p.sx+p.sy*p.sy>.04f;if(h[i].stale){p.trig=p.grip=p.sx=p.sy=0;p.low=p.up=p.click=p.menu=false;}}
    for(int i=0;i<2;i++){Hand&k=h[i];const Pad&p=in[i];if(p.ok)steady(k,p,dt);if(p.ok!=k.ok){k.ok=p.ok;if(!p.ok)k.lostAt=now;}if(k.ok&&dot(k.d,k.lastD)<.99985f){k.lastMove=now;k.lastD=k.d;}}
    // The pointing hand's controller is asleep or put away: the other one points.
    if(!h[active].ok&&h[1-active].ok&&now-h[active].lostAt>.8)use(1-active);
    for(int i=0;i<2;i++)hand(s,i,in[i],eye,dt,now);
    s.hoverSeat=h[active].target==SEAT&&!h[active].sel?(int)h[active].u:-1;
  }

  void hand(Scene&s,int i,const Pad&p,V3 eye,float dt,double now){
    Hand&k=h[i];
    bool tr=k.trig?p.trig>.3f:p.trig>.55f,gr=k.grip?p.grip>.35f:p.grip>.6f;
    // every button lights up on the controls page
    int raw=(tr?1:0)|(gr?2:0)|(p.low?4:0)|(p.up?8:0)|(p.click?16:0)|(p.menu?32:0);for(int b=0;b<6;b++)if((raw^k.raw)>>b&1){k.lastMove=now;button(i,RAW+b,raw>>b&1);}k.raw=raw;
    // what it points at: tablets first, then the screen, then the seats
    int tg=-1;float bt=1.5f,u=0,v=0;
    if(k.ok){float best=1e9f,a,b,c;for(int t=0;t<3;t++)if(Scene::hitTablet(s.tab[t],k.o,k.d,a,b,c)&&c<best){tg=t;bt=best=c;u=a;v=b;}
      if(noteOn&&Scene::hitTablet(s.tab[4],k.o,k.d,a,b,c)&&c<best){tg=4;bt=best=c;u=a;v=b;}
      if(tg<0){int q;if(s.hitScreen(k.o,k.d,a,b,c)){tg=SCREEN;bt=c;u=a;v=b;}else if(s.tab[0].show&&s.hitSeat(k.o,k.d,q,c)){tg=SEAT;bt=c;u=(float)q;}}}
    if(k.grab<0)trigger(s,i,p,tr,tg,u,v,now);
    k.trig=tr;k.t=bt;
    side(s,i,p,gr,tg,bt,eye,dt,now);
    // B goes back at once; held on, it goes home
    if(p.up&&!k.up){k.upAt=now;k.homed=false;button(i,B,true);}
    if(p.up&&!k.homed&&now-k.upAt>.8){k.homed=true;button(i,HOME,true);}
    k.up=p.up;
    if(p.menu&&!k.menu)button(i,MENU,true);k.menu=p.menu;
    // A thumbstick is easily pressed by accident while pushing it: recentering takes half a second
    if(p.click&&!k.click){k.clickAt=now;k.centred=false;}
    if(p.click&&!k.centred&&now-k.clickAt>.5){k.centred=true;buzz(i,.7f,60);button(i,RECENTER,true);}
    k.click=p.click;
    thumb(i,p,now);
    // The beam fades from view while a film plays and the controller rests.
    if(k.ok&&i==active&&(now-k.lastMove<3.5||s.tab[0].show)){int t=k.grab>=0?k.grab:tg;Ray r;r.o=k.o;r.d=k.d;r.t=k.grab>=0?k.grabT:tg>=0?bt:1.5f;r.hit=t>=0;r.onScreen=t>=10;r.onSeat=t==SEAT;if(t>=0&&t<5){const M4&m=s.tab[t].m;r.nx={m.m[0],m.m[1],m.m[2]};r.ny={m.m[4],m.m[5],m.m[6]};}s.rays.push_back(r);}
  }

  // The trigger, and A where there is something to pick.
  void trigger(Scene&s,int i,const Pad&p,bool tr,int tg,float u,float v,double now){
    Hand&k=h[i];bool press=tr&&!k.trig;
    if(p.low&&!k.low){if(tg>=0&&(tg!=SCREEN||!s.picture3d||panel))press=true;else button(i,A,true);}
    bool held=tr||p.low;k.low=p.low;
    if(press&&i!=active){use(i);buzz(i,.3f,14);return;} // The first press of the other hand only takes the pointer over
    if(i!=active){k.target=tg;return;}
    if(k.sel){
      bool gone=k.target>=0&&k.target<5&&!s.tab[k.target].show;
      if(gone||!k.ok){if(k.target>=0)pointer(k.target,LEAVE,k.u,k.v);k.sel=k.drag=false;k.target=-1;return;}
      // Held: it stays with what it pressed, up to its very edges. On the screen a small tremble isn't a drag.
      if(k.target<5&&k.target>=0){float a,b,c;if(plane(s.tab[k.target],k.o,k.d,a,b,c)){k.u=clamp01(a);k.v=clamp01(b);}k.drag=true;}
      else if(k.target==SCREEN){if(!k.drag&&dot(k.d,k.pressD)<cosf(.017f))k.drag=true;float a=-9,b=-9,c=0;if(k.drag&&(s.hitScreen(k.o,k.d,a,b,c)||(c>0&&a>-8&&b>-8))){k.u=clamp01(a);k.v=clamp01(b);}}
      if(held){if(k.drag&&k.target>=0&&now-k.hoverAt>.012){k.hoverAt=now;pointer(k.target,MOVE,k.u,k.v);}}
      else{if(k.target>=0)pointer(k.target,UP,k.u,k.v);k.sel=k.drag=false;k.target=tg;k.u=u;k.v=v;}
      return;
    }
    if(tg!=k.target&&k.target>=0)pointer(k.target,LEAVE,k.u,k.v);
    bool fresh=tg!=k.target||fabsf(u-k.u)+fabsf(v-k.v)>1e-5f;k.target=tg;k.u=u;k.v=v;
    if(press){k.sel=true;k.drag=false;k.pressD=k.d;pointer(tg,DOWN,u,v);}
    else if(tg>=0&&fresh&&now-k.hoverAt>.022){k.hoverAt=now;pointer(tg,HOVER,u,v);}
    else if(tg>=0&&!fresh&&now-k.hoverAt>.25){k.hoverAt=now;pointer(tg,HOVER,u,v);}
  }

  // The side button: grabs a tablet and puts it where you like. A short press anywhere shows or hides the tablets.
  void side(Scene&s,int i,const Pad&p,bool gr,int tg,float bt,V3 eye,float dt,double now){
    Hand&k=h[i];
    if(gr&&!k.grip){k.gripAt=now;k.used=false;if(tg>=0&&tg<3&&!k.sel&&h[1-i].grab!=tg){if(i!=active)use(i);k.grab=tg;k.grabT=bt;const M4&m=s.tab[tg].m;V3 w=k.o+k.d*bt-V3{m.m[12],m.m[13],m.m[14]};k.off={dot(w,{m.m[0],m.m[1],m.m[2]}),dot(w,{m.m[4],m.m[5],m.m[6]}),0};k.pressD=k.d;for(int o=1;o<3;o++)rel[o]=mul(rigidInv(s.tab[0].m),s.tab[o].m);}}
    if(k.grab>=0&&(!s.tab[k.grab].show||!k.ok))k.grab=-1,k.used=true;
    if(k.grab>=0&&gr){
      if(fabsf(p.sy)>.25f){k.grabT=std::min(3.f,std::max(.35f,k.grabT*expf(p.sy*dt*1.4f)));k.used=true;}
      if(!k.used&&(now-k.gripAt>.3||dot(k.d,k.pressD)<cosf(.035f))){k.used=true;buzz(i,.4f,18);}
      if(k.used){Tablet&t=s.tab[k.grab];M4 was=t.m;V3 hit=k.o+k.d*k.grabT,c{was.m[12],was.m[13],was.m[14]},X,Y,Z;
        for(int n=0;n<3;n++){Z=nrm(eye-c);if(fabsf(Z.y)>.97f)break;X=nrm(cross({0,1,0},Z));Y=cross(Z,X);c=hit-X*k.off.x-Y*k.off.y;}
        if(len(X)>.5f){float v[16]={X.x,X.y,X.z,0,Y.x,Y.y,Y.z,0,Z.x,Z.y,Z.z,0,c.x,c.y,c.z,1};
          // it keeps facing you, and the side menu and the keyboard come along with the main tablet
          memcpy(t.m.m,v,sizeof v);moved[k.grab]=true;if(k.grab==1)alone=true;if(k.grab==0)for(int o=1;o<3;o++)if(o==2||!alone){s.tab[o].m=mul(t.m,rel[o]);moved[o]=true;}}}
    }
    if(!gr&&k.grip){if(!k.used&&now-k.gripAt<.6)button(i,TAP,true);k.grab=-1;}
    k.grip=gr;
  }

  // Old thumbsticks drift: nothing happens near the middle. A push keeps to the direction it started in until the stick is let go.
  void thumb(int i,const Pad&p,double now){
    Hand&k=h[i];float x=p.sx,y=p.sy,m=sqrtf(x*x+y*y);if(k.grab>=0||p.click)m=0;
    if(m<.2f){x=y=0;k.axis=0;}else{float f=std::min(1.f,(m-.2f)/.75f)/m;x*=f;y*=f;if(!k.axis&&m>.4f)k.axis=fabsf(x)>fabsf(y)?1:2;int a=k.axis?k.axis:fabsf(x)>fabsf(y)?1:2;if(a==1)y=0;else x=0;k.lastMove=now;}
    bool live=x||y,was=k.sx||k.sy;if(live&&k.grip)k.used=true;
    if((live&&now-k.stickAt>.015)||(was&&!live)){k.stickAt=now;stick(i+(k.grip&&live?2:0),x,y);if(!live)stick(i+2,0,0);}
    k.sx=x;k.sy=y;
  }
};
