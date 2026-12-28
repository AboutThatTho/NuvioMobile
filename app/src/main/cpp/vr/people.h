// The people in the seats: friends from the watch party and, if wanted, an audience. The figures were sculpted ahead of
// time (.github/launcher-quest/people/sculpt.cpp); every point knows how open it is to light from around, from above and from the left,
// middle and right of the screen, so the film's changing colours fall on faces and clothes with their own shadows.
#pragma once
#include <cstdint>
#include "vecmath.h"
enum{POSE_CHAIR=0,POSE_FLOOR=1,POSE_STAND=2};
struct Look{uint8_t woman,skin,hair,shade,glasses,beard;};
static const Look LOOKS[16]={{0,1,1,1,0,0},{1,1,5,2,0,0},{0,4,0,0,0,1},{1,3,4,0,0,0},{0,0,0,3,1,0},{1,0,2,4,0,0},{0,2,1,0,0,1},{1,2,3,0,1,0},{0,5,6,0,0,0},{1,4,5,0,0,0},{0,1,0,5,1,1},{1,5,3,0,0,0},{0,2,4,1,0,0},{1,1,2,1,1,0},{0,3,0,0,1,1},{1,2,5,1,0,0}};
static const V3 SKIN[6]={{.49f,.325f,.250f},{.43f,.270f,.193f},{.37f,.218f,.148f},{.30f,.168f,.108f},{.185f,.098f,.062f},{.105f,.056f,.037f}};
static const V3 HAIR[6]={{.012f,.010f,.009f},{.036f,.021f,.013f},{.088f,.050f,.028f},{.23f,.145f,.070f},{.105f,.036f,.017f},{.20f,.195f,.19f}};
static const V3 LEGS[5]={{.028f,.040f,.075f},{.018f,.019f,.022f},{.110f,.092f,.066f},{.045f,.048f,.050f},{.060f,.075f,.110f}};
static const V3 TOPS[12]={{.055f,.065f,.085f},{.30f,.045f,.040f},{.055f,.115f,.080f},{.34f,.30f,.24f},{.020f,.022f,.026f},{.42f,.26f,.07f},{.10f,.15f,.28f},{.22f,.08f,.13f},{.16f,.16f,.165f},{.075f,.20f,.21f},{.26f,.13f,.06f},{.48f,.47f,.44f}};

static const char*person_V=R"GLSL(
layout(location=0) in vec3 aP;layout(location=1) in vec3 aN;layout(location=2) in float aM;layout(location=3) in vec4 aL;layout(location=4) in vec4 aE;
layout(location=5) in vec4 iA;layout(location=6) in vec4 iB;layout(location=7) in vec4 iC;layout(location=8) in vec4 iTop;layout(location=9) in vec4 iLeg;layout(location=10) in vec4 iSkin;layout(location=11) in vec4 iHair;
// iA place and row; iB head turn, tilt, breath, blink; iC head height, head depth, arm, sway; the colours' fourth numbers: size, bearded, glasses, look
uniform mat4 uPV;uniform vec3 uSC,uShoulder;uniform float uHead,uHalfW,uSeated;uniform highp sampler2D uWho;
out vec3 vP,vN,vO,vC,vA;out vec4 vL;out vec3 vM;flat out vec3 vE0,vE1,vE2,vSk;out float vBl;
vec3 ry(vec3 p,float a){float c=cos(a),s=sin(a);return vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x);}
vec3 rx(vec3 p,float a){float c=cos(a),s=sin(a);return vec3(p.x,c*p.y-s*p.z,s*p.y+c*p.z);}
vec3 rz(vec3 p,float a){float c=cos(a),s=sin(a);return vec3(c*p.x-s*p.y,s*p.x+c*p.y,p.z);}
vec4 k(int i){return texelFetch(uWho,ivec2(i,int(iA.w)),0);}
void main(){vec3 p=aP,n=aN;vO=aP;float m=floor(aM+.5);
  if(uHead>.5){vec3 q=vec3(0.,1.095,.035);p=q+ry(rx(p-q,iB.y),iB.x);n=ry(rx(n,iB.y),iB.x);p.yz+=iC.xy;p.y+=iB.z*.3;}
  else{float w=aE.y;if(w>0.&&iC.z>0.){vec3 a=uShoulder+rz(rx(p-uShoulder,iC.z*w),iC.w*w);n=rz(rx(n,iC.z*w),iC.w*w);p=a;}
    float y=p.y-iC.x;p.z-=iB.z*smoothstep(.22,.0,abs(y-.88))*step(n.z,.4);p.y+=iB.z*.3*smoothstep(.75,1.,y);if(m<.5&&aP.y>.96+iC.x&&w<.01){float t=smoothstep(1.+iC.x,1.11+iC.x,aP.y);p.x+=0.;}}
  p*=iTop.a;vP=p+iA.xyz;vN=n;vL=vec4(aL.x,aL.yzw);vM=vec3(m,iLeg.a,iHair.a);vBl=iB.w;vSk=iSkin.rgb*iSkin.rgb;
  vC=m<.5?vSk:m<1.5||m==7.?iTop.rgb*iTop.rgb:m<2.5?iLeg.rgb*iLeg.rgb:m==4.||m==8.?iHair.rgb*iHair.rgb:m<3.5?vec3(.30,.29,.28):vec3(.02);
  vec3 q=n*n;q/=max(q.x+q.y+q.z,.001);float hi=smoothstep(.35,1.,aP.y);
  vec4 u=n.y>0.?mix(k(0),k(1),smoothstep(.6,1.15,aP.y)):k(8),z=n.z<0.?mix(k(2),k(3),hi):mix(k(4),k(5),hi),x=n.x<0.?k(6):k(7);
  vec4 l=u*q.y+z*q.z+x*q.x;float back=uSeated*step(uHead,.5)*smoothstep(-.1,.6,n.z)*smoothstep(1.02,.9,aP.y);
  float up=mix(1.,.25+.75*aE.x,max(n.y,0.)*.7+.2);vA=l.rgb*(1.-l.a*max(.35,1.-n.z*.5-.5))*mix(.18,1.,aL.x)*up*(1.-.8*back);vL.yzw*=1.-.7*back;
  vE0=k(9).rgb;vE1=k(10).rgb;vE2=k(11).rgb;gl_Position=uPV*vec4(vP,1.);})GLSL";
static const char*person_F=R"GLSL(
in vec3 vP,vN,vO,vC,vA;in vec4 vL;in vec3 vM;flat in vec3 vE0,vE1,vE2,vSk;in float vBl;out vec4 o;
uniform highp sampler2DArray uTexA,uTexN;uniform sampler2D uSmall;uniform vec3 uEye,uFog,uSC,uTub;uniform float uHead,uFogD,uFogH,uHouse,uFade,uExp,uHalfW,uFine,uHalfH;
vec3 tone(vec3 x){return clamp(x*(2.51*x+.03)/(x*(2.43*x+.59)+.14),0.,1.);}
void main(){vec3 n=normalize(vN),v=uEye-vP;float d=length(v);v/=d;float m=floor(vM.x+.5);vec3 al=vC,N=n;float sk=0.,gl=.0,sh=0.,ha=0.;vec3 em=vec3(0.);
  vec3 a=abs(n);vec2 u=a.z>a.x&&a.z>a.y?vO.xy:a.x>a.y?vO.zy:vO.xz;bool fine=uFine>.5&&d<5.;
  if(m<.5){sk=1.;gl=.34;vec3 f=vec3(abs(vO.x),vO.yz);
    if(vO.z<-.02&&vO.y>1.08){float ch=exp(-dot((f-vec3(.040,1.166,-.06))*vec3(42.,48.,24.),(f-vec3(.040,1.166,-.06))*vec3(42.,48.,24.))),no=exp(-dot((f-vec3(0.,1.165,-.095))*60.,(f-vec3(0.,1.165,-.095))*60.));al*=mix(vec3(1.),vec3(1.06,.86,.83),min(1.,ch*.6+no*.5));
      float ey=exp(-dot((f-vec3(.0312,1.192,-.075))*vec3(46.,75.,30.),(f-vec3(.0312,1.192,-.075))*vec3(46.,75.,30.)));al*=mix(vec3(1.),vec3(.80,.74,.76),ey*.6);if(vM.y>.5)al*=mix(vec3(1.),vec3(.70,.72,.76),smoothstep(1.158,1.142,vO.y)*smoothstep(.0,-.03,vO.z)*.55);}
    if(uHead>.5&&f.x<.03&&vO.z<-.06){vec2 q=vec2(f.x/.0215,(vO.y-1.1332)/(vO.y>1.1332?.0082*(1.-.25*exp(-f.x*f.x*30000.)):.0088));float e=pow(q.x,1.6)+abs(q.y)*abs(q.y);float li=smoothstep(1.15,.55,e);al=mix(al,al*vec3(.82,.52,.52),li);gl+=.22*li;al*=1.-.45*smoothstep(.0016,.0,abs(vO.y-1.1333))*smoothstep(.024,.018,f.x);}
    if(fine){vec3 q=texture(uTexN,vec3(u*7.,14.)).rgb;al*=.93+.14*texture(uTexA,vec3(u*5.,4.)).r;N=normalize(n+vec3(q.r-.498,q.g-.498,0.)*.10*(1.-d/5.));}}
  else if(m<2.5||m==7.){sh=1.;float ly=14.;vec2 w=u*(m<1.5||m==7.?5.5:9.);vec3 t=texture(uTexA,vec3(w,ly)).rgb;al*=mix(vec3(1.),t*2.,.75);if(fine){vec3 q=texture(uTexN,vec3(w,ly)).rgb-.498;vec3 T=a.z>a.x&&a.z>a.y?vec3(1.,0.,0.):a.x>a.y?vec3(0.,0.,1.):vec3(1.,0.,0.),B=a.y>a.x&&a.y>a.z?vec3(0.,0.,1.):vec3(0.,1.,0.);N=normalize(n+(T*q.r+B*q.g)*1.1*(1.-d/5.));}}
  else if(m==4.||m==8.){ha=1.;float az=atan(vO.x,-(vO.z-.02));float s=texture(uTexA,vec3(az*2.3,vO.y*.45,4.)).r*.35+texture(uTexA,vec3(az*9.1,vO.y*.7,4.)).r*.65;float k=clamp((s-.36)*2.6,0.,1.);al*=.38+1.05*k;ha=.25+.75*k;}
  else if(m==6.){vec3 c=vec3(sign(vO.x)*.0312,1.1985,-.064),q=(vO-c)/.01235;float g=length(q.xy-vec2(0.,-.02));float ir=smoothstep(.52,.47,g);vec3 ic=mix(vec3(.10,.055,.025),vec3(.06,.10,.13),step(.8,fract(vSk.r*7.3)))*step(.3,vSk.r)+vec3(.035,.018,.010)*step(vSk.r,.3);
    float ray=texture(uTexA,vec3(atan(q.y,q.x)*1.2,g*.4,4.)).r;al=mix(vec3(.62,.57,.54)*(1.-.35*smoothstep(.6,1.,abs(q.x))),ic*(.5+1.5*ray)*smoothstep(.54,.40,g),ir)*mix(1.,.02,smoothstep(.235,.205,g));al*=mix(.45,1.,smoothstep(.62,.12,q.y));gl=1.3;
    float lid=1.-vBl*2.1;if(q.y>lid*.5+.02&&vBl>.05){al=vSk*.92;gl=.3;sk=1.;}}
  else if(m==9.){float s=step(.5,fract(atan(vO.x,vO.z+.215)*1.9099));al=mix(vec3(.62,.58,.50),vec3(.42,.022,.022),s);if(length(vO.xz-vec2(0.,-.215))<.049+(vO.y-.605)*.15)al=vec3(.5,.47,.4);gl=.25;}
  else if(m==10.){al=mix(vec3(.74,.62,.36),vec3(.82,.76,.60),texture(uTexA,vec3(u*30.,4.)).r);gl=.1;}
  else if(m==11.){al=vec3(.012);gl=.9;}
  else if(m==12.){al=vec3(.35,.34,.32);}
  else gl=.2;
  // the film: three soft lights side by side, each held back where the figure shades itself
  vec3 D0=normalize(uSC+vec3(-uHalfW*.667,0.,0.)-vP),D1=normalize(uSC-vP),D2=normalize(uSC+vec3(uHalfW*.667,0.,0.)-vP);
  vec3 c0=vec3(dot(N,D0),dot(N,D1),dot(N,D2));float wr=sk>.5?.30:ha>0.?.45:.16;vec3 w=clamp((c0+wr)/(1.+wr),0.,1.);vec3 vis=vL.yzw;
  vec3 E=vE0*w.x*vis.x+vE1*w.y*vis.y+vE2*w.z*vis.z;vec3 li=vA+E;
  if(sk>.5){vec3 b=clamp((c0+.55)/1.55,0.,1.)-w;li+=(vE0*b.x+vE1*b.y+vE2*b.z)*vec3(.55,.13,.06)*mix(.4,1.,vis.y);} // light that soaks through skin comes back red
  vec3 c=al*li;float f=1.-max(dot(N,v),0.),f2=f*f;
  if(gl>0.){vec3 e=vec3(0.);float p=sk>.5?26.:mix(20.,140.,min(gl,1.));vec3 s=vec3(pow(max(dot(N,normalize(D0+v)),0.),p),pow(max(dot(N,normalize(D1+v)),0.),p),pow(max(dot(N,normalize(D2+v)),0.),p))*vis;e=vE0*s.x+vE1*s.y+vE2*s.z;
    c+=e*gl*(.22+1.6*f2*f2*f)+vA*gl*f2*f2*.25;}
  if(sh>.5)c+=(li*.6)*f2*f*(.10+al*.9);                                    // the fuzz of cloth catches light at its edge
  if(ha>0.){vec3 T=normalize(vec3(0.,1.,.25)-n*dot(n,vec3(0.,1.,.25)));vec3 h=normalize(D1+v);float t=dot(T,h),s=sqrt(max(0.,1.-t*t));float t2=dot(normalize(T+n*.18),h),s2=sqrt(max(0.,1.-t2*t2));c+=(E*.7+vA*.35)*(pow(s,90.)*.055+pow(s2,16.)*(al*1.5+.006))*ha;}
  if(m==6.||m==11.){vec3 r=reflect(-v,m==6.?normalize(n+vec3(0.)):n);if(r.z<-.05){vec2 z=(vP.xy+r.xy*((uSC.z-vP.z)/r.z)-uSC.xy)/vec2(uHalfW,uHalfH);if(abs(z.x)<1.&&abs(z.y)<1.){vec3 s=texture(uSmall,vec2(z.x,-z.y)*.5+.5).rgb;c+=s*s*(m==6.?.55:.25)*uFade*(vBl>.4?0.:1.);}}}
  c*=uExp;float g=1.-exp(-uFogD*d*(1.+uFogH*exp(-max(vP.y+.1,0.)*.85)));c=mix(c,uFog*(.45+.55*uHouse)*uFade+vA*uFogD*.2,g);
  float z=fract(sin(dot(gl_FragCoord.xy,vec2(12.99,78.23)))*43758.5);o=vec4(pow(tone(c),vec3(.4545))+(z-.5)/170.,1.);})GLSL";
