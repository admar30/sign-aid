# Sign-to-text in Sign Aid 0.7

21 December 2026 · Private Android research build · [Previous models and licences](banz-evaluation.md) · [Phone checks](../review/README.md#live-workflow)

## Try the prototype

1. Open **Sign Aid → Sign-to-text**. For keyboard input, open Google Translate, choose English as source, tap its empty input field and select the Sign Aid keyboard. Tap **Sign-to-text** there.
2. Review the camera notice, confirm everyone in view agrees, tap **Next** and allow camera access. Centre your face, shoulders and hands. Signing starts automatically when hands come into frame.
3. Sign one short turn. A provisional match appears in green when a recogniser is confident enough. Move your hands out of view for half a second while keeping your face visible. The app rechecks the whole turn and appends accepted text in dark ink. Repeat to add another turn.
4. Tap **Minimize** for a smaller preview. Use **Re-sign** to remove the last turn, or choose an English suggestion when available. Tap **Sign-to-text** or **Keyboard** to switch to local typing. Use Left, Right and Delete for corrections. Typing two or more letters can offer completions from the sign vocabulary. Tap **Sign-to-text** to continue signing.
5. Tap **✓ Done** to finish the current turn and review the message. Tap the message to expand it and choose **Read aloud** if desired. This explicitly shares the displayed wording with the phone’s speech engine and requires an installed English voice marked for offline use.
6. For the keyboard, approve the message, verify the source field and tap **Insert into Google Translate**. From the standalone app use **Share English with Google Translate**. To keep it on screen, take neither action.

A missed turn pauses capture. Re-sign, type or explicitly skip it and review the earlier turns. Losing the foreground closes the session and discards unapproved text. A camera permission prompt is the exception. The keyboard session lasts three minutes and its approved text is available once for up to a minute. The draft limit is 200 characters.

## Reference workflow and differences

Google documents ASL sign-to-text in [Gboard](https://support.google.com/gboard/answer/17468449) and a face-to-face flow in [Live Transcribe](https://support.google.com/accessibility/android/answer/9158064). The prototype combines their controls. It is independent of Google.

| Interaction | Pilot behaviour |
| --- | --- |
| Keyboard entry, setup, front preview, landmarks | A Sign Aid keyboard button opens a private camera activity. Consent is requested each session. |
| Start signing, see text, hands out to finish | No record button or manual mode selection. A short turn can contain a single sign, one listed phrase or one listed spelling. |
| Edit, re-sign, use suggestions, minimize | Local typing, vocabulary completions, optional rule-based wording and punctuation. Minimize shrinks the camera. |
| Checkmark, expand, read aloud | A local message for face-to-face use. Read-aloud is opt-in. |
| Enter text in the destination | Only approved English goes to the empty Translate editor, with a separate insertion tap. The standalone app supports explicit sharing. |

The pilot cannot update Gboard or add an Auslan source to Google's app. Gboard supports other editors and direct composition. Sign Aid deliberately confines keyboard insertion to Google Translate and keeps provisional output private. It has no open-ended conversation model or automatic sentence segmentation. A hand exit separates turns. Continuous fingerspelling has 88 listed outputs, connected signing has 34 and isolated recognition has 3,215. See the [mode guide](connected-signing.md). No community approval or hardware validation has been completed.

## What changed in training

We fetched 320 additional [BANZ-FS](https://xins0909.github.io/BANZ-FS/docs/en/dataset-download) training clips by ZIP range, excluding earlier manifests, other languages and source dates already present in the older News archive. CRC and length checks run before use. The 240 additional multi-letter clips span 186 strings. They supply sequence labels without internal letter timings. Of 80 short connected clips, 78 yielded four or more usable frames. The other two were excluded. No raw recordings, signer tracks or local test fixtures are in the APK or repository.

The new model uses 48 timesteps with 106 hand, arm and face features and five temporal convolution layers. It selects a recognition path. It cannot generate text. The three classes use the following **63,017 training examples** after excluding held-out or conflicting feature duplicates.

| Route | Examples | Source |
| --- | ---: | --- |
| Connected | 19,114 | 11,194 Communication, 7,795 News and 125 direct BANZ-FS clips |
| Individual | 38,725 | 38,292 MM-WLAuslan non-letter signs and 433 sign-spotting segments |
| Spelling | 5,178 | 1,789 earlier spelling intervals, 288 isolated letters, 2,474 aligned sequences and 627 direct BANZ-FS clips |

The fit included all 318 new usable clips. Twenty training epochs used mirrored poses and time variation. We chose the checkpoint using class-balanced accuracy on 7,917 development examples. Scores below 0.60 cause a decline. The selected recogniser must still pass its existing threshold. The optional second check available in guided review cannot add text to a live draft.

We separately fitted replacement second-opinion networks with 22,628 phrase and 6,447 spelling training examples. On the same development set, including manual-review options, phrases tied at 18 correct with zero incorrect. Spelling fell from 18 correct to 17 with zero incorrect. We retained the 0.6 word and phrase weights. There is no demonstrated vocabulary or translation accuracy gain from these replacements.

## Archive replay

The test set includes 6,382 non-letter studio signs, 797 Communication turns, 734 News turns and 60 additional BANZ-FS turns. The last group was restricted to broadcast dates outside both direct training manifests. We excluded full utterances with known usable spelling intervals from the connected set. A spelling interval and an isolated sign use different annotation units. Clips are pre-segmented. Some earlier models and thresholds have been studied on related data. This is a regression test, with no claim of an independent live phone benchmark.

| True input | Tested | Correct route | Wrong route | No route |
| --- | ---: | ---: | ---: | ---: |
| Connected | 1,438 | 1,394 | 14 | 30 |
| Individual | 6,382 | 6,353 | 5 | 24 |
| Spelling | 153 | 148 | 2 | 3 |
| Total | 7,973 | 7,895 | 21 | 57 |

The 512-sample float32 CPU check agreed with Java on every route and cutoff decision. Maximum probability difference was below 0.000001. Recording conditions, clip duration and landmark extraction differ between sources. The classifier could be using those differences. In particular, strong studio performance may fail to transfer to the phone camera.

**Actual text from the combined models** is the more important measure. The Java replay used the packaged models, original individual-sign hand trajectories and resampled connected inputs. It restored the original hand points for Communication and News utterances including the four turns routed to isolated recognition. All 7,973 cases were scored. Isolated label comparison ignores letter case. Unlisted reference inputs cannot count as correct suggestions.

| Input | Listed / total | Correct text | Wrong text | Declined |
| --- | ---: | ---: | ---: | ---: |
| Individual | 6,382 / 6,382 | 4,571 | 54 | 1,757 |
| Connected | 59 / 1,438 | 11 | 1 | 1,426 |
| Spelling | 42 / 153 | 13 | 0 | 140 |

One connected turn was wrongly routed to the isolated model and produced an incorrect word. Only 11 of 59 listed phrases and 13 of 42 listed spellings were recovered. The confidence cutoffs stayed fixed for this replay. Retain the approval step and the separate guided review. Confirm camera tracking, preview latency, hand exits, display mirroring, speech and actual Translate delivery on hardware. Measure live results with consenting Auslan signers across recording conditions before any public release.

## Reproduce locally

Prepare the [0.6 inputs](banz-evaluation.md) and the [MM-WLAuslan archives](expanded-model.md) first. Use the MediaPipe environment for extraction and the PyTorch environment for training and comparison. Keep the trained model in the private cache until replay and digest checks pass.

```powershell
python tools/banz_clips.py --live
python tools/banz_vision.py --live
python tools/individual_turns.py
python tools/live_training.py
python tools/train_live.py
python tools/live_replay.py
python tools/train_turns.py phrases live-p --news --extra live --seed 927 --epochs 51 --aux 2 --recall --threads 2 --device cuda
python tools/train_turns.py lexicon live-l --news --extra live --seed 523 --epochs 75 --stress --threads 2 --device cuda
python tools/compare_live.py
python tools/replay_turns.py
$src="app/src/main/java/au/signaid/pilot"
javac -encoding UTF-8 -d .local/fit "$src/Connected.java" "$src/Engine.java" "$src/Catalogue.java" "$src/Pose.java" "$src/Segments.java" "$src/LiveReader.java" "$src/LiveTurns.java" tools/ReplayLive.java tools/CheckLive.java
java -cp .local/fit au.signaid.pilot.CheckLive .local/turns/live.bin .local/turns/live-parity.raw
java -cp .local/fit au.signaid.pilot.ReplayLive
```

CheckLive compares the fitted export against its CPU reference. ReplayLive uses the installed project assets. Training hardware may affect the resulting weights. The packaged routing model digest is pinned in [Gradle](../app/build.gradle). Raw poses, videos, reports with examples and both training environments stay under the ignored .local directory.

Adapted from [BANZ-FS](https://xins0909.github.io/BANZ-FS/docs/en/dataset-download) and [MM-WLAuslan](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/dataset-download) by Shen and colleagues under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/), and [Auslan-Daily](https://uq-cvlab.github.io/Auslan-Daily-Dataset/docs/en/dataset-download) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Changes include selection, landmark extraction, aggregation, resampling and training. Keep this build private pending [rights review](training-data.md#rights-and-practical-access) and signer evaluation.
