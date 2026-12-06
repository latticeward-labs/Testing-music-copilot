# TinyASR English Android probe
Independent Android 10+ arm64-v8a debug app. Tap the microphone to start; tap Stop to finalize the transcript. Streaming partials and final words use the upstream TinyASR C API, restricted to English (`en`) on its en-ru-uk model. The microphone and recognition stay on device; no Internet permission.

Upstream: https://github.com/dkaraush/tinyasr/tree/70dc7786290e6481693242ab9f296b6e446576e1
License: GPL-3.0-or-later for this probe and TinyASR library/models; the workflow embeds the upstream LICENSE in the APK. Upstream source, model files, and their attribution are available at the pinned revision above. The build workflow and JNI/application sources in this public repo provide corresponding integration source. No claim is made that the weights exactly match any Telegram build.

Build: GitHub Actions workflow Build TinyASR English APK. Only assembleDebug; no unit, instrumented, or device tests. The APK artifact contains TinyASR-English-ARM64.apk.
