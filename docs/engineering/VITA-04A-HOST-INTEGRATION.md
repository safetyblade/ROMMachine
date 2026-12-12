# VITA-04A.01 — Android host isolation
Status: partial implementation, verification pending. The canonical APK does not yet include Vita.

Pinned Vita3K source d9c2be18a3df779e0cd06301737251bd80edc99d and SDL gitlink fa2c02bb6e21974a89ea9824bc53c9932abe5f9c (3.4.16). Source archive from run 48941614716, artifact 16602704065, checksum verified. CARTDECK's existing org.libsdl.app Java host requires 3.4.18. SDL explicitly compares native and Java versions; never suppress this check or replace existing console classes.

The component build relocates SDL's Java namespace and JNI prefix to dev.prestwich.cartdeck.vita.sdl, preserves org.vita3k.emulator JNI ABI, checks new exports and rejects old shared SDL JNI exports. It retains exact patches, digests and relocated Java source. This is a source-level isolation change, not a compatibility/runtime pass.

Native frontend authority:
- org.vita3k.emulator.NativeLib: prepareFrontend(), init(storagePath), isInitialized(), getCurrentEmulatorPath(), getFirmwareInstallStateMask(), getAppListDetailed(), refreshAppsList(), setInputIntercepted(), setPauseReasonEnabled(), isAppRunning(), isAppPaused(), requestAppQuit().
- org.vita3k.emulator.Emulator: getLibraries returns Vita3K; getArguments returns -r and installed title ID; setCurrentGameId, display rotation, file dialog, IME and lifecycle callbacks must preserve ABI. EmuSurface reports native surface status. No fake launch/resume or save-state support.
- The native bootstrap reuses the first initialized storage root. Enforce a dedicated private Vita process and owner/profile root before loading content; a changed storage path may not silently reuse previous state. Keep title install and play under existing GameProcessLock and SaveStorageLease. Native app list title ID is authoritative, not file name.

Next: compile relocated Android host against actual SDK/dependency graph (upstream SDK 37.2 versus CARTDECK 35), preserve upstream JNI data constructors and callbacks, mount non-exported host in canonical package with source and notices. Integrate common menu, scoped SAF, native readiness, title discovery and launch from GameLauncher, result/checkpoint and safe return. Keep registry disabled until real host present. The native save folder is persistent; confirm native game save/resume and SafeSave binding separately. No parallel APK or unrestricted storage permissions.
