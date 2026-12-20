# Smart Download Accelerator

A native Android download manager with an integrated browser and a resumable HTTP download engine.

## Current capabilities

- Built-in WebView ad and tracker blocking, enabled by default, with a settings toggle and session blocked-request counter. Uses a local host denylist and common ad URL patterns; filtering applies only to the app's built-in browser, not other apps.

- Native dashboard with dark and light themes.
- Built-in WebView browser with download interception.
- Page link grabber and basic video/audio source URL detection when the page exposes direct media URLs.
- Batch URL entry (one direct HTTP/HTTPS URL per line).
- HTTP byte-range segmented downloads (configurable 2–8 segments for large files).
- Resume support using persisted partial segment files or HTTP Range continuation when supported by the server.
- Persistent SQLite download history and queue state.
- Pause, resume, retry, cancel and clear-history actions.
- Two concurrent download jobs; each large download may use multiple range connections.
- Foreground service and download notification while transfers run.
- Export completed files through Android's document picker.
- Native vector launcher icon.

## Build

Requirements: JDK 17, Android SDK Platform 35, Gradle 8.9.

```bash
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Storage and network

Downloads are first stored under the app-specific external Downloads directory. Use **Export** in the app to copy a completed file to a user-selected shared location. Removing an item from history does not delete the downloaded file.

The downloader supports direct HTTP and HTTPS file URLs. Segmented downloads require the origin server to correctly support HTTP byte ranges. The app falls back to a single HTTP stream when the server does not support ranges. Pause/resume continuation also depends on server range behavior and a stable remote file.

Use HTTPS links whenever possible. HTTP is unencrypted. Actual speed is bounded by the network, ISP plan, server, device and number of connections; more segments do not guarantee higher throughput.

## Not included in this release

This release does not include a BitTorrent protocol engine, cloud-provider account integrations, DRM/streaming-site bypass, automatic extraction from protected media players, or scheduled downloads while the app is not running. The browser's media-link helper only finds direct source URLs exposed by the current page. Device-specific background behavior and very large files should be tested on the target phone.
