# Sign Aid

**Private research build 0.7.0-pilot · Android 9+ on ARM64 · Release on hold**

**Sign-to-text** opens a front camera with live landmarks and a local English draft. Sign a short turn, move your hands out of view, and repeat. Tap **Sign-to-text** to type or **✓ Done** to check, expand or read the message aloud. The app chooses between individual signing, a listed phrase and a listed fingerspelling automatically. It uses the workflow documented for [Gboard](https://support.google.com/gboard/answer/17468449) and [Live Transcribe](https://support.google.com/accessibility/android/answer/9158064). The camera runs in Sign Aid. Only approved English can go to Google Translate. See [0.7 workflow, replay results and limits](dev-docs/live-signing.md).

Guided review still covers 3,215 individual Auslan labels. You can sign a paced sequence, correct each part, try optional English sentence suggestions and spell letter by letter. The two connected modes use a fixed list of 34 phrases and 88 spellings. After a decline, two models may agree on wording you can inspect with **Check a possible match**. That option produced 11 correct and two incorrect extra matches in archive testing. All three extra correct phrase matches were the same expression. These modes cannot reliably translate conversation or arbitrary names. Read the [0.6 evaluation](dev-docs/banz-evaluation.md) and [mode guide](dev-docs/connected-signing.md) before using them.

After review you can share English with the Google Translate Android app, or use the optional Sign Aid keyboard to insert it there. Google controls the receiving app, supported languages and subsequent translation.

The unchanged **One sign** model learned from 38,541 tracked performances. On 12,860 archived attempts it declined 29.2% and got 98.59% of the displayed labels right. These figures apply only to isolated signing. Check the [searchable vocabulary results](dev-docs/vocabulary.html) and [failure analysis, evaluation and licence](dev-docs/recognition-audit.md) before testing. There has been no live phone validation or community approval.

## Try the private build

1. Use the local [signed APK](dist/SignAid-pilot.apk) and [file digest](dist/SignAid-pilot.apk.sha256) on a supervised test phone. These build outputs are excluded from source control. Check the file and the organiser before installation.
2. Choose **Sign-to-text → Next** to try the live prototype. For the scored vocabulary study, choose **Start a review**. Keep **One sign** for the original study or change input on the consent screen. For **Paced sentence** and **Letter by letter**, lower both hands for about half a second between signs, then tap Stop. Correct gaps before approving. For **Connected phrase** and **Continuous fingerspelling**, see the lists first. Most attempts are declined. Search selections never supply the intended answer to the model.
3. Record the first suggestion before correcting it. Try **Orange juice** or **Sunrise**, then a sign outside the list. Sharing with Google and enabling the keyboard are optional. [Phone checklist](review/README.md#phone-check)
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

## Keep Google Translate working

Every feature must preserve both ways to send reviewed English. The pilot build runs [TranslateTest](app/src/test/java/au/signaid/pilot/TranslateTest.java) before copying the APK to dist. For a focused check run `./gradlew testPilotUnitTest --tests au.signaid.pilot.TranslateTest`. The first run downloads test dependencies and simulated Android 9 and 15 runtimes from Maven. Those dependencies stay out of the APK.

These checks exercise both review paths, including simulated live turns, exercise the keyboard against a simulated editor and inspect the outgoing Android share request. They cannot confirm what an installed version of Google Translate will accept. Follow the [compatibility checks](review/README.md#google-translate-compatibility) on real devices before treating a version as supported.

## Research and requirements

1. [Feasibility and project costs](dev-docs/feasibility.md) explains what can be built and what would stop the project.
2. [Training data audit](dev-docs/training-data.md) records dataset access, licence questions and measurements from the published labels.
3. [System requirements](dev-docs/system-requirements.md) defines the Android workflow, tests and release criteria.
4. [Original market analysis](market-analysis.md) compares existing products.

Use `gwz status` at the workspace root. Keep participant records, recordings, source datasets, credentials and experimental checkpoints outside version control. The included classifier and historical baseline are adaptations under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Keep use noncommercial.
