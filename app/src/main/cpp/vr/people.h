// The people of a watch party: small modelled figures sitting in the seats around the viewer, looking at the film.
// Built from a few smooth shapes when somebody comes in; lit by the light measured at their seat.
#pragma once
#include <cstdint>
#include <vector>
#include "vecmath.h"

struct PV{V3 p,n;uint8_t c[4];uint8_t b[4];}; // colour + shine; which part turns (0 body, 1 head, 2 right arm), surface
struct Figure{
  std::vector<PV> v;std::vector<uint16_t> x;V3 neck,shoulder;
  uint8_t bone=0,mat=0;
  // A skin over rings of points; the ends are closed.
  void rings(const std::vector<std::vector<V3>>&r,V3 col,float shine){
    int base=(int)v.size(),K=(int)r[0].size(),R=(int)r.size();auto q=[](float f){return(uint8_t)std::max(0.f,std::min(255.f,f*255+.5f));};
    auto put=[&](V3 p){PV a;a.p=p;a.n={0,0,0};a.c[0]=q(sqrtf(col.x));a.c[1]=q(sqrtf(col.y));a.c[2]=q(sqrtf(col.z));a.c[3]=q(shine);a.b[0]=bone;a.b[1]=mat;a.b[2]=a.b[3]=0;v.push_back(a);};
    for(auto&g:r)for(V3 p:g)put(p);
    V3 a{0,0,0},b{0,0,0};for(V3 p:r[0])a=a+p*(1.f/K);for(V3 p:r[R-1])b=b+p*(1.f/K);put(a);put(b);
    size_t from=x.size();auto tri=[&](int i,int j,int k){x.push_back(base+i);x.push_back(base+j);x.push_back(base+k);};
    for(int j=0;j<R-1;j++)for(int i=0;i<K;i++){int n=(i+1)%K,p=j*K+i,q2=j*K+n;tri(p,p+K,q2);tri(q2,p+K,q2+K);}
    for(int i=0;i<K;i++){int n=(i+1)%K;tri(R*K,i,n);tri(R*K+1,(R-1)*K+n,(R-1)*K+i);}
    V3 mid=(a+b)*.5f;for(size_t t=from;t<x.size();t+=3){PV&A=v[x[t]],&B=v[x[t+1]],&C=v[x[t+2]];V3 n=cross(B.p-A.p,C.p-A.p);A.n=A.n+n;B.n=B.n+n;C.n=C.n+n;}
    // outward, whichever way round the rings went
    float s=0;for(int i=0;i<R*K;i++){V3 c=a+(b-a)*(float(i/K)/std::max(1,R-1));s+=dot(v[base+i].n,v[base+i].p-c);}(void)mid;
    for(int i=base;i<(int)v.size();i++)v[i].n=nrm(v[i].n*(s<0?-1.f:1.f));
  }
  // Level rings: {height, middle z, half width, half depth}
  void loft(std::initializer_list<std::array<float,4>> l,V3 col,float shine,int K=16,float x0=0){std::vector<std::vector<V3>> r;
    for(auto&g:l){std::vector<V3> o;for(int i=0;i<K;i++){float a=i*6.2831853f/K,c=cosf(a),s=sinf(a);float e=.86f;o.push_back({x0+copysignf(powf(fabsf(c),e),c)*g[2],g[0],g[1]+copysignf(powf(fabsf(s),e),s)*g[3]});}r.push_back(o);}rings(r,col,shine);}
  void ball(V3 c,V3 r,V3 col,float shine,int K=12,int R=8,float from=0,float to=1){std::vector<std::vector<V3>> o;
    for(int j=0;j<=R;j++){float b=(from+(to-from)*j/R)*3.14159f;b=std::max(.02f,std::min(3.12f,b));std::vector<V3> g;for(int i=0;i<K;i++){float a=i*6.2831853f/K;g.push_back({c.x+cosf(a)*sinf(b)*r.x,c.y+cosf(b)*r.y,c.z+sinf(a)*sinf(b)*r.z});}o.push_back(g);}rings(o,col,shine);}
  // A limb through points, each with its own thickness, bending smoothly.
  void limb(std::vector<std::pair<V3,float>> k,V3 col,float shine,int K=10,int steps=4){
    std::vector<std::pair<V3,float>> p;int N=(int)k.size();for(int i=0;i<N-1;i++)for(int s=0;s<steps;s++){float t=s/(float)steps;auto&A=k[std::max(0,i-1)],&B=k[i],&C=k[i+1],&D=k[std::min(N-1,i+2)];
      auto cr=[&](float a,float b,float c,float d){return .5f*(2*b+(c-a)*t+(2*a-5*b+4*c-d)*t*t+(3*b-a-3*c+d)*t*t*t);};float m=.72f;V3 q{cr(A.first.x,B.first.x,C.first.x,D.first.x),cr(A.first.y,B.first.y,C.first.y,D.first.y),cr(A.first.z,B.first.z,C.first.z,D.first.z)};V3 l=B.first+(C.first-B.first)*t;p.push_back({l+(q-l)*m,B.second+(C.second-B.second)*t});}
    p.push_back(k.back());std::vector<std::vector<V3>> r;V3 up{.93f,.21f,.13f};int M=(int)p.size();
    for(int i=0;i<M;i++){V3 d=nrm(p[std::min(M-1,i+1)].first-p[std::max(0,i-1)].first);up=up-d*dot(up,d);if(len(up)<.05f)up=V3{.3f,.9f,.3f}-d*dot(V3{.3f,.9f,.3f},d);up=nrm(up);V3 a=up,b=cross(d,up);
      std::vector<V3> g;for(int j=0;j<K;j++){float t=j*6.2831853f/K;g.push_back(p[i].first+(a*cosf(t)+b*sinf(t))*p[i].second);}r.push_back(g);}
    rings(r,col,shine);}
};

enum{POSE_CHAIR=0,POSE_FLOOR=1,POSE_STAND=2,POSE_STOOL=3};
// Origin: the floor under the seat; facing -z, with the eyes where the viewer's would be. [style] picks hat and extras.
inline Figure figure(int pose,V3 col,int style){
  Figure f;bool sit=pose==POSE_CHAIR||pose==POSE_STOOL;float d=sit?0:pose==POSE_FLOOR?-.36f:.41f;
  const V3 skin{.52f,.36f,.27f},jean{.035f,.045f,.075f},shoe{.55f,.54f,.52f},dark{.045f,.032f,.026f},eye{.008f,.007f,.007f};
  V3 top=col*.62f;top={std::max(top.x,.03f),std::max(top.y,.03f),std::max(top.z,.03f)};V3 trim=top*.55f;V3 hat=style%4==1?V3{.05f,.055f,.07f}:V3{std::min(1.f,col.x*.45f+.10f),std::min(1.f,col.y*.45f+.10f),std::min(1.f,col.z*.45f+.10f)};
  enum{CLOTH=14,PLAIN=0};
  // sweater, its hood lying on the back
  f.mat=CLOTH;f.bone=0;float z0=pose==POSE_STAND?-.04f:0;
  f.loft({{.47f+d,.05f,.13f,.10f},{.50f+d,.055f,.172f,.130f},{.58f+d,.07f,.172f,.128f},{.70f+d,.092f+z0,.158f,.116f},{.82f+d,.105f+z0,.166f,.118f},{.91f+d,.102f+z0,.176f,.108f},{.965f+d,.097f+z0,.160f,.092f},{1.005f+d,.09f+z0,.118f,.082f},{1.035f+d,.084f+z0,.076f,.070f},{1.06f+d,.078f+z0,.064f,.062f}},top,.05f,20);
  f.ball({0,.965f+d,.152f+z0},{.112f,.066f,.050f},top*.9f,.05f,14,8);f.loft({{.475f+d,.055f,.168f,.126f},{.485f+d,.055f,.178f,.135f},{.515f+d,.057f,.178f,.135f},{.525f+d,.057f,.170f,.128f}},trim,.05f,20);
  // legs
  for(float s:{-1.f,1.f}){f.mat=CLOTH;
    if(sit){f.limb({{{s*.085f,.505f,.06f},.088f},{{s*.10f,.525f,-.18f},.080f},{{s*.115f,.525f,-.40f},.066f},{{s*.12f,.33f,-.455f},.056f},{{s*.12f,.11f,-.44f},.046f}},jean,.04f,11);f.mat=PLAIN;f.ball({s*.125f,.052f,-.505f},{.046f,.046f,.118f},shoe,.25f);f.ball({s*.125f,.018f,-.505f},{.050f,.018f,.125f},shoe*.35f,.1f);}
    else if(pose==POSE_FLOOR){float zz=s>0?0:-.075f;f.limb({{{s*.085f,.115f,.05f},.086f},{{s*.23f,.13f,-.10f},.078f},{{s*.335f,.11f,-.25f},.064f},{{s*.13f,.075f,-.36f+zz},.054f},{{-s*.10f,.07f,-.33f+zz},.043f}},jean,.04f,11);f.mat=PLAIN;f.ball({-s*.17f,.055f,-.325f+zz},{.10f,.044f,.048f},shoe,.25f);}
    else{f.limb({{{s*.085f,.50f+d,.05f},.090f},{{s*.092f,.72f,.02f},.082f},{{s*.095f,.48f,.0f},.062f},{{s*.098f,.28f,.03f},.057f},{{s*.10f,.09f,.04f},.046f}},jean,.04f,11);f.mat=PLAIN;f.ball({s*.105f,.05f,-.02f},{.046f,.046f,.12f},shoe,.25f);}
  }
  // arms; the right one can wave
  f.shoulder={.178f,.935f+d,.10f+z0};
  for(float s:{-1.f,1.f}){f.bone=s>0?2:0;f.mat=CLOTH;V3 sh{s*.178f,.925f+d,.10f+z0},el{s*.255f,.70f+d,.055f+z0},wr{s*.165f,.605f+d,-.155f},ha{s*.135f,.60f+d,-.215f};
    if(pose==POSE_FLOOR){wr={s*.24f,.555f+d,-.19f};ha={s*.25f,.535f+d,-.25f};}if(pose==POSE_STAND){el={s*.27f,.71f+d,-.02f};wr={s*.16f,.70f+d,-.25f};ha={s*.12f,.70f+d,-.30f};}
    f.limb({{sh+V3{-s*.050f,.040f,.0f},.022f},{sh+V3{-s*.018f,.022f,0},.050f},{sh+V3{s*.012f,-.025f,-.003f},.0605f},{{(sh.x+el.x)*.5f+s*.012f,(sh.y+el.y)*.5f,(sh.z+el.z)*.5f},.055f},{el,.049f},{{(wr.x+el.x)*.5f,(wr.y+el.y)*.5f-.006f,(wr.z+el.z)*.5f},.043f},{wr,.036f}},top,.05f,10);
    f.mat=PLAIN;V3 dir=nrm(ha-wr);f.limb({{wr-dir*.01f,.027f},{wr+dir*.03f,.034f},{ha,.036f},{ha+dir*.045f,.028f},{ha+dir*.07f,.014f}},skin,.18f,9,3);f.limb({{ha+V3{-s*.02f,.012f,.0f},.015f},{ha+V3{-s*.045f,.018f,-.015f},.014f},{ha+V3{-s*.052f,.012f,-.04f},.009f}},skin,.18f,7,2);}
  // head
  float y=d,z=z0;f.bone=0;f.mat=PLAIN;f.limb({{{0,1.0f+y,.082f+z},.052f},{{0,1.06f+y,.072f+z},.047f},{{0,1.115f+y,.058f+z},.048f}},skin,.18f,12,2);
  f.bone=1;f.neck={0,1.085f+y,.07f+z};
  f.loft({{1.078f+y,.004f+z,.026f,.030f},{1.092f+y,.004f+z,.044f,.052f},{1.118f+y,.016f+z,.060f,.074f},{1.150f+y,.026f+z,.070f,.086f},{1.190f+y,.034f+z,.076f,.093f},{1.230f+y,.038f+z,.078f,.096f},{1.265f+y,.041f+z,.073f,.092f},{1.295f+y,.044f+z,.056f,.074f},{1.313f+y,.046f+z,.030f,.042f}},skin,.18f,18);
  f.limb({{{0,1.195f+y,-.050f+z},.007f},{{0,1.178f+y,-.060f+z},.0095f},{{0,1.166f+y,-.060f+z},.0115f},{{0,1.160f+y,-.052f+z},.008f}},skin,.2f,8,2);
  for(float s:{-1.f,1.f}){f.ball({s*.079f,1.185f+y,.045f+z},{.011f,.027f,.018f},skin*.92f,.15f,8,6);f.ball({s*.031f,1.190f+y,-.0505f+z},{.0098f,.0112f,.007f},eye,1,10,6);f.limb({{{s*.044f,1.212f+y,-.046f+z},.004f},{{s*.030f,1.217f+y,-.054f+z},.005f},{{s*.016f,1.214f+y,-.058f+z},.004f}},dark,.05f,6,2);}
  f.limb({{{-.024f,1.133f+y,-.049f+z},.0032f},{{0,1.1265f+y,-.0555f+z},.0042f},{{.024f,1.133f+y,-.049f+z},.0032f}},skin*.45f,.1f,6,3);
  V3 hc{0,1.236f+y,.046f+z};
  if(style%4==0){f.mat=CLOTH;f.ball(hc,{.088f,.112f,.108f},hat,.03f,18,8,0,.52f);f.loft({{1.226f+y,.042f+z,.084f,.103f},{1.230f+y,.042f+z,.091f,.110f},{1.262f+y,.044f+z,.090f,.109f},{1.268f+y,.044f+z,.084f,.103f}},hat*.8f,.03f,18);f.ball({0,1.356f+y,.05f+z},{.026f,.024f,.026f},hat*1.2f,.02f,10,6);}
  else if(style%4==1){f.mat=CLOTH;f.ball(hc,{.088f,.100f,.110f},hat,.04f,18,10,0,.52f);f.limb({{{0,1.243f+y,-.03f+z},.03f},{{0,1.243f+y,-.075f+z},.03f}},hat,.04f,6,1);f.loft({{1.232f+y,-.070f+z,.062f,.058f},{1.237f+y,-.074f+z,.066f,.064f},{1.245f+y,-.070f+z,.062f,.058f}},hat*.8f,.08f,16);f.ball({0,1.185f+y,.092f+z},{.077f,.080f,.060f},dark,.12f,14,8);}
  else{f.mat=PLAIN;f.ball({0,1.232f+y,.050f+z},{.088f,.102f,.110f},dark,.16f,18,10,0,.52f);f.ball({0,1.185f+y,.092f+z},{.080f,.090f,.062f},dark,.16f,16,9);
    if(style%4==3){f.ball({0,1.315f+y,.115f+z},{.042f,.040f,.042f},dark,.16f,12,8);}else for(float s:{-1.f,1.f})f.ball({s*.078f,1.20f+y,.035f+z},{.012f,.045f,.030f},dark,.14f,8,6);}
  // popcorn in the lap
  if(sit&&(style/4)%2==0){f.bone=0;f.mat=PLAIN;const V3 red{.50f,.03f,.03f},wh{.72f,.69f,.62f};V3 c{0,.60f,-.215f};int K=20;std::vector<std::vector<V3>> r;for(float h:{0.f,.05f,.10f,.15f}){std::vector<V3> g;for(int i=0;i<K;i++){float a=i*6.2831853f/K,q=.050f+h*.16f;g.push_back(c+V3{cosf(a)*q,h,sinf(a)*q});}r.push_back(g);}size_t at=f.v.size();f.rings(r,wh,.2f);
    for(size_t i=0;i<r.size()*K;i++)if((i%K/2)%2)for(int k=0;k<3;k++)f.v[at+i].c[k]=(uint8_t)(255*sqrtf((&red.x)[k]));for(int i=0;i<22;i++){float a=i*2.4f,q=.0145f*sqrtf(i+.3f);f.ball(c+V3{cosf(a)*q,.152f+.012f*(i%3)-.0035f*i*.3f+.012f,sinf(a)*q},{.0115f,.0095f,.0115f},{.80f,.66f,.34f},.05f,6,4);}}
  if(pose==POSE_STOOL){f.bone=0;f.mat=CLOTH;f.loft({{.385f,.03f,.17f,.15f},{.392f,.03f,.20f,.18f},{.418f,.03f,.20f,.18f},{.425f,.03f,.18f,.16f}},{.05f,.07f,.05f},.04f,16);f.mat=9;for(float s:{-1.f,1.f})for(float e:{-1.f,1.f})f.limb({{{s*.17f,.39f,.03f+e*.15f},.010f},{{s*.17f,.0f,.03f-e*.15f},.010f}},{.25f,.25f,.26f},.5f,6,1);}
  return f;
}

static const char*person_V=R"GLSL(
layout(location=0) in vec3 aP;layout(location=1) in vec3 aN;layout(location=2) in vec4 aC;layout(location=3) in vec4 aB;
uniform mat4 uPV;uniform vec3 uAt,uNeck,uShoulder,uSC;uniform vec4 uMove,uK[9];uniform vec2 uArm; // uMove: head turn, head tilt, breath, size
out vec3 vP,vN,vC,vL,vO,vD;out vec2 vM;
vec3 ry(vec3 p,float a){float c=cos(a),s=sin(a);return vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x);}
vec3 rx(vec3 p,float a){float c=cos(a),s=sin(a);return vec3(p.x,c*p.y-s*p.z,s*p.y+c*p.z);}
vec3 rz(vec3 p,float a){float c=cos(a),s=sin(a);return vec3(c*p.x-s*p.y,s*p.x+c*p.y,p.z);}
void main(){float b=floor(aB.x*255.+.5);vec3 p=aP,n=aN;vO=aP;
  if(b==1.){p=uNeck+ry(rx(p-uNeck,uMove.y),uMove.x);n=ry(rx(n,uMove.y),uMove.x);}
  else if(b==2.&&uArm.x>0.){p=uShoulder+rz(rx(p-uShoulder,uArm.x),uArm.y);n=rz(rx(n,uArm.x),uArm.y);}
  if(b==0.)p.z-=uMove.z*smoothstep(.45,.0,abs(p.y-uNeck.y+.22))*step(n.z,.3);if(b>0.)p.y+=uMove.z*.35;
  p*=uMove.w;vP=p+uAt;vN=n;vC=aC.rgb*aC.rgb;vM=vec2(aC.a,floor(aB.y*255.+.5));
  vec3 q=n*n;q/=max(q.x+q.y+q.z,.001);float hi=smoothstep(.35,1.,aP.y);
  vec4 u=n.y>0.?mix(uK[0],uK[1],smoothstep(.6,1.15,aP.y)):uK[8],z=n.z<0.?mix(uK[2],uK[3],hi):mix(uK[4],uK[5],hi),x=n.x<0.?uK[6]:uK[7];
  vec4 l=u*q.y+z*q.z+x*q.x;float ao=b==1.?1.:mix(.62,1.,smoothstep(-.35,.35,n.y+(aP.y-uNeck.y)*.8+.35));vL=l.rgb*ao;
  vec3 g=vec3(dot(uK[7].rgb-uK[6].rgb,vec3(.33)),dot(uK[1].rgb-uK[8].rgb,vec3(.33)),dot(uK[5].rgb-uK[3].rgb,vec3(.33)));
  vD=normalize(mix(normalize(g+vec3(0.,.0005,0.)),normalize(uSC-vP),l.a)+vec3(0.,.001,0.));
  gl_Position=uPV*vec4(vP,1.);})GLSL";
static const char*person_F=R"GLSL(
in vec3 vP,vN,vC,vL,vO,vD;in vec2 vM;out vec4 o;uniform highp sampler2DArray uTexA;uniform vec3 uEye,uFog,uFilm;uniform float uFogD,uFogH,uHouse,uFade,uExp;
vec3 tone(vec3 x){return clamp(x*(2.51*x+.03)/(x*(2.43*x+.59)+.14),0.,1.);}
void main(){vec3 n=normalize(vN),v=uEye-vP;float d=length(v);v/=d;if(dot(n,v)<0.)n=-n;
  vec3 a=abs(n);vec2 u=a.z>a.x&&a.z>a.y?vO.xy:a.x>a.y?vO.zy:vO.xz;vec3 al=vC*mix(vec3(1.),texture(uTexA,vec3(u*4.,vM.y)).rgb*2.,vM.y>.5?.8:.25);
  float w=.45+.75*max(dot(n,vD),0.);vec3 c=al*vL*w*.62;
  float f=1.-max(dot(n,v),0.);f*=f;vec3 h=normalize(vD+v);c+=vL*pow(max(dot(n,h),0.),mix(8.,70.,vM.x))*vM.x*.55;
  c+=vL*f*f*(vM.y>.5?.16:.10)+uFilm*f*max(-n.z*.6+.4,0.)*.10; // the film's light on the edge of them
  c*=uExp;float g=1.-exp(-uFogD*d*(1.+uFogH*exp(-max(vP.y+.1,0.)*.85)));c=mix(c,uFog*(.45+.55*uHouse)*uFade+vL*uFogD*.2,g);
  float z=fract(sin(dot(gl_FragCoord.xy,vec2(12.99,78.23)))*43758.5);o=vec4(pow(tone(c),vec3(.4545))+(z-.5)/170.,1.);})GLSL";
