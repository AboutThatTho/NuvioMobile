// The theaters: rooms, seats, light and screens, drawn with OpenGL ES 3. Knows nothing about the headset or Android.
#pragma once
#include <GLES3/gl3.h>
#include <functional>
#include <map>
#include <memory>
#include <string>
#include <vector>
#include "vecmath.h"

struct Prog{GLuint p=0;std::map<std::string,GLint> u;GLint operator[](const char*n)const{auto i=u.find(n);return i==u.end()?-1:i->second;}};

struct Cloud{GLuint vao=0,vbo=0;int n=0,move=0;bool house=false;};
struct SeatSet{GLuint vao=0,vbo=0;int n=0,c=0;struct Block{int from,n;V3 at;float r;};std::vector<Block> blocks;};
struct Room{
  std::map<std::string,std::vector<float>> p;
  std::string chair,chairUp;
  std::vector<float> probes;std::vector<float> lit;
  GLuint vao=0,vbo=0,ibo=0,cube=0;int n=0,split=0,leaf=-1,own=-1,ownQ=-1;
  std::vector<Cloud> clouds;std::vector<SeatSet> sets;
  float f(const char*k,int i=0,float d=0)const{auto it=p.find(k);return it==p.end()||(int)it->second.size()<=i?d:it->second[i];}
  bool has(const char*k)const{return p.count(k)>0;}
  int seats()const{auto it=p.find("seats");return it==p.end()?0:(int)it->second.size()/4;}
  V3 seat(int i)const{auto&s=p.at("seats");return{s[i*4],s[i*4+1],s[i*4+2]};}
};
// A flat tablet floating by the viewer; its picture comes from the app.
struct Tablet{M4 m;float w=1,h=1;GLuint tex=0;int tw=0,th=0;bool show=false;float a=0;};
// Somebody from the watch party, and the plate with their name.
struct Guest{bool on=false;int seat=-1,pose=0,look=0;V3 at,col{.5f,.5f,.5f};GLuint tag=0;int tw=0,th=0;float a=0,yaw=0,pitch=0,tagA=0,wave=-9,shownTo=-9,glance=-9;bool browsing=false;};
// Somebody in the audience.
struct Extra{int seat,look,top,leg,pose;V3 at;float yaw=0,pitch=0,a=0,size=1;};
struct Ray{V3 o,d;float t=1.5f;bool hit=false,onScreen=false,onSeat=false;V3 nx{1,0,0},ny{0,1,0};};

struct Scene{
  // what the app sets
  int size=1,mode=0,sides=1,rumble=0;      // mode: 0 flat, 1 side by side, 2 top and bottom, 3 triple wide
  bool autoLights=true,playing=false,picture3d=false,sharp=true;
  float dim=1,roomDim=1,warm=0,sleep=1;    // screen brightness, room light, night warmth, sleep fade
  float bassL=0,bassR=0;
  // state
  long drawn=0; // triangles in the last view
  int Q=1;float showAt=-99,playedAt=-99;float T=0,fade=0,house=1,eyeE=1,aspect=16/9.f;
  std::unique_ptr<Room> room;int seat=0;int nextSeat=-1;std::unique_ptr<Room> nextRoom;int nextRoomSeat=-1;bool leaving=false;
  float zone[3][3],zoneT[3][3],lum=0,lumJump=0,motion=0,open=0;
  struct{float slow=.02f,last=-9,flashAt=-9,hit=0,level=0,pan=0,flash=0,puff=0,shake=0,hold=-1,offAt=-9;}fx;
  static const int GUESTS=9;Guest guest[GUESTS];V3 fwd{0,0,-1};int names=0; // names: 0 always, 1 when looked at or just come, 2 never
  // The controllers in the viewer's hands; raw: which buttons are down (see control.h)
  struct PadView{bool on=false;float a=0;M4 aim,hold;float trig=0,grip=0,sx=0,sy=0;int raw=0;}pad[2];Prog padP;void pads(const M4&PV,V3 eye,const float*G,float H,float V,float b);
  Tablet tab[5];std::vector<Ray> rays;
  GLuint picT=0;int picW=1920,picH=1080;

  bool init();
  void texArray(int which,int layers,int size,const void*rgba);   // 0 colour, 1 relief, 2 leaf cards
  bool loadSeats(const uint8_t*d,size_t n);
  static std::unique_ptr<Room> parse(const uint8_t*d,size_t n,std::vector<uint8_t>&vb,std::vector<uint8_t>&ib);
  bool loadRoom(const uint8_t*d,size_t n,int seat);               // shown after a fade
  int curveMode=0;float lift=0;                                   // the picture: 0 as the place has it, 1 flat, 2 gentle, 3 deep; higher or lower in the Void
  int hoverSeat=-1;                                               // the seat being pointed at
  bool hitSeat(V3 o,V3 d,int&i,float&t)const;
  void goSeat(int i){if(room&&i>=0&&i<room->seats()&&i!=seat)nextSeat=i;}
  void setTablet(int i,int w,int h,const void*rgba,bool full);
  bool loadPeople(const uint8_t*d,size_t n);
  int crowd=0;                                                    // the audience: 0 nobody, 1 a few, 2 many
  void setGuest(int i,bool on,int seat,V3 at,V3 col,int look,int pose=-1);
  void setTag(int i,int w,int h,const void*rgba);
  void wave(int i,bool arm=true,float sec=4.2f){if(i>=0&&i<GUESTS){if(arm)guest[i].wave=T;guest[i].shownTo=T+sec;}} // a wave, or something said: the plate shows
  void picturePrepared();                                         // picT changed: measure its light
  void step(float dt);
  void view(const M4&PV0,V3 eye,int ei,float px);
  void screenSize(float&w,float&h,float&y,float&z,float&curve)const;
  bool hitScreen(V3 o,V3 d,float&u,float&v,float&t)const;
  bool overFilm(const Guest&g)const;                              // the plate of this friend would cover part of the film
  static bool hitTablet(const Tablet&t,V3 o,V3 d,float&u,float&v,float&tt);
  bool rumbleOn()const{return rumble==1||(rumble==0&&room&&room->f("motion")>0);}
  std::vector<std::function<void()>> afterRoom; // people for a room that is still coming in
  std::string error;
private:
  GLuint texA=0,texN=0,texC=0,smT=0,smFbo=0,stripV=0,segV=0,domeV=0,pbo[2]={0,0},quadV=0;int domeN=0,tick=0,litAt=-1,frame=0;bool pboUsed[2]={false,false};
  Prog world,leafP,skyP,airP,glassP,seatP,veil,pts,tex,wing,line,copy,sky2P;
  struct SeatM{GLuint v=0,x=0;int n=0;};std::map<std::string,SeatM> seatM;
  std::vector<uint8_t> oldPic;
  Prog prog(const char*v,const char*f,const char*name);
  void placeSeats();void guests(const M4&PV,V3 eye,const float*G,float H,float V,float Fl,float b,const float*av);void tags(const M4&PV,V3 eye,float b);void measure(Room&R,const uint8_t*v,size_t n);float gain()const{return roomDim<1?roomDim*(.35f+.65f*roomDim):1+(roomDim-1)*1.5f;} // theater brightness: 0 black, 1 as designed, 2 brightest
  std::vector<Extra> extras;int crowdFor=-1;const Room*crowdIn=nullptr;void seatCrowd();struct Part{GLuint v=0,x=0,vao=0;int n=0;};std::map<std::string,Part> parts;GLuint whoT=0,instV=0;int whoAt=-1;struct Batch{const Part*p;int from,n;bool head;};std::vector<Batch> batches;
  bool seatsStale=false;Prog personP;void lightSeats(const float*G,float H,float V,float Fl);void readLight();void feel(float dt);void freeRoom(Room*r);
};
