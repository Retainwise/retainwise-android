# Changelog

## 0.1.0 - 2026-12-22

First release, a beta, on JitPack.

- `Retainwise.configure`, `identify`, `track`, `screen`, `group`, `set`, `show`, `close`, `reset`, `addListener`.
- Calls made before `configure` are queued and replayed in order; all network calls run in one serial queue.
- Anonymous id (`a_` + 32 hex) and user id in SharedPreferences; `reset()` clears both.
- Every call sends `platform: "android"`, the current `screen`, `app_version`, `os_version` and `device`, and the
  header `X-Retainwise-Client: android/0.1.0`.
- Eligibility with `delay_ms` and `recheck_in` handled as the web widget does.
- Displays and answers (saved after each question with one client-made response id) are kept and retried with
  backoff when the network fails or the server has a 5xx; 4xx is never retried.
- Every question type, logic, personal text, the survey's look (colour, radius, light/dark/auto, font, logo),
  built-in strings in English, French, German and Spanish, thank-you and redirect endings.
- Bottom sheet or centred card (`position: modal`), TalkBack labels, font scaling, 48 dp targets.
- Voice notes with `MediaRecorder` when the app declares `RECORD_AUDIO`; audio never leaves the device.
- Optional `retainwise-compose` module with `RetainwiseScreen("Settings")`.
