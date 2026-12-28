// Called from an IO worker after the first presented frame, never from the UI thread.
extern "C" JNIEXPORT jint JNICALL
Java_kr_co_iefriends_pcsx2_NativeApp_getDiscTiming(JNIEnv *, jclass) {
    jint effective = -1;
    Host::RunOnCPUThread([&effective]() {
        if (VMManager::HasValidVM())
            effective = EmuConfig.Speedhacks.fastCDVD ? 1 : 0;
    }, true);
    return effective;
}

// Read the post-game-fix value, not the requested INI level.
extern "C" JNIEXPORT jint JNICALL
Java_kr_co_iefriends_pcsx2_NativeApp_getBlendingAccuracy(JNIEnv *, jclass) {
    jint effective = -1;
    Host::RunOnCPUThread([&effective]() {
        if (VMManager::HasValidVM())
            effective = static_cast<jint>(EmuConfig.GS.AccurateBlendingUnit);
    }, true);
    return effective;
}
