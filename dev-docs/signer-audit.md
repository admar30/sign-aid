# Connected Auslan recognition in Sign Aid 0.5

21 December 2026 · Private Android pilot · [Controls](connected-signing.md) · [Device checks](../review/README.md#google-translate-compatibility)

## What changed

The app recognises a single turn from a fixed list of 34 expressions or 88 fingerspelled words. It now offers more correct drafts on the same archived recordings. Recognition remains too narrow for general conversation or unknown names. Keep recruitment and publication on hold.

**The main data error was selecting the wrong person.** Version 0.4 used the first array of body and hand coordinates in a recording. In 12,392 of 13,981 matched Communication recordings (88.6%), the first track was different from the track marked `Signer`. This affected 1,262 of the 1,343 spelling annotations (94.0%). A supervised model could therefore be learning someone else's movement against the signer's words. The [reader](../tools/daily.py) now follows the named signer, including repeated field names stored as references. Missing signer data causes exclusion. The reader inspects literal tokens without executing archived objects.

As a cross-check, the share of Communication training intervals with median wrist separation below 0.8 shoulder widths rose from about 24% to 99%. This is a check on track selection only. It does not measure recognition. For News, the named signer was after the first track in 2,545 of 11,069 annotated recordings.

## Held-out results

We replayed the previous weights and the new weights against corrected signer tracks with the same reference lists. A listed attempt has a reference in the output vocabulary. A wrong draft includes any accepted answer for an unlisted reference. Declines include unsupported inputs. No manual selections, typing or personal shortcuts count.

| Set and input | Listed | Other | 0.4 correct / wrong | 0.5 correct / wrong | 0.5 declined |
| --- | ---: | ---: | ---: | ---: | ---: |
| Communication phrases | 58 | 739 | 1 / 0 | 11 / 0 | 786 |
| News phrases | 1 | 699 | 0 / 0 | 0 / 0 | 700 |
| Communication spellings | 16 | 98 | 0 / 0 | 9 / 0 | 105 |
| News spellings | 6 | 155 | 0 / 0 | 4 / 0 | 157 |

The [original 0.4 report](connected-signing.md#historical-04-results-on-the-incorrect-tracks) recorded one correct spelling using the old tracks. That result disappeared on the corrected tracks. The Communication test references are identical and in the same order for both input sets. The News comparison is new.

- **Phrases** yielded 11/59 correct listed attempts (18.6%). Nine were “well our time is up”. The other two were “thanks for watching” and “look”. A single listed News example gives almost no evidence about expression coverage there.
- **Fingerspelling** yielded 13/22 correct listed attempts (59.1%) across eight distinct words. All four News successes were “IF”. Among all 95 annotated spellings, including unlisted ones, the app got 13 correct. Another 180 unannotated clips tested rejection.
- **Acceptance matters.** Without the confidence checks, the new networks would have emitted 26 correct and 98 wrong nonblank phrase drafts, and 17 correct and eight wrong spelling drafts. Simply accepting more outputs would change the risk substantially.
- Zero observed wrong drafts among 24 accepted outputs is very limited evidence. Most recordings were outside the lists. The test includes familiar signers and programmes, repeated material, and preselected boundaries. The camera, live tracking, end detection, unscripted transitions, regional variation and real phone latency are unmeasured. Use fresh recordings from new signers for an independent estimate.

### Open fingerspelling experiment

The research-only A–Z network uses connectionist temporal classification (CTC) to handle unknown letter timing and doubled letters. The annotations specify word intervals. Communication has a median of about 6.3 source frames per letter. The previous decoder often emitted blanks. We cycled over every labelled example, reduced the weight of empty sequences, averaged adjacent training steps and used approximate timing hints early in training. The decoder still scores all 48 steps at inference.

| Raw decoding on annotated words | Whole words correct, 0.4 → 0.5 | Character edits, 0.4 → 0.5 | Reference characters |
| --- | ---: | ---: | ---: |
| Communication | 0 → 6 of 24 | 110 → 38 | 112 |
| News | 0 → 14 of 71 | 303 → 119 | 304 |

The raw character error rate fell from 99.3% to 37.7%, counting insertions, deletions and substitutions. Only 2/20 attempts at spellings absent from the combined training vocabulary were exactly right. The confidence rule selected on development declined all test inputs. **This decoder is excluded from the APK.** For other words use Letter by letter or type. A useful next dataset would include letter boundaries, repeated letters and unfamiliar names from multiple signers using phone cameras.

## Data and training

We used the published poses and workbooks for [Auslan-Daily by Shen et al.](https://uq-cvlab.github.io/Auslan-Daily-Dataset/docs/en/dataset-download) under the publisher's stated [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) terms. The modifications select tracks, normalise face, hand and upper-body positions, sample sequences and fit new weights. Keep the [existing third-party rights review and private-use constraints](training-data.md) in force. The [isolated sign model](recognition-audit.md) and its 38,541 training performances remain separate. Isolated signs have no connected sentence alignment. No participant recordings were collected.

| Stage | Communication | News |
| --- | ---: | ---: |
| Translation workbook rows | 14,041 | 11,069 |
| Usable whole clips before deduplication | 13,964 | 11,069 |
| Whole clips used in training | 12,305 | 9,669 |
| Training examples matching the phrase list | 1,896 | 14 |
| Labelled training spelling intervals | 1,274 | 515 |
| Additional comparison clips for spelling training | 699 | 700 |

Sixty Communication IDs had no matching signer coordinates. Another 17 clips and seven spelling intervals had fewer than four usable frames. One News spelling lacked an end time and was excluded. The reader found 21 additional News pose IDs with no translation row and did not use them. The translation workbook partition applies to all tasks, since the separate spelling split disagreed on 254 Communication and 200 News annotations. This differs from the official spelling benchmark.

We excluded 65 whole training clips and three spelling examples as exact duplicates, conflicts or matches to held-out sequences. One test recording of “look” had four identical training copies under different IDs. The test recording stayed in the test set. No clip ID or identical sampled sequence crosses partitions within either task. This cannot rule out similar footage. The two dominant Communication signers account for 12,953 of 14,041 workbook records.

The [training code](../tools/train_turns.py) uses 48 frames of 106 features, five temporal convolutions and a separate training-only objective to identify common words or letter pairs. This uses information from unlisted examples without turning their text into a new output option. The phrase fit revisits 350 difficult negatives per pass. The spelling fit uses all 1,789 usable unique training intervals spanning 679 spellings. The 840 examples in the 88-word vocabulary train the positive classes. Others help teach rejection. All 21,974 full training clips participate in the phrase fit.

### Selection and checks

Development sets selected models, thresholds and training schedules. We compared Communication-only fits, combined fits, changes to mirroring, additional negative examples, agreement between models and timing robustness. We favoured coverage of distinct output labels alongside correct counts and no wrong development drafts. The Communication-only phrase fit could accept 18 correct examples after calibration, but covered just two distinct expressions. The chosen combined fit covered four. The Communication-only spelling model made four false News suggestions at its initial threshold and kept only four correct drafts under the combined timing checks. The selected spelling fit kept 16.

We tested the nominal input, removing the first or last two resampled steps, and retaining every second step then interpolating. These variations inform selection. They are not independent tests. The cutoff sits 10% of the distance from the highest wrong development score to 1.0, rounded up to four decimal places with a floor of 0.85. For phrases with at least two qualifying unmodified development hits we also check a per-expression rule with a floor of 0.93. Calibration uses no test predictions.

| Export | Development listed hits | Wrong development drafts | Threshold |
| --- | ---: | ---: | --- |
| Phrases | 15/61 | 0 | 0.9947 by default, 0.93 for “well our time is up” and “thanks for watching” |
| Spellings | 16/29 | 0 | 0.9303 |

Model scores have no direct interpretation as probabilities. The Android reader checks the optional threshold table and still supports the previous format. [Java replay](../tools/ValidateConnected.java) agreed with Python on labels and acceptance across 4,120 model inputs including the unrestricted experiment. Maximum score difference was below 0.000002. Another 96 synthetic rows checked the feature mapping.

The pilot passed 55 Android unit tests, including 34 simulated Google Translate checks on Android 9 and 15, plus lint, signing and permission checks. Both routes require reviewed English. The keyboard needs a separate insertion tap. The app never installs Auslan inside Google Translate. A physical device running Translate has not been verified. Follow the [compatibility checklist](../review/README.md#google-translate-compatibility).

## Reproduce the experiments

Use Python 3.13, NumPy 2.3.1, PyTorch 2.9.1 and JDK 17. This run trained on an RTX 4060 Laptop GPU with the CUDA 12.8 PyTorch build. CPU runs can omit `--device cuda`. Hardware and training randomness can change weights. For exact pilot inference use the pinned [assets](../app/src/main/assets) and hashes in [Gradle](../app/build.gradle). Keep source archives and local outputs outside version control.

| Local input | Publisher file |
| --- | --- |
| `.local/daily.xlsx` | [Communication labels](https://docs.google.com/spreadsheets/d/1a9pWPdRNbOTdK905Ad66tOLlOVNpXhWu/edit) |
| `.local/communication.zip` | [Communication poses](https://drive.google.com/file/d/1K3SYjceVJga_3DETUrF-s3bBXz-J7KWq/view) |
| `.local/news.xlsx` | [News labels](https://docs.google.com/spreadsheets/d/1Ue_3LMYpucj8YY_Ce0z9mWiuC8RILtzS/edit) |
| `.local/news.zip` | [News poses](https://drive.google.com/file/d/19xBLUbE5GTx1v2BMsSDnBNpOx0r5o3o0/view) |
| `.local/spelling.xlsx` | [Spelling intervals](https://drive.google.com/file/d/17pxQVKvQqbChe4s05Ni74fzGsEMhCLmP/view) |

```powershell
python -m unittest discover -s tools -v
python tools/daily.py
python tools/daily.py --news
python tools/turns.py daily
python tools/turns.py news
python tools/train_turns.py phrases stable-p --news --seed 318 --epochs 48 --aux 4 --hard 350 --stress --threads 2 --device cuda
python tools/train_turns.py lexicon timed-l --news --seed 523 --epochs 75 --stress --threads 2 --device cuda
python tools/train_letters.py long-c --news --stride 2 --epochs 160 --seed 502 --threads 2 --device cuda
python tools/calibrate_turns.py phrases stable-p
python tools/calibrate_turns.py lexicon timed-l
python tools/audit_turns.py stable-p-safe timed-l-safe long-c
$src="app/src/main/java/au/signaid/pilot"
javac -encoding UTF-8 -d .local/fit "$src/Connected.java" tools/ValidateConnected.java
java -cp .local/fit au.signaid.pilot.ValidateConnected .local/turns/release daily-dev daily-test news-dev news-test
```

The audit writes a score summary and private Java inputs to `.local/turns/release`. Add `--baseline` to the audit command only when the original 0.4 exports `.local/phrases.bin`, `.local/lexicon.bin` and `.local/spell.bin` are available. For exact replay of the two packaged models after retraining, copy the APK source assets into `.local/turns` under distinct names and supply those stems as the first two audit arguments. Training scripts never replace the APK assets.
