#pragma once
#include <cmath>
#include <cstring>
#include <array>
struct V3{float x=0,y=0,z=0;};
inline V3 operator+(V3 a,V3 b){return{a.x+b.x,a.y+b.y,a.z+b.z};}
inline V3 operator-(V3 a,V3 b){return{a.x-b.x,a.y-b.y,a.z-b.z};}
inline V3 operator*(V3 a,float s){return{a.x*s,a.y*s,a.z*s};}
inline float dot(V3 a,V3 b){return a.x*b.x+a.y*b.y+a.z*b.z;}
inline V3 cross(V3 a,V3 b){return{a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x};}
inline float len(V3 a){return sqrtf(dot(a,a));}
inline V3 nrm(V3 a){float l=len(a);return l>1e-6f?a*(1/l):V3{0,1,0};}
// column-major 4x4, as OpenGL takes it
struct M4{float m[16]={1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};};
inline M4 mul(const M4&a,const M4&b){M4 r;for(int c=0;c<4;c++)for(int k=0;k<4;k++){float s=0;for(int i=0;i<4;i++)s+=a.m[i*4+k]*b.m[c*4+i];r.m[c*4+k]=s;}return r;}
inline M4 trans(V3 p){M4 r;r.m[12]=p.x;r.m[13]=p.y;r.m[14]=p.z;return r;}
// turn (ry) then tilt (rx), then move
inline M4 trs(float x,float y,float z,float ry,float rx){float c=cosf(ry),s=sinf(ry),d=cosf(rx),e=sinf(rx);M4 r;
  float v[16]={c,0,-s,0, s*e,d,c*e,0, s*d,-e,c*d,0, x,y,z,1};memcpy(r.m,v,sizeof v);return r;}
inline M4 rigidInv(const M4&a){M4 r;for(int i=0;i<3;i++)for(int j=0;j<3;j++)r.m[j*4+i]=a.m[i*4+j];
  for(int i=0;i<3;i++)r.m[12+i]=-(a.m[i*4]*a.m[12]+a.m[i*4+1]*a.m[13]+a.m[i*4+2]*a.m[14]);return r;}
inline V3 xf(const M4&a,V3 p){return{a.m[0]*p.x+a.m[4]*p.y+a.m[8]*p.z+a.m[12],a.m[1]*p.x+a.m[5]*p.y+a.m[9]*p.z+a.m[13],a.m[2]*p.x+a.m[6]*p.y+a.m[10]*p.z+a.m[14]};}
inline V3 rot(const M4&a,V3 p){return{a.m[0]*p.x+a.m[4]*p.y+a.m[8]*p.z,a.m[1]*p.x+a.m[5]*p.y+a.m[9]*p.z,a.m[2]*p.x+a.m[6]*p.y+a.m[10]*p.z};}
inline M4 persp(float fy,float a,float n,float f){float t=1/tanf(fy/2);M4 r;float v[16]={t/a,0,0,0,0,t,0,0,0,0,(f+n)/(n-f),-1,0,0,2*f*n/(n-f),0};memcpy(r.m,v,sizeof v);return r;}
inline M4 perspFov(float l,float r_,float u,float d,float n,float f){float L=tanf(l),R=tanf(r_),U=tanf(u),D=tanf(d);M4 r;
  float v[16]={2/(R-L),0,0,0, 0,2/(U-D),0,0, (R+L)/(R-L),(U+D)/(U-D),(f+n)/(n-f),-1, 0,0,2*f*n/(n-f),0};memcpy(r.m,v,sizeof v);return r;}
inline M4 fromQuat(float x,float y,float z,float w,V3 p){M4 r;float v[16]={1-2*(y*y+z*z),2*(x*y+z*w),2*(x*z-y*w),0, 2*(x*y-z*w),1-2*(x*x+z*z),2*(y*z+x*w),0, 2*(x*z+y*w),2*(y*z-x*w),1-2*(x*x+y*y),0, p.x,p.y,p.z,1};memcpy(r.m,v,sizeof v);return r;}
