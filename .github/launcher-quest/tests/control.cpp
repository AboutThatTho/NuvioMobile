// Tries out the controls (app/src/main/cpp/vr/control.h) without a headset. How to build it: run.sh beside this file.
#include <cstdio>
#include <string>
#include "control.h"
#include "quality.h"
static int bad=0;
struct Try{
  Scene s;Controls c;Pad p[2];double t=100;std::string log;float u=-1,v=-1;V3 eye{0,1.2f,0};
  Try(){
    s.room=std::make_unique<Room>();auto&P=s.room->p;P["scr"]={16,3.5f,-14,0,0};P["sizes"]={.8f,1,1.2f};P["seats"]={0,0,0,1, .7f,0,0,1, 0,-.4f,-1.2f,1};s.room->chair="x";
    s.tab[0].m=trs(0,.74f,-.98f,0,-.62f);s.tab[0].w=.92f;s.tab[0].h=.69f;s.tab[1].m=trs(-.80f,.74f,-.80f,.62f,-.62f);s.tab[1].w=.40f;s.tab[1].h=.69f;s.tab[2].m=trs(0,.6f,-.72f,0,-.85f);s.tab[2].w=1;s.tab[2].h=.4f;
    c.pointer=[=](int g,int k,float a,float b){static const char*N[]={"hover","down","move","up","leave"};u=a;v=b;std::string e=std::string(N[k])+std::to_string(g)+" ";if(k&&!(k==2&&log.size()>=e.size()&&log.compare(log.size()-e.size(),e.size(),e)==0))log+=e;};
    c.button=[=](int h,int k,bool on){if(k<10)log+="b"+std::to_string(h)+std::to_string(k)+" ";};
    c.stick=[=](int h,float a,float b){if(a||b){char q[40];snprintf(q,40,"s%d(%.1f,%.1f) ",h,a,b);if(log.find(q)==std::string::npos)log+=q;}};c.buzz=[](int,float,int){};
    for(int i=0;i<2;i++){p[i].ok=true;aim(i,{0,1,-5});}
  }
  void aim(int i,V3 at){V3 o{i?.2f:-.2f,.9f,-.25f},d=nrm(at-o);p[i].o=o;p[i].d=d;p[i].aim=p[i].hold=trs(o.x,o.y,o.z,atan2f(-d.x,-d.z),asinf(d.y));}
  void run(float sec){for(int n=(int)(sec*72+.5f);n-->0;){t+=1/72.;c.step(s,p,eye,1/72.f,t);}}
  void want(const char*what,const std::string&w){while(!log.empty()&&log.back()==' ')log.pop_back();bool ok=log==w;if(!ok)bad++;printf("%s %s%s\n",ok?"ok  ":"BAD ",what,ok?"":(": wanted ["+w+"], got ["+log+"]").c_str());log.clear();}
  void check(const char*what,bool ok){if(!ok)bad++;printf("%s %s\n",ok?"ok  ":"BAD ",what);}
};
int main(){
  V3 scr{0,3.5f,-14},side{12,1,-3};
  {Try x;x.s.tab[0].show=x.s.tab[1].show=true;V3 mid{0,.74f,-.98f};
    x.aim(1,mid);x.run(1);x.log.clear();x.check("the pointer rests on the middle of the tablet",fabsf(x.u-.5f)<.01f&&fabsf(x.v-.5f)<.01f);
    x.p[1].trig=1;x.run(.1f);x.p[1].trig=0;x.run(.1f);x.want("the trigger presses","down0 move0 up0");
    x.p[1].low=true;x.run(.03f);x.p[1].low=false;x.run(.1f);x.want("A picks what is pointed at","down0 move0 up0");
    x.p[1].trig=1;x.run(.02f);V3 far{1.5f,.74f,-.98f};x.aim(1,far);x.run(.6f);x.check("a slider reaches its end when you point past it",x.u==1);x.p[1].trig=0;x.run(.1f);x.log.clear();
    x.aim(0,mid);x.run(.5f);x.p[0].trig=1;x.run(.1f);x.p[0].trig=0;x.run(.1f);x.check("the other hand's first press only takes over the pointer",x.c.active==0&&x.log.find("down")==std::string::npos);x.log.clear();
    x.p[0].trig=1;x.run(.02f);x.p[0].trig=0;x.run(.05f);x.check("and its second one presses",x.log.find("down0")!=std::string::npos&&x.log.find("up0")!=std::string::npos);}
  {Try x;x.aim(1,scr);x.run(1);x.log.clear();
    x.p[1].trig=1;x.run(.02f);for(int k=0;k<60;k++){x.aim(1,scr+V3{(k%2?.05f:-.05f),(k%3-1)*.05f,0});x.run(1/72.f);}x.check("a trembling hand doesn't turn a press into a scroll",fabsf(x.u-.5f)<.004f);x.p[1].trig=0;x.run(.1f);x.log.clear();
    x.p[1].trig=1;x.run(.05f);x.aim(1,scr+V3{0,2,0});x.run(.5f);x.check("a real drag follows the hand",x.v<.35f);x.p[1].trig=0;x.run(.1f);x.log.clear();
    x.s.picture3d=true;x.p[1].low=true;x.run(.1f);x.p[1].low=false;x.run(.1f);x.want("A plays or pauses while a film is on","b10");
    x.p[0].low=true;x.run(.1f);x.p[0].low=false;x.run(.1f);x.want("X does the same","b00");
    x.c.panel=true;x.p[1].low=true;x.run(.02f);x.p[1].low=false;x.run(.1f);x.want("A picks from a list that is open over the film","down10 up10");x.c.panel=false;}
  {Try x;x.aim(1,side);x.aim(0,side*-1);x.run(1);x.log.clear();
    x.p[1].up=true;x.run(.2f);x.p[1].up=false;x.run(.1f);x.want("B goes back","b11");
    x.p[1].up=true;x.run(1.2f);x.p[1].up=false;x.run(.1f);x.want("B held on goes home","b11 b15");
    x.p[0].menu=true;x.run(.2f);x.p[0].menu=false;x.run(.1f);x.want("the menu button","b04");
    x.p[1].click=true;x.p[1].sy=.9f;x.run(.2f);x.p[1].click=false;x.p[1].sy=0;x.run(.1f);x.want("a thumbstick pressed by accident does nothing","");
    x.p[1].click=true;x.run(1);x.p[1].click=false;x.run(.1f);x.want("held for half a second it recenters, once","b12");
    x.p[1].grip=1;x.run(.2f);x.p[1].grip=0;x.run(.1f);x.want("a short press of the side button","b13");
    x.p[1].grip=1;x.run(.1f);x.p[1].sy=1;x.run(.2f);x.p[1].sy=0;x.run(.1f);x.p[1].grip=0;x.run(.1f);x.want("side button and thumbstick together","s3(0.0,1.0)");
    x.p[1].sx=.15f;x.p[1].sy=-.12f;x.run(1);x.want("a drifting thumbstick does nothing","");
    x.p[1].sx=1;x.run(.1f);x.p[1].sx=.7f;x.p[1].sy=.75f;x.run(.1f);x.check("a push keeps its direction",x.log.find(",0.0)")!=std::string::npos&&x.log.find("(0.0,")==std::string::npos);x.p[1].sx=x.p[1].sy=0;x.run(.1f);x.log.clear();}
  {Try x;x.s.tab[0].show=x.s.tab[1].show=true;V3 mid{0,.74f,-.98f};x.aim(1,mid);x.run(1);x.log.clear();M4 menu=x.s.tab[1].m;
    x.p[1].grip=1;x.run(.5f);x.aim(1,{.6f,1.1f,-.7f});x.run(1);x.p[1].grip=0;x.run(.1f);const M4&m=x.s.tab[0].m;V3 at{m.m[12],m.m[13],m.m[14]},z{m.m[8],m.m[9],m.m[10]},up{m.m[4],m.m[5],m.m[6]};
    x.want("moving a tablet presses nothing","");x.check("it went where it was put",at.x>.3f&&at.y>.9f);x.check("it faces the viewer, upright",dot(z,nrm(x.eye-at))>.999f&&up.y>.5f);x.check("the side menu came along",len(V3{x.s.tab[1].m.m[12]-menu.m[12],x.s.tab[1].m.m[13]-menu.m[13],0})>.3f);
    float d0=len(at-x.p[1].o);x.p[1].grip=1;x.run(.4f);x.p[1].sy=1;x.run(.5f);x.p[1].sy=0;x.p[1].grip=0;x.run(.1f);V3 a2{x.s.tab[0].m.m[12],x.s.tab[0].m.m[13],x.s.tab[0].m.m[14]};x.check("the thumbstick pushes it away",len(a2-x.p[1].o)>d0*1.4f);
    x.log.clear();x.aim(1,a2);x.run(.5f);x.log.clear();x.p[1].grip=1;x.run(.15f);x.p[1].grip=0;x.run(.1f);x.want("a short press on a tablet hides the tablets","b13");}
  {Try x;x.s.tab[0].show=true;x.aim(1,{0,.74f,-.98f});x.run(1);x.p[1].trig=1;x.p[1].sx=1;x.run(.02f);x.log.clear();x.c.lost();x.want("the headset's own menu opens: the press is cancelled","leave0");
    Try y;y.aim(1,scr);y.run(.5f);y.log.clear();y.p[1].ok=false;y.run(1);y.check("a controller that is put away hands the pointer over",y.c.active==0);
    x.s.tab[0].show=true;x.aim(1,{0,.74f,-.98f});x.p[1].trig=0;x.p[1].sx=0;x.run(.5f);x.p[1].trig=1;x.run(.05f);x.s.tab[0].show=false;x.log.clear();x.run(.05f);x.p[1].trig=0;x.run(.05f);x.want("a tablet that disappears under the pointer","leave0");}
  {Try x;x.s.tab[0].show=true;x.aim(1,{0,.74f,-.98f});x.run(1);x.p[1].trig=1;x.run(.05f);x.c.lost();x.log.clear();x.run(.5f);x.want("still held when the headset's menu closes: nothing is pressed","");
    x.p[1].trig=0;x.run(.1f);x.p[1].trig=1;x.run(.05f);x.p[1].trig=0;x.run(.05f);x.want("let go and pressed again: it counts","down0 move0 up0");
    x.p[1].up=true;x.run(.05f);x.c.lost();x.run(1.5f);x.log.clear();x.run(.5f);x.want("nor does a held B go home","");}
  {Try x;x.s.tab[4].show=true;x.s.tab[4].m=trs(0,.96f,-1.24f,0,-.2f);x.s.tab[4].w=.42f;x.s.tab[4].h=.08f;x.aim(1,{0,.96f,-1.24f});x.run(.5f);x.log.clear();x.p[1].trig=1;x.run(.05f);x.p[1].trig=0;x.run(.05f);x.check("a short note isn't in the pointer's way",x.log.find("down4")==std::string::npos);
    x.c.noteOn=true;x.run(.1f);x.log.clear();x.p[1].trig=1;x.run(.05f);x.p[1].trig=0;x.run(.05f);x.want("unless it offers Undo","down4 move4 up4");}
  // the gentler way to keep up
  {auto win=[](Quality&q,int g){bool c=false;for(int i=0;i<Quality::WINDOW;i++)c|=q.sample(i<g);return c;};Quality q;bool ok=!win(q,7)&&win(q,8)&&q.detail()==0&&q.scale()==1;float e[]={.92f,.84f,.76f,.70f};for(float v:e)ok=ok&&win(q,40)&&q.scale()==v;ok=ok&&!win(q,144);printf("%s room detail goes first, then sharpness, no lower than 70%%\n",ok?"ok  ":"BAD ");bad+=!ok;
    int n=0;while(q.level&&n<100){win(q,0);n++;}ok=q.level==0&&n==30;printf("%s with time to spare everything comes back, a step every 12 seconds\n",ok?"ok  ":"BAD ");bad+=!ok;
    int most=0;for(int need=1;need<=5;need++){Quality h;int ch=0;for(long i=0;i<72L*7200;i++)ch+=h.sample(h.level<need&&i%8==0);most=std::max(most,ch);}ok=most<60;printf("%s a room that is a little too heavy: at most %d changes in a two-hour film\n",ok?"ok  ":"BAD ",most);bad+=!ok;}
  {auto win=[](Quality&q,int g){bool c=false;for(int i=0;i<Quality::WINDOW;i++)c|=q.sample(i<g);return c;};
    Quality q;for(int k=0;k<72*3600/144;k++)win(q,q.level<2?18:0);bool ok=q.wait>=96;int n=0;while(q.level&&n<500){win(q,0);n++;}ok=ok&&q.level==0&&q.wait<=96&&n<=240;printf("%s an hour too heavy, then light: everything is back after %d seconds\n",ok?"ok  ":"BAD ",n*2);bad+=!ok;
    int c=0;Quality w;for(int k=0;k<3600;k++)c+=win(w,w.level<(k/30%2?2:0)?18:0);ok=c<200;printf("%s heavy and light by turns, a minute each: %d changes in two hours\n",ok?"ok  ":"BAD ",c);bad+=!ok;
    Quality o;for(int k=0;k<3600;k++)win(o,18);ok=o.level==5;printf("%s always too heavy: it stays at the lowest step\n",ok?"ok  ":"BAD ");bad+=!ok;
    Quality p;for(int i=0;i<4;i++)win(p,18);for(int i=0;i<6;i++)win(p,0);int l=p.level;for(int i=0;i<7;i++)win(p,0);p.pause();int h=p.held;ok=l==3&&h<=0;printf("%s an interruption starts the clean count again\n",ok?"ok  ":"BAD ");bad+=!ok;}
  // squeezing the trigger tips the controller: how far the pointer strays on a screen fourteen metres away
  {Try x;x.aim(1,scr);x.run(1);for(int k=1;k<=8;k++){x.p[1].trig=k*.08f;x.aim(1,scr+V3{0,-.04f*k,0});x.run(1/72.f);}x.check("squeezing the trigger hardly moves the pointer",fabsf(x.v-.5f)<.02f);printf("     it strayed %.1f cm; the hand %.1f cm\n",fabsf(x.v-.5f)*900,32.);}
  printf(bad?"%d BAD\n":"all good\n",bad);return bad;
}
