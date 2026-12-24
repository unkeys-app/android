# unKeys

Minimalist Android **voice input** IME with **100% offline local speech recognition**, powered by [`sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx).

## Features
- **Pure voice-only IME:** customizable grid layout with drag-to-swap, edge-handle resizing, panel height control, punctuation keys (`, . ? ! : ; - "`), `Undo`, space cursor trackpad, and swipe-to-delete-word Backspace.
- **100% offline STT:** choose and download open-weight models directly from Hugging Face (`GigaAM v4/v3`, `Parakeet TDT v3/v2`, `SenseVoice Small`, `Moonshine Base/Tiny`, `Whisper Tiny/Base/Small`) with background foreground-service progress notifications.
- **Smart dictation UX:** hold-to-talk with drag-to-cancel, one-tap Undo after committing, smart capitalization by cursor context, auto-space, optional auto-switch back to your previous keyboard, and silence/hallucination filtering.
- **Language selection:** curated recognition language selector for `Whisper` (45 languages) and `SenseVoice` (5 languages), plus automatic language detection.
- **Privacy-first local history & clipboard:** in-panel and in-app dictation history with search, pin, share, and delete; local clipboard history with pin support and automatic filtering of `EXTRA_IS_SENSITIVE` clips on Android 13+. Both histories can be turned off in Settings.
- **Text rules:** separate word replacements and regex/formatting rules with live preview and templates.
- **App updates:** optional in-app check against GitHub Releases with SHA-256 verification when a digest is published.
- **Quick Settings tile & localized UI:** switch to unKeys from anywhere; UI localized in English, Russian, Spanish, German, French, and Simplified Chinese.

## Privacy & Legal
- [Privacy Policy](https://unkeys-app.github.io/website/privacy.html) ([PRIVACY.md](PRIVACY.md))
- [Terms of Use](https://unkeys-app.github.io/website/terms.html)
- [Open-source Licenses](https://unkeys-app.github.io/website/licenses.html)

Audio never leaves your device.

## Download
Grab the latest APK from [GitHub Releases](https://github.com/unkeys-app/android/releases/latest) (**Android 8.0+, `arm64-v8a` only**).

## Build from source
1. Install Android Studio (SDK 37, JDK 17+).
2. Download `sherpa-onnx-2.0.4.aar` from [k2-fsa/sherpa-onnx releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4) into `app/libs/`.
3. Build:
   ```powershell
   .\gradlew.bat assembleRelease
   ```

## License
Licensed under the [MIT License](LICENSE). Third-party libraries and speech models retain their respective upstream licenses.
