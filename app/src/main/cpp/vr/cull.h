// What is in front of an eye. Everything else is left out before the headset spends any time on it.
#pragma once
#include <algorithm>
#include <cmath>
#include "vecmath.h"
struct Cull{
  V3 o,f,x,y;float x0,x1,y0,y1;
  // both: wide enough for the other eye as well, whose view is the mirror image of this one's.
  Cull(const M4&PV,V3 eye,bool both):o(eye){
    V3 r0{PV.m[0],PV.m[4],PV.m[8]},r1{PV.m[1],PV.m[5],PV.m[9]};f=nrm({PV.m[3],PV.m[7],PV.m[11]});
    float a=dot(r0,f),b=dot(r1,f);x=r0-f*a;y=r1-f*b;float kx=len(x),ky=len(y);x=x*(1/kx);y=y*(1/ky);
    x0=(-1-a)/kx;x1=(1-a)/kx;y0=(-1-b)/ky;y1=(1-b)/ky;
    if(both){x1=std::max(x1,-x0);x0=-x1;}
  }
  bool sees(V3 c,float r)const{
    V3 d=c-o;float w=dot(d,f);if(w<-r)return false;float u=dot(d,x),v=dot(d,y);
    return u<=x1*w+r*sqrtf(1+x1*x1)&&u>=x0*w-r*sqrtf(1+x0*x0)&&v<=y1*w+r*sqrtf(1+y1*y1)&&v>=y0*w-r*sqrtf(1+y0*y0);
  }
};
