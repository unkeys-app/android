<div align="center">

<img src="assets/icon.png" alt="unKeys icon" width="88" height="88" />

# unKeys

**Minimalist voice-only keyboard for Android. 100% offline.**

Powered by [`sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx) — audio never leaves your device.

[![Release](https://img.shields.io/github/v/release/unkeys-app/android?style=flat-square&color=111111&label=release)](https://github.com/unkeys-app/android/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20%7C%20arm64-111111?style=flat-square)](https://github.com/unkeys-app/android/releases/latest)
[![License](https://img.shields.io/github/license/unkeys-app/android?style=flat-square&color=111111)](LICENSE)

[Download](https://github.com/unkeys-app/android/releases/latest) · [Privacy](https://unkeys-app.github.io/website/privacy.html) · [Terms](https://unkeys-app.github.io/website/terms.html) · [Licenses](https://unkeys-app.github.io/website/licenses.html)

</div>

---

## Features

- **Offline speech recognition** — curated open-weight models downloaded from Hugging Face (`GigaAM`, `Canary`, `Parakeet`, `Fun-ASR Nano`, `SenseVoice`, `Moonshine`, `Omnilingual`, `Whisper`), updated remotely via `models.json`.
- **Voice-first keyboard** — customizable grid with drag-and-swap, resize handles, panel height slider, punctuation keys, `Undo`, space trackpad, and swipe-to-delete-word Backspace.
- **Fast dictation UX** — hold-to-talk with drag-to-cancel, smart casing, auto-space, silence filtering, and optional auto-switch back to your previous keyboard.
- **Text rules** — word replacements and regex rules with live preview.
- **Local history & clipboard** — searchable history with pin/share/delete and Android 13+ sensitive-clip filtering. Both can be disabled.
- **In-app updates** — optional GitHub Releases check with SHA-256 verification.
- **Quick Settings tile** — switch to unKeys from anywhere. UI available in EN, RU, ES, DE, FR, and ZH.

## Install

Download the latest APK from [GitHub Releases](https://github.com/unkeys-app/android/releases/latest).  
Requires **Android 8.0+** (`arm64-v8a`).

## Build

1. Install Android Studio (SDK 37, JDK 17+).
2. Download `sherpa-onnx-2.0.4.aar` from [sherpa-onnx releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4) into `app/libs/`.
3. Build the release APK:

```powershell
.\gradlew.bat assembleRelease
```

## Privacy

Speech recognition runs locally on your device. Audio is never uploaded.  
See [PRIVACY.md](PRIVACY.md) for details.

## License

[MIT](LICENSE) — third-party libraries and speech models retain their upstream licenses.
