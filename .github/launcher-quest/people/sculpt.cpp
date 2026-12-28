// Sculpts the people of the theater from smooth shapes, once, on this computer: bodies in clothes, heads, hair.
// Every point also learns how open it is to light from all round (ao) and from the left, middle and right of the screen
// and from above, so that noses, chins and arms throw soft shadows without any being worked out in the headset.
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <functional>
#include <map>
#include <queue>
#include <string>
#include <unordered_map>
#include <vector>
using namespace std;
struct V{float x,y,z;};
static V operator+(V a,V b){return{a.x+b.x,a.y+b.y,a.z+b.z};}static V operator-(V a,V b){return{a.x-b.x,a.y-b.y,a.z-b.z};}static V operator*(V a,float s){return{a.x*s,a.y*s,a.z*s};}
static float dot(V a,V b){return a.x*b.x+a.y*b.y+a.z*b.z;}static V cross(V a,V b){return{a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x};}static float len(V a){return sqrtf(dot(a,a));}static V nrm(V a){float l=len(a);return l>1e-12f?a*(1/l):V{0,1,0};}
static float cl(float v,float a=0,float b=1){return v<a?a:v>b?b:v;}static float ss(float a,float b,float x){x=cl((x-a)/(b-a));return x*x*(3-2*x);}static float mixf(float a,float b,float t){return a+(b-a)*t;}static V mix(V a,V b,float t){return a+(b-a)*t;}
static float smin(float a,float b,float k){float h=max(k-fabsf(a-b),0.f)/k;return min(a,b)-h*h*k*.25f;}static float smax(float a,float b,float k){return -smin(-a,-b,k);}
static float h3(int x,int y,int z){uint32_t n=x*374761393u+y*668265263u+z*2147483647u*3u+z*1274126177u;n=(n^(n>>13))*1274126177u;return((n^(n>>16))&0xffff)/65535.f;}
static float n3(V p){int X=(int)floorf(p.x),Y=(int)floorf(p.y),Z=(int)floorf(p.z);float x=p.x-X,y=p.y-Y,z=p.z-Z;x=x*x*(3-2*x);y=y*y*(3-2*y);z=z*z*(3-2*z);
  auto L=[&](int k){return mixf(mixf(h3(X,Y,Z+k),h3(X+1,Y,Z+k),x),mixf(h3(X,Y+1,Z+k),h3(X+1,Y+1,Z+k),x),y);};return mixf(L(0),L(1),z);}
static float ell(V p,V c,V r){V q=p-c;V a{q.x/r.x,q.y/r.y,q.z/r.z},b{a.x/r.x,a.y/r.y,a.z/r.z};float k0=len(a),k1=len(b);return k1<1e-9f?-min(r.x,min(r.y,r.z)):k0*(k0-1)/k1;}
static float sph(V p,V c,float r){return len(p-c)-r;}
static float cone(V p,V a,V b,float r1,float r2){V ba=b-a,pa=p-a;float h=cl(dot(pa,ba)/dot(ba,ba));h=h;return len(pa-ba*h)-mixf(r1,r2,h);}
static V mir(V p){p.x=fabsf(p.x);return p;}
static V rotx(V p,V c,float a){V q=p-c;float C=cosf(a),S=sinf(a);return c+V{q.x,q.y*C-q.z*S,q.y*S+q.z*C};}
static V rotz(V p,V c,float a){V q=p-c;float C=cosf(a),S=sinf(a);return c+V{q.x*C-q.y*S,q.x*S+q.y*C,q.z};}
typedef function<float(V)> F;

struct Pose{int kind;V pel,wai,che,nec,hd;V sh,el,wr,ha,hip,kn,an,to;V el2,wr2,ha2,kn2,an2,to2;bool cross=false;}; // right side, and the left one (mirrored x) if it differs
struct Build{float sho,chest,waist,hips,arm,leg,bust,neck;};
static const Build MAN{.182f,1.f,1.f,1.f,1.f,1.f,0,1.f},WOMAN{.160f,.88f,.80f,1.02f,.84f,.93f,1,.80f};

enum{M_SKIN=0,M_TOP=1,M_LEGS=2,M_SHOE=3,M_HAIR=4,M_LIP=5,M_EYE=6,M_TRIM=7,M_LASH=8,M_TUB=9,M_CORN=10,M_GLASS=11,M_SOLE=12};
struct Vert{V p,n;float ao=1,v[4]={1,1,1,1};float arm=0;uint8_t m=0;};
struct Mesh{vector<Vert> v;vector<int> t;};

// Surface nets over a box
static Mesh nets(const F&f,V lo,V hi,float h,int mat){
  int X=(int)ceilf((hi.x-lo.x)/h)+1,Y=(int)ceilf((hi.y-lo.y)/h)+1,Z=(int)ceilf((hi.z-lo.z)/h)+1;vector<float> d((size_t)X*Y*Z);
  #pragma omp parallel for schedule(dynamic)
  for(int k=0;k<Z;k++)for(int j=0;j<Y;j++)for(int i=0;i<X;i++)d[((size_t)k*Y+j)*X+i]=f(lo+V{i*h,j*h,k*h});
  auto D=[&](int i,int j,int k){return d[((size_t)k*Y+j)*X+i];};vector<int> id((size_t)X*Y*Z,-1);Mesh m;
  for(int k=0;k<Z-1;k++)for(int j=0;j<Y-1;j++)for(int i=0;i<X-1;i++){float c[8];int s=0;for(int q=0;q<8;q++){c[q]=D(i+(q&1),j+(q>>1&1),k+(q>>2));s|=(c[q]<0)<<q;}if(s==0||s==255)continue;V a{0,0,0};int n=0;
    static const int E[12][2]={{0,1},{2,3},{4,5},{6,7},{0,2},{1,3},{4,6},{5,7},{0,4},{1,5},{2,6},{3,7}};for(auto&e:E){float u=c[e[0]],w=c[e[1]];if((u<0)==(w<0))continue;float t=u/(u-w);V A{float(e[0]&1),float(e[0]>>1&1),float(e[0]>>2)},B{float(e[1]&1),float(e[1]>>1&1),float(e[1]>>2)};a=a+mix(A,B,t);n++;}
    a=a*(1.f/n);Vert v;v.p=lo+V{(i+a.x)*h,(j+a.y)*h,(k+a.z)*h};v.m=mat;id[((size_t)k*Y+j)*X+i]=(int)m.v.size();m.v.push_back(v);}
  auto I=[&](int i,int j,int k){return id[((size_t)k*Y+j)*X+i];};auto quad=[&](int a,int b,int c,int e,bool fl){if(a<0||b<0||c<0||e<0)return;if(fl){swap(b,e);}int t[6]={a,b,c,a,c,e};m.t.insert(m.t.end(),t,t+6);};
  for(int k=1;k<Z-1;k++)for(int j=1;j<Y-1;j++)for(int i=1;i<X-1;i++){bool s=D(i,j,k)<0;if(s!=(D(i+1,j,k)<0))quad(I(i,j-1,k-1),I(i,j,k-1),I(i,j,k),I(i,j-1,k),!s);if(s!=(D(i,j+1,k)<0))quad(I(i-1,j,k-1),I(i-1,j,k),I(i,j,k),I(i,j,k-1),!s);if(s!=(D(i,j,k+1)<0))quad(I(i-1,j-1,k),I(i,j-1,k),I(i,j,k),I(i-1,j,k),!s);}
  // settle on the surface
  #pragma omp parallel for
  for(size_t i=0;i<m.v.size();i++){V&p=m.v[i].p;for(int q=0;q<3;q++){float e=h*.25f;V g{f(p+V{e,0,0})-f(p-V{e,0,0}),f(p+V{0,e,0})-f(p-V{0,e,0}),f(p+V{0,0,e})-f(p-V{0,0,e})};float l=len(g);if(l<1e-9f)break;float s=f(p)/(l/(2*e));p=p-g*(1/l)*cl(s,-h*.4f,h*.4f);}}
  return m;}
// Quadric simplification down to [want] triangles; [keep] makes places dearer to lose.
struct Q{double a[10]={};void add(V n,double d,double w){double k[4]={n.x,n.y,n.z,d};int c=0;for(int i=0;i<4;i++)for(int j=i;j<4;j++)a[c++]+=k[i]*k[j]*w;}void add(const Q&o){for(int i=0;i<10;i++)a[i]+=o.a[i];}
  double e(V p)const{double x=p.x,y=p.y,z=p.z;return a[0]*x*x+2*a[1]*x*y+2*a[2]*x*z+2*a[3]*x+a[4]*y*y+2*a[5]*y*z+2*a[6]*y+a[7]*z*z+2*a[8]*z+a[9];}
  bool opt(V&p)const{double A[3][4]={{a[0],a[1],a[2],-a[3]},{a[1],a[4],a[5],-a[6]},{a[2],a[5],a[7],-a[8]}};for(int i=0;i<3;i++){int b=i;for(int r=i+1;r<3;r++)if(fabs(A[r][i])>fabs(A[b][i]))b=r;if(fabs(A[b][i])<1e-9)return false;swap(A[i],A[b]);for(int r=0;r<3;r++)if(r!=i){double f=A[r][i]/A[i][i];for(int c=i;c<4;c++)A[r][c]-=f*A[i][c];}}p={float(A[0][3]/A[0][0]),float(A[1][3]/A[1][1]),float(A[2][3]/A[2][2])};return true;}};
static void simplify(Mesh&m,int want,const function<float(V)>&keep){
  int N=(int)m.v.size(),T=(int)m.t.size()/3;vector<Q> q(N);vector<vector<int>> vt(N);vector<char> dead(T,0),gone(N,0);vector<int> ver(N,0);
  for(int t=0;t<T;t++){V a=m.v[m.t[t*3]].p,b=m.v[m.t[t*3+1]].p,c=m.v[m.t[t*3+2]].p;V n=cross(b-a,c-a);float A=len(n)*.5f;n=nrm(n);double w=A*keep((a+b+c)*(1/3.f));for(int i=0;i<3;i++){q[m.t[t*3+i]].add(n,-dot(n,a),w);vt[m.t[t*3+i]].push_back(t);}}
  struct E{double c;int a,b,va,vb;V p;bool operator<(const E&o)const{return c>o.c;}};priority_queue<E> pq;
  auto push=[&](int a,int b){Q s=q[a];s.add(q[b]);V p,mid=(m.v[a].p+m.v[b].p)*.5f;float L=len(m.v[a].p-m.v[b].p);if(!s.opt(p)||len(p-mid)>L)p=mid;double c=max(0.,s.e(p))+1e-9*L*L*L*L*0+L*L*1e-10;pq.push({c,a,b,ver[a],ver[b],p});};
  for(int t=0;t<T;t++)for(int i=0;i<3;i++){int a=m.t[t*3+i],b=m.t[t*3+(i+1)%3];if(a<b)push(a,b);}
  int left=T;while(left>want&&!pq.empty()){E e=pq.top();pq.pop();int a=e.a,b=e.b;if(gone[a]||gone[b]||ver[a]!=e.va||ver[b]!=e.vb)continue;
    // no flips, no pinches
    vector<int> na,nb;auto ring=[&](int v,vector<int>&r){for(int t:vt[v])if(!dead[t])for(int i=0;i<3;i++){int w=m.t[t*3+i];if(w!=v)r.push_back(w);}sort(r.begin(),r.end());r.erase(unique(r.begin(),r.end()),r.end());};ring(a,na);ring(b,nb);vector<int> co;set_intersection(na.begin(),na.end(),nb.begin(),nb.end(),back_inserter(co));if(co.size()>2)continue;
    bool bad=false;for(int v:{a,b}){for(int t:vt[v]){if(dead[t])continue;int*k=&m.t[t*3];if((k[0]==a||k[1]==a||k[2]==a)&&(k[0]==b||k[1]==b||k[2]==b))continue;V o[3],w[3];for(int i=0;i<3;i++){o[i]=m.v[k[i]].p;w[i]=k[i]==v?e.p:o[i];}V n0=cross(o[1]-o[0],o[2]-o[0]),n1=cross(w[1]-w[0],w[2]-w[0]);if(dot(nrm(n0),nrm(n1))<.25f){bad=true;break;}}if(bad)break;}if(bad)continue;
    m.v[a].p=e.p;q[a].add(q[b]);gone[b]=1;ver[a]++;for(int t:vt[b]){if(dead[t])continue;int*k=&m.t[t*3];for(int i=0;i<3;i++)if(k[i]==b)k[i]=a;if(k[0]==k[1]||k[1]==k[2]||k[0]==k[2]){dead[t]=1;left--;}else vt[a].push_back(t);}
    vector<int> live;for(int t:vt[a])if(!dead[t])live.push_back(t);vt[a]=live;vector<int> r;ring(a,r);for(int v:r){push(min(a,v),max(a,v));}
  }
  vector<int> to(N,-1);Mesh o;for(int t=0;t<T;t++)if(!dead[t])for(int i=0;i<3;i++){int v=m.t[t*3+i];if(to[v]<0){to[v]=(int)o.v.size();o.v.push_back(m.v[v]);}o.t.push_back(to[v]);}m=o;}
static void append(Mesh&a,const Mesh&b){int k=(int)a.v.size();a.v.insert(a.v.end(),b.v.begin(),b.v.end());for(int i:b.t)a.t.push_back(i+k);}
// Drops triangles hidden inside [f]
static void hide(Mesh&m,const F&f,float d){Mesh o;vector<int> to(m.v.size(),-1);vector<char> in(m.v.size());
  #pragma omp parallel for
  for(size_t i=0;i<m.v.size();i++)in[i]=f(m.v[i].p)<-d;for(size_t t=0;t<m.t.size();t+=3){if(in[m.t[t]]&&in[m.t[t+1]]&&in[m.t[t+2]])continue;for(int i=0;i<3;i++){int v=m.t[t+i];if(to[v]<0){to[v]=(int)o.v.size();o.v.push_back(m.v[v]);}o.t.push_back(to[v]);}}m=o;}
static void normals(Mesh&m,const F&f,float e){
  #pragma omp parallel for
  for(size_t i=0;i<m.v.size();i++){V p=m.v[i].p;m.v[i].n=nrm(V{f(p+V{e,0,0})-f(p-V{e,0,0}),f(p+V{0,e,0})-f(p-V{0,e,0}),f(p+V{0,0,e})-f(p-V{0,0,e})});}}
static float shadow(const F&w,V p,V n,V d,float maxd,float soft){float t=.006f,r=1;p=p+n*.004f;while(t<maxd){float h=w(p+d*t);r=min(r,(h+.002f)*soft/t+.0f);if(h<-.001f*0-.0005f)return 0;t+=max(h,.004f);}return cl(r);}
static void light(Mesh&m,const F&w){
  vector<V> S;for(int i=0;i<40;i++){float y=1-2*(i+.5f)/40,a=i*2.39996f,r=sqrtf(1-y*y);S.push_back({r*cosf(a),y,r*sinf(a)});}
  #pragma omp parallel for schedule(dynamic,64)
  for(size_t i=0;i<m.v.size();i++){Vert&v=m.v[i];float a=0,A=0;for(V d:S){float c=dot(d,v.n);if(c<.05f)continue;A+=c;a+=c*shadow(w,v.p,v.n,d,.35f,3);}v.ao=A>0?a/A:1;
    // the film: a wide, soft light, split in its left, middle and right third, a little above eye height
    for(int z=0;z<3;z++){float s=0;int n=0;for(int k=0;k<4;k++){V d=nrm(V{(z-1)*.62f+(k&1?.13f:-.13f),k&2?.32f:.02f,-1});s+=dot(d,v.n)<=-.25f?0:shadow(w,v.p,v.n,d,.5f,5);n++;}v.v[z]=s/n;}
    v.v[3]=.5f*(shadow(w,v.p,v.n,nrm(V{.25f,1,.1f}),.6f,4)+shadow(w,v.p,v.n,nrm(V{-.25f,1,-.2f}),.6f,4));}}

// ---- the body ----
struct Body{Pose P;Build B;bool lap;
  V side(V r,V l,bool L)const{return L?V{-l.x,l.y,l.z}:r;}
  float fold(V p,V at,float r,V dir,float fr,float amp)const{float w=exp(-dot(p-at,p-at)/(r*r));if(w<.02f)return 0;V q{p.x*fr,p.y*fr,p.z*fr};float s=dot(p,dir)*fr*2.4f+n3(q*.8f)*2.2f;float g=powf(1-fabsf(sinf(s*3.14159f)),1.6f);return -amp*w*(g-.35f);}
  float torso(V p)const{const Pose&k=P;float c=B.chest,w=B.waist,h=B.hips;V up=nrm(k.nec-k.pel);(void)up;
    float d=ell(p,k.pel+V{0,.015f,.0f},{.168f*h,.105f,.122f});d=smin(d,ell(p,mix(k.pel,k.wai,.7f),{.145f*w,.13f,.105f*w}),.10f);d=smin(d,ell(p,k.che+V{0,-.03f,0},{.158f*c,.155f,.108f*c}),.09f);
    V a=mir(p);d=smin(d,ell(a,{B.sho*.62f,k.che.y+.085f,k.che.z-.002f},{.095f*c,.062f,.080f}),.05f);if(B.bust>0)d=smin(d,ell(a,{.064f,k.che.y-.005f,k.che.z-.075f},{.060f,.062f,.055f}),.045f);
    else d=smin(d,ell(a,{.070f,k.che.y+.02f,k.che.z-.062f},{.075f,.055f,.045f}),.05f);
    d=smin(d,cone(a,{.03f,k.nec.y-.012f,k.nec.z+.012f},{B.sho*.86f,k.che.y+.082f,k.che.z+.01f},.046f*B.neck,.044f),.045f);return d;}
  float arm(V p,bool L,float g)const{const Pose&k=P;V s=side(k.sh,k.sh,L),e=side(k.el,k.el2,L),w=side(k.wr,k.wr2,L);float a=B.arm;float d=sph(p,s,.060f*a+g);d=smin(d,cone(p,s,e,.054f*a+g,.045f*a+g),.03f);d=smin(d,cone(p,e,w,.045f*a+g,.032f*a+g*1.15f),.022f);return d;}
  float collar(V p)const{return sqrtf(p.x*p.x*.94f+powf(p.z-(P.nec.z-.010f),2)*1.02f)-(.0665f*B.neck+.0035f);}
  float top(V p)const{const Pose&k=P;float d=torso(p)-.012f;for(int L=0;L<2;L++)d=smin(d,arm(p,L,.0095f),.028f);
    // hem and ribbing
    float y=(p.y-(k.pel.y-.045f));d=smax(d,-y,.012f);float rad=collar(p);float hole=max(rad,(k.nec.y-.075f)-p.y);d=smax(d,-hole,.006f);
    {float t=torso(p)-.012f;float ring=sqrtf(rad*rad+t*t)-.0085f;if(p.y>k.nec.y-.12f)d=smin(d,ring,.005f);}
    // creases: elbows, armpits, waist
    for(int L=0;L<2;L++){V e=side(k.el,k.el2,L),s=side(k.sh,k.sh,L),w=side(k.wr,k.wr2,L);V ax=nrm(e-s);d+=fold(p,e,.085f,nrm(ax+nrm(w-e)),21,.0065f);d+=fold(p,mix(e,w,.85f),.055f,nrm(w-e),30,.0045f);d+=fold(p,s+V{0,-.05f,-.03f},.08f,nrm(V{L?-.5f:.5f,.8f,.1f}),17,.0050f);
      // cuffs
      V wd=nrm(w-e);float t=dot(p-w,wd);d=smax(d,t-.006f,.006f);}
    if(k.kind!=2)d+=fold(p,k.pel+V{0,.06f,-.08f},.14f,{0,1,0},16,.0085f);else d+=fold(p,k.wai+V{0,-.02f,-.05f},.13f,{0,1,0},13,.005f);d+=fold(p,k.che+V{0,-.06f,-.08f},.13f,nrm(V{.35f,1,0}),9,.0030f);
    return d;}
  float leg(V p,bool L,float g)const{const Pose&k=P;V h=side(k.hip,k.hip,L),n=side(k.kn,k.kn2,L),a=side(k.an,k.an2,L);float s=B.leg;float d=cone(p,h,n,.082f*s+g,.056f*s+g);d=smin(d,cone(p,n,a,.054f*s+g,.036f*s+g*1.7f),.03f);V calf=mix(n,a,.32f);V b=nrm(cross(nrm(a-n),V{1,0,0}));if(dot(b,V{0,0,1})<0)b=b*-1;d=smin(d,ell(p,calf+b*.018f,{.046f*s,.085f,.050f*s}),.05f);return d;}
  float trousers(V p)const{const Pose&k=P;float d=ell(p,k.pel,{.170f*B.hips,.100f,.128f});for(int L=0;L<2;L++)d=smin(d,leg(p,L,.010f),k.cross?.012f:.03f);
    for(int L=0;L<2;L++){V h=side(k.hip,k.hip,L),n=side(k.kn,k.kn2,L),a=side(k.an,k.an2,L);V t=nrm(n-h),u=nrm(a-n);d+=fold(p,n,.095f,nrm(t+u),15,.0060f);d+=fold(p,mix(h,n,.12f),.10f,t,14,.0085f);d+=fold(p,mix(n,a,.86f),.07f,u,20,.0055f);float e=dot(p-a,u);d=smax(d,e-.012f,.006f);}
    return d;}
  float shoe(V p,bool L,bool sole)const{const Pose&k=P;V a=side(k.an,k.an2,L),t=side(k.to,k.to2,L);V f=nrm(t-a),u=nrm(cross(cross(f,V{0,1,0}),f));if(k.kind==1)u=nrm(V{L?.35f:-.35f,.9f,.1f});V r=cross(f,u);V q=p-a;V l{dot(q,r),dot(q,u),dot(q,f)};
    if(sole){float d=max(max(ell(l,{0,-.062f,.055f},{.050f,.030f,.140f}),l.y+.055f),-(l.y+.078f));return d;}
    float d=ell(l,{0,-.045f,.045f},{.043f,.040f,.120f});d=smin(d,ell(l,{0,-.05f,.125f},{.042f,.030f,.055f}),.03f);d=smin(d,cone(l,{0,.0f,-.005f},{0,-.03f,-.015f},.043f,.044f),.03f);d=smax(d,-(l.y+.060f),.006f);d=min(d,smax(ell(l,{0,-.008f,.055f},{.024f,.022f,.050f}),-l.y-.03f,.01f));
    float la=l.z>.02f&&l.z<.09f&&fabsf(l.x)<.02f?.0022f*powf(fabsf(sinf(l.z*210)),6.f):0;return d-la;}
  float hand(V p,bool L)const{const Pose&k=P;V w=side(k.wr,k.wr2,L),h=side(k.ha,k.ha2,L),e=side(k.el,k.el2,L);V f=nrm(h-w);V up=nrm(V{L?-.18f:.18f,1,0});if(k.kind==2)up=nrm(V{L?-.3f:.3f,.85f,.4f});V r=nrm(cross(f,up));up=cross(r,f);if(L)r=r*-1; // r points at the thumb side
    V q=p-w;V l{-dot(q,r),dot(q,up),dot(q,f)};float s=mixf(.80f,1,cl((B.arm-.8f)*5));l=l*(1/s);float d=cone(p,w-nrm(w-e)*.05f,w,.027f*s,.024f*s)/s;
    d=smin(d,ell(l,{0,-.002f,.045f},{.040f,.0165f,.046f}),.02f);static const float X[4]={-.029f,-.0098f,.0095f,.0275f},Ln[4]={.066f,.075f,.071f,.056f};
    for(int i=0;i<4;i++){float z0=.078f-(i==3?.010f:i==0?.003f:0),b=Ln[i]*.5f;V A{X[i],.001f,z0},Bb{X[i]*1.10f,-.002f-.010f,z0+b},C{X[i]*1.12f,-.026f,z0+Ln[i]*.93f};float g=smin(cone(l,A,Bb,.0092f,.0084f),cone(l,Bb,C,.0084f,.0068f),.005f);g=smin(g,sph(l,A+V{0,.0025f,0},.0092f),.006f);d=smin(d,g,.0055f);}
    V T0{-.030f,-.006f,.022f},T1{-.052f,-.012f,.052f},T2{-.056f,-.020f,.083f};float th=smin(cone(l,T0,T1,.0135f,.0105f),cone(l,T1,T2,.0105f,.0078f),.006f);d=smin(d,th,.012f);return d*s;}
};
// ---- the head ----
static const V EYE{.0312f,1.1985f,-.0640f};
static float cranium(V p){return ell(p,{0,1.234f,.022f},{.0745f,.0860f,.0950f});}
static float skull(V p,bool F_){V a=mir(p);float w=F_?.885f:1,d=cranium(p);d=smin(d,ell(p,{0,1.170f,-.018f},{.0555f*w,.079f,.0600f}),.045f);
  d=smin(d,cone(a,{.0465f*w,1.150f,.010f},{F_?.010f:.0145f,F_?1.1035f:1.1010f,-.0490f},.0185f*w,F_?.0125f:.0150f),.034f);                                // jaw
  d=smin(d,ell(p,{0,1.1000f,-.0545f},{.0185f*w,.0145f,.0160f}),.022f);                                              // chin
  d=smin(d,ell(a,{.0375f*w,1.1500f,-.0330f},{F_?.0205f:.0165f,.0330f,.0265f}),.040f);d=smin(d,ell(a,{.0385f,1.1715f,-.0455f},{.0215f,.0190f,.0200f}),.034f);                                              // cheekbones
  d=smin(d,cone(a,{.012f,1.2165f,-.0735f},{.045f,1.2185f,-.0565f},F_?.0085f:.0112f,.0085f),.016f);                        // brow
  d=smax(d,-ell(a,{.0310f,1.1965f,-.0900f},{.0185f,.0118f,.0175f}),.014f);                                            // sockets
  d=smin(d,ell(p,{0,1.1330f,-.0660f},{.0265f,.0190f,.0165f}),.014f);                                                  // muzzle
  return d;}
static float lids(V p){V a=mir(p);V q=a-EYE;float d=len(q)-.0142f;float k=1-powf(cl(fabsf(q.x+.0005f)/.0150f),2.2f);float up=.0052f*k-.0002f+q.x*.05f,lo=-.0040f*k-.0002f+q.x*.05f;float cut=max(max(q.y-up,lo-q.y),q.z+.002f);return smax(d,-cut,.0016f);}
static float ear(V p){V a=mir(p);V c{.0755f,1.1880f,.0240f};V q=rotx(a,c,-.22f);q=q-c;float Y=q.y,Z=q.z;float sh=ell({q.x-fabsf(0.f)-Z*.35f,Y,Z},{.004f,0,0},{.0056f,.0285f,.0170f});sh=smax(sh,-ell({q.x-Z*.35f,Y,Z},{.0115f,.003f,-.002f},{.0070f,.0200f,.0105f}),.004f);float rim=1e9f;(void)rim;sh=smin(sh,ell({q.x-Z*.35f,Y,Z},{.004f,-.024f,-.006f},{.0055f,.0085f,.0075f}),.006f);sh=smin(sh,ell({q.x,Y,Z},{.0025f,-.001f,-.0135f},{.0050f,.0065f,.0045f}),.005f);return sh;}
static float face(V p,bool F_){float n=F_?.86f:1;V a=mir(p);float d=skull(p,F_);
  float nose=cone(p,{0,1.2080f,-.0765f},{0,1.1690f,-.0935f},.0068f*n,.0088f*n);nose=smin(nose,ell(p,{0,1.1655f,-.0950f},{.0102f*n,.0088f*n,.0095f}),.008f);nose=smin(nose,ell(a,{.0112f*n,1.1625f,-.0845f},{.0066f,.0068f,.0095f}),.0065f);
  nose=smax(nose,-ell(a,{.0058f,1.1570f,-.0895f},{.0034f,.0030f,.0050f}),.003f);d=smin(d,nose,.011f);
  float up=min(ell(a,{.0070f,1.1375f,-.0808f},{.0125f,.0046f,.0068f}),ell(p,{0,1.1365f,-.0820f},{.0060f,.0040f,.0060f})),lo=ell(p,{0,1.1288f,-.0795f},{.0150f,F_?.0062f:.0052f,.0075f});float lip=smin(up,lo,.0012f);d=smin(d,lip,.0045f);
  float crease=cone(a,{0,1.1332f,-.0895f},{.0190f,1.1337f,-.0760f},.0010f,.0007f);d=smax(d,-crease,.0026f);
  d=smax(d,-ell(p,{0,1.1475f,-.0900f},{.0030f,.0065f,.0030f}),.004f);                                                  // philtrum
  d=smax(d,-cone(a,{.0165f,1.1610f,-.0840f},{.0285f,1.1370f,-.0730f},.0006f,.0006f),F_?.010f:.013f);                     // laugh lines
  d=smin(d,lids(p),.0045f);{V q=a-EYE;float k=1-powf(cl(fabsf(q.x+.0005f)/.0150f),2.2f);float up2=.0052f*k-.0002f+q.x*.05f,lo2=-.0040f*k-.0002f+q.x*.05f;float cut=max(max(q.y-up2,lo2-q.y),max(q.z-.002f,len(q)-.024f));d=smax(d,-cut,.0016f);}
  d=smin(d,ear(p),.006f);return d;}
static float neckF(V p,const Pose&P,float n){V a=mir(p);float d=cone(p,{0,1.130f,.026f},P.nec+V{0,-.05f,.0f},.0545f*n,.0610f*n);d=smin(d,cone(a,{.040f*n,1.150f,.040f},{.012f,P.nec.y-.004f,P.nec.z-.050f},.006f,.006f),.035f);return d;}
// ---- hair ----
static float strands(V p,float f,float a){float az=atan2f(p.x,-(p.z-.02f));return a*(n3({az*f,p.y*9,3})*.5f+n3({az*f*2.3f,p.y*14,7})*.32f+n3({az*f*4.7f,p.y*18,11})*.18f-.5f)*1.15f;}
static float hair(V p,int s){V a=mir(p);float d;float cr=cranium(p);float hl=1.262f+.010f*cosf(p.x*40)-(p.z+.05f)*.0f;  // hairline over the forehead
  float front=smax(-(p.y-hl)*.8f,-(p.z+.035f+max(0.f,1.225f-p.y)*.0f),.01f); // below the hairline and in front: bare
  float eaz=atan2f(p.x,-(p.z-.02f));float edge=.0075f*(n3({eaz*13,p.y*60,5})-.5f)+.0035f*(n3({eaz*41,p.y*150,9})-.5f);
  auto cap=[&](float t,float side){float e=cr-t*(0.45f+.55f*ss(1.19f,1.29f,p.y));float bare=smin(hl-p.y,-(p.z+side)*.9f,.022f)+edge;(void)front;e+=t*.92f*(1-ss(0.f,.034f,-bare));e=smax(e,bare,.004f);return e;};
  switch(s){
   case 0: d=cap(.013f,.022f);d=smax(d,1.170f-p.y-cl((p.z-.03f)*1.2f,0,.05f),.012f);d=smax(d,-(ell(a,{.080f,1.190f,.020f},{.020f,.036f,.026f})),.006f);return d+strands(p,16,.0045f);           // short
   case 1:{d=cap(.020f,.026f);V q=p-V{-.030f,1.30f,-.045f};float sweep=ell(rotz(p,{.01f,1.292f,-.050f},.28f),{.010f,1.292f,-.050f},{.060f,.021f,.030f});sweep=smax(sweep,1.270f-p.y+edge,.006f);d=smin(d,sweep,.024f);(void)q;d=smax(d,1.168f-p.y-cl((p.z-.03f)*1.2f,0,.055f),.012f);d=smax(d,-(ell(a,{.082f,1.186f,.018f},{.020f,.034f,.026f})),.006f);return d+strands(p,11,.0075f);} // side sweep
   case 2:{d=cap(.019f,.006f);float drop=ell(a,{.062f,1.160f,.030f},{.034f,.110f,.062f});drop=smin(drop,ell(p,{0,1.150f,.085f},{.076f,.125f,.045f}),.04f);d=smin(d,drop,.03f);d=smax(d,1.075f-p.y,.018f);d=smax(d,-ell(p,{0,1.160f,-.075f},{.058f,.100f,.080f}),.020f);return d+strands(p,13,.0070f);}      // bob
   case 3:{d=cap(.012f,.012f);d=smax(d,1.160f-p.y-cl((p.z-.02f)*1.2f,0,.05f),.012f);float bun=sph(p,{0,1.312f,.098f},.036f);bun-=.004f*sinf(atan2f(p.y-1.312f,p.x)*3+len(p-V{0,1.312f,.098f})*150);d=smin(d,bun,.012f);d=smax(d,-(ell(a,{.080f,1.190f,.020f},{.018f,.034f,.024f})),.006f);return d+strands(p,18,.0040f);}        // bun
   case 4:{d=cr-.036f*(.35f+.65f*ss(1.18f,1.28f,p.y));float bare=smin(1.258f-p.y,-(p.z+.010f)*.9f,.020f)+edge;d+=.030f*(1-ss(0.f,.040f,-bare));d=smax(d,bare,.004f);d=smax(d,1.172f-p.y-cl((p.z-.03f)*1.0f,0,.05f),.012f);V q=p*62;float c=n3(q)*.65f+n3(q*1.9f)*.35f;return d+.0125f*(c-.55f);}                                                     // curls
   case 5:{d=cap(.018f,.008f);float drop=ell(a,{.066f,1.120f,.040f},{.036f,.150f,.060f});drop=smin(drop,ell(p,{0,1.090f,.105f},{.088f,.190f,.044f}),.05f);d=smin(d,drop,.03f);d=smax(d,-ell(p,{0,1.150f,-.080f},{.060f,.125f,.086f}),.022f);d=smax(d,-ell(p,{0,.965f,.045f},{.17f,.075f,.095f}),.02f);return d+strands(p,12,.0085f);} // long
   default:{d=cr-.0085f;float bare=smin(1.254f-p.y,-(p.z+.016f)*.9f,.016f)+edge*.6f;d+=.0075f*(1-ss(0.f,.022f,-bare));d=smax(d,bare,.003f);d=smax(d,1.175f-p.y-cl((p.z-.03f)*1.2f,0,.05f),.012f);d=smax(d,-(ell(a,{.080f,1.190f,.020f},{.020f,.036f,.026f})),.006f);return d+strands(p,26,.0012f);}                                                             // buzz
  }}
static float beard(V p){float d=skull(p,false)-.0052f*ss(.020f,-.012f,p.y-(1.141f+fabsf(p.x)*.52f)+.004f*(n3({p.x*300,p.y*300,p.z*300})-.5f))-.0006f;V a=mir(p);float lineU=1.141f+a.x*.52f-max(0.f,.0f);d=smax(d,p.y-lineU,.010f);d=smax(d,p.z-.022f,.012f);d=smax(d,-ell(p,{0,1.1335f,-.086f},{.0235f,.0088f,.030f}),.005f);float mo=cone(a,{.003f,1.1475f,-.0860f},{.025f,1.1360f,-.0735f},.0052f,.0042f);d=smin(d,mo,.004f);return d+strands(p,30,.0030f);}
static float glasses(V p){V a=mir(p);V q=a-V{.0325f,1.1945f,-.0845f};q.z+=q.x*-.18f;V r{q.x/1.18f,q.y,0};float e=powf(powf(fabsf(r.x),3.f)+powf(fabsf(r.y)*1.12f,3.f),1/3.f)-.0205f;float d=sqrtf(e*e+q.z*q.z)-.0017f;d=min(d,cone(p,{-.0105f,1.1985f,-.0880f},{.0105f,1.1985f,-.0880f},.0014f,.0014f));d=min(d,cone(a,{.0560f,1.1990f,-.0800f},{.0800f,1.2020f,.0200f},.0016f,.0016f));return d;}
static float tub(V p,V c){V q=p-c;float r=len(V{q.x,0,q.z});float R=.052f+q.y*.15f;float o=max(r-R,max(-q.y,q.y-.165f));float in=max(r-R+.003f,.006f-q.y);return max(o,-in);}
static float corn(V p,V c){float best=1e9f;for(int i=0;i<48;i++){float a=i*2.4f,r=.0104f*sqrtf(i+.4f);V k=c+V{cosf(a)*r,.158f+.024f*(1-r*r/.0053f)+.006f*h3(i,2,3),sinf(a)*r};if(dot(p-k,p-k)>.0006f){best=min(best,len(p-k)-.012f);continue;}float d=sph(p,k,.0062f);for(int j=0;j<4;j++){V o{h3(i,j,1)-.5f,h3(i,j,2)-.4f,h3(i,j,3)-.5f};d=smin(d,sph(p,k+nrm(o)*.0062f,.0052f),.002f);}best=min(best,d);}return best;}

static Pose pose(int kind,const Build&B,bool lap){
  Pose P;P.kind=kind;float s=B.sho;
  if(kind==0){P.pel={0,.545f,.075f};P.wai={0,.70f,.118f};P.che={0,.870f,.128f};P.nec={0,1.022f,.098f};P.sh={s,.945f,.118f};
    P.hip={.082f,.535f,.050f};P.kn={.112f,.545f,-.395f};P.an={.118f,.125f,-.440f};P.to={.150f,.105f,-.560f};P.kn2={.125f,.540f,-.385f};P.an2={.112f,.125f,-.360f};P.to2={.150f,.105f,-.480f};
    if(lap){P.el={s+.075f,.695f,.075f};P.wr={.110f,.638f,-.140f};P.ha={.040f,.632f,-.205f};P.el2={s+.070f,.695f,.080f};P.wr2={.115f,.640f,-.110f};P.ha2={.048f,.628f,-.172f};}
    else{P.el={s+.105f,.705f,.045f};P.wr={s+.090f,.690f,-.195f};P.ha={s+.082f,.680f,-.275f};P.el2={s+.068f,.690f,.070f};P.wr2={.150f,.632f,-.170f};P.ha2={.128f,.624f,-.245f};}}
  else if(kind==1){float d=-.36f;P.pel={0,.52f+d,.060f};P.wai={0,.675f+d,.095f};P.che={0,.865f+d,.110f};P.nec={0,1.022f+d,.090f};P.sh={s,.945f+d,.100f};P.cross=true;
    P.hip={.085f,.505f+d,.030f};P.kn={.330f,.520f+d,-.215f};P.an={-.055f,.440f+d,-.330f};P.to={-.180f,.425f+d,-.300f};P.kn2={.330f,.520f+d,-.200f};P.an2={-.045f,.435f+d,-.235f};P.to2={-.170f,.420f+d,-.205f};
    P.el={s+.095f,.710f+d,-.010f};P.wr={.270f,.610f+d,-.190f};P.ha={.255f,.575f+d,-.260f};P.el2=P.el;P.wr2={.265f,.605f+d,-.175f};P.ha2={.250f,.572f+d,-.245f};}
  else{float d=.41f;P.pel={0,.545f+d,.060f};P.wai={0,.70f+d,.045f};P.che={0,.875f+d,.045f};P.nec={0,1.022f+d,.055f};P.sh={s,.945f+d,.045f};
    P.hip={.085f,.905f,.055f};P.kn={.100f,.500f,.020f};P.an={.108f,.105f,.065f};P.to={.150f,.085f,-.060f};P.kn2={.105f,.500f,.055f};P.an2={.115f,.105f,.130f};P.to2={.160f,.085f,.010f};
    P.el={s+.090f,.725f+d,-.080f};P.wr={.130f,.700f+d,-.270f};P.ha={.060f,.700f+d,-.310f};P.el2=P.el;P.wr2={.140f,.705f+d,-.250f};P.ha2={.070f,.700f+d,-.290f};}
  for(V*v:{&P.nec,&P.sh})v->y+=.026f;P.che.y+=.022f;P.wai.y+=.010f;return P;}
static float headUp(int kind){return kind==1?-.36f:kind==2?.41f:0;}
static float headZ(int kind){return kind==2?-.040f:0;}

// ---- files ----
static void put(FILE*f,int v){fwrite(&v,4,1,f);}static void blob(FILE*f,const void*p,size_t n){put(f,(int)n);fwrite(p,1,n,f);static const char z[4]={};fwrite(z,1,(4-n%4)%4,f);}
struct Out{V p;int8_t n[3];uint8_t m;uint8_t l[4];uint8_t e[4];};
static void save(FILE*f,const string&name,const Mesh&m){vector<Out> o;for(auto&v:m.v){Out q;q.p=v.p;q.n[0]=(int8_t)lrintf(cl(v.n.x,-1,1)*127);q.n[1]=(int8_t)lrintf(cl(v.n.y,-1,1)*127);q.n[2]=(int8_t)lrintf(cl(v.n.z,-1,1)*127);q.m=v.m;q.l[0]=(uint8_t)lrintf(v.ao*255);for(int i=0;i<3;i++)q.l[1+i]=(uint8_t)lrintf(v.v[i]*255);q.e[0]=(uint8_t)lrintf(v.v[3]*255);q.e[1]=(uint8_t)lrintf(v.arm*255);q.e[2]=q.e[3]=0;o.push_back(q);}
  vector<uint16_t> x(m.t.begin(),m.t.end());blob(f,name.data(),name.size());blob(f,o.data(),o.size()*sizeof(Out));blob(f,x.data(),x.size()*2);printf("%-14s %5zu points %6zu triangles\n",name.c_str(),m.v.size(),m.t.size()/3);}

int main(){
  FILE*out=fopen("people.nvr","wb");put(out,0x31504c50);long at=ftell(out);put(out,0);int count=0;auto one=[](V){return 1.f;};
  // bodies
  for(int w=0;w<2;w++)for(int k=0;k<4;k++){int kind=k<2?0:k-1;bool lap=k==1;const Build&B=w?WOMAN:MAN;Body b{pose(kind,B,lap),B,lap};const Pose&P=b.P;float hy=headUp(kind),hz=headZ(kind);
    F top=[&](V p){return b.top(p);},leg=[&](V p){return b.trousers(p);},shoe=[&](V p){return min(b.shoe(p,0,0),b.shoe(p,1,0));},sole=[&](V p){return min(b.shoe(p,0,1),b.shoe(p,1,1));},hand=[&](V p){return min(b.hand(p,0),b.hand(p,1));},neck=[&](V p){Pose Q=P;Q.nec=Q.nec-V{0,hy,hz};float t=max(b.torso(p)-.004f,b.collar(p)-.02f);return smin(neckF(p-V{0,hy,hz},Q,B.neck),t,.035f);};
    F head=[&](V p){return min(ell(p,{0,1.234f+hy,.022f+hz},{.078f,.090f,.098f}),ell(p,{0,1.165f+hy,-.018f+hz},{.058f,.085f,.066f}));};
    F all=[&](V p){return min(min(top(p),leg(p)),min(min(shoe(p),hand(p)),min(neck(p),head(p))));};
    V lo{-.48f,-.03f,-.66f},hi{.48f,1.16f+hy,.32f};if(kind==1){lo.x=-.5f;}
    for(int q=0;q<4;q++){float h=q==0?.0055f:q==1?.009f:.014f;static const int T[4][5]={{4200,3000,900,2400,1000},{1000,700,200,400,200},{300,200,56,70,60},{130,76,20,20,16}};Mesh m,a;
      a=nets(top,lo,hi,h,M_TOP);hide(a,leg,.010f);simplify(a,T[q][0],one);normals(a,top,.003f);append(m,a);
      a=nets(leg,lo,hi,h,M_LEGS);hide(a,top,.008f);simplify(a,T[q][1],one);normals(a,leg,.003f);append(m,a);
      a=nets(shoe,lo,hi,h*.8f,M_SHOE);hide(a,leg,.006f);simplify(a,T[q][2],one);normals(a,shoe,.002f);append(m,a);if(q<2){a=nets(sole,lo,hi,h*.8f,M_SOLE);simplify(a,T[q][2]/4,one);normals(a,sole,.002f);append(m,a);}
      a=nets(hand,lo,hi,q==0?.0026f:q==1?.0045f:.008f,M_SKIN);hide(a,top,.004f);simplify(a,T[q][3],one);normals(a,hand,.0015f);append(m,a);
      a=nets(neck,lo,hi,q==0?.005f:.009f,M_SKIN);hide(a,top,.012f);{F fc=[&](V p){return face(p-V{0,hy,hz},w);};hide(a,fc,.018f);}simplify(a,T[q][4],one);normals(a,neck,.002f);append(m,a);
      light(m,all);V s=P.sh,e=P.el,wr=P.wr,ha=P.ha;for(auto&v:m.v){if(v.m==M_LEGS||v.m==M_SHOE||v.m==M_SOLE)continue;V p=v.p;float da=min(cone(p,s,e,.05f,.045f),cone(p,e,wr,.045f,.03f));da=min(da,cone(p,wr,ha+nrm(ha-wr)*.08f,.03f,.045f));float db=b.torso(p);float out_=ss(-.02f,.055f,dot(p-s,nrm(V{.75f,-.65f,-.1f}))+.012f);float g=da<.03f&&db>-.02f?out_:0;if(v.m==M_SKIN&&p.x<0&&!(da<.03f&&len(p-ha)<.12f&&len(p-V{-P.ha2.x,P.ha2.y,P.ha2.z})>len(p-ha)))g=0;if(v.m==M_SKIN&&len(p-V{0,P.nec.y,P.nec.z})<.12f)g=0;if(p.x<.02f&&v.m==M_TOP)g=0;v.arm=g;}
      static const char*N[4]={"rest","lap","floor","stand"};save(out,string(w?"w_":"m_")+N[k]+char('0'+q),m);count++;}
  }
  // heads
  for(int w=0;w<2;w++){F f=[&](V p){return face(p,w);};Pose P=pose(0,w?WOMAN:MAN,false);F nk=[&](V p){return neckF(p,P,w?.8f:1);};F all=[&](V p){return min(f(p),min(nk(p),ell(p,{0,.93f,.12f},{.20f,.09f,.10f})));};auto keep=[](V p){float d=1;if(p.z<-.045f&&p.y<1.225f&&p.y>1.09f)d=9;V a=mir(p);if(len(a-EYE)<.024f)d=60;if(len(p-V{0,1.133f,-.08f})<.028f)d=40;if(len(p-V{0,1.165f,-.092f})<.02f)d=40;if(a.x>.066f&&fabsf(p.y-1.188f)<.04f)d=8;return d;};
    for(int q=0;q<4;q++){Mesh m=nets(f,{-.1f,1.05f,-.125f},{.1f,1.335f,.135f},q==0?.0017f:q==1?.0030f:.006f,M_SKIN);simplify(m,q==0?8600:q==1?1500:q==2?320:130,keep);normals(m,f,q==0?.0009f:.002f);
      // eyes
      if(q<2)for(float s:{-1.f,1.f}){V c{EYE.x*s,EYE.y,EYE.z};F e=[=](V p){return sph(p,c,.01235f);};Mesh a=nets(e,c-V{.016f,.016f,.016f},c+V{.016f,.016f,.016f},q?.004f:.0018f,M_EYE);simplify(a,q?60:260,one);normals(a,e,.001f);append(m,a);}
      // brows
      if(q<2){F br=[&](V p){V a=mir(p);float t=cl((a.x-.012f)/.038f);V l{a.x,1.2175f+.0045f*sinf(t*2.6f)-t*.0015f,0};float d=fabsf(p.y-l.y)-(w?.0021f:.0036f)*(1-.55f*t);d=max(d,max(.0115f-a.x,a.x-.0505f));d=max(d,fabsf(f(p))-.0012f-.0010f*(1-t));return d+.0010f*(n3(V{a.x*900,p.y*300+a.x*400,1})-.5f);};Mesh a=nets(br,{-.055f,1.205f,-.1f},{.055f,1.232f,-.03f},q?.0016f:.0010f,M_HAIR);simplify(a,q?120:520,one);normals(a,f,.001f);append(m,a);}
      light(m,all);for(auto&v:m.v)if(v.m==M_EYE)v.ao=max(v.ao,.35f);save(out,string(w?"w_head":"m_head")+char('0'+q),m);count++;}}
  // hair, beard, glasses, popcorn
  for(int s=0;s<7;s++){F f=[=](V p){return hair(p,s);},fc=[](V p){return max(face(p,false),face(p,true));};F all=[&](V p){return min(f(p),fc(p));};for(int q=0;q<4;q++){Mesh m=nets(f,{-.14f,.96f,-.125f},{.14f,1.39f,.19f},q==0?.0026f:q==1?.0045f:.008f,M_HAIR);hide(m,fc,.007f);simplify(m,q==0?4200:q==1?800:q==2?170:76,one);normals(m,f,q==0?.0016f:.003f);light(m,all);save(out,string("hair")+char('0'+s)+char('0'+q),m);count++;}}
  {F f=[](V p){return beard(p);},fc=[](V p){return face(p,false);};F all=[&](V p){return min(f(p),fc(p));};for(int q=0;q<3;q++){Mesh m=nets(f,{-.09f,1.06f,-.115f},{.09f,1.2f,.05f},q==0?.0018f:q==1?.003f:.005f,M_HAIR);hide(m,fc,.0025f);simplify(m,q==0?2200:q==1?400:90,one);normals(m,f,.0014f);light(m,all);save(out,string("beard")+char('0'+q),m);count++;}}
  {F f=[](V p){return glasses(p);};for(int q=0;q<2;q++){Mesh m=nets(f,{-.09f,1.165f,-.1f},{.09f,1.225f,.03f},q?.0014f:.0009f,M_GLASS);simplify(m,q?500:1500,one);normals(m,f,.0006f);save(out,string("glasses")+char('0'+q),m);count++;}}
  {V c{0,.605f,-.215f};F f=[=](V p){return tub(p,c);},g=[=](V p){return corn(p,c);};F all=[&](V p){return min(f(p),g(p));};for(int q=0;q<3;q++){F solid=[=](V p){V o=p-c;return max(len(V{o.x,0,o.z})-(.052f+o.y*.15f),max(-o.y,o.y-.160f));};const F&ff=q?solid:f;Mesh m=nets(ff,c-V{.1f,.02f,.1f},c+V{.1f,.21f,.1f},q?.004f:.0022f,M_TUB);simplify(m,q==0?900:q==1?260:90,one);normals(m,f,.0012f);F lump=[=](V p){V e=c+V{0,.158f,0};return ell(p,e,{.072f,.034f,.072f})+.006f*(n3(p*95)-.4f);};const F&gg=q?lump:g;Mesh a=nets(gg,c-V{.1f,-.1f,.1f},c+V{.1f,.21f,.1f},q==0?.0018f:.004f,M_CORN);simplify(a,q==0?4200:q==1?420:80,one);normals(a,gg,.0012f);append(m,a);light(m,all);save(out,string("popcorn")+char('0'+q),m);count++;}}
  fseek(out,at,SEEK_SET);put(out,count);fclose(out);
}
