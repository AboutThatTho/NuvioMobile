#!/usr/bin/env bash
# Checks the VR controls on this computer. Needs the OpenGL ES headers and library; nothing is drawn. bash run.sh [more include folders]
set -e
cd "$(dirname "$0")"; V=../../../app/src/main/cpp/vr; O=$(mktemp -d)
g++ -std=c++17 -O1 -w -I$V "${@/#/-I}" control.cpp $V/scene.cpp -o "$O/t" -l:libGLESv2.so.2 && "$O/t"
