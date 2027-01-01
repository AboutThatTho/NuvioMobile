#!/usr/bin/env bash
# Checks the VR controls, and the headset's frame loop against a pretend headset that fails on purpose, on this computer.
# Needs g++, OpenGL ES and EGL (software drawing will do). Name the folders with the GLES, EGL and JNI headers: bash run.sh <folder>...
set -e
cd "$(dirname "$0")"; V=../../../app/src/main/cpp/vr; O=$(mktemp -d); I=("${@/#/-I}")
g++ -std=c++17 -O1 -w -I$V "${I[@]}" control.cpp $V/scene.cpp -o "$O/control" -l:libGLESv2.so.2 && "$O/control"
g++ -std=c++17 -O1 -w -I$V -I$V/openxr -I. "${I[@]}" headset.cpp $V/scene.cpp -o "$O/headset" -l:libEGL.so.1 -l:libGLESv2.so.2 -ldl -lpthread
LIBGL_ALWAYS_SOFTWARE=1 "$O/headset" ../../../app/src/main/assets/vr/void.nvr
