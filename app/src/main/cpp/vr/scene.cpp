// The theaters, drawn natively. Ported from the VR page; the light in every room was worked out ahead of time and is
// mixed here with the live colours of the film.
#include "scene.h"
#include <algorithm>
#include <cstdio>
#include "shaders.h"
#include "cull.h"
#include "pads.h"
#include "people.h"
#ifdef __ANDROID__
#include <android/log.h>
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR,"NuvioVR",__VA_ARGS__)
#else
#define LOGE(...) fprintf(stderr,__VA_ARGS__),fputc('\n',stderr)
#endif
#ifndef GL_TEXTURE_MAX_ANISOTROPY_EXT
#define GL_TEXTURE_MAX_ANISOTROPY_EXT 0x84FE
#endif
static const float PI=3.14159265f;
static float clampf(float v,float a,float b){return v<a?a:v>b?b:v;}

static uint32_t hsh(uint32_t x){x=(x^61)^(x>>16);x*=9;x^=x>>4;x*=0x27d4eb2d;return x^(x>>15);}
static float headY(int pose){return pose==POSE_FLOOR?-.36f:pose==POSE_STAND?.41f:0;}
static V3 headOf(const Guest&g){return g.at+V3{0,1.2f+headY(g.pose),0};}
static PadMesh ball,knob;
Prog Scene::prog(const char*v,const char*f,const char*name){
  Prog r;r.p=glCreateProgram();const char*src[2]={v,f};GLenum kind[2]={GL_VERTEX_SHADER,GL_FRAGMENT_SHADER};
  for(int i=0;i<2;i++){GLuint o=glCreateShader(kind[i]);const char*s[2]={"#version 300 es\nprecision highp float;precision highp int;\n",src[i]};glShaderSource(o,2,s,nullptr);glCompileShader(o);
    GLint ok=0;glGetShaderiv(o,GL_COMPILE_STATUS,&ok);if(!ok){char b[1024]="";glGetShaderInfoLog(o,1024,nullptr,b);LOGE("shader %s/%d: %s",name,i,b);error=std::string("shader ")+name;}
    glAttachShader(r.p,o);glDeleteShader(o);}
  glLinkProgram(r.p);GLint ok=0;glGetProgramiv(r.p,GL_LINK_STATUS,&ok);if(!ok){char b[1024]="";glGetProgramInfoLog(r.p,1024,nullptr,b);LOGE("link %s: %s",name,b);error=std::string("link ")+name;}
  GLint n=0;glGetProgramiv(r.p,GL_ACTIVE_UNIFORMS,&n);
  for(int i=0;i<n;i++){char b[128];GLsizei l;GLint s;GLenum t;glGetActiveUniform(r.p,i,128,&l,&s,&t,b);GLint at=glGetUniformLocation(r.p,b);std::string k=b;auto q=k.find("[0]");if(q!=std::string::npos)k.resize(q);r.u[k]=at;}
  return r;
}
static const char*COPY_V="layout(location=0) in vec2 aP;uniform vec4 uR;out vec2 vU;void main(){vU=uR.xy+(aP*.5+.5)*uR.zw;gl_Position=vec4(aP,0.,1.);}";
static const char*COPY_F="in vec2 vU;out vec4 o;uniform sampler2D uTex;void main(){o=vec4(texture(uTex,vU).rgb,1.);}";

static GLuint mkTex(bool mip=false){GLuint t;glGenTextures(1,&t);glBindTexture(GL_TEXTURE_2D,t);
  glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,mip?GL_LINEAR_MIPMAP_LINEAR:GL_LINEAR);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
  glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);return t;}
static GLuint vao1(const std::vector<float>&d,int comps){GLuint a,b;glGenVertexArrays(1,&a);glBindVertexArray(a);glGenBuffers(1,&b);glBindBuffer(GL_ARRAY_BUFFER,b);
  glBufferData(GL_ARRAY_BUFFER,d.size()*4,d.data(),GL_STATIC_DRAW);glEnableVertexAttribArray(0);glVertexAttribPointer(0,comps,GL_FLOAT,GL_FALSE,0,nullptr);glBindVertexArray(0);return a;}

bool Scene::init(){
  world=prog(world_V,world_F,"world");leafP=prog(leafP_V,leafP_F,"leaf");skyP=prog(skyP_V,skyP_F,"sky");airP=prog(airP_V,airP_F,"air");glassP=prog(glassP_V,glassP_F,"glass");
  seatP=prog(seatP_V,seatP_F,"seat");veil=prog(veil_V,veil_F,"veil");pts=prog(pts_V,pts_F,"points");tex=prog(tex_V,tex_F,"picture");wing=prog(wing_V,wing_F,"wing");line=prog(line_V,line_F,"line");
  copy=prog(COPY_V,COPY_F,"copy");padP=prog(pad_V,pad_F,"pad");ball=padMesh(true);knob=padMesh(false);personP=prog(person_V,person_F,"person");glUseProgram(personP.p);glUniform1i(personP["uTexA"],1);glUniform1i(personP["uTexN"],3);glUniform1i(personP["uSmall"],2);glUniform1i(personP["uWho"],6);
#ifdef HAVE_SKY2
  sky2P=prog(sky2P_V,sky2P_F,"sky2");
#endif
  std::vector<float> d;for(int i=0;i<=32;i++){float x=i/32.f-.5f;d.insert(d.end(),{x,-.5f,x,.5f});}stripV=vao1(d,2);segV=vao1({0,1},1);quadV=vao1({-1,-1,1,-1,-1,1,1,1},2);
  std::vector<float> P;std::vector<uint16_t> I;const int U=24,V=12;
  for(int j=0;j<=V;j++)for(int i=0;i<=U;i++){float a=i/(float)U*2*PI,b=j/(float)V*PI;P.insert(P.end(),{cosf(a)*sinf(b),cosf(b),sinf(a)*sinf(b)});}
  for(int j=0;j<V;j++)for(int i=0;i<U;i++){uint16_t q=j*(U+1)+i,w=q+U+1;uint16_t t[6]={q,(uint16_t)(q+1),w,(uint16_t)(q+1),(uint16_t)(w+1),w};I.insert(I.end(),t,t+6);}
  domeV=vao1(P,3);glBindVertexArray(domeV);GLuint ib;glGenBuffers(1,&ib);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ib);glBufferData(GL_ELEMENT_ARRAY_BUFFER,I.size()*2,I.data(),GL_STATIC_DRAW);glBindVertexArray(0);domeN=(int)I.size();
  picT=mkTex(true);std::vector<uint8_t> black(4*picW*picH,0);int levels=1;while((std::max(picW,picH)>>levels)>0)levels++;
  glTexStorage2D(GL_TEXTURE_2D,levels,GL_RGBA8,picW,picH);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,picW,picH,GL_RGBA,GL_UNSIGNED_BYTE,black.data());glGenerateMipmap(GL_TEXTURE_2D);
  smT=mkTex();glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,48,27);glGenFramebuffers(1,&smFbo);glBindFramebuffer(GL_FRAMEBUFFER,smFbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,smT,0);
  glClearColor(0,0,0,1);glClear(GL_COLOR_BUFFER_BIT);glBindFramebuffer(GL_FRAMEBUFFER,0);
  glGenBuffers(2,pbo);for(GLuint b:pbo){glBindBuffer(GL_PIXEL_PACK_BUFFER,b);glBufferData(GL_PIXEL_PACK_BUFFER,48*27*4,nullptr,GL_STREAM_READ);}glBindBuffer(GL_PIXEL_PACK_BUFFER,0);
  glUseProgram(leafP.p);glUniform1i(leafP["uCards"],5);glUseProgram(skyP.p);glUniform1i(skyP["uTexA"],1);
  if(sky2P.p){glUseProgram(sky2P.p);glUniform1i(sky2P["uTexA"],1);}
  for(Prog*p:{&world,&seatP}){glUseProgram(p->p);glUniform1i((*p)["uPic"],0);glUniform1i((*p)["uTexA"],1);glUniform1i((*p)["uSmall"],2);glUniform1i((*p)["uTexN"],3);glUniform1i((*p)["uCube"],4);}
  glUseProgram(veil.p);glUniform1i(veil["uSmall"],2);
  for(auto&z:zone)for(float&v:z)v=0;for(auto&z:zoneT)for(float&v:z)v=0;
  return error.empty();
}
void Scene::texArray(int which,int layers,int N,const void*rgba){
  GLuint&t=which==0?texA:which==1?texN:texC;if(t)glDeleteTextures(1,&t);glGenTextures(1,&t);glBindTexture(GL_TEXTURE_2D_ARRAY,t);
  int lv=1;while((N>>lv)>0)lv++;glTexStorage3D(GL_TEXTURE_2D_ARRAY,lv,GL_RGBA8,N,N,layers);glTexSubImage3D(GL_TEXTURE_2D_ARRAY,0,0,0,0,N,N,layers,GL_RGBA,GL_UNSIGNED_BYTE,rgba);glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
  GLint wr=which==2?GL_CLAMP_TO_EDGE:GL_REPEAT;glTexParameteri(GL_TEXTURE_2D_ARRAY,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);glTexParameteri(GL_TEXTURE_2D_ARRAY,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
  glTexParameteri(GL_TEXTURE_2D_ARRAY,GL_TEXTURE_WRAP_S,wr);glTexParameteri(GL_TEXTURE_2D_ARRAY,GL_TEXTURE_WRAP_T,wr);
  const char*ex=(const char*)glGetString(GL_EXTENSIONS);if(ex&&strstr(ex,"texture_filter_anisotropic"))glTexParameterf(GL_TEXTURE_2D_ARRAY,GL_TEXTURE_MAX_ANISOTROPY_EXT,4.f);
}
// ---- room files: named lists of numbers, then the meshes ----
struct Rd{const uint8_t*p,*e;bool ok=true;
  int i(){if(p+4>e){ok=false;return 0;}int v;memcpy(&v,p,4);p+=4;return v;}
  const uint8_t*blob(size_t&n){int l=i();if(!ok||l<0||p+l>e){ok=false;n=0;return p;}const uint8_t*r=p;n=l;p+=l+((4-l%4)%4);if(p>e)p=e;return r;}
  std::string s(){size_t n;auto b=blob(n);return std::string((const char*)b,n);}
  std::vector<float> fl(){size_t n;auto b=blob(n);std::vector<float> v(n/4);if(n)memcpy(v.data(),b,n/4*4);return v;}};
static void att(int ST,std::initializer_list<std::array<int,5>> l){for(auto&a:l){glEnableVertexAttribArray(a[0]);glVertexAttribPointer(a[0],a[1],a[2],a[3],ST,(void*)(intptr_t)a[4]);}}
static void baseAtt(int ST){att(ST,{{0,3,GL_FLOAT,0,0},{1,3,GL_BYTE,1,20},{2,2,GL_FLOAT,0,12},{3,4,GL_UNSIGNED_BYTE,1,24}});}

bool Scene::loadSeats(const uint8_t*d,size_t n){Rd r{d,d+n};int c=r.i();glBindVertexArray(0);
  for(int k=0;k<c&&r.ok;k++){std::string id=r.s();size_t vn,in;auto v=r.blob(vn);auto x=r.blob(in);if(!r.ok)return false;SeatM m;glGenBuffers(1,&m.v);glGenBuffers(1,&m.x);glBindBuffer(GL_ARRAY_BUFFER,m.v);glBufferData(GL_ARRAY_BUFFER,vn,v,GL_STATIC_DRAW);
    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,m.x);glBufferData(GL_ELEMENT_ARRAY_BUFFER,in,x,GL_STATIC_DRAW);m.n=(int)in/2;seatM[id]=m;}
  return r.ok;}
void Scene::freeRoom(Room*r){if(!r)return;glDeleteVertexArrays(1,&r->vao);glDeleteBuffers(1,&r->vbo);glDeleteBuffers(1,&r->ibo);if(r->cube)glDeleteTextures(1,&r->cube);
  for(auto&c:r->clouds){glDeleteVertexArrays(1,&c.vao);glDeleteBuffers(1,&c.vbo);}for(auto&s:r->sets){glDeleteVertexArrays(1,&s.vao);glDeleteBuffers(1,&s.vbo);}}

bool Scene::loadRoom(const uint8_t*d,size_t n,int seat_){
  Rd r{d,d+n};if(r.i()!=0x3252564e)return false;auto R=std::make_unique<Room>();int c=r.i();
  for(int k=0;k<c&&r.ok;k++){auto key=r.s();R->p[key]=r.fl();}
  R->chair=r.s();R->chairUp=r.s();R->probes=r.fl();size_t vn,in;auto v=r.blob(vn);auto x=r.blob(in);if(!r.ok)return false;
  glGenVertexArrays(1,&R->vao);glBindVertexArray(R->vao);glGenBuffers(1,&R->vbo);glBindBuffer(GL_ARRAY_BUFFER,R->vbo);glBufferData(GL_ARRAY_BUFFER,vn,v,GL_STATIC_DRAW);
  baseAtt(52);att(52,{{4,3,GL_UNSIGNED_BYTE,1,28},{5,4,GL_UNSIGNED_BYTE,1,32},{6,4,GL_UNSIGNED_BYTE,1,36},{7,4,GL_UNSIGNED_BYTE,1,40},{8,3,GL_UNSIGNED_BYTE,1,44},{9,3,GL_BYTE,1,48}});
  glGenBuffers(1,&R->ibo);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,R->ibo);glBufferData(GL_ELEMENT_ARRAY_BUFFER,in,x,GL_STATIC_DRAW);glBindVertexArray(0);R->n=(int)in/4;R->split=(int)R->f("split");R->leaf=(int)R->f("leaf",0,-1);
  if(R->chair.empty()&&R->seats()>0)measure(*R,v,vn);
  int cl=r.i();for(int k=0;k<cl&&r.ok;k++){Cloud o;o.move=r.i();o.house=r.i()!=0;auto f=r.fl();o.n=(int)f.size()/9;if(!o.n)continue;glGenVertexArrays(1,&o.vao);glBindVertexArray(o.vao);glGenBuffers(1,&o.vbo);glBindBuffer(GL_ARRAY_BUFFER,o.vbo);glBufferData(GL_ARRAY_BUFFER,f.size()*4,f.data(),GL_STATIC_DRAW);
    att(36,{{0,3,GL_FLOAT,0,0},{1,4,GL_FLOAT,0,12},{2,2,GL_FLOAT,0,28}});R->clouds.push_back(o);}
  glBindVertexArray(0);
  if(!R->chair.empty()){int N=R->seats();R->lit.assign(N*9*4,0);glGenTextures(1,&R->cube);glBindTexture(GL_TEXTURE_2D,R->cube);glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA16F,9,N);
    for(GLenum k:{GL_TEXTURE_MIN_FILTER,GL_TEXTURE_MAG_FILTER})glTexParameteri(GL_TEXTURE_2D,k,GL_NEAREST);for(GLenum k:{GL_TEXTURE_WRAP_S,GL_TEXTURE_WRAP_T})glTexParameteri(GL_TEXTURE_2D,k,GL_CLAMP_TO_EDGE);}
  if(!r.ok){freeRoom(R.get());return false;}
  if(nextRoom)freeRoom(nextRoom.get());
  int s=seat_<0||seat_>=R->seats()?(int)R->f("best"):seat_;
  if(!room){room=std::move(R);seat=s;fade=0;leaving=false;auto l=std::move(afterRoom);afterRoom.clear();for(auto&f:l)f();}else if(nextRoom){afterRoom.clear();nextRoom=std::move(R);nextRoomSeat=s;nextSeat=-1;}else{nextRoom=std::move(R);nextRoomSeat=s;nextSeat=-1;}
  return true;
}
// Seats: detailed near you, simpler with distance.
void Scene::placeSeats(){
  Room&R=*room;R.own=seat;R.ownQ=Q;seatsStale=false;auto taken=[&](int i){if(i==seat)return true;for(auto&g:guest)if(g.on&&g.seat==i)return true;for(auto&e:extras)if(e.seat==i)return true;return false;};V3 h=R.seat(seat);int N=R.seats();std::vector<std::pair<float,int>> o;
  for(int i=0;i<N;i++){V3 s=R.seat(i);float dz=(s.z-h.z)*(s.z>h.z+.1f?2.2f:1);o.push_back({hypotf(s.x-h.x,dz),i});}std::sort(o.begin(),o.end());
  static const int LOD[3][2]={{0,10},{4,24},{9,40}};std::map<std::string,std::vector<float>> L;
  for(int r=0;r<N;r++){int i=o[r].second;V3 s=R.seat(i);int q=r<LOD[Q][0]?2:r<LOD[Q][1]?1:0;auto&v=L[(taken(i)?R.chair:R.chairUp)+char('0'+q)];v.insert(v.end(),{s.x,s.y,s.z,(float)i});
    if(R.p.at("seats")[i*4+3]>0){auto&a=L[R.chair+"Arm"+char('0'+q)];a.insert(a.end(),{s.x,s.y,s.z,(float)i});}}
  for(auto&s:R.sets){glDeleteVertexArrays(1,&s.vao);glDeleteBuffers(1,&s.vbo);}R.sets.clear();
  for(auto&e:L){auto g=seatM.find(e.first);if(g==seatM.end())continue;SeatSet s;
    // In the order in which they lie around the viewer, eight to a block: a block behind the viewer isn't drawn.
    {std::vector<std::array<float,4>> a(e.second.size()/4);memcpy(a.data(),e.second.data(),e.second.size()*4);auto way=[&](const std::array<float,4>&q){return atan2f(q[0]-h.x,h.z-q[2]);};std::sort(a.begin(),a.end(),[&](auto&p,auto&q){return way(p)<way(q);});memcpy(e.second.data(),a.data(),e.second.size()*4);
      for(size_t i=0;i<a.size();i+=8){int n=(int)std::min<size_t>(8,a.size()-i);V3 lo{1e9f,1e9f,1e9f},hi{-1e9f,-1e9f,-1e9f};for(int k=0;k<n;k++){auto&q=a[i+k];lo={std::min(lo.x,q[0]),std::min(lo.y,q[1]),std::min(lo.z,q[2])};hi={std::max(hi.x,q[0]),std::max(hi.y,q[1]),std::max(hi.z,q[2])};}V3 m=(lo+hi)*.5f;s.blocks.push_back({(int)i,n,m+V3{0,.6f,0},len(hi-m)+1.f});}}
    glGenVertexArrays(1,&s.vao);glBindVertexArray(s.vao);glBindBuffer(GL_ARRAY_BUFFER,g->second.v);baseAtt(32);att(32,{{4,4,GL_UNSIGNED_BYTE,1,28}});glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,g->second.x);
    glGenBuffers(1,&s.vbo);glBindBuffer(GL_ARRAY_BUFFER,s.vbo);glBufferData(GL_ARRAY_BUFFER,e.second.size()*4,e.second.data(),GL_STATIC_DRAW);glEnableVertexAttribArray(5);glVertexAttribPointer(5,4,GL_FLOAT,GL_FALSE,0,nullptr);glVertexAttribDivisor(5,1);
    s.n=g->second.n;s.c=(int)e.second.size()/4;R.sets.push_back(s);}
  glBindVertexArray(0);
}
// Mixes the live film colours with the house and step lights for every seat.
void Scene::lightSeats(const float*G,float H,float V,float Fl){Room&R=*room;const float*p=R.probes.data();float*d=R.lit.data();int n=R.seats()*9;
  for(int i=0;i<n;i++,p+=15){float s=0,a=0;for(int c=0;c<3;c++){float f=p[c]*G[c]+p[3+c]*G[3+c]+p[6+c]*G[6+c],h=p[9+c]*(H+Fl)+p[12+c]*V;d[i*4+c]=f+h;s+=f;a+=f+h;}d[i*4+3]=a>1e-5f?s/a:0;}
  glBindTexture(GL_TEXTURE_2D,R.cube);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,9,R.seats(),GL_RGBA,GL_FLOAT,d);}

void Scene::setTablet(int i,int w,int h,const void*px,bool){Tablet&t=tab[i];
  if(!t.tex||t.tw!=w||t.th!=h){if(t.tex)glDeleteTextures(1,&t.tex);t.tex=mkTex(true);int lv=1;while((std::max(w,h)>>lv)>0)lv++;glTexStorage2D(GL_TEXTURE_2D,lv,GL_RGBA8,w,h);t.tw=w;t.th=h;}
  glBindTexture(GL_TEXTURE_2D,t.tex);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,px);glGenerateMipmap(GL_TEXTURE_2D);}

void Scene::picturePrepared(){
  tick++;if(tick%3)return;readLight();
  glBindFramebuffer(GL_FRAMEBUFFER,smFbo);glViewport(0,0,48,27);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);glDisable(GL_SCISSOR_TEST);glUseProgram(copy.p);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,picT);glUniform1i(copy["uTex"],0);
  bool S=picture3d&&mode==1,TB=picture3d&&mode==2;glUniform4f(copy["uR"],0,0,S?.5f:1,TB?.5f:1);glBindVertexArray(quadV);glDrawArrays(GL_TRIANGLE_STRIP,0,4);
  int k=(tick/3)&1;glBindBuffer(GL_PIXEL_PACK_BUFFER,pbo[k]);glReadPixels(0,0,48,27,GL_RGBA,GL_UNSIGNED_BYTE,nullptr);pboUsed[k]=true;glBindBuffer(GL_PIXEL_PACK_BUFFER,0);glBindFramebuffer(GL_FRAMEBUFFER,0);glBindVertexArray(0);
}
void Scene::readLight(){
  int k=((tick/3)&1);if(!pboUsed[k])return;glBindBuffer(GL_PIXEL_PACK_BUFFER,pbo[k]);auto*d=(const uint8_t*)glMapBufferRange(GL_PIXEL_PACK_BUFFER,0,48*27*4,GL_MAP_READ_BIT);if(!d){glBindBuffer(GL_PIXEL_PACK_BUFFER,0);return;}
  static float lin[256];if(lin[255]==0)for(int i=0;i<256;i++)lin[i]=powf(i/255.f,2.2f);
  if(oldPic.size()==48*27*4){float q=0;int c=0;for(int i=0;i<48*27*4;i+=16,c++)q+=abs(d[i]-oldPic[i])+abs(d[i+1]-oldPic[i+1]);motion+=(q/c/510-motion)*.12f;}
  oldPic.assign(d,d+48*27*4);float a[3][3]={};for(int y=0;y<27;y++)for(int x=0;x<48;x++)for(int c=0;c<3;c++)a[x/16][c]+=lin[d[(y*48+x)*4+c]]/(16*27);
  glUnmapBuffer(GL_PIXEL_PACK_BUFFER);glBindBuffer(GL_PIXEL_PACK_BUFFER,0);
  float mid[3];for(int c=0;c<3;c++)mid[c]=(a[0][c]+a[1][c]+a[2][c])/3;bool W=picture3d&&mode==3;
  for(int c=0;c<3;c++){if(room&&room->has("wing")){float s=W?1.f:.62f;zoneT[0][c]=a[0][c]*s*open*.72f;zoneT[1][c]=W?a[1][c]:mid[c];zoneT[2][c]=a[2][c]*s*open*.72f;}else for(int z=0;z<3;z++)zoneT[z][c]=a[z][c];}
  for(auto&z:zoneT)for(float&v:z)v*=dim*dim*sleep;
  float L=mid[0]*.3f+mid[1]*.55f+mid[2]*.15f;lumJump=std::max(0.f,L-lum);lum=L;
}
void Scene::feel(float dt){
  bool mo=room&&room->f("motion")>0;float l=playing?bassL:0,r=playing?bassR:0,e=std::max(l,r);
  // A jump in deep bass is a hit; a flash on screen at the same moment makes it a bigger one.
  if(e>.05f&&e>fx.slow*1.9f&&T-fx.last>.16f){float p=std::min(1.f,.25f+(e-fx.slow)*2.6f+std::min(.3f,lumJump*2));if(p>fx.hit*.9f){fx.hit=p;fx.last=T;if(mo&&p>.4f&&T-fx.flashAt>.6f){fx.flash=p;fx.puff=1;fx.flashAt=T;}}}
  fx.slow+=(e-fx.slow)*(1-expf(-dt*(e>fx.slow?.9f:2.5f)));fx.hit*=expf(-dt*4.2f);fx.flash*=expf(-dt*6);fx.puff=std::max(0.f,fx.puff-dt*.45f);
  fx.level=std::min(1.f,std::max(fx.hit,(e-.07f)*1.7f));if(fx.level<.04f)fx.level=0;fx.pan=e>.01f?(r-l)/(l+r):0;fx.shake=mo?fx.level:0;
}
void Scene::step(float dt){
  T+=dt;frame++;
  if(nextRoom||nextSeat>=0){fade=std::max(0.f,fade-dt*4);if(fade<=0){if(nextRoom){freeRoom(room.get());room=std::move(nextRoom);seat=nextRoomSeat;fx.puff=0;for(auto&g:guest){g.on=false;g.a=0;}auto l=std::move(afterRoom);afterRoom.clear();for(auto&f:l)f();}else seat=nextSeat;nextSeat=-1;}}
  else if(room&&!leaving)fade=std::min(1.f,fade+dt*2);else fade=std::max(0.f,fade-dt*3);
  bool anyTab=tab[0].show;float want=autoLights&&playing&&!anyTab?(room&&!room->chair.empty()?.035f:.07f)+std::max(0.f,roomDim-1)*.45f:autoLights&&playing?.5f:1;
  // Showtime: at the start of a film the lights go down slowly, and at the end they come up slowly. A pause is quicker.
  if(playing){if(T-playedAt>20)showAt=T;playedAt=T;}
  float k9=want<house?(playing&&T-showAt<14?.42f:1.6f):picture3d?1.3f:.45f;house+=(want-house)*(1-expf(-dt*k9));
  float k=1-expf(-dt*9);for(int z=0;z<3;z++)for(int c=0;c<3;c++)zone[z][c]+=(zoneT[z][c]-zone[z][c])*k;
  // Side screens snap on for big moments and go dark in between, like the real thing.
  if(sides==1&&playing&&(fx.level>.3f||motion>.085f)){if(open<.5f&&T-fx.offAt<4)fx.hold=-1;else fx.hold=T+8;}
  float w=sides==0||(sides==1&&T<fx.hold)?1:0;if(open>.9f&&w<.5f)fx.offAt=T;open+=std::max(-dt*2,std::min(dt*5,w-open));
  feel(dt);
  // Your eyes slowly adjust as the room goes dark.
  float w2=clampf(1.75f-.8f*house-1.1f*lum,.95f,1.6f);eyeE+=(w2-eyeE)*(1-expf(-dt*(w2>eyeE?.5f:2)));
  if(room&&fade>0){float w,h,y,z,c;screenSize(w,h,y,z,c);V3 me=room->seat(seat)+V3{0,1.2f,0};int i=0;
    for(Guest&g:guest){i++;g.a+=((g.on?1.f:0.f)-g.a)*(1-expf(-dt*7));if(!g.on)continue;
      // They watch the film; now and then somebody looks over at you, more often between films.
      float every=playing?47:13;if(T-g.glance>every+i*3.1f){g.glance=T;}bool look=T-g.glance<(playing?1.6f:2.6f)&&g.glance>5;V3 from=headOf(g),to=look?me:V3{sinf(T*.07f+i)*w*.12f,y+sinf(T*.05f+i*2)*h*.08f,z};V3 d=to-from;
      float ty=clampf(atan2f(-d.x,-d.z),-1.25f,1.25f),tp=clampf(atan2f(d.y,hypotf(d.x,d.z)),-.45f,.5f);if(g.browsing&&!look){tp=-.42f;ty*=.3f;}V3 q=headOf(g)-me;bool seen=dot(fwd,nrm(q))>.955f,fresh=T<g.shownTo;float want=names==2||(playing&&overFilm(g))?0:seen||fresh?1:names==1?0:playing&&!tab[0].show?.38f:.92f;g.tagA+=(want-g.tagA)*(1-expf(-dt*5));
      float k2=1-expf(-dt*4);g.yaw+=(ty-g.yaw)*k2;g.pitch+=(tp-g.pitch)*k2;}}
  if(room&&(crowdFor!=crowd*4096+seat||crowdIn!=room.get()))seatCrowd();
  if(room&&!extras.empty()){float w,h,y,z,c;screenSize(w,h,y,z,c);float k2=1-expf(-dt*2.5f);for(auto&e:extras){e.a+=(1-e.a)*(1-expf(-dt*4));uint32_t h2=hsh(e.seat*77+(uint32_t)((T+e.seat*1.37f)/(playing?9.f:5.f)));float ox=((h2&255)/255.f-.5f),oy=((h2>>8&255)/255.f-.5f);V3 d=V3{ox*w*.5f,y+oy*h*.4f,z}-(e.at+V3{0,1.2f,0});float ty=clampf(atan2f(-d.x,-d.z),-1.1f,1.1f),tp=clampf(atan2f(d.y,hypotf(d.x,d.z)),-.4f,.5f);if(!playing&&(h2>>16)%5<2)ty+=((h2>>20&1)?.9f:-.9f);if(playing&&(h2>>16)%37==0)ty+=.8f;e.yaw+=(ty-e.yaw)*k2;e.pitch+=(tp-e.pitch)*k2;}}
  for(PadView&p:pad)p.a+=((p.on?1.f:0.f)-p.a)*(1-expf(-dt*8));
  for(Tablet&t:tab)t.a+=((t.show?1.f:0.f)-t.a)*(1-expf(-dt*12));
}
void Scene::screenSize(float&w,float&h,float&y,float&z,float&curve)const{
  const Room&R=*room;float ra=R.f("scr",4);if(ra<=0)ra=16/9.f;w=R.f("scr",0)*R.f("sizes",size,1);h=w/ra;y=R.f("scr",1);z=R.f("scr",2);curve=R.f("scr",3);if(!R.has("wing")&&curveMode){static const float C[4]={0,0,.45f,.95f};curve=C[curveMode];}if(R.f("free")>0)y+=lift;if(aspect>ra)h=w/aspect;else w=h*aspect;}
bool Scene::hitScreen(V3 o,V3 d,float&u,float&v,float&t)const{
  if(!room)return false;float w,h,y,z,c;screenSize(w,h,y,z,c);V3 q=o+room->seat(seat);q.y-=y;q.z-=z;V3 p;
  if(c>.001f){float R=w/c,cx=q.x,cz=q.z-R,A=d.x*d.x+d.z*d.z,B=cx*d.x+cz*d.z,C=cx*cx+cz*cz-R*R,D=B*B-A*C;if(D<0||A<1e-6f)return false;t=(-B+sqrtf(D))/A;if(t<=0)return false;p=q+d*t;if(p.z>R)return false;u=atan2f(p.x,R-p.z)/c+.5f;}
  else{if(d.z>-1e-4f)return false;t=-q.z/d.z;if(t<=0)return false;p=q+d*t;u=p.x/w+.5f;}
  v=.5f-p.y/h;return u>=0&&u<=1&&v>=0&&v<=1;
}
bool Scene::overFilm(const Guest&g)const{
  if(!room||!g.tag||!g.th)return false;V3 eye{0,1.2f,0},c=headOf(g)+V3{0,.19f,0}-room->seat(seat);float l=std::max(len(c-eye),.2f),h=.24f*powf(std::max(1.f,l/1.2f),.8f),w=h*g.tw/g.th*.36f;
  V3 side=nrm(V3{-(c-eye).z,0,(c-eye).x});for(int i=-1;i<=1;i++)for(float k:{.0f,.4f,.95f}){V3 p=c+side*(w*i)+V3{0,h*k,0};float u,v,t;if(hitScreen(eye,nrm(p-eye),u,v,t))return true;}
  return false;
}
bool Scene::hitSeat(V3 o,V3 d,int&idx,float&t)const{
  if(!room||room->chair.empty()||nextSeat>=0)return false;const Room&R=*room;V3 me=R.seat(seat);o=o+me;t=1e9f;idx=-1;
  for(int i=0,n=R.seats();i<n;i++){if(i==seat)continue;V3 q=R.seat(i)-o;float far=dot(q,d);if(far<-1)continue;for(int k=0;k<3;k++){V3 c=q+V3{0,k==0?.95f:k==1?.62f:.42f,k==0?.34f:k==1?.30f:-.05f};float a=dot(c,d);if(a<.5f)continue;V3 e=c-d*a;float r=.29f;if(dot(e,e)<r*r&&a<t){t=a;idx=i;}}}
  if(idx<0)return false;for(auto&g:guest)if(g.on&&g.seat==idx)return false;return true;}
bool Scene::hitTablet(const Tablet&t,V3 o,V3 d,float&u,float&v,float&tt){
  if(!t.show)return false;V3 X{t.m.m[0],t.m.m[1],t.m.m[2]},Y{t.m.m[4],t.m.m[5],t.m.m[6]},Z{t.m.m[8],t.m.m[9],t.m.m[10]},C{t.m.m[12],t.m.m[13],t.m.m[14]};
  float dn=dot(d,Z);if(dn>-.01f)return false;tt=dot(C-o,Z)/dn;if(tt<0)return false;V3 l=o+d*tt-C;u=dot(l,X)/t.w+.5f;v=.5f-dot(l,Y)/t.h;return u>=0&&u<=1&&v>=0&&v<=1;}

// ---- the watch party ----
// Places without cinema seats: the light at each seat, read from the baked light of the surfaces around it.
void Scene::measure(Room&R,const uint8_t*v,size_t n){
  int N=R.seats();R.probes.assign(N*9*15,0);std::vector<float> W(N*9,0);const float*mx=R.p["mx"].data();static const V3 D[9]={{0,1,0},{0,1,0},{0,0,-1},{0,0,-1},{0,0,1},{0,0,1},{-1,0,0},{1,0,0},{0,-1,0}};
  for(size_t o=0;o+52<=n;o+=52){float p[3];memcpy(p,v+o,12);for(int s=0;s<N;s++){V3 q=R.seat(s)+V3{0,.8f,0};float dx=p[0]-q.x,dy=p[1]-q.y,dz=p[2]-q.z,r=dx*dx+dy*dy+dz*dz;if(r>9)continue;const int8_t*m=(const int8_t*)v+o+20;V3 nn{m[0]/127.f,m[1]/127.f,m[2]/127.f};if(v[o+27]>250)continue;
      float g[15];const uint8_t*b=v+o+32;for(int c=0;c<15;c++){float f=b[c]/255.f;g[c]=f*f*(c<3?mx[0]:c<6?mx[1]:c<9?mx[2]:c<12?mx[3]:mx[4]);}
      for(int k=0;k<9;k++){float a=dot(nn,D[k]);if(a<.4f)continue;float w=a*a/(.15f+r*r);float*t=&R.probes[(s*9+k)*15];for(int c=0;c<15;c++)t[c]+=g[c]*w;W[s*9+k]+=w;}}}
  for(int s=0;s<N;s++){float all[15]={},A=0;for(int k=0;k<9;k++){float*t=&R.probes[(s*9+k)*15],w=W[s*9+k];for(int c=0;c<15;c++)all[c]+=t[c];A+=w;}
    for(int k=0;k<9;k++){float*t=&R.probes[(s*9+k)*15],w=W[s*9+k];for(int c=0;c<15;c++)t[c]=(t[c]+all[c]/std::max(A,1e-4f)*.05f)/(w+.05f);}}
}
bool Scene::loadPeople(const uint8_t*d,size_t n){Rd r{d,d+n};if(r.i()!=0x31504c50)return false;int c=r.i();if(!instV)glGenBuffers(1,&instV);glBindBuffer(GL_ARRAY_BUFFER,instV);glBufferData(GL_ARRAY_BUFFER,64*2600,nullptr,GL_STREAM_DRAW);
  for(int k=0;k<c&&r.ok;k++){std::string id=r.s();size_t vn,in;auto v=r.blob(vn);auto x=r.blob(in);if(!r.ok)return false;Part m;glGenVertexArrays(1,&m.vao);glBindVertexArray(m.vao);glGenBuffers(1,&m.v);glGenBuffers(1,&m.x);glBindBuffer(GL_ARRAY_BUFFER,m.v);glBufferData(GL_ARRAY_BUFFER,vn,v,GL_STATIC_DRAW);
    att(24,{{0,3,GL_FLOAT,0,0},{1,3,GL_BYTE,1,12},{2,1,GL_UNSIGNED_BYTE,0,15},{3,4,GL_UNSIGNED_BYTE,1,16},{4,4,GL_UNSIGNED_BYTE,1,20}});glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,m.x);glBufferData(GL_ELEMENT_ARRAY_BUFFER,in,x,GL_STATIC_DRAW);for(int a=5;a<12;a++){glEnableVertexAttribArray(a);glVertexAttribDivisor(a,1);}m.n=(int)in/2;parts[id]=m;}
  glBindVertexArray(0);glGenTextures(1,&whoT);glActiveTexture(GL_TEXTURE6);glBindTexture(GL_TEXTURE_2D,whoT);glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA16F,12,160);for(GLenum k:{GL_TEXTURE_MIN_FILTER,GL_TEXTURE_MAG_FILTER})glTexParameteri(GL_TEXTURE_2D,k,GL_NEAREST);for(GLenum k:{GL_TEXTURE_WRAP_S,GL_TEXTURE_WRAP_T})glTexParameteri(GL_TEXTURE_2D,k,GL_CLAMP_TO_EDGE);glActiveTexture(GL_TEXTURE0);return r.ok;}
// Fills seats with strangers: always the same people in the same seats, never right beside the viewer.
void Scene::seatCrowd(){Room&R=*room;crowdFor=crowd*4096+seat;crowdIn=room.get();std::vector<Extra> old=std::move(extras);extras.clear();seatsStale=true;if(!crowd||R.chair.empty())return;
  V3 me=R.seat(seat);std::vector<std::pair<float,int>> o;int N=R.seats();for(int i=0;i<N;i++){uint32_t h=hsh(i*7919+N*31);if(h%100>=(crowd==1?17u:62u))continue;V3 s=R.seat(i);float dx=fabsf(s.x-me.x),dz=s.z-me.z;if(i==seat||dx<1.05f&&fabsf(dz)<.5f)continue;if(dx<.55f&&dz<0&&dz>-4.2f)continue;bool g2=false;for(auto&g:guest)g2|=g.on&&g.seat==i;if(g2)continue;o.push_back({dz>.5f?40+dz:hypotf(dx,dz),i});}
  std::sort(o.begin(),o.end());for(auto&e:o){if(extras.size()>=(size_t)(Q>1?120:Q>0?90:60))break;uint32_t h=hsh(e.second*131+N);Extra x;x.seat=e.second;x.look=h%16;x.top=(h>>5)%12;x.leg=(h>>9)%5;x.pose=(h>>13)&1;x.at=R.seat(e.second);x.size=.955f+.075f*((h>>16)%100)/100;for(auto&p:old)if(p.seat==x.seat){x.a=p.a;x.yaw=p.yaw;x.pitch=p.pitch;}extras.push_back(x);}}
void Scene::setGuest(int i,bool on,int s,V3 at,V3 col,int look,int want){
  if(!room||nextRoom){afterRoom.push_back([=]{setGuest(i,on,s,at,col,look,want);});return;}
  if(i<0||i>=GUESTS)return;Guest&g=guest[i];seatsStale=true;crowdFor=-1;if(!on){g.on=false;return;}
  bool ch=!room->chair.empty();int pose=ch?POSE_CHAIR:at.y<-.2f?POSE_FLOOR:at.y>.25f?POSE_STAND:POSE_CHAIR;if(!ch&&room->has("flame"))pose=POSE_FLOOR,at.y-=.36f;if(want>=0)pose=want;
  V3 to=at;if(!ch)to.y=pose==POSE_FLOOR?at.y+.36f:pose==POSE_STAND?at.y-.41f:at.y;if(!g.on||len(g.at-to)>.05f)g.a=0;g.on=true;g.seat=s;g.at=to;g.pose=pose;g.look=look&15;g.col=col;
}
void Scene::setTag(int i,int w,int h,const void*px){if(i<0||i>=GUESTS)return;Guest&g=guest[i];
  if(!g.tag||g.tw!=w||g.th!=h){if(g.tag)glDeleteTextures(1,&g.tag);g.tag=mkTex(true);int lv=1;while((std::max(w,h)>>lv)>0)lv++;glTexStorage2D(GL_TEXTURE_2D,lv,GL_RGBA8,w,h);g.tw=w;g.th=h;}
  glBindTexture(GL_TEXTURE_2D,g.tag);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,w,h,GL_RGBA,GL_UNSIGNED_BYTE,px);glGenerateMipmap(GL_TEXTURE_2D);}
void Scene::guests(const M4&PV,V3 eye,const float*G,float H,float V,float Fl,float b,const float*av){
  if(parts.empty())return;Room&R=*room;bool ch=!R.chair.empty(),real=R.f("real")>0;float sw,sh,sy,sz,cu;screenSize(sw,sh,sy,sz,cu);int N=R.seats();
  if(whoAt!=frame){whoAt=frame;const Cull cull(PV,eye,true);struct Inst{float a[4],b[4],c[4];uint8_t col[4][4];};std::map<std::pair<std::string,bool>,std::vector<Inst>> L;std::vector<float> K;int row=0;V3 me=R.seat(seat)+V3{0,1.2f,0};
    auto one=[&](V3 at,int seatI,int pose,int alt,int look,V3 top,int leg,float size,float yaw,float pitch,float a,float arm,float sway,bool corn,float ph,int least){
      if(row>=160||a<.02f||!cull.sees(at+V3{0,.8f,0},1.25f))return;int s=seatI;if(s<0||s>=N){float best=1e9f;s=0;for(int k=0;k<N;k++){float d=len(R.seat(k)-at);if(d<best){best=d;s=k;}}}if((size_t)(s+1)*9*15>R.probes.size())return;
      const float*p=R.probes.data()+s*9*15;const float*fz=p+3*15;for(int k=0;k<9;k++,p+=15){float fs=0,sum=0,q[3];for(int c=0;c<3;c++){float f=p[c]*G[c]+p[3+c]*G[3+c]+p[6+c]*G[6+c],h=p[9+c]*(H+Fl)+p[12+c]*V;q[c]=f+h;fs+=f;sum+=f+h;}K.insert(K.end(),{q[0],q[1],q[2],sum>1e-5f?fs/sum:0});}
      for(int z=0;z<3;z++)K.insert(K.end(),{fz[z*3]*G[z*3],fz[z*3+1]*G[z*3+1],fz[z*3+2]*G[z*3+2],0});
      const Look&l=LOOKS[look&15];float t=T+ph*17,bl=fmodf(t,3.1f+fmodf(ph*1.7f,2.4f));bl=bl<.16f?1-fabsf(bl-.08f)/.08f:0;Inst i;i.a[0]=at.x;i.a[1]=at.y;i.a[2]=at.z;i.a[3]=(float)row++;i.b[0]=yaw;i.b[1]=pitch;i.b[2]=sinf(T*1.35f+ph*1.9f)*.0045f;i.b[3]=bl;i.c[0]=headY(pose);i.c[1]=pose==POSE_STAND?-.04f:0;i.c[2]=arm;i.c[3]=sway;
      auto put=[](uint8_t*o,V3 c,float w){float v[4]={sqrtf(c.x),sqrtf(c.y),sqrtf(c.z),w};for(int k=0;k<4;k++)o[k]=(uint8_t)lrintf(clampf(v[k],0,1)*255);};put(i.col[0],top,size*(.55f+.45f*a));put(i.col[1],LEGS[leg%5],!l.woman?1:0);put(i.col[2],SKIN[l.skin%6],0);put(i.col[3],HAIR[l.shade%6],0);
      float d=len(at+V3{0,1,0}-me);int q=d<(Q>1?3.2f:Q>0?2.2f:1.3f)?0:d<(Q>0?6.5f:4.f)?1:2;q=std::max(q,least);std::string S=l.woman?"w_":"m_";static const char*P[3]={"rest","floor","stand"};std::string e(1,char('0'+q)),e2(1,char('0'+std::min(q,2)));
      L[{S+(pose==0&&(alt||corn)?"lap":P[pose])+e,false}].push_back(i);L[{S+"head"+e,true}].push_back(i);L[{std::string("hair")+char('0'+(q>=2&&l.hair==1?0:l.hair))+e,true}].push_back(i);if(l.beard)L[{"beard"+e2,true}].push_back(i);if(l.glasses&&q<2)L[{"glasses"+e,true}].push_back(i);if(corn&&pose==0)L[{"popcorn"+e2,false}].push_back(i);};
    int k=0;for(auto&g:guest){k++;if(!g.on)continue;float w=T-g.wave,up=w>0&&w<2.6f?std::min(1.f,std::min(w*4,(2.6f-w)*3)):0;up=up*up*(3-2*up);V3 top{std::max(g.col.x*.5f,.018f),std::max(g.col.y*.5f,.018f),std::max(g.col.z*.5f,.018f)};one(g.at,g.seat,g.pose,k&1,g.look,top,g.look,1,g.yaw,g.pitch,g.a,up*2.35f,up*(sinf(w*9)*.24f-.30f),up<=0&&(g.look%3)==0,k*1.f,0);}
    // Strangers are sorted by distance. Only the nearest are drawn in full, so that a full house stays within what the headset can draw.
    int rank=0;for(auto&e:extras){int least=Q>1?(rank<3?0:rank<18?1:rank<60?2:3):Q>0?(rank<4?1:rank<16?2:3):(rank<2?1:rank<8?2:3);rank++;one(e.at,e.seat,0,e.pose,e.look,TOPS[e.top],e.leg,e.size,e.yaw,e.pitch,e.a,0,0,(e.seat*7+e.look)%5==0,e.seat*.37f,least);}
    glActiveTexture(GL_TEXTURE6);glBindTexture(GL_TEXTURE_2D,whoT);if(row)glTexSubImage2D(GL_TEXTURE_2D,0,0,0,12,row,GL_RGBA,GL_FLOAT,K.data());glActiveTexture(GL_TEXTURE0);
    batches.clear();std::vector<Inst> all;for(auto&e:L){auto m=parts.find(e.first.first);if(m==parts.end())continue;batches.push_back({&m->second,(int)all.size(),(int)e.second.size(),e.first.second});all.insert(all.end(),e.second.begin(),e.second.end());}
    static_assert(sizeof(Inst)==64,"instance");glBindBuffer(GL_ARRAY_BUFFER,instV);if(all.size()>2600)all.resize(2600);glBufferData(GL_ARRAY_BUFFER,64*2600,nullptr,GL_STREAM_DRAW);if(!all.empty())glBufferSubData(GL_ARRAY_BUFFER,0,all.size()*64,all.data());}
  if(batches.empty())return;const Prog&u=personP;glUseProgram(u.p);glActiveTexture(GL_TEXTURE6);glBindTexture(GL_TEXTURE_2D,whoT);glActiveTexture(GL_TEXTURE0);
  glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform3f(u["uEye"],eye.x,eye.y,eye.z);glUniform3f(u["uSC"],0,sy,sz);glUniform1f(u["uHalfW"],sw/2);glUniform1f(u["uHalfH"],sh/2);glUniform1f(u["uFine"],Q>0?1:0);glUniform1f(u["uSeated"],ch?1:0);glUniform3f(u["uShoulder"],.178f,.971f,.118f);
  glUniform3fv(u["uFog"],1,R.p.at("fog").data());glUniform1f(u["uFogD"],R.f("fogD"));glUniform1f(u["uFogH"],R.f("fogH"));glUniform1f(u["uHouse"],std::min(1.f,house+fx.flash));glUniform1f(u["uFade"],b);glUniform1f(u["uExp"],(ch||real?eyeE:1)*gain());
  glBindBuffer(GL_ARRAY_BUFFER,instV);for(auto&e:batches){glUniform1f(u["uHead"],e.head?1:0);glBindVertexArray(e.p->vao);char*o=(char*)(intptr_t)(e.from*64);for(int k=0;k<3;k++)glVertexAttribPointer(5+k,4,GL_FLOAT,0,64,o+k*16);for(int k=0;k<4;k++)glVertexAttribPointer(8+k,4,GL_UNSIGNED_BYTE,1,64,o+48+k*4);glDrawElementsInstanced(GL_TRIANGLES,e.p->n,GL_UNSIGNED_SHORT,nullptr,e.n);drawn+=(long)e.p->n/3*e.n;}
}
void Scene::tags(const M4&PV,V3 eye,float b){
  fwd=nrm({PV.m[3],PV.m[7],PV.m[11]});const Prog&u=tex;glUseProgram(u.p);glUniform1f(u["uCrt"],0);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform1f(u["uVig"],0);glUniform1f(u["uCurve"],0);glUniform1f(u["uSolid"],0);glUniform4f(u["uR"],0,0,1,1);glUniform2f(u["uSharp"],0,0);glUniform3f(u["uTint"],1,1,1);glUniform1i(u["uTex"],0);glBindVertexArray(stripV);
  for(auto&g:guest){if(g.a<.05f||!g.tag)continue;V3 c=headOf(g)+V3{0,.19f,0},d=c-eye;float l=len(d);V3 dir=d*(1/std::max(l,.01f));float a=g.tagA*g.a*b;if(a<.02f)continue;float h=.24f*powf(std::max(1.f,l/1.2f),.8f),w=h*g.tw/g.th;c.y+=h*.5f;
    glUniform1f(u["uA"],a);glUniform2f(u["uSize"],w,h);glUniformMatrix4fv(u["uM"],1,0,trs(c.x,c.y,c.z,atan2f(-dir.x,-dir.z),asinf(clampf(dir.y,-1,1))).m);glBindTexture(GL_TEXTURE_2D,g.tag);glDrawArrays(GL_TRIANGLE_STRIP,0,66);}
}
// Lit by what lights the seat you are in. Drawn over everything else, since your hands are the nearest thing there is.
void Scene::pads(const M4&PV,V3 eye,const float*G,float H,float V,float b){
  if(pad[0].a<.02f&&pad[1].a<.02f)return;Room&R=*room;V3 li[3]{{.2f,.2f,.2f},{.2f,.2f,.2f},{.2f,.2f,.2f}},fi;size_t at=(size_t)seat*9*15;
  if(at+9*15<=R.probes.size())for(int k=0;k<3;k++){const float*p=R.probes.data()+at+(k==0?0:k==1?2:4)*15;float q[3],w[3];for(int c=0;c<3;c++){w[c]=p[c]*G[c]+p[3+c]*G[3+c]+p[6+c]*G[6+c];q[c]=(w[c]+p[9+c]*H+p[12+c]*V)*eyeE*gain();}li[k]={q[0],q[1],q[2]};if(k==1)fi={w[0],w[1],w[2]};}
  float sw,sh,sy,sz,cu;screenSize(sw,sh,sy,sz,cu);V3 q=R.seat(seat);const Prog&u=padP;glUseProgram(u.p);glEnable(GL_DEPTH_TEST);glDepthMask(GL_TRUE);glDepthRangef(0,.02f);glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
  glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform3f(u["uEye"],eye.x,eye.y,eye.z);glUniform3f(u["uUp"],li[0].x,li[0].y,li[0].z);glUniform3f(u["uFront"],li[1].x,li[1].y,li[1].z);glUniform3f(u["uBack"],li[2].x,li[2].y,li[2].z);glUniform3f(u["uFilm"],fi.x,fi.y,fi.z);glUniform3f(u["uScr"],-q.x,sy-q.y,sz-q.z);
  for(int i=0;i<2;i++){const PadView&p=pad[i];if(p.a<.02f)continue;float m=i?1:-1;glUniform1f(u["uA"],p.a*b);
    auto part=[&](const PadMesh&g,const M4&M,V3 s,V3 c,float gloss,bool lit){glUniformMatrix4fv(u["uM"],1,0,M.m);glUniform3f(u["uS"],s.x,s.y,s.z);glUniform3f(u["uC"],c.x,c.y,c.z);glUniform1f(u["uGloss"],gloss);glUniform1f(u["uLit"],lit?.85f:0);glBindVertexArray(g.vao);glDrawElements(GL_TRIANGLES,g.n,GL_UNSIGNED_SHORT,nullptr);};
    auto in=[&](const M4&b2,float x,float y,float z,float ry=0,float rx=0){return mul(b2,trs(x,y,z,ry,rx));};
    const V3 dark{.045f,.046f,.052f},soft{.10f,.10f,.115f},pale{.55f,.53f,.50f};
    // the handle runs from the head to the palm, wherever the headset says that is
    V3 h0=xf(p.aim,{0,-.016f,.052f}),h1=xf(p.hold,{0,0,.040f}),ax=h1-h0;float L=len(ax);if(L<.02f||L>.25f){h1=xf(p.aim,{0,-.055f,.135f});ax=h1-h0;L=len(ax);}V3 Y=ax*(1/L),X=nrm(cross(Y,rot(p.aim,{0,0,-1}))),Z=cross(X,Y),c=(h0+h1)*.5f;M4 H1;float v[16]={X.x,X.y,X.z,0,Y.x,Y.y,Y.z,0,Z.x,Z.y,Z.z,0,c.x,c.y,c.z,1};memcpy(H1.m,v,sizeof v);
    part(ball,H1,{.0155f,L*.5f+.017f,.0185f},dark,.25f,false);
    part(ball,in(p.aim,0,-.010f,.040f),{.027f,.0165f,.036f},dark,.35f,false);
    part(knob,in(p.aim,0,.0015f,.040f,0,.10f),{.0225f,.0035f,.030f},soft,.3f,false);
    // the trigger tips back under the finger; the side button sinks in
    part(ball,in(p.aim,0,-.024f+p.trig*.003f,.022f+p.trig*.008f,0,.5f+p.trig*.35f),{.0095f,.0135f,.012f},soft,.6f,p.raw&1);
    V3 g{-m*(.0135f-p.grip*.004f),-L*.10f,.009f};part(ball,mul(H1,trans(g)),{.007f,.017f,.009f},soft,.6f,p.raw&2);
    // stick, A or X, B or Y, and the menu button on the left
    M4 S=in(p.aim,-m*.0085f,.0065f,.030f);S=mul(S,trs(0,0,0,0,-p.sy*.38f));{M4 r;float a=-p.sx*.38f,cc=cosf(a),ss=sinf(a);float w[16]={cc,ss,0,0,-ss,cc,0,0,0,0,1,0,0,0,0,1};memcpy(r.m,w,sizeof w);S=mul(S,r);}
    float dn=p.raw&16?-.0022f:0;part(knob,mul(S,trans({0,.004f+dn,0})),{.0040f,.006f,.0040f},dark,.4f,false);part(knob,mul(S,trans({0,.0115f+dn,0})),{.0082f,.0024f,.0082f},dark,.5f,p.raw&16);
    part(knob,in(p.aim,m*.0115f,p.raw&4?.0052f:.0068f,.048f),{.0052f,.0024f,.0052f},pale,.5f,p.raw&4);
    part(knob,in(p.aim,m*.0125f,p.raw&8?.0052f:.0068f,.0335f),{.0052f,.0024f,.0052f},pale,.5f,p.raw&8);
    if(!i)part(knob,in(p.aim,.004f,.0058f,.058f),{.0030f,.0018f,.0030f},soft,.5f,p.raw&32);
  }
  glDepthRangef(0,1);glBindVertexArray(0);
}
void Scene::view(const M4&PV0,V3 eye0,int ei,float px){
  if(!room||fade<=0&&false)return;Room&R=*room;V3 q=R.seat(seat),eye=eye0+q;M4 PV=mul(PV0,trans(q*-1));
  float b=fade*sleep,mh=R.f("minH"),ho=mh+(1-mh)*house,ex=gain(),sw,sh,sy,sz,curve;bool W3=picture3d&&mode==3,ch=R.f("chair")>0,real=R.f("real")>0,fire=R.f("fire")>0,sk=R.has("sky"),wg=R.has("wing");
  screenSize(sw,sh,sy,sz,curve);float ra=R.f("scr",4);if(ra<=0)ra=16/9.f;float fw=R.f("scr",0)*R.f("sizes",size,1),bw=fw*1.016f,bh=fw/ra+fw*.016f;
  float G[9],av[3];for(int i=0;i<9;i++)G[i]=zone[i/3][i%3]*(ch?4.2f:real?3.1f:3.8f)*PI*b;for(int c=0;c<3;c++)av[c]=(zone[0][c]+zone[1][c]+zone[2][c])/3;
  float fk=fx.flash*1.3f*b,vk=(fire?(.7f+.3f*ho)*(.86f+.1f*sinf(T*11.3f)*sinf(T*7.1f+1)+.07f*sinf(T*23.7f)*sinf(T*3.3f)):ch?.24f+.76f*ho:.42f+.58f*ho)*b;
  if(ch){if(R.own!=seat||R.ownQ!=Q||seatsStale)placeSeats();if(litAt!=frame){litAt=frame;glActiveTexture(GL_TEXTURE4);lightSeats(G,ho*b,vk,fk);}}
  glActiveTexture(GL_TEXTURE5);glBindTexture(GL_TEXTURE_2D_ARRAY,texC);glActiveTexture(GL_TEXTURE3);glBindTexture(GL_TEXTURE_2D_ARRAY,texN);glActiveTexture(GL_TEXTURE2);glBindTexture(GL_TEXTURE_2D,smT);
  glActiveTexture(GL_TEXTURE1);glBindTexture(GL_TEXTURE_2D_ARRAY,texA);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,picT);
  glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glDepthMask(GL_TRUE);glDisable(GL_BLEND);glDisable(GL_CULL_FACE);
  float k=fx.shake,off[3]={sinf(T*71)*.009f*k,(sinf(T*53)*.012f+sinf(T*9)*.02f)*k,sinf(T*61+1)*.012f*k};
  const float*fog=R.p.at("fog").data();const float*S=sk?R.p.at("sky").data():nullptr;const float*mx=R.p.at("mx").data();float hl=std::min(1.f,house+fx.flash);
  auto common=[&](const Prog&u){
    glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform3f(u["uEye"],eye.x,eye.y,eye.z);glUniform3f(u["uH"],ho*b,ho*b,ho*b);glUniform3f(u["uV"],vk,vk,vk);glUniform3f(u["uSC"],0,sy,sz);
    glUniform3fv(u["uFog"],1,fog);glUniform1f(u["uFogD"],R.f("fogD"));glUniform1f(u["uHouse"],hl);glUniform1f(u["uFade"],b);glUniform1f(u["uGain"],T*1.5f);glUniform1f(u["uExp"],(ch||real?eyeE:1)*ex);glUniform1f(u["uFine"],Q>0?1:0);glUniform1f(u["uFogH"],R.f("fogH"));glUniform1f(u["uEnvOn"],real?1:0);
    if(real){float e[3][3];if(S)for(int c=0;c<3;c++){e[0][c]=S[c]*1.2f;e[1][c]=S[3+c]*1.3f+S[6+c]*.25f;e[2][c]=fog[c]*.18f;if(R.f("sky",14)==2)for(int i=0;i<2;i++)e[i][c]*=.4f;}
      else{const float w[3][3]={{.2f,.135f,.07f},{.13f,.08f,.036f},{.07f,.032f,.012f}};for(int i=0;i<3;i++)for(int c=0;c<3;c++)e[i][c]=w[i][c]*(.25f+.75f*ho)+av[c]*.1f;}
      glUniform3fv(u["uEnvT"],1,e[0]);glUniform3fv(u["uEnvH"],1,e[1]);glUniform3fv(u["uEnvG"],1,e[2]);}
    glUniform4f(u["uScr"],0,sy,sz,sw);glUniform4f(u["uR"],W3?1/3.f:0,W3?1/3.f:picture3d&&mode==1?.5f:1,0,sw/sh);};
  const Cull cull(PV,eye,false);drawn=0;
  // The scene is dark but opaque: seats first, then the room behind them.
  if(ch){glUseProgram(seatP.p);common(seatP);glActiveTexture(GL_TEXTURE4);glBindTexture(GL_TEXTURE_2D,R.cube);glActiveTexture(GL_TEXTURE0);glUniform3fv(seatP["uOff"],1,off);for(auto&e:R.sets){glBindVertexArray(e.vao);glBindBuffer(GL_ARRAY_BUFFER,e.vbo);
    for(size_t i=0;i<e.blocks.size();){if(!cull.sees(e.blocks[i].at,e.blocks[i].r)){i++;continue;}int from=e.blocks[i].from,n=0;while(i<e.blocks.size()&&cull.sees(e.blocks[i].at,e.blocks[i].r))n+=e.blocks[i++].n;glVertexAttribPointer(5,4,GL_FLOAT,GL_FALSE,0,(void*)(intptr_t)(from*16));glDrawElementsInstanced(GL_TRIANGLES,e.n,GL_UNSIGNED_SHORT,nullptr,n);drawn+=(long)e.n/3*n;}}}
  // The room comes in pieces; those in view that follow each other go in one call.
  auto part=[&](int a,int z){auto it=R.p.find("pieces");if(it==R.p.end()){if(z>a)glDrawElements(GL_TRIANGLES,z-a,GL_UNSIGNED_INT,(void*)(intptr_t)(a*4));return;}const auto&q=it->second;int from=-1,to=-1;auto go=[&]{if(to>from){glDrawElements(GL_TRIANGLES,to-from,GL_UNSIGNED_INT,(void*)(intptr_t)(from*4));drawn+=(to-from)/3;}};
    for(size_t i=0;i+5<q.size();i+=6){int f=(int)q[i],n=(int)q[i+1];if(f<a||f>=z||!cull.sees({q[i+2],q[i+3],q[i+4]},q[i+5]+.05f))continue;if(f!=to){go();from=f;}to=f+n;}go();};
  glUseProgram(world.p);common(world);glUniform3fv(world["uG"],3,G);glUniform4fv(world["uMax"],1,mx);glUniform1f(world["uMaxP"],mx[4]);glUniform3f(world["uFlash"],fk,fk,fk*1.1f);glBindVertexArray(R.vao);glUniform3f(world["uOff"],0,0,0);part(0,R.split);
  if(R.leaf<0&&R.n>R.split){glUniform3fv(world["uOff"],1,off);part(R.split,R.n);}
  if(R.leaf>=0){glEnable(GL_SAMPLE_ALPHA_TO_COVERAGE);glUseProgram(leafP.p);common(leafP);glUniform3fv(leafP["uG"],3,G);glUniform4fv(leafP["uMax"],1,mx);glUniform1f(leafP["uMaxP"],mx[4]);glBindVertexArray(R.vao);part(R.leaf,R.n);glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE);}
  if(R.has("win")&&R.f("winKind")<.5f){const Prog&u=glassP;glUseProgram(u.p);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform3f(u["uW"],R.f("win",0),R.f("win",1),R.f("win",2));glUniform2f(u["uS"],R.f("win",3),R.f("win",4));glUniform3f(u["uEye"],eye.x,eye.y,eye.z);glUniform1f(u["uT"],T);glUniform1f(u["uFade"],b);glUniform1f(u["uExp"],eyeE*ex);
    glUniform3f(u["uLit"],.2f*ho+av[0]*.12f,.12f*ho+av[1]*.12f,.05f*ho+av[2]*.12f);glBindVertexArray(stripV);glDrawArrays(GL_TRIANGLE_STRIP,0,66);}
  if(sk){int kind=(int)R.f("sky",14);const Prog&u=kind>0&&sky2P.p?sky2P:skyP;glUseProgram(u.p);glDepthMask(GL_FALSE);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform3f(u["uEye"],eye.x,eye.y,eye.z);glUniform3fv(u["uTop"],1,S);glUniform3fv(u["uHor"],1,S+3);glUniform3fv(u["uGlow"],1,S+6);V3 m=nrm({S[10],S[11],S[12]});glUniform3f(u["uMoon"],m.x,m.y,m.z);
    glUniform1f(u["uGA"],S[9]);glUniform1f(u["uCloud"],R.p.at("sky").size()>13?R.p.at("sky")[13]:.5f);glUniform1i(u["uKind"],kind);glUniform1f(u["uGain"],T);glUniform1f(u["uFade"],b);glUniform1f(u["uExp"],eyeE*ex);float f=.45f+.55f*house;glUniform3f(u["uFog"],fog[0]*f,fog[1]*f,fog[2]*f);glUniform1f(u["uFogK"],R.f("fogH")>0?.9f:.35f);
    glBindVertexArray(domeV);glDrawElements(GL_TRIANGLES,domeN,GL_UNSIGNED_SHORT,nullptr);glDepthMask(GL_TRUE);}
  guests(PV,eye,G,ho*b,vk,fk,b,av);
  // screens
  {const Prog&u=tex;glUseProgram(u.p);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform1i(u["uTex"],0);glBindVertexArray(stripV);glUniform3f(u["uTint"],1,1,1);glUniform2f(u["uSharp"],0,0);
    float crt=R.f("crt")>0?240*sh/(sw*.75f):0;glUniform1f(u["uCrt"],crt);glUniform1f(u["uVig"],ch?.05f:0);glUniform1f(u["uCurve"],curve);glUniform1f(u["uSolid"],1);glUniform2f(u["uSize"],bw,bh);glUniformMatrix4fv(u["uM"],1,0,trs(0,sy,sz-.04f,0,0).m);glDrawArrays(GL_TRIANGLE_STRIP,0,66);
    glUniform1f(u["uSolid"],0);glUniform1f(u["uA"],b*dim);glUniform3f(u["uTint"],1,1-.16f*warm,1-.48f*warm);if(sharp&&Q>0)glUniform2f(u["uSharp"],1.f/picW,1.f/picH);glUniform2f(u["uSize"],sw,sh);glUniformMatrix4fv(u["uM"],1,0,trs(0,sy,sz,0,0).m);
    if(W3)glUniform4f(u["uR"],1/3.f,0,1/3.f,1);else if(picture3d&&mode==1)glUniform4f(u["uR"],ei*.5f,0,.5f,1);else if(picture3d&&mode==2)glUniform4f(u["uR"],0,ei*.5f,1,.5f);else glUniform4f(u["uR"],0,0,1,1);glDrawArrays(GL_TRIANGLE_STRIP,0,66);}
  if(wg&&open>.01f){float gx=R.f("wing",0),z0=R.f("wing",1),gl=R.f("wing",2);const Prog&u=wing;glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);glUseProgram(u.p);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform1i(u["uTex"],0);glUniform2f(u["uSize"],gl,sh);glUniform1f(u["uA"],b*dim);glUniform1f(u["uOpen"],open);glUniform1f(u["uReal"],W3?1:0);
    for(float s:{-1.f,1.f}){glUniform1f(u["uSide"],s);glUniformMatrix4fv(u["uM"],1,0,trs(s*(gx-.012f),sy,z0+gl/2,-s*PI/2,0).m);glDrawArrays(GL_TRIANGLE_STRIP,0,66);}}
  // glows, stars, rain, fireflies, dust, mist
  glEnable(GL_BLEND);glBlendFunc(GL_ONE,GL_ONE);glDepthMask(GL_FALSE);bool shafts=R.has("shafts")&&Q>0;
  if(R.has("flame")||shafts){const Prog&u=airP;glUseProgram(u.p);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform3f(u["uEye"],eye.x,eye.y,eye.z);glUniform1f(u["uT"],T);glBindVertexArray(stripV);
    if(shafts&&S){V3 m=nrm({S[10],S[11],S[12]});glUniform1i(u["uKind"],1);glUniform3f(u["uUp"],m.x,m.y,m.z);glUniform3f(u["uCol"],.55f,.72f,.74f);auto&s=R.p.at("shafts");for(size_t i=0;i*2+1<s.size();i++){glUniform3f(u["uBase"],s[i*2],-.3f,s[i*2+1]);glUniform2f(u["uWH"],1.5f+(i%3)*.7f,13);glUniform1f(u["uSeed"],i+1.f);glUniform1f(u["uK"],.05f*b*(.6f+.4f*house));glDrawArrays(GL_TRIANGLE_STRIP,0,66);}}
    if(R.has("flame")){glUniform1i(u["uKind"],0);glUniform3f(u["uUp"],0,1,0);static const float F[3][5]={{0,0,.62f,.82f,1},{-.13f,.07f,.42f,.5f,.75f},{.14f,.05f,.42f,.56f,.75f}};for(int i=0;i<3;i++){glUniform3f(u["uBase"],R.f("flame",0)+F[i][0],R.f("flame",1),R.f("flame",2)+F[i][1]);glUniform2f(u["uWH"],F[i][2],F[i][3]);glUniform1f(u["uSeed"],i*3.7f+1);glUniform1f(u["uK"],F[i][4]*b*std::min(1.f,.25f+ex));glDrawArrays(GL_TRIANGLE_STRIP,0,66);}}}
  if((ch||real)&&Q>0){const Prog&u=veil;glUseProgram(u.p);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform2f(u["uHalf"],sw/2,sh/2);glUniform3f(u["uS0"],0,sy,sz);glUniform1f(u["uCv"],curve);glUniform1f(u["uT"],T);glBindVertexArray(stripV);glUniform1i(u["uKind"],0);glUniform3fv(u["uCol"],1,av);glUniform1f(u["uK"],.085f*b*eyeE);if(!wg)glDrawArrays(GL_TRIANGLE_STRIP,0,66);
    if(R.has("beam")&&Q>1){glUniform1i(u["uKind"],1);glUniform3f(u["uB"],R.f("beam",0),R.f("beam",1),R.f("beam",2));glUniform1f(u["uK"],.02f*R.f("beamK",0,1)*b*(1-(real?.3f:.6f)*house));for(int i=0;i<6;i++){glUniform1f(u["uRow"],-.9f+i*.36f);glDrawArrays(GL_TRIANGLE_STRIP,0,66);}}}
  {const Prog&u=pts;glUseProgram(u.p);glUniformMatrix4fv(u["uPV"],1,0,PV.m);glUniform1f(u["uT"],T);glUniform1f(u["uPx"],px);glUniform1f(u["uPuff"],fx.puff);
    for(auto&c:R.clouds){if(c.move==3&&fx.puff<=0)continue;bool lit=c.move==5||c.move==3;glUniform1i(u["uMove"],c.move);glUniform1f(u["uK"],(c.house?(.15f+.85f*ho)*b:b)*std::min(1.5f,ex));float t[3]={1,1,1};if(lit)for(int i=0;i<3;i++)t[i]=.12f*house+1.6f*av[i]+.05f;glUniform3fv(u["uTint"],1,t);glBindVertexArray(c.vao);glDrawArrays(GL_POINTS,0,c.n);}}
  glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);tags(PV,eye,b);
  // tablets and pointers sit on top of everything
  glDisable(GL_DEPTH_TEST);glBlendFunc(GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
  {const Prog&u=tex;glUseProgram(u.p);glUniform1f(u["uCrt"],0);glUniformMatrix4fv(u["uPV"],1,0,PV0.m);glUniform1f(u["uVig"],0);glUniform1f(u["uCurve"],0);glUniform1f(u["uSolid"],0);glUniform4f(u["uR"],0,0,1,1);glUniform2f(u["uSharp"],0,0);float tw=warm*.6f;glUniform3f(u["uTint"],1,1-.16f*tw,1-.48f*tw);glBindVertexArray(stripV);
    for(Tablet&t:tab)if(t.tex&&t.a>.02f){glUniformMatrix4fv(u["uM"],1,0,t.m.m);glUniform2f(u["uSize"],t.w,t.h);glUniform1f(u["uA"],t.a*(&t==&tab[4]&&sleep>0?std::max(sleep,.7f):sleep));glBindTexture(GL_TEXTURE_2D,t.tex);glDrawArrays(GL_TRIANGLE_STRIP,0,66);}}
  glUseProgram(line.p);glUniformMatrix4fv(line["uPV"],1,0,PV0.m);glBindVertexArray(segV);
  for(auto&r:rays){V3 e=r.o+r.d*r.t,b2=r.onScreen?r.o+r.d*std::min(r.t,1.6f):e;glUniform3f(line["uA"],r.o.x,r.o.y,r.o.z);glUniform3f(line["uB"],b2.x,b2.y,b2.z);glDrawArrays(GL_LINES,0,2);
    if(r.hit){float s=.011f*(r.onScreen?std::max(1.f,r.t*.55f):1);for(int k2=0;k2<4;k2++){float a=k2*PI/4;V3 g=r.nx*(cosf(a)*s)+r.ny*(sinf(a)*s),p=e-g,w=e+g;for(int f=0;f<2;f++){V3 A=f?w:p,B=f?p:w;glUniform3f(line["uA"],A.x,A.y,A.z);glUniform3f(line["uB"],B.x,B.y,B.z);glDrawArrays(GL_LINES,0,2);}}}}
  pads(PV0,eye0,G,ho*b,vk,b*sleep);
  // a ring round the seat being pointed at
  if(hoverSeat>=0&&hoverSeat<R.seats()&&!R.chair.empty()){V3 c=R.seat(hoverSeat)+V3{0,.80f,.30f},v=eye-c;v=v*(1/std::max(len(v),.01f));V3 x=nrm(cross(V3{0,1,0},v)),y=cross(v,x);c=c+v*.25f;float w=.36f+.012f*sinf(T*5);for(int j=0;j<3;j++)for(int i=0;i<28;i++){float r0=w+j*.008f,a0=i*2*PI/28,a1=(i+1)*2*PI/28;V3 A=c+x*(cosf(a0)*r0)+y*(sinf(a0)*r0*1.2f),B=c+x*(cosf(a1)*r0)+y*(sinf(a1)*r0*1.2f);glUniformMatrix4fv(line["uPV"],1,0,PV.m);glUniform3f(line["uA"],A.x,A.y,A.z);glUniform3f(line["uB"],B.x,B.y,B.z);glDrawArrays(GL_LINES,0,2);}}
  glDepthMask(GL_TRUE);glBindVertexArray(0);
}
