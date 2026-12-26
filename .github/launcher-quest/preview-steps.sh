gi() { echo "--- $1"; adb shell dumpsys gfxinfo com.nuvio.vr | grep -E "Total frames|com.nuvio.vr/|ViewRootImpl|visibility"; adb shell dumpsys SurfaceFlinger | grep -iE "Nuvio screen|VirtualDisplaySurface|mOutputUsage|powerMode|isEnabled" | head -20; adb shell dumpsys display | grep -iE "Nuvio screen" | head -4 | cut -c1-400; }
gi before; shot 10-before 1
do_ move 10 0.72 0.58; gi hover; shot 11-pointing 2
do_ tap 10 0.72 0.58; gi tap; shot 12-sign-in 3; gi later
adb shell "ls $R"
