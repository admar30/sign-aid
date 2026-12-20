# Sign Aid system requirements

Version 0.7 | 21 December 2026 | Android research pilot

[Feasibility](feasibility.md) · [Training data](training-data.md) · [Acceptance tests](#acceptance-tests)

## Purpose and scope

**Implementation status** · [0.7](live-signing.md) adds live sign-to-text, automatic choice of recogniser, front camera landmarks, in-place draft corrections and optional read-aloud. [0.6](banz-evaluation.md) adds an optional second check to the [0.5 models](signer-audit.md). A possible match must remain hidden until requested and require explicit selection before normal review. Backing out leaves the existing draft unchanged. The [isolated model](recognition-audit.md), [paced signs and letters](connected-signing.md) and optional English wording remain available. Paced capture allows 20 seconds for ten separate signs. Connected phrase allows eight seconds and continuous fingerspelling allows six. Both use fixed lists and require review. The release tests, community-approved phrase meanings and native Google objective remain open.

An Auslan signer and a person who cannot sign should be able to exchange a short everyday request using a phone with Google Translate open. Either person can hold the phone. The signer must be able to review the English meaning before it leaves Sign Aid.

**What gets updated.** Sign Aid inserts confirmed English into the existing Google Translate source text field. The user chooses English as the source and sets the target language in Translate. Google controls its own output, history and network behaviour. This pilot makes no change to Google's software, model, camera mode or supported languages.

**Proposed pilot boundary.** Support one adult signer at a time, one short turn per capture and 20 agreed meanings from a low-risk setting such as a shop or visitor centre. An example is asking where to find an exit. The specific meanings and regional variants require approval by the Deaf Auslan lead. Show “Limited phrase recognition” during use. Do not offer unrestricted translation, group conversations, emergency use, legal or clinical interpretation, or replacement of a qualified interpreter.

### Native Google Translate objective

If Google enables direct integration, the desired outcome is an **Auslan** source option in the official app, camera input, an English draft the signer can check and the ability to translate the confirmed meaning into another supported language. Track this separately from the Android prototype.

| ID | Requirement for native delivery | Evidence needed |
| --- | --- | --- |
| G-01 | Obtain a supported integration interface or an agreement with the Google product team covering model ownership, deployment, consent, data rights and rollback. | Documented interface or agreement with a named owner. Currently unresolved. |
| G-02 | The official app shall offer Auslan directly without installing a separate keyboard. It shall let the signer correct or discard a draft before translation. | A Google-authorised build passing the camera, privacy and comprehension tests below, followed by verification in the released app. |
| G-03 | Shared evidence shall identify training sources, allowed uses, known weaknesses and results for unfamiliar signers. | A release review with Google and Deaf Auslan representatives. Exclude raw recordings unless separate permission covers that transfer. |

Passing the keyboard pilot cannot satisfy G-01 through G-03.

## User journey

1. Open Google Translate on Android. Select English as the source, choose the target language and tap the empty source field.
2. Select the Sign Aid keyboard. Read the scope and privacy notice. The signer agrees to participate before the camera is opened.
3. Select **Sign-to-text** and **Next**. Use the front camera, sign a short turn and move both hands out of view. Repeat for more turns. Tap **✓ Done** when ready. The guided camera still offers a rear camera, manual start and stop, and a choice of modes.
4. Review the English draft on the phone. When the other person holds it, turn the screen towards the signer. Either person can cancel. The signer can correct the text, retry or decline to share.
5. Return to Google Translate. Verify the source field and tap **Insert into Google Translate**. The keyboard inserts the approved English once. The user can change the target language in Translate or switch back to their usual keyboard.

If only English is wanted, stop at the review screen. Tap a completed live message to expand it. Read aloud is optional and passes the displayed English to an installed speech engine using an offline voice.

### Live acceptance checks

- L1. The front camera shall start only with consent and camera permission. It shall display the signer’s mirrored preview and landmarks, accept one or two visible hands, and require no capture timer or mode picker. Check on an Android phone in both left- and right-dominant signing.
- L2. Display provisional English locally. End once after at least 500 ms with hands out and the face in view, or on Done. Face loss, crowding and excessive duration require recovery. Rejected turns must offer correction, re-signing or explicit omission. Keep earlier turns intact.
- L3. Provide a compact preview, optional wording suggestions, local typing with word completion, re-signing, message expansion and explicit read-aloud. Keep the 200-character handoff bound. Stop the camera on interruption and never send partial results.
- L4. Apply T1 and T2 to both live and guided review. Compare accepted meanings, declines and incorrect suggestions separately by mode and signer. Keep live results out of isolated-sign scores. Routing accuracy alone cannot satisfy comprehension requirements.

## System boundary and interfaces

| Component | Inputs and outputs | Responsibility |
| --- | --- | --- |
| Android input method | Active editor metadata and explicit user actions. One approved English string to the editor. | Validate the destination, manage the session and expose the keyboard switcher. |
| Visible camera activity | Front or rear camera frames to a short in-memory sequence. | Permission, framing, capture controls, camera release and review. |
| On-device engine | Timestamped hand, face and body landmarks with tracking quality. | Return a supported meaning ID and score, or a rejection reason. Pin model, vocabulary, preprocessing and threshold versions together. |
| Review screen | Approved phrase mapping and optional manual edits. | Display a draft locally. The user alone authorises sharing. |
| Google Translate | Confirmed English text. | Own language selection and downstream translation. Sign Aid does not read the result or control the target language. |

Use Android's [input method service](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method), [EditorInfo](https://developer.android.com/reference/android/view/inputmethod/EditorInfo) and [InputConnection](https://developer.android.com/reference/android/view/inputmethod/InputConnection). Test opening a visible activity from the selected keyboard under [Android's activity launch rules](https://developer.android.com/guide/components/activities/secure-bal). Returning from a camera activity can recreate the editor. Always reacquire its connection.

## Functional requirements

| ID | The system shall | Test |
| --- | --- | --- |
| F-01 | Explain keyboard permissions, limited vocabulary, camera use and what Google receives. Provide a system keyboard switcher and an accessible way to exit, including outside Translate. | T1, T2 |
| F-02 | Allow capture only from the [Google Translate Android app](https://play.google.com/store/apps/details?ahl=en&id=com.google.android.apps.translate) package `com.google.android.apps.translate` and an eligible plain-text editor. Reject password, numeric, private and unknown contexts. Prompt the user to confirm English and the source field. | T1, T2 |
| F-03 | Require active agreement before preview, request camera permission only when needed, offer front and rear cameras, and show a visible camera indicator and stop control. Never request microphone access. | T2, T3 |
| F-04 | Guide the user to frame a single signer with face, upper torso and hands visible. Pause or reject if framing fails, a second signer enters, or tracking is lost. Do not choose a person automatically from a group. | T3, T5 |
| F-05 | Use explicit start and stop, with a proposed eight-second cap. Reject interrupted or truncated turns rather than presenting a partial request. Discard the previous turn on retry. | T3, T5 |
| F-06 | Process movement over time, preserve left/right orientation and use face and body information. Support either dominant hand. Show only approved English wording for a recognised meaning. | T4, T5 |
| F-07 | When evidence is weak, conflicting or outside the supported list, show “I couldn't read that. Try again or type.” Offer retry, cancel and manual entry. Leave the host field untouched. | T4, T5 |
| F-08 | Keep drafts inside Sign Aid. Provide review, correction, retry and cancellation. An edit invalidates earlier approval. A manual correction shall be counted separately from a correct model prediction. | T1, T2, T4 |
| F-09 | On return from the camera, validate the active package, editor eligibility, empty field and current session again. Require the user to check the destination visibly and press Insert. If the editor is ambiguous or has changed unexpectedly, discard the pending insertion. | T1, T2 |
| F-10 | Use a single `commitText(approvedEnglish, 1)` on the current input connection. Consume the approval once. On error, prompt the user to inspect the field. Never automatically retry, submit, simulate taps, overwrite existing text or copy to the clipboard. | T1, T2 |
| F-11 | If the user denies camera permission, switches apps unexpectedly, locks the phone or cancels, stop capture and clear temporary data. Time out a pending handoff after 60 seconds. An expected return from the camera may retain only the approved string and session information until insertion or expiry. | T2, T3 |

**Integration limitation.** Package and editor metadata alone may not distinguish Translate's language search field from its source field. The pilot must test this distinction and require visible destination confirmation. If the tested app version cannot support a safe handoff, disable insertion for that version and record the failed test. Displaying a draft alone does not count as successful integration.

## Data, privacy and quality requirements

| ID | Requirement | Test |
| --- | --- | --- |
| D-01 | Every training asset needs a source, version, permitted use, consent or applicable rights record, permitted recipients, retention policy and removal process. Track source membership through model releases. Quarantine unresolved assets. | T7 |
| D-02 | Use the [recording plan](training-data.md#data-to-collect-for-a-pilot). Separate signers, recording sessions and derivatives across splits. Record disallowed overlaps as failures. Reserve unfamiliar locations and phones for evaluation. | T4, T7 |
| D-03 | Two fluent reviewers shall check meaning independently. Resolve disagreements before scoring. Require review of regional variants, spatial references and contrasts such as a request versus its negation. Do not infer omitted names, times or quantities. | T4, T5 |
| D-04 | Select thresholds on development recordings only. Freeze the model, phrase list and threshold before testing. Report raw counts, uncertainty, per-meaning and per-signer results, camera, lighting and rejection rates. Record subgroup limits for small samples. | T4, T5 |
| P-01 | Run recognition offline. The pilot package shall have no internet permission. Keep frames and landmarks in volatile memory only. Exclude images, coordinates, editor contents and translations from logs, backups, crash reporting and analytics. | T3, T6 |
| P-02 | Do not use live sessions for training. Keep authorised study recordings in separate access-controlled storage under the study agreement. Inform participants in accessible English and Auslan of collection, deletion and withdrawal terms. | T7 |
| P-03 | Explain at confirmation that Google may process or store inserted English under its own settings. Send no tentative text, video or motion data to Translate. Inspect only the minimum metadata and empty-field state needed for insertion. | T1, T6 |
| Q-01 | Provide visual status, large controls, accessibility labels and readable prompts at 200% font scale. All tasks must work without sound. The signer can review the draft in either camera mode. | T3, T8 |
| Q-02 | Measure recognition from capture stop to a stable draft or rejection on device. Test battery, temperature and performance over repeated use. Keep the prior approved model available for rollback. Fail closed if bundled assets or versions disagree. | T6, T7 |

## Acceptance tests

The following are proposed pilot targets. None has been measured on a running Sign Aid build. Record phone model, OS, Translate version, model version and test conditions for every run. Use at least two physical Android phones from different vendors, including one mid-range device.

| Test | Procedure and pass condition |
| --- | --- |
| T1 · Translate handoff | On each phone run 20 fixed-text cycles including a camera round trip, then repeat with model drafts for both cameras. Zero host changes before confirmation. Each successful insertion places the exact approved English once in the empty source field. Require 20 of 20 fixed cycles and at least 19 of 20 model cycles per phone. Verify Translate can use the inserted text with two different target languages. |
| T2 · Wrong destination and cancellation | Try a different app, a password, Translate language search, an existing sentence, loss of focus, repeated Insert taps, cancellation, expired session and process death. Require zero unintended writes, duplicate insertions or overwritten text. Verify return to normal typing. |
| T3 · Camera and consent | Exercise both cameras, denied and revoked permissions, poor framing, a second signer, timeout, backgrounding and screen lock. Require no preview before agreement, no stale output and camera release within one second of stop, cancellation or loss of visibility. |
| T4 · Meaning | Use the 600 supported test turns from ten unseen signers. Score the first draft before edits against independently reviewed meanings. At least 80% of all supported turns must be correct, counting rejections as misses. At least 95% of displayed drafts on supported turns must be correct. At least 70% of each signer's 60 turns must be correct. Fail on any reversed negation. |
| T5 · Unsupported signing | On 100 unsupported signed turns and 100 non-signing or interrupted clips, accept at most two in total. Test similar meanings, numbers, pauses and bystanders. Also run ten idle minutes per phone. Require no draft from idle footage and no automatic insertion in any case. |
| T6 · Performance and privacy | In airplane mode run 100 turns per phone over at least 15 minutes. Require a 95th percentile delay of at most two seconds from stop to draft or rejection, with no crash or thermal shutdown. Check permissions, files, logs and traffic for prohibited retention or transmission. Downstream Google service latency is excluded. |
| T7 · Data and rollback | Reproduce split counts, verify rights and reviewer records, test removal of a study participant's assets and identify affected models. Simulate incompatible or missing model files. Require rejection of the bad package and successful restoration of the prior approved version where available. |
| T8 · Signer control and value | After freezing model results, have ten Deaf participants compare matched tasks using Sign Aid and typing in alternating order. Record correct completion, time, corrections and preference. Require at least eight to complete a task unaided, all to demonstrate cancellation, at least six to prefer Sign Aid for a repeat task and no lower observed completion rate than typing. These are pilot observations, not population estimates. |

## Release decision

Run T1 and T2 with fixed text before full data collection. A failure to protect the target field stops the integration work until corrected. Run T1–T8 before expanding beyond a supervised pilot. For each failure, record affected versions, corrective action and the required retest. A ten-signer test gives limited evidence about the range of Auslan users. Collect wider, independent evidence before any public release.

Evaluate open-ended translation separately with fluent Deaf assessors, unseen conversations and explicit counts of omitted, invented or reversed meanings. Include names, quantities, questions, negation and references across turns. Keep the native Google objective open until Google provides a supported path.
