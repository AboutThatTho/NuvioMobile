// The controllers as you see them in your hands: a plain design of our own, put together from two simple shapes. Each part
// moves with the real one, and lights up while it is pressed.
#pragma once
static const char*pad_V=R"GLSL(
layout(location=0) in vec3 aP;layout(location=1) in vec3 aN;uniform mat4 uPV,uM;uniform vec3 uS;out vec3 vP,vN;
void main(){vec4 p=uM*vec4(aP*uS,1.);vP=p.xyz;vN=mat3(uM)*(aN/uS);gl_Position=uPV*p;})GLSL";
static const char*pad_F=R"GLSL(
in vec3 vP,vN;out vec4 o;uniform vec3 uEye,uC,uUp,uFront,uBack,uFilm,uScr;uniform float uGloss,uLit,uA;
vec3 tone(vec3 x){return clamp(x*(2.51*x+.03)/(x*(2.43*x+.59)+.14),0.,1.);}
void main(){vec3 n=normalize(vN),v=normalize(uEye-vP),s=normalize(uScr-vP);vec3 q=n*n;
  vec3 l=(n.y>0.?uUp:uUp*.25)*q.y+(n.z<0.?uFront:uBack)*q.z+(uFront+uBack)*.4*q.x+.012;l/=1.+l*.55;float f=pow(1.-max(dot(n,v),0.),4.);
  vec3 c=uC*l+uFilm*pow(max(dot(n,normalize(s+v)),0.),mix(8.,60.,uGloss))*(.15+uGloss*.7)+l*f*(.12+.4*uGloss);
  c+=vec3(1.,.50,.10)*uLit;o=vec4(pow(tone(c),vec3(.4545))*uA,uA);})GLSL";
struct PadMesh{GLuint vao=0,v=0,x=0;int n=0;};
// round: a ball; else a button: a short cylinder with a soft rim
static PadMesh padMesh(bool ball){
  std::vector<float> P;std::vector<uint16_t> I;const int U=28;std::vector<std::array<float,4>> prof;
  if(ball)for(int i=0;i<=12;i++){float a=-3.14159265f/2+3.14159265f*i/12;prof.push_back({cosf(a),sinf(a),cosf(a),sinf(a)});}
  else{prof={{1,-1,1,0},{1,.45f,1,0}};for(int i=1;i<=4;i++){float a=3.14159265f/2*i/4;prof.push_back({.78f+.22f*cosf(a),.45f+.55f*sinf(a),cosf(a),sinf(a)});}prof.push_back({0,1,0,1});}
  for(auto&r:prof)for(int j=0;j<=U;j++){float t=2*3.14159265f*j/U,c=cosf(t),s=sinf(t);P.insert(P.end(),{r[0]*c,r[1],r[0]*s,r[2]*c,r[3],r[2]*s});}
  for(size_t i=0;i+1<prof.size();i++)for(int j=0;j<U;j++){uint16_t a=(uint16_t)(i*(U+1)+j),b=a+U+1;I.insert(I.end(),{a,b,(uint16_t)(a+1),(uint16_t)(a+1),b,(uint16_t)(b+1)});}
  PadMesh m;m.n=(int)I.size();glGenVertexArrays(1,&m.vao);glBindVertexArray(m.vao);glGenBuffers(1,&m.v);glBindBuffer(GL_ARRAY_BUFFER,m.v);glBufferData(GL_ARRAY_BUFFER,P.size()*4,P.data(),GL_STATIC_DRAW);
  glGenBuffers(1,&m.x);glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,m.x);glBufferData(GL_ELEMENT_ARRAY_BUFFER,I.size()*2,I.data(),GL_STATIC_DRAW);
  for(int k=0;k<2;k++){glEnableVertexAttribArray(k);glVertexAttribPointer(k,3,GL_FLOAT,GL_FALSE,24,(void*)(intptr_t)(k*12));}glBindVertexArray(0);return m;}
