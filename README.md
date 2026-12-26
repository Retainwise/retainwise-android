# retainwise for Android

In-app NPS and feedback surveys for Android apps (Android 7.0, API 24, and newer). Hear why customers stay or
leave, and act on it.

The SDK checks whether a survey is due for this person on this screen, shows it over your app as a bottom sheet
(or a centred card), and saves each answer as it is given. It behaves like the retainwise web widget: same
question types, logic, look, languages and privacy rules.

## Status

Version 0.2.0 is a beta. On every push, GitHub Actions runs the 81 unit tests, Android lint and the builds, then
starts the sample app on an Android 14 emulator. It is served by [JitPack](https://jitpack.io) from this
repository's tags. Maven Central (`com.retainwise:retainwise-android`) is planned.

## Install

Add JitPack to your repositories:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

Then the SDK:

```kotlin
// app/build.gradle.kts
dependencies {
    implementation("com.github.retainwise.retainwise-android:retainwise-android:0.2.0")
    // Optional, for Jetpack Compose apps:
    implementation("com.github.retainwise.retainwise-android:retainwise-compose:0.2.0")
}
```

No other dependencies: HTTP is `HttpURLConnection`, JSON is the platform's `org.json`, the UI is plain Android
Views. The only library it brings is the Kotlin standard library. It does not use coroutines; one background
thread (a single-thread executor) is the serial queue.

## Manifest

The SDK adds `INTERNET` and `ACCESS_NETWORK_STATE` itself. For voice notes, add the microphone permission to your
own manifest; without it the "Record a voice note" button is never shown:

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
```

### Voice notes

Open questions can offer "Record a voice note": you play it in retainwise and read it written out.

- **When it records.** The microphone is asked for only when someone taps the button, and released as soon as they stop
  (2 minutes at most). They can play the note, delete it or record it again. Nothing is sent until they press Next or
  Submit. If they delete it or close the survey first, the recording is deleted.
- **What is sent.** First the answer, as text: `Voice note (0:12)`, after anything typed. Then the recording (AAC in an
  .m4a file, about 0.25 MB a minute), to your data region over https. It is stored encrypted there, and its words are
  added to the answer.
- **On a bad network.** The recording goes up on a thread of its own, so the survey and the other answers never wait for
  it. If it fails it is tried again after 3, 15 and 60 seconds, then every 5 minutes, when the app is opened again and
  when the network returns, for an hour. Offline, it waits with its answer and goes when that is saved, also after a
  restart.
- **If it never gets through,** the recording is deleted from the phone and the answer stays as text: you see
  `Voice note (0:12)` with nothing to play. The server takes a recording for 2 hours after the survey's first saved
  answer, so a phone that is offline for longer loses it.
- **On the phone** it is a file in the app's cache, never in a backup. It is deleted once the server has it.
- If retainwise can't take recordings, the button goes away and people type.

Android shows its own words when it asks for the microphone; the line under the button says "Your voice note goes to
Tidewell with your answer and is written out as text", with your workspace's name. The recording is personal data: in
Google Play's Data safety form add **Voice or sound recordings** when you turn voice notes on, and make sure your privacy
notice covers it.

## Quick start

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Retainwise.configure(
            this,
            "pk_live_...",                       // your publishable key (Settings → Install code and API)
            "https://api.retainwise.io",        // your data region, from your install code
        )
    }
}
```

Data regions: US `https://api.retainwise.io` (default), EU `https://api.eu.retainwise.io`,
India `https://api.in.retainwise.io`. Use the one in your install code; requests never go to another region.

Call `configure` in `Application.onCreate` so the SDK sees your first Activity. Every other call is safe at any time
and from any thread; calls made before `configure` are queued and replayed in order.

```kotlin
// After log in. Traits target surveys and fill personal text like {{first_name | there}}.
Retainwise.identify("user_42", mapOf("name" to "Ada Lovelace", "email" to "ada@example.com", "plan" to "Scale"))

// The screen the person is on: matched by your surveys' "Which screens in your mobile app" rules.
Retainwise.screen("Settings")

// Something they did: surveys triggered by this event may show.
Retainwise.track("export_done", mapOf("format" to "csv"))

// The company they belong to.
Retainwise.group("acc_7", mapOf("name" to "Orbitly", "seats" to 12))

// Language and country, when your app knows better than the device. null leaves one as it is; "" clears it.
Retainwise.set(language = "de", country = "DE")

// Open a survey from code by its key. force = true skips every rule (test keys only).
Retainwise.show("nps")

Retainwise.close()   // close the survey on screen
Retainwise.reset()   // at log out: forgets the user, starts a new anonymous id
```

With Jetpack Compose (optional module):

```kotlin
@Composable
fun SettingsScreen() {
    RetainwiseScreen("Settings")
    // ...
}
```

Events, on the main thread:

```kotlin
Retainwise.addListener { event ->
    // event.type: SHOWN, ANSWERED, COMPLETED, THANKS, CLOSED; event.surveyId, event.responseId, event.completed
}
```

Options: `RetainwiseOptions(debug = true)` logs to Logcat (tag `retainwise`); `RetainwiseOptions(locale = "fr")`
fixes the language. From Java: `Retainwise.configure(context, "pk_live_...", "https://api.retainwise.io", new RetainwiseOptions(false, null));`.

## Identity verification

If identity verification is on for your workspace, pass `userHash`: the HMAC-SHA256 (hex) of the user id with
your identity secret. Make it **on your server** (the server SDKs have `identityHash(userId, secret)`) and send it
to the app with the logged-in user; never put the identity secret in the app.

```kotlin
Retainwise.identify(user.id, mapOf("email" to user.email), userHash = user.retainwiseHash)
```

## What it sends, and what it keeps

- Every request carries the publishable key (`X-Retainwise-Key`), `X-Retainwise-Client: android/0.2.0`, the
  anonymous id, your user id (after `identify`), and app facts: `platform: "android"`, the current `screen`,
  `app_version`, `os_version`, `device` (`phone` or `tablet`). No URL, no advertising id, no device id.
- Stored in the app's private SharedPreferences (`com.retainwise`): the anonymous id, the user id and hash, the
  language/country from `set`, visit clocks, and answers waiting to be sent.
- Answers (and the display they belong to) that fail because of the network or a server error are kept and retried
  with backoff, on the next launch and when the network returns. A 4xx is never retried. Kept answers are dropped
  after a week.
- A voice note's recording is sent after its answer, and kept in the app's cache only until then (see "Voice notes").

## Accessibility

TalkBack labels on every control, the screen reader moves to each new question, text follows the system font
size (the survey scrolls when it gets tall), every control is at least 48 dp, and NPS scales wrap to two rows on
narrow phones so each point stays a full-size target.

## Notes and limits (0.2.0)

- Bottom sheet for every web position (`bottom-right`, `bottom-left`, `slide`, `banner`); `modal` is a centred card
  with a dimmed background. The sheet leaves your app usable behind it, like the web widget.
- A survey's custom CSS is web-only. Fonts map to the system's sans, serif and monospace.
- Button and redirect steps open absolute `https://` links in the browser; a path like `/pricing` has no site in an
  app and is not opened (the click is still saved).
- After a rotation the survey comes back on the same step; text typed but not yet sent is lost.
- For a local server over plain http (e.g. `http://10.0.2.2:8080` from the emulator), your debug build needs
  cleartext traffic allowed; `sample/` shows how. Only http to local addresses is accepted.

## Project layout

- `retainwise/`: the SDK. `com.retainwise.core` is pure Kotlin (queue, ids, API client, eligibility, answers,
  offline retry, survey parsing, logic, personal text, strings) with JUnit tests in `src/test`;
  `com.retainwise.ui` draws the survey; `com.retainwise.internal` connects to Android.
- `retainwise-compose/`: the optional Compose helper.
- `sample/`: a small app with a button per call. Run it on an emulator against your local server:
  `./gradlew :sample:installDebug -PretainwiseKey=pk_test_... -PretainwiseHost=http://10.0.2.2:8080`.
