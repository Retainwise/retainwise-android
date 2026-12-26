# Changelog

## 0.2.0

- Voice notes reach you: the recording is sent after its answer is saved, stored encrypted in your data region and
  written out as text. Before this version only the text `Voice note (0:12)` was saved and the audio stayed on the phone.
- The recording has a thread of its own and is tried again for an hour, so it never holds up the survey or the other
  answers. It is deleted from the phone once it is sent, when it can't be, and when the person deletes it or closes the
  survey.
- The line under the button now says the note "is written out as text" (English, French, German, Spanish).
- "Powered by retainwise" shows our blue mark, as on websites, and a thank-you starts with a green tick. When the thank-you has no
  words of its own under it, a line says "Your feedback is on its way." (English, French, German, Spanish).
- If the server takes no recordings the button is not shown, and a placeholder that talks about voice is replaced.
- Before you update: change your Data safety answers in Google Play (Voice or sound recordings) and your privacy notice,
  since recordings now leave the phone. See "Voice notes" in the README.

## 0.1.1

- The company's privacy notice shows under the survey: its own line and a "Privacy notice" link, in the survey's
  language (English, French, German, Spanish), opened in the browser. On when it is on in Settings, Privacy.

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
- Voice notes with `MediaRecorder` when the app declares `RECORD_AUDIO`; audio never leaves the device (changed
  in 0.2.0).
- Optional `retainwise-compose` module with `RetainwiseScreen("Settings")`.
