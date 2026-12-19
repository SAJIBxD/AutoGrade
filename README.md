# AutoGrade

Android app for grade assessment and reporting. Built with Kotlin and Jetpack Compose.

## Prerequisites

- Android Studio (latest stable) or a working Android SDK setup
- JDK 17 (bundled with Android Studio)

## Configuration

| Flag | Property | Default |
|------|----------|---------|
| `-PbaseUrl` | `baseUrl` | `http://10.0.2.2:8000/` (host Django server, as seen from the emulator) |
| `-PgoogleWebClientId` | `googleWebClientId` | *(empty — must match the backend's `GOOGLE_CLIENT_ID`)* |

Values come from: `-P` flag > `local.properties` > default.

## Building

**Debug**

```bash
./gradlew assembleDebug
```

Output: `app/build/outputs/apk/debug/app-debug.apk`

**Debug with config flags** (build + install on a connected device)

```bash
./gradlew :app:installDebug -PbaseUrl=https://api.example.com/ -PgoogleWebClientId=123.apps.googleusercontent.com
```

**Release**

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`

## Running tests

```bash
./gradlew test
```
