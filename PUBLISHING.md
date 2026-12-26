# Releasing the Android SDK

## JitPack (now)

A release is a git tag. JitPack builds the tag with `jitpack.yml` the first time someone asks for it and serves
`com.github.retainwise.retainwise-android:retainwise-android:<tag>` and `...:retainwise-compose:<tag>`.

1. Set the version in `retainwise/build.gradle.kts`, `retainwise-compose/build.gradle.kts`,
   `com.retainwise.core.Config.VERSION` (it is also the `X-Retainwise-Client` header) and `CHANGELOG.md`.
2. Push to `main` and wait for CI to pass.
   Before 1.0, also check a voice note by hand on a real phone: record, play, delete, record again, send, then hear it and
   read it in retainwise. Send one in airplane mode too, then switch the network back on.
3. `git tag 0.2.0 && git push origin 0.2.0`, then open `https://jitpack.io/#retainwise/retainwise-android` and press
   "Get it" on the tag to build it. Check the build log lists both artifacts.

## Maven Central (planned)

Coordinates: `com.retainwise:retainwise-android` and `com.retainwise:retainwise-compose`.

### What is needed (once)

1. **A Sonatype Central Portal account** at <https://central.sonatype.com> (sign in, e.g. with GitHub).
2. **The `com.retainwise` namespace**, verified in the Portal (Namespaces → Add): it asks for a DNS TXT record on
   `retainwise.io` with a code it gives you. Add the record, then press Verify.
3. **A user token** (Portal → Account → Generate User Token): a username and password for uploads. Keep them in a
   password manager, never in the repository.
4. **A PGP signing key** (Maven Central rejects unsigned files):

   ```sh
   gpg --full-generate-key                      # RSA 4096, name "retainwise", email hello@retainwise.io
   gpg --list-secret-keys --keyid-format short  # note the key id
   gpg --keyserver keyserver.ubuntu.com --send-keys <KEYID>
   gpg --armor --export-secret-keys <KEYID> > private.asc   # for Gradle; never commit it (.gitignore has *.asc)
   ```

5. **A public source repository** for the POM (`scm` in `retainwise/build.gradle.kts` points at
   `github.com/retainwise/retainwise-android`; change it if the code lives elsewhere). Central requires a project
   URL, licence, developer and SCM; all are set in the POM.
6. A machine with JDK 17 and the Android SDK, with the tests green:
   `./gradlew :retainwise:test :retainwise:assembleRelease`.

### Each release

1. Set the version in `retainwise/build.gradle.kts`, `retainwise-compose/build.gradle.kts`,
   `com.retainwise.core.Config.VERSION` (it is also the `X-Retainwise-Client` header) and `CHANGELOG.md`.
2. Build, sign and stage into a local folder:

   ```sh
   export ORG_GRADLE_PROJECT_signingKey="$(cat private.asc)"
   export ORG_GRADLE_PROJECT_signingPassword='<key passphrase>'
   ./gradlew clean :retainwise:test :retainwise:publishReleasePublicationToStagingRepository :retainwise-compose:publishReleasePublicationToStagingRepository
   ```

   This writes `retainwise/build/staging-deploy/com/retainwise/retainwise-android/0.1.0/` with the `.aar`, `.pom`,
   `.module`, sources and javadoc jars, each with `.asc` signatures and checksums.

   The same command stages the optional `retainwise-compose` helper in
   `retainwise-compose/build/staging-deploy/com/retainwise/retainwise-compose/0.1.0/`. Zip and upload it the same way
   (step 3), after the core, since it depends on it.

3. Zip the staged folder from its root (the zip must start at `com/`):

   ```sh
   cd retainwise/build/staging-deploy && zip -r ../retainwise-android-0.1.0.zip com && cd -
   ```

4. Upload it: Portal → Publish → **Publish Component**, choose the zip, or with the API:

   ```sh
   curl --fail -u '<token username>:<token password>' \
     -F bundle=@retainwise/build/retainwise-android-0.1.0.zip \
     'https://central.sonatype.com/api/v1/publisher/upload?publishingType=USER_MANAGED'
   ```

5. In the Portal, wait for validation to pass, then press **Publish**. It shows on Maven Central within about
   30 minutes (search.maven.org can take longer).
6. Tag the release in git (`android-v0.1.0`).

If uploads become frequent, the `com.vanniktech.maven.publish` Gradle plugin automates steps 2 to 5 against the
Central Portal; it was left out to keep the build free of third-party plugins.
