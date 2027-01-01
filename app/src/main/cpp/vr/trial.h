// The 60-second check of the Headset test page. It runs on a real clock: only time in which a film plays in front of the
// viewer counts, and it ends at 60 of those seconds however few pictures the headset made. Nothing here talks to the
// headset (.github/launcher-quest/tests/headset.cpp tries it out).
#pragma once
#include "health.h"
#include <algorithm>
struct Trial{
  static constexpr double LENGTH=60,FREEZE=.25;           // seconds; longer than FREEZE without a new picture is one freeze
  int id=0;bool on=false,done=false;
  double active=0,elapsed=0;                              // seconds that counted, and seconds since the start, breaks included
  int frames=0,late=0,freezes=0,failed=0;double frozen=0;
  int from=0,to=0,lowest=0,changes=0,detail=0;            // sharpness in percent; changes of sharpness or room detail
  Lapse place,turn;
  void start(int i,double now,int failures){*this=Trial();id=i;on=true;begun=last=now;faults=failures;}
  void cancel(int i){if(i==id)on=false;}
  void pause(){was=false;place.now=turn.now=0;}           // the headset's own menu came, or the headset was taken off
  // Once for every turn of the frame loop. [counts]: a film plays in front of the viewer; [shown]: a new picture went out.
  void step(double now,bool counts,bool shown,bool wasLate,bool noPlace,bool noTurn,int sharp,int room,int failures){
    if(!on)return;
    double dt=std::max(0.,now-last);last=now;elapsed=now-begun;
    int news=failures<faults?failures:failures-faults;faults=failures; // the count starts over now and then
    double use=was&&counts?std::min(dt,LENGTH-active):0;was=counts;
    if(!counts){place.now=turn.now=0;return;}
    if(!seen){seen=true;from=to=lowest=sharp;detail=room;}
    if(use<=0)return;
    active+=use;failed+=news;place.step(noPlace,use);turn.step(noTurn,use);
    if(sharp!=to||room!=detail)changes++;to=sharp;detail=room;lowest=std::min(lowest,sharp);
    if(shown){frames++;late+=wasLate;picture();}
    if(active>=LENGTH-1e-6){active=LENGTH;picture();on=false;done=true;}
  }
  // Milliseconds for the graphics chip and the processor; 0 or less: the headset didn't say. Each has its own average.
  void sample(float g,float c){if(!on||!was)return;if(g>0){gpu+=g;gpus++;}if(c>0){cpu+=c;cpus++;}}
  float drawing()const{return gpus?(float)(gpu/gpus):-1;}
  float thinking()const{return cpus?(float)(cpu/cpus):-1;}
private:
  double begun=0,last=0,shownAt=0,gpu=0,cpu=0;int gpus=0,cpus=0,faults=0;bool was=false,seen=false;
  void picture(){double gap=active-shownAt;shownAt=active;if(gap>FREEZE){freezes++;frozen+=gap;}}
};
