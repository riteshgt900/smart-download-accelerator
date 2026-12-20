# Smart Download Accelerator

Native Android download manager with an integrated browser and HTTP Range-based parallel downloads.

## Build
Requires JDK 17, Android SDK Platform 35, and Gradle 8.9.

Run `gradle assembleDebug`. APK: `app/build/outputs/apk/debug/app-debug.apk`.

Initial version limitations: no pause/resume, persistent queue, checksum verification, or foreground-service downloads yet. Downloads are stored in app-specific storage. Parallel connections cannot bypass ISP, Wi-Fi, or server bandwidth limits.
