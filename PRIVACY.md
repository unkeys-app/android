# Privacy Policy — unKeys

Last updated: December 23, 2026

**unKeys** is a voice input app that runs speech recognition **100% locally on your device**.

## Data Collection
- **No audio, dictated text, or clipboard contents are ever uploaded.** Microphone input is processed strictly in memory on your device and discarded immediately after transcription.
- **No accounts or ads.**
- **Local storage only.** Downloaded models, preferences, text rules, optional dictation history, and optional local clipboard history (used only for the in-panel clipboard view; sensitive clips marked with `EXTRA_IS_SENSITIVE` on Android 13+ are skipped) are stored in app-private storage with Android cloud backups disabled (`android:allowBackup="false"`, `noBackupFilesDir`). Both dictation history and clipboard history can be disabled in Settings.
- **Optional anonymous analytics (PostHog Cloud).** Enabled by default and toggleable anytime in **Settings → Anonymous analytics**. Only anonymous numeric/categorical product metrics are sent using a random local UUID:
  - `app_opened` (app version, Android SDK, UI language)
  - `onboarding_completed` (model ID)
  - `model_downloaded` (model ID, success flag)
  - `dictation_completed` (model ID, audio duration in seconds, inference time in ms, RTF, word count — **never** text or audio)

## Network Usage
Internet access (`android.permission.INTERNET`) is used only for:
1. Downloading speech recognition models from Hugging Face (`huggingface.co`).
2. Fetching the remote model catalog JSON from GitHub Pages (`unkeys-app.github.io/website/models.json`) and checking for or downloading app updates from GitHub Releases (`github.com`).
3. Sending anonymous usage statistics to PostHog Cloud (if enabled in Settings and configured at build time).

## Permissions
- `RECORD_AUDIO`: Local speech-to-text transcription.
- `INTERNET`: Model downloads, update checks, and optional anonymous analytics.
- `VIBRATE`: Optional haptic feedback.
- `MODIFY_AUDIO_SETTINGS`: Audio focus, microphone routing (headset/Bluetooth), and optional muting during dictation.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_DATA_SYNC` / `POST_NOTIFICATIONS`: Background progress notification while downloading speech models.
- `REQUEST_INSTALL_PACKAGES`: Installing a downloaded update APK when requested by the user.

## Contact
If you have privacy questions, please open an issue at https://github.com/unkeys-app/android/issues.
