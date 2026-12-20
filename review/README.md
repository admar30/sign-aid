# Private review kit

**Keep the pilot private.** Review the [per-label results](../dev-docs/vocabulary.html) before choosing examples. The [0.3 recognition audit](../dev-docs/recognition-audit.md) covers known errors and signs that regressed. There has been no live phone validation. Do not recruit until the organiser and Deaf Auslan lead have reviewed the evidence and phone checks.

## Run locally

The initial local preview runs in the background at [127.0.0.1 on port 18765](http://127.0.0.1:18765/). To stop that background process from the project root, use `./review/stop-preview.ps1`. For a foreground server use Ctrl+C. Restart the server after rebuilding the APK so it serves the new bytes.

From the project root on Windows with Python 3.10+ and the [verified pilot build](../README.md#build-and-check), run these in a terminal. Leave that terminal open while testing.

```powershell
python review/server.py serve
```

Open [the recruitment page](http://127.0.0.1:18765/). In a second terminal run any of these commands as needed.

```powershell
python review/server.py signups
python review/server.py invite
python review/server.py report
python review/server.py report --details
```

- **signups** lists email addresses locally. Do not paste the output in shared channels. Email is stored separately from reviews. The server sends no mail.
- **invite** prints a private link. Use one per reviewer. It expires in 14 days and is pinned to the exact APK in dist. Keep the original link, since the page clears the address bar token on load. Reopen the original link to return later. People with the link can download, submit and withdraw. Revocation cannot recall a downloaded APK.
- **report** counts attempts, exact label matches, refusals, unsupported guesses, signer judgements and handoff outcomes for this build. One participant can submit many attempts. The reviewer count is the number of invitation IDs used. Reporters may disagree with a literal label match. Read each discrepancy in **--details** before drawing conclusions.
- **revoke --id 3** deletes invitation 3 and its feedback. **forget --id 3** separately deletes signup 3. Substitute the actual ID from your records. The two tables are independent. Reviewers can withdraw via the invitation page or the original signup receipt.
- **purge** clears expired records. The running service also purges hourly and at command startup. With the server off, schedule `python review/server.py purge` or run it before reopening. Signups expire after 30 days. Set appropriate access controls for the local SQLite file under private. Email addresses and notes are ordinary database fields. Avoid OS backups or synchronisation of participant data.

A loopback link works only on this computer. **Do not send localhost links to participants.** For a supervised Android phone connected over an authorised development USB session, run `adb reverse tcp:18765 tcp:18765` on the host. Open the individual invitation URL on that phone. Remove the mapping afterwards with `adb reverse --remove tcp:18765`. Skip USB debugging on participant devices. A facilitator can instead use a project-owned phone and have the participant enter feedback on the review computer.

## Live workflow

From the Sign Aid keyboard in an empty English source field, choose **Sign-to-text → Next**. With consent, allow camera access and sign a short turn. Check the mirrored overlay, move hands out of view, then sign another turn. Try Minimize, type a correction, re-sign and tap **✓ Done**. Tap the message to expand it. Read aloud is optional and uses the phone’s speech engine. Return to review before approval. Repeat from the Sign Aid app for the Share route.

Check that no text leaves for Translate until the signer approves. Try blocking the camera, showing a second person, declining permission, cancelling, switching apps and changing fields. Keep these observations separate from the One sign study. See the [live replay and phone checklist](../dev-docs/live-signing.md).

## Google Translate compatibility

The pilot hands approved English to the [Google Translate Android app](https://play.google.com/store/apps/details?id=com.google.android.apps.translate). The keyboard uses [Android text insertion](https://developer.android.com/reference/android/view/inputmethod/InputConnection#commitText(java.lang.CharSequence,int)). Sharing uses [Android plain text sharing](https://developer.android.com/training/sharing/send). A successful launch or keyboard callback cannot establish that Translate received and translated the correct phrase.

1. Run the [automated checks](../README.md#keep-google-translate-working) on every feature change. Keep recognition output local and editable until approval, even when adding continuous signing. The current review flow limits handoff to 200 characters. Check this limit when adding longer output.
2. Run the phone check below **early** on the current pilot. Repeat on each candidate for external testing and after changes to Android, Translate, the keyboard or the capture and review flow. Start with fixed wording so a recognition error cannot mask a handoff problem. Repeat with a camera suggestion and an edited draft. Exercise both routes separately.
3. Record results privately per device using the fields below. A route stays unverified until someone observes the correct English in the source field and successful translation. Mark a failed route and keep the affected version out of recruitment until corrected and retested. Apply [T1 and T2](../dev-docs/system-requirements.md#acceptance-tests) for formal acceptance. If another app, the language search field or an existing draft receives a write, stop immediately.

| Build and APK digest | Device and Android version | Translate version and UI language | Keyboard | Share | Cancellation and wrong field | Date and notes |
| --- | --- | --- | --- | --- | --- | --- |
| 0.7.0-pilot · [digest](../dist/SignAid-pilot.apk.sha256) | Awaiting device | Unknown | Untested | Untested | Untested on hardware | No live result yet |

In 0.6, repeat the checks for all inputs, including a corrected missing letter, repeated letters, a declined phrase, a manually selected expression and a sentence containing negation. Confirm that provisional words never appear in Translate before approval. Check that rejecting an optional match adds no text. Selecting one should lead to review and require separate approval. See [connected signing results](../dev-docs/banz-evaluation.md). The feedback form still scores only One sign. Keep the experimental inputs out of participant recruitment.

## Phone check

Before recruiting, use a project-owned ARM64 phone with Android 9 or newer and a current Google Translate installation. Check the SHA-256 against the independently supplied [digest](../dist/SignAid-pilot.apk.sha256). Decline installation if there is a mismatch. This build is for supervised sideloading only. Do not bypass security warnings.

1. **Plain text first.** Enable the optional Sign Aid keyboard in Android settings. Select English in Translate and open an empty source field. Switch to Sign Aid. Choose the camera action, then **Type instead**, enter “Ten” and approve. Check that the field is still empty. Press Insert once. Confirm the exact text appears only once and translates into each of two target languages.
2. **Try to cancel.** Cancel at consent, deny permission, switch apps mid-capture, change fields, wait over 60 seconds after approval, type into a nonempty field and try a search box. Expect no unintended writing or stale insertion. Switch back to the usual keyboard. Stop the pilot on unexpected insertion.
3. **Standalone review.** Open Sign Aid and choose **Start a review**. Test both cameras. Agree only when everyone in view consents. Keep face, shoulders and hands visible. Sign once during the four-second interval, then lower hands. The camera should close when paused or cancelled. Check that poor framing and a second face lead to refusal.
4. **Two transfer routes.** Review the first output, then try Share with the installed Translate app. Separately repeat the camera test from the keyboard. Check every word and the source field again. Some Translate versions may refuse shares or hide the editor information needed for insertion. Record failure without retrying automatically.
5. **Delete test data.** If using shortcuts, teach two with three examples each, try both and clear all. Disable Sign Aid in keyboard settings and uninstall after testing. Google’s own history is separate. Remove rehearsal invitations from the database before real review.

This short check is preliminary. Run the [formal phone tests](../dev-docs/system-requirements.md#acceptance-tests) and record phone model, Android version, Translate version, build digest, failures and fixes in restricted study records.

## Recruit privately

1. Have a Deaf Auslan lead review the invitation, task and vocabulary. Agree on accessible participation, time and compensation with the organiser. Prepare a fluent Auslan video and contact option. Ask community moderators before posting in their groups. No organisation has endorsed this pilot.
2. Use the [square invitation card](invitation.png), [editable source](invitation.html) and [message drafts](outreach.md) for recruitment only. Keep the APK and individual invitation links off public posts.
3. Start with supervised sessions. For remote signups, use a controlled host behind an HTTPS reverse proxy. Keep Python bound to loopback, preserve the public Host header, set request-size and rate limits, disable request and payload logs, and verify expiry and deletion. Review privacy, operations and participant support before accepting real data. The built-in local server is a pilot tool and requires hardening for internet deployment.
4. Start the server and issue links using the same HTTPS origin, for example `python review/server.py serve --origin https://pilot.example.org` and `python review/server.py invite --origin https://pilot.example.org`. Replace the example domain with the actual host. No domain, external server, public listing or outreach is configured.
5. In each session collect the first result on a listed sign and an unlisted sign separately. Record no-match cases too. Keep shortcuts off. Accept regional variation, ask what would be clearer and give people a way to answer in Auslan through the facilitator. Never ask for a personal recording through this form.

**Release stays on hold** until the team resolves false suggestions and coverage gaps, verifies phone behaviour, obtains independent Deaf Auslan review, confirms distribution rights and passes the acceptance tests. Capture the decision separately. No automated release step is connected to the report.
