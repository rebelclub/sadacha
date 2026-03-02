# Server connection (emulator / same PC)

This app reads the server host from `BuildConfig.SERVER_IP`.

Set it via `apk/local.properties` (recommended):

```properties
SERVER_IP=10.0.2.2
```

Common values:

- Android Studio Emulator (AVD): `10.0.2.2`
- Genymotion: `10.0.3.2`

LDPlayer (recommended): use `adb reverse` and set server IP to `127.0.0.1`.

If you still can't connect (often Windows firewall / emulator networking), you can use `adb reverse` and then set:

```properties
SERVER_IP=127.0.0.1
```

Run:

```bash
adb reverse tcp:8000 tcp:8000
```

# Android (apk)

## Windows build (no IDE settings)

This project uses Gradle 8 / AGP 8, which requires **Java 17+** for the Gradle runtime.

Use the provided wrapper that auto-picks Android Studio embedded JDK (JBR) if available:

```bat
cd /d "d:\INSTALL\OJ\Others\Olmos+\Server\apk"
gradlew_jdk.bat :app:assembleDebug
```

If it says it cannot find Java 17+:
- Install Android Studio (it includes JDK 17+), then re-run.
- Or set `JAVA_HOME` to a JDK 17+ folder and re-run `gradlew_jdk.bat`.
