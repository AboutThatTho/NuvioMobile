// Keeps account of what goes wrong with the headset: how often and how long it lost its way, and when to give up on the
// picture. Nothing here talks to the headset (.github/launcher-quest/tests/headset.cpp tries it out).
#pragma once
// Times something was missing, and for how long altogether. One stretch without it counts once.
struct Lapse{
  int times=0;double seconds=0,now=0;                     // now: how long the present stretch has lasted
  void step(bool gone,double dt){if(!gone){now=0;return;}if(now<=0)times++;now+=dt;seconds+=dt;}
};
// What became of one try at a frame. Hidden frames and lost tracking are nobody's fault and never end the app.
enum class Frame{SHOWN,HIDDEN,LOST,FAILED};
struct Patience{
  double since=-1;int inRow=0;
  // True once nothing but failures came for five seconds of real time.
  bool out(Frame f,double now){
    if(f==Frame::FAILED){if(since<0)since=now;inRow++;return now-since>=5;}
    since=-1;if(f==Frame::SHOWN)inRow=0;return false;
  }
};
