# JitPack consumer

This standalone build resolves the published plugin and runtime from JitPack, without using the repository's local projects.

Install JDK 17 and Android SDK platform 37.2, and set `ANDROID_HOME` to the SDK directory. From the repository root run:

```sh
./gradlew -p samples/jitpack-consumer :app:assembleDebug
```

The sample pins both artifacts to `v0.1.0-alpha02`. Building requires network access to the configured repositories.
