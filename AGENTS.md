# Repository Guidelines

## Project Structure

Xinji (心迹) is an offline mood and anxiety journal for Android 9+. Preserve its local-only design and keep the manifest free of the `INTERNET` permission.

The Gradle project lives in `android/Xinji/`. Kotlin sources are under `app/src/main/java/com/xinji/mood/`.

- `data/` contains Room entities, database access, the repository, and import/export logic.
- `domain/` holds calculation rules, self-help content, summaries, and PDF generation.
- `ui/` contains Compose navigation, shared components, and view models. Group feature screens in `ui/screens/`.
- `notify/` handles reminder scheduling, receivers, and alarms.

Keep strings, icons, and audio in `app/src/main/res/`. Consult `docs/` for product requirements and `tools/` for ADB log capture scripts.

## Build and Run

Use JDK 17, Gradle 8.11.1, and Android SDK 35. The repository has no Gradle wrapper. Run these commands from `android/Xinji/` with Gradle and Android platform tools on your PATH.

- `gradle :app:assembleDebug` builds a debug APK.
- `gradle :app:installDebug` installs it on a connected emulator or device.
- `adb shell am start -n com.xinji.mood/.MainActivity` launches the app.
- `gradle :app:lintDebug` runs Android Lint.
- `gradle :app:assembleRelease` builds a signed APK using the local `keystore/xinji-release.jks`. Keep signing keys out of Git.

## Coding Style

Use four-space indentation. Follow Kotlin conventions with PascalCase for classes and Compose components, camelCase for ordinary functions and properties, and uppercase underscores for constants such as `DAY_MS`. Follow existing file names such as `RecordsScreens.kt`. Keep calculations in `domain/` so screens can focus on rendering state.

## Testing

No automated app tests, test framework, or coverage threshold are configured. Run lint and exercise changed flows on an emulator or device using synthetic records. For persistence changes, save a record, restart the app, and verify its contents. For reminders, check both delivery and cancellation.

## Commits and Pull Requests

History contains one Chinese initial commit. Use a concise Chinese summary naming the affected feature, such as `修复跨日提醒重复触发的问题`.

Describe the behavior change, link related issues when available, and list verification steps and Android versions tested. Include screenshots for UI changes. Remove personal records from screenshots and logs before sharing.
