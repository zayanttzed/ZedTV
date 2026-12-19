# Testing & Build Guide

## Prerequisites
- JDK 17+
- Android SDK Platform 37 & Build Tools
- Gradle wrapper (included in repository)

## Build Both Applications
```bash
# Phone Remote (standalone)
./gradlew :phone:app:assembleDebug

# TV Receiver (Android TV / Google TV)
./gradlew :tv:app:assembleDebug

# Host Preview Phone APK
./gradlew :app:assembleDebug
```

Outputs:
- `phone/app/build/outputs/apk/debug/app-debug.apk`
- `tv/app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/debug/app-debug.apk`

## Run Unit Tests
```bash
./gradlew :shared:common:test :shared:protocol:test :core:network:testDebugUnitTest
```

## Run Lint Checks
```bash
./gradlew :phone:app:lintDebug :tv:app:lintDebug
```

## Release Signing
Configure GitHub repository secrets (`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) to enable automated release builds in `.github/workflows/ci.yml`.
