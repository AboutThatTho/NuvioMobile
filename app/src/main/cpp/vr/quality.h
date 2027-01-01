// Keeps the film smooth on a first Quest: gives up room detail first and sharpness last, and takes both back when there is
// time to spare. Off unless it is switched on (Headset test page). From ChatGPT's audit, with one addition: when a step
// back up doesn't last, it waits twice as long before the next try, or the picture would change every few seconds.
#pragma once
#include <algorithm>
struct Quality{
  static const int WINDOW=144,LOWEST=5,SOON=8,LONGEST=192; // frames (two seconds at 72 Hz); steps; windows
  int level=0,frames=0,gaps=0,clean=0,wait=6,since=1000,held=-1; // held: clean windows in a row since a step back up
  int detail()const{return level?0:1;}
  float scale()const{static const float s[]={1,1,.92f,.84f,.76f,.70f};return s[level];}
  void pause(){frames=gaps=clean=0;held=std::min(held,0);}
  void newRoom(){pause();wait=6;since=1000;held=-1;}
  // One frame that was drawn, in time or late. True when the quality changed.
  bool sample(bool late){
    gaps+=late;if(++frames<WINDOW)return false;int g=gaps;frames=gaps=0;since=std::min(since+1,1000);
    // A step back up that stays clean this long has worked: the next wait is halved. (Back to the shortest at once made the
    // picture change up to eight times as often where heavy and light scenes take turns.)
    if(held>=0&&(held=g>1?0:held+1)>=SOON){wait=std::max(6,wait/2);held=-1;}
    if(g>=8){clean=0;if(level==LOWEST)return false;if(since<=SOON)wait=std::min(wait*2,LONGEST);since=1000;held=-1;level++;return true;}
    if(g>1||!level){clean=0;return false;}
    if(++clean<wait)return false;
    clean=0;since=0;held=0;level--;return true;
  }
};
