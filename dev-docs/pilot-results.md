# Sign Aid 0.1 baseline and model notice

This page records the original experiment. The 20-label model is retained as `tools/baseline.said` for the direct comparison with the [expanded recogniser](expanded-model.md). It is no longer packaged in the APK.

20 December 2026 · 0.1.0-pilot · Internal noncommercial evaluation · **Hold public release**

The camera pipeline, offline recogniser, review controls and two Android handoff routes are implemented. The recogniser is often silent, and accepts some unrelated signs. A correct suggestion still needs a signer’s review. No Deaf Auslan reviewer has yet approved the vocabulary, wording or app. The earlier [system requirements](system-requirements.md) remain the release criteria.

## What was measured

The input comprised 1,800 complete camera 3 pose sequences from the **training** partition, covering 150 labels with 12 examples each. The first 900 contained the 20 selected signs and 55 other signs. The remaining 900 represented another 75 labels, with no label overlap between the two blocks. The 20 signs were chosen for a technical demonstration from an accessible subset. They do not represent a community-selected vocabulary for an everyday conversation.

For each selected label, the first ten examples went into the motion library. The remaining two were excluded from the library but used to develop the rejection rule. Order followed the source archive. Signers and sessions may overlap. The last 900 clips were checked after choosing the stricter rule. They test rejection only.

| Run | Correct suggestions / 40 | Incorrect / 40 | Declined / 40 | False suggestions on unlisted signs |
| --- | ---: | ---: | ---: | ---: |
| Initial development rule | 24 | 3 | 13 | 166 of 660 (25.2%) |
| Packaged rule, same development examples | 14 | 0 | 26 | 56 of 660 (8.5%) |
| Packaged rule, additional 75 unlisted labels | — | — | — | 16 of 900 (1.8%) |

Only 35% of supported development clips received the right suggestion. A small number of displayed suggestions, tuned on the same examples, cannot establish reliability. The two different false suggestion rates also show how much vocabulary selection matters. These results fail to demonstrate the 80% supported-turn goal and the 1% unsupported/idle goal. A full T4 or T5 test needs new signers, independent scoring and phone recordings.

| Correct out of two development examples | English labels |
| --- | --- |
| 2 | Binoculars, Dining room, Flour, Fountain, Ten, Traffic lights |
| 1 | Fingerspelling, Orange, Tap and pay |
| 0 | Auslan, Beautiful, Doorbell, Forget, Interpretation, Orange juice, Railway station, Repair, Teaching, Turn on, Whale |

“Fingerspelling” is the label for one sign. The engine cannot decode a fingerspelled name. English words here are fixed gloss approximations. They may omit meanings or regional distinctions.

## How the recogniser works

The app uses CameraX and MediaPipe Holistic Landmarker with a separate face detector. It checks for a single visible face and uses the nose, shoulders, elbows, wrists and nine points on each hand. A missed face, covered hands or bystander can defeat these checks. Capture is timed. A user may stop earlier. The engine scales positions by shoulder width, derives hand offsets, trims idle frames, smooths and resamples to 12 steps of 42 values. Banded dynamic time warping compares each reference under both hand orientations. The two nearest exemplars per label have weights 0.65 and 0.35. Accept only when the best distance is below 0.26 and the relative gap to the runner-up is at least 0.36. These values are distances and margins, never probabilities.

The reference data uses a different landmark estimator from the phone. Matching coordinates by anatomy cannot fully remove that difference. The phone also sees different lighting, framing, speed and pauses. The recogniser lacks linguistic analysis of facial expression, signing space, negation, word boundaries and syntax. The optional personal library is a separate local shortcut matcher with three examples per label. It has no independent performance evidence.

## Data, rights and reproduction

**Model credit** · Xin Shen, Heming Du, Hongwei Sheng, Shuyun Wang, Hui Chen, Huiqiang Chen and co-authors, [MM-WLAuslan, NeurIPS 2024](https://papers.nips.cc/paper/2024/file/812c59ba55c03a68a10c25017bdb696e-Paper-Datasets_and_Benchmarks_Track.pdf). See the [project and dataset terms](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/dataset-download) and [official archive](https://drive.google.com/drive/folders/1EQ1Nh3lidEcu1QLFw0IjRN7YqEq1N48q?usp=sharing). Asset `app/src/main/assets/auslan.said` adapts 200 pose samples by selecting landmarks, normalising, smoothing, resampling, quantising and mapping labels to English. The adapted motion library is distributed under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Retain attribution and licence with the asset. Obtain appropriate additional rights or replace the library before commercial use. No endorsement is implied.

MediaPipe and AndroidX are separate third-party components. Gradle pins the [Holistic](https://storage.googleapis.com/mediapipe-models/holistic_landmarker/holistic_landmarker/float16/1/holistic_landmarker.task) and [face detection](https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite) assets by digest. Review third-party notices and distribution terms before broader distribution.

Use the archive’s [Train.json](https://drive.google.com/file/d/1b16U01MvX77V19RWiyzGzUgkRKYpGm3e/view) and [camera 3 training poses](https://drive.google.com/file/d/1D3xT1lnVr5aW7mEP15Cls1ZxgrvJgB7b/view) in ignored storage. The pose input may be the complete gzip archive or contiguous numbered byte ranges starting at 0.part. The extractor reads only literal clip identifiers and pose arrays with pickletools. It never executes a pickle. With JDK 17, Python and NumPy available, run from the root.

```powershell
New-Item -ItemType Directory -Force .local/fit | Out-Null
python tools/poses.py .local/front .local/train.dat .local/training.bin --count 1800
javac -encoding UTF-8 -d .local/fit app/src/main/java/au/signaid/pilot/Engine.java tools/Fit.java
java -cp .local/fit au.signaid.pilot.Fit .local/training.bin .local/rebuilt.said
Get-FileHash .local/rebuilt.said
```

| File | SHA-256 |
| --- | --- |
| Original Train.json | `19b26cafa8e8f282efdb270e8cdb040e78e8c6c5ea22f9083282742084e7a029` |
| 1,800 extracted sequences | `eb5d8d4c9bba2a4a57704803fbb1394b3655d6349c8673b1c1990b27dfd1870b` |
| Packaged motion library | `17df7ec94722c2a1b1da53864adfd764ce6d0e331e7f25a1cc98dde8bb758b29` |

Source clip membership is determined by the first ten occurrences of each LABELS entry in tools/Fit.java. A request to remove a source sample requires quarantining affected builds, revoking invitations, rebuilding without that sample, updating the pinned digest and rerunning all checks. Keep raw archive ranges and derived working files private. Delete temporary research inputs once reproduction and the review of source rights are complete.

## What is still open

- Check both Google Translate routes on physical phones. Android [input methods](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method) work through an editor connection. The [share intent](https://developer.android.com/training/sharing/send) relies on the installed app accepting text. Some versions or fields may reject either path. The keyboard checks the host package and editor properties but cannot prove which source language or screen is selected. The reviewer must check both.
- The standalone review route and expressly opted-in local teaching extend the original keyboard-only plan. The app keeps camera frames in memory. Teaching intentionally saves only reduced motion examples and labels in no-backup storage until cleared or uninstalled. Review does not train the model. Verify deletion and backup behaviour on hardware.
- The English-only review materials need an accessible Auslan explanation prepared and checked by fluent Deaf reviewers before wider recruitment. Collect any independent evaluation recordings under a separate agreement. The portal does not collect video or establish signer-level identity or consent for training.
- Repeat the [acceptance tests](system-requirements.md#acceptance-tests), including timing, heat, idle footage, changed destinations, accessibility and unfamiliar signers. Community feedback informs redesign. A positive portal response cannot authorise publication.
