# The VR theater

`scene.cpp` draws the rooms, `xr.cpp` runs the headset; `com.nuvio.tv.quest` is the app's side. `shaders.h` and the
files in `assets/vr` are generated from the VR page's rooms (their light is worked out ahead of time).

Bundled, both opened at run time: `libopenxr_loader_meta.so`, Meta's OpenXR loader from its Mobile SDK (Oculus SDK
License), which the first Quests need; and `libopenxr_loader.so`, Khronos's own (Apache 2.0). `openxr/` holds
Khronos's headers (Apache 2.0 or MIT).

Without a headset: `adb shell am start -n com.nuvio.vr/com.nuvio.tv.quest.QuestVrActivity --ez preview true` draws one
eye's view (1280 by 800, RGBA, bottom row first) to `eye.rgba` in the app's own files folder once a second.
`.github/workflows/nuvio-vr-preview.yml` does that on an emulator with a published build.
