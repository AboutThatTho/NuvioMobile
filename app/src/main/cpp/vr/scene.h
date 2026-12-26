// The theaters: rooms, seats, light and screens, drawn with OpenGL ES 3. Knows nothing about the headset or Android.
#pragma once
#include <GLES3/gl3.h>
#include <map>
#include <memory>
#include <string>
#include <vector>
#include "vecmath.h"

struct Prog{GLuint p=0;std::map<std::string,GLint> u;GLint operator[](const char*n)const{auto i=u.find(n);return i==u.end()?-1:i->second;}};

struct Cloud{GLuint vao=0,vbo=0;int n=0,move=0;bool house=false;};
struct SeatSet{GLuint vao=0,vbo=0;int n=0,c=0;};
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
struct Ray{V3 o,d;float t=1.5f;bool hit=false,onScreen=false;V3 nx{1,0,0},ny{0,1,0};};

struct Scene{
  // what the app sets
  int size=1,mode=0,sides=1,rumble=0;      // mode: 0 flat, 1 side by side, 2 top and bottom, 3 triple wide
  bool autoLights=true,playing=false,picture3d=false,sharp=true;
  float dim=1,roomDim=1,warm=0,sleep=1;    // screen brightness, room light, night warmth, sleep fade
  float bassL=0,bassR=0;
  // state
  int Q=1;float T=0,fade=0,house=1,eyeE=1,aspect=16/9.f;
  std::unique_ptr<Room> room;int seat=0;int nextSeat=-1;std::unique_ptr<Room> nextRoom;int nextRoomSeat=-1;bool leaving=false;
  float zone[3][3],zoneT[3][3],lum=0,lumJump=0,motion=0,open=0;
  struct{float slow=.02f,last=-9,flashAt=-9,hit=0,level=0,pan=0,flash=0,puff=0,shake=0,hold=-1,offAt=-9;}fx;
  Tablet tab[4];std::vector<Ray> rays;
  GLuint picT=0;int picW=1920,picH=1080;

  bool init();
  void texArray(int which,int layers,int size,const void*rgba);   // 0 colour, 1 relief, 2 leaf cards
  bool loadSeats(const uint8_t*d,size_t n);
  static std::unique_ptr<Room> parse(const uint8_t*d,size_t n,std::vector<uint8_t>&vb,std::vector<uint8_t>&ib);
  bool loadRoom(const uint8_t*d,size_t n,int seat);               // shown after a fade
  void goSeat(int i){if(room&&i>=0&&i<room->seats()&&i!=seat)nextSeat=i;}
  void setTablet(int i,int w,int h,const void*rgba,bool full);
  void picturePrepared();                                         // picT changed: measure its light
  void step(float dt);
  void view(const M4&PV0,V3 eye,int ei,float px);
  void screenSize(float&w,float&h,float&y,float&z,float&curve)const;
  bool hitScreen(V3 o,V3 d,float&u,float&v,float&t)const;
  static bool hitTablet(const Tablet&t,V3 o,V3 d,float&u,float&v,float&tt);
  bool rumbleOn()const{return rumble==1||(rumble==0&&room&&room->f("motion")>0);}
  std::string error;
private:
  GLuint texA=0,texN=0,texC=0,smT=0,smFbo=0,stripV=0,segV=0,domeV=0,pbo[2]={0,0},quadV=0;int domeN=0,tick=0,litAt=-1,frame=0;bool pboUsed[2]={false,false};
  Prog world,leafP,skyP,airP,glassP,seatP,veil,pts,tex,wing,line,copy,sky2P;
  struct SeatM{GLuint v=0,x=0;int n=0;};std::map<std::string,SeatM> seatM;
  std::vector<uint8_t> oldPic;
  Prog prog(const char*v,const char*f,const char*name);
  void placeSeats();void lightSeats(const float*G,float H,float V,float Fl);void readLight();void feel(float dt);void freeRoom(Room*r);
};
