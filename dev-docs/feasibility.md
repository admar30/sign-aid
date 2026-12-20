# Feasibility of Auslan input for Google Translate

20 December 2026 | [Training data audit](training-data.md) | [System requirements](system-requirements.md)

## Decision

**Proceed with an Android prototype that updates Google Translate's English input.** Begin with a fixed-text test on real phones. If that passes, test whether the camera can recognise 20 agreed everyday requests from unfamiliar signers. The evidence supports an experiment at this scale. It does not establish production accuracy, a business case or the feasibility of unrestricted conversation on a phone.

| Outcome | Assessment | What would change the decision |
| --- | --- | --- |
| Auslan appears in Google Translate's language selector and native camera mode | Blocked for an independent developer using documented, public interfaces | Google provides a supported integration route or undertakes the product change itself. |
| A user chooses a Sign Aid keyboard in Translate, signs and inserts reviewed English | Technically plausible with public Android APIs | Verify keyboard selection, camera access, focus recovery and insertion in the installed Translate app before training. |
| Recognition of 20 agreed requests with refusal on uncertain inputs | Feasible research pilot, conditional on consented data collection | Meet the [held-out tests](system-requirements.md#acceptance-tests) and show that signers prefer the interaction for a real task. |
| Open-ended Auslan conversation, including names, amounts, explanations and changes of mind | Insufficient evidence to commit to delivery | Obtain rights-cleared conversational footage and demonstrate meaning preservation with independent signers on target phones. |

### What actually changes in Google Translate

Google documents camera translation of [written text in images](https://support.google.com/translate/answer/6142483?co=GENIE.Platform%3DAndroid&hl=en). Its [SL2T sign language feature](https://deepmind.google/blog/putting-sign-language-ai-into-users-hands/) is provided through Gboard and Live Transcribe, initially for ASL to English. Google describes multilingual training, which does not establish availability for Auslan. The [Cloud Translation API](https://docs.cloud.google.com/translate/docs/api-overview) and [customisation tools](https://docs.cloud.google.com/translate/docs/advanced/custom-translations) handle text translation for developers. I found no documented way to install a video model into the consumer app or extend its language list. Google has also [retired the Contribute feature](https://support.google.com/translate/answer/14754103?hl=en).

Android lets a user choose a third-party [input method](https://developer.android.com/develop/ui/views/touch-and-input/creating-input-method) to enter text in a focused editor. The prototype would use that interface. For example, a visitor signs a request for directions. They see “Where is the exit?” on the phone. Once they approve it, tapping **Insert into Google Translate** puts the English sentence in the source field. If the reader wants Spanish, Google handles English to Spanish. If the reader wants English, the reviewed draft already solves the task. A second translation adds another opportunity for error.

For native support, the deliverable to discuss with Google would be a Deaf-led evaluation, a documented dataset with explicit sharing permissions and results across phones and signer groups. Seek agreement on the target product, model interface, technical owner and distribution rights before promising native delivery. No Google partnership or upload is assumed.

## What the training evidence supports

The [data audit](training-data.md) found accessible sentence pairs, isolated signs and pose data. The main constraint is the diversity of natural phone conversations with accurate English translations. All test signer IDs in both Auslan-Daily tables also occur in training. Its Communication subset is especially concentrated.

Two published results illustrate different risks.

- On MM-WLAuslan, the same single-camera RGB classifier, KVNet-V, scored 84.51% top-1 in the studio and 39.88% on the changed-background test. This is an isolated-word experiment under altered conditions. It cannot predict sentence accuracy on a phone. [Shen et al., Table 3](https://papers.nips.cc/paper/2024/file/812c59ba55c03a68a10c25017bdb696e-Paper-Datasets_and_Benchmarks_Track.pdf#page=7)
- On Auslan-Daily, a single-signer pose-based GASLT baseline achieved BLEU-4 of 9.95 on Communication and 2.72 on News. This measures overlap with reference wording. It does not measure the percentage of conversations understood. The authors also describe incomplete captions, names and missing context. [Shen et al., Table 3 and discussion](https://papers.nips.cc/paper/2023/file/feb34ce77fc8b94c85d12e608b23ce67-Paper-Datasets_and_Benchmarks.pdf#page=8)

**Engineering approach.** Use a foreground [CameraX](https://developer.android.com/media/camera/camerax/analyze) screen to capture both hands, face and torso. Track movement over time with [MediaPipe Holistic](https://developers.google.com/edge/mediapipe/solutions/vision/holistic_landmarker). The [published Auslan-Daily poses](https://uq-cvlab.github.io/Auslan-Daily-Dataset/docs/en/dataset-collection) use AlphaPose. Re-extract features from permitted video or validate a joint mapping, timing and handedness against both formats before mixing them.

Compare a small temporal classifier with a simple sequence-matching baseline. Map reliable predictions to English phrases approved by fluent Auslan reviewers. Return no prediction if signing falls outside the pilot. Benchmark a mobile export with [LiteRT](https://developers.google.com/edge/litert/models/measurement). Measure delay, memory use, heat and errors on real phones. Keep all pictures and motion data on the device during use.

**Beyond the pilot.** Train a separate sequence-to-text model using aligned natural conversations. Evaluate unfamiliar people, regional variations, facial grammar, fingerspelling, references to space, missing context and continuous turn boundaries. Compare with a simple phrase baseline on matched requests and compare open-ended translations with independent human references. The [structure of Auslan](https://www.deafaustralia.org.au/accessibility-inclusion-toolkit/auslan) makes concatenating dictionary words unreliable. Performance on 20 requests cannot qualify a model for this broader task.

## Indicative effort and cost

These are planning assumptions in Australian dollars, excluding GST, based on a paid pilot with 60 adult signers. They are not supplier quotes. Start with the Android test and stop if it fails.

| Work | Assumption | AUD |
| --- | --- | ---: |
| Translate integration test | 3–5 engineer days at $1,000 per day | $3,000–5,000 |
| Deaf-led design, recruitment and data governance | 10–15 days at $900 | $9,000–13,500 |
| Recording sessions | 60 people × 2 hours × $100 | $12,000 |
| Independent labelling | 4,800 clips × 2 reviews × 45–90 seconds at $100 per hour | $12,000–24,000 |
| Model, Android implementation and testing after integration | 35–60 engineer days at $1,000 | $35,000–60,000 |
| Devices, storage and compute | Provisional allowance | $2,000–5,000 |
| **Total** | **Before external licences and contingencies** | **$73,000–119,500** |

Allow roughly 10–16 calendar weeks with overlapping work by an Android engineer, a machine learning engineer and a Deaf Auslan lead, subject to recruitment. Travel, venue hire, additional interpretation, external rights clearance and retesting after a failed evaluation could add cost and time. A native Google launch and unrestricted translation are outside this estimate.

## Investment sequence

1. **Prove the host interaction.** Use a fixed phrase, then a live camera preview with no recording. Verify return to the correct field, one deliberate insertion, a safe cancel path and reliable switching back to the normal keyboard. No Android test environment was available in this workspace for this review.
2. **Prove usefulness.** With paid Deaf co-designers, compare the workflow with typing and showing the phone to the other person. Validate consent and how someone on the far side of the phone can review a draft. Confirm the 20 meanings before recording at scale.
3. **Prove generalisation.** Train on cleared data, set rejection thresholds on a separate development group and run the locked evaluation. Stop if results require scripts, familiar signers or constant manual correction.
4. **Decide whether to expand.** Compare confirmed task success and preference against typing. Address the most frequent errors first. Decide separately whether a Google partnership or broader conversational research is justified.

This review inspected public documentation, archive inventories and actual label tables. No model was trained, no Android build was deployed, and no external party was contacted.
