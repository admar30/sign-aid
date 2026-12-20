# Sign Aid

**Private research build 0.1.0-pilot · Android 9+ on ARM64 · Release on hold**

Sign Aid compares one isolated sign at a time with 20 Auslan labels. Review or correct the English, discard it, or add another sign. The app joins your selections in order. It cannot translate continuous signing or infer grammar. After review you can share English with the Google Translate Android app, or use the optional Sign Aid keyboard to insert it there. Google controls the receiving app, supported languages and subsequent translation.

**Evidence so far.** The recogniser suggested the right word on 14 of 40 supported development clips and declined 26. It guessed a word on 16 of 900 additional clips of unlisted signs. There has been no live phone validation or community approval. Treat the results as experimental, especially on unfamiliar signers. [Model, evidence and licence](dev-docs/pilot-results.md)

## Try the private build

1. Use the local [signed APK](dist/SignAid-pilot.apk) and [file digest](dist/SignAid-pilot.apk.sha256) on a supervised test phone. These build outputs are excluded from source control. Check the file and the organiser before installation.
2. Choose **Start a review**. After agreement and camera permission, frame one adult signer. Tap Start, wait two seconds, sign once and lower hands. The capture stops after four seconds or when you press Stop.
3. Record the first suggestion before correcting it. Try **Ten** or **Traffic lights**, then a sign outside the list. Sharing with Google and enabling the keyboard are optional. [Phone checklist](review/README.md#phone-check)
4. **My own signs** saves three motion examples per shortcut on this device with separate consent. Teach at least two distinct shortcuts. Use **Delete my shortcuts** to remove them. Keep personal attempts out of vocabulary testing.

## Build and check

On Windows use JDK 17, Android platform 35, Build Tools 35.0.0, PowerShell and Python 3.10+. Set JAVA_HOME and ANDROID_HOME for a fresh checkout. The script also recognises this workspace's private SDK and Gradle cache. First build needs access to Google's model storage and Gradle repositories.

```powershell
.\tools\build-pilot.ps1
python -m unittest discover -s review -v
python review/server.py serve
```

The build script generates a local pilot key on first use, tests, lints, signs and checks the package before copying it to dist. Protect both .local/pilot.p12 and .local/pilot.secret together. Losing the key prevents in-place updates. Keep production signing separate. The Gradle wrapper supports normal development with `./gradlew assembleDebug` independently of the pilot key.

Open [the local review portal](http://127.0.0.1:18765/) while the server runs. The [review guide](review/README.md) covers recruitment, invitations, withdrawal, reports and release checks. Nothing here sends invitations automatically or publishes an app.

## Research and requirements

1. [Feasibility and project costs](dev-docs/feasibility.md) explains what can be built and what would stop the project.
2. [Training data audit](dev-docs/training-data.md) records dataset access, licence questions and measurements from the published labels.
3. [System requirements](dev-docs/system-requirements.md) defines the Android workflow, tests and release criteria.
4. [Original market analysis](market-analysis.md) compares existing products.

Use `gwz status` at the workspace root. Keep participant records, recordings, source datasets, credentials and experimental checkpoints outside version control. The included motion asset is an adaptation under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Keep use noncommercial.
