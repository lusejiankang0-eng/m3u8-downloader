# M3U8Sniffer Android

Android M3U8 link sniffer and offline downloader.

## Current implementation
- Embedded WebView detects M3U8 requests and scans page source.
- Manually paste an HTTP(S) M3U8 URL.
- Passes captured Referer and User-Agent headers to FFmpeg.
- Bounded download queue (up to two concurrent FFmpeg sessions).
- Direct HLS-to-MP4 remux using stream copy where supported.
- AAC bitstream-filter compatibility retry.
- Persists the latest 100 task outcomes locally.
- GitHub Actions builds a debug APK on pushes to main and manual dispatch.

## Build
Open with Android Studio or run:
```bash
./gradlew :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Important limitations in this milestone
The queue and outcome history are implemented, but active-job pause/resume, durable background execution after process death, accurate ETA/speed reporting, SAF-selected output folders, media-library actions, and a dedicated task/history screen are not yet complete. FFmpegKit cancellation is not equivalent to pausing an HLS transfer; the app must not claim resumable byte-level progress until that behavior is implemented and tested.

Use only with streams you are authorized to access. This app does not implement DRM decryption or access-control circumvention.
