# Additional Auslan data and testing in Sign Aid 0.6

21 December 2026 · Private Android pilot · [Previous benchmark](signer-audit.md) · [Phone checklist](../review/README.md#google-translate-compatibility)

## What the signer sees

The existing 34-phrase and 88-word models still control ordinary suggestions. After a decline, a second network can offer **Check a possible match**. Both networks must rank the same nonblank text first and meet a separate combined threshold. The possible match stays hidden until requested. A signer can back out or choose the text for normal review. Editing, approval and a separate share or keyboard insertion action remain available. The second network runs only on final turns where an extra match is possible. Preview frames use the first network alone.

The secondary models improved recovery, with errors. They made **11 useful and two incorrect optional suggestions** on the three test sources. The first models made one incorrect spelling suggestion on the new sample. Treat all output as experimental. No community testing or publication was initiated.

## What data was available

The [BANZ-FS release](https://xins0909.github.io/BANZ-FS/docs/en/dataset-download) by Shen and colleagues links [recognition](https://drive.google.com/drive/folders/1P0vyZLQTD5D6pBZoWptFGqK2haocSrXi), [detection](https://drive.google.com/drive/folders/1zxpqB8JpCvqot5og9Oq_IMOMyq39vLzy) and [translation](https://drive.google.com/drive/folders/1pclTlsZ6u1JhHWJPhcs8aEILD-JBZCOf) data. We inspected the actual files as well as the [format page](https://xins0909.github.io/BANZ-FS/docs/en/dataset-format) and [collection notes](https://xins0909.github.io/BANZ-FS/docs/en/dataset-source).

- The recognition training JSON has 26,271 records, including 25,521 marked Auslan. Each has one interval for a complete sequence. The detection JSON contains segment and relative times. **A single-letter sequence provides a timed letter. A multi-letter sequence supplies no internal letter boundaries.** We preserved repeated letters and excluded other languages, non-alphabetic strings and unrelated isolated glosses from that supervision.
- The translation training JSON contains 16,604 parallel captions. Just 47 exactly match the pilot list after normalisation. We retrieved all 47, across 31 broadcasts outside the existing News releases used in 0.5. The archive contains RGB video. We used the ZIP index and fetched only selected training entries by range. Filenames never become local paths. Extracted bytes must pass the index CRC and size checks.
- The [Auslan-Daily alignment table](https://drive.google.com/file/d/1VDigDURA7SEdbJyhnk9xyv6Vo5USGZ7c/view) links clip-relative poses to a broadcast clock. The [sign spotting table](https://drive.google.com/file/d/1DKjJOOhiIiySFRUx1C86wN5_kugkdefe/view) has 1,069 gloss intervals. Of these, 385 exactly repeat an existing spelling interval and label. We excluded overlaps with known spellings, and used 433 distinct training sign segments as examples outside the phrase list.
- [MM-WLAuslan](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/introduction) contributed previously unused supervision for the connected models from the local camera 3 training archive. There were 288 isolated letter examples across 24 letters plus 96 examples matching eight expressions. These are citation forms without within-word timing.
- The [Auslan Corpus annotation files](https://auslan.org.au/about/annotations/) require an arrangement with the researchers. [HealthHack's alphabet repository](https://github.com/HealthHackAu2018/auslan-alphabet-images) links source videos and provides annotations, with no bundled image set or confirmed training rights to those third-party videos. Neither source entered the fit.

### What went into the models

| Training input | Added examples | Use |
| --- | ---: | --- |
| BANZ-FS times matched to Auslan-Daily News | 2,474 | Spelling sequences including 339 timed single letters |
| Newly processed BANZ-FS spelling videos | 387 of 409 | Spelling sequences including 186 timed single letters |
| Newly processed News V2 turns | 47 of 47 | Listed phrases |
| Auslan-Daily sign spotting | 433 | Other signs to decline |
| MM-WLAuslan isolated recordings | 384 | 288 letters and 96 short expressions |

The 525 BANZ-FS single-letter intervals cover 25 letters. J came from isolated recordings. The BANZ-FS spelling examples span 1,178 distinct strings. Direct spelling downloads used training broadcasts outside the old News archive, up to 32 examples per listed word and ten per other letter. Recognition of names remains an open problem. The 22 unusable spelling clips had fewer than four valid frames. Extraction uses the pilot's Holistic landmark model and shared feature calculations on cropped video.

Thirty News broadcasts overlap the BANZ-FS training annotations. We found a drift in training data by comparing hand separation near multi-letter midpoints at different positions in the broadcast. At 30 frames/s the minimum median separation was about 55 frames early in the final 200-second bin. Using 30,000/1,001 frames/s placed it within six frames in each bin. This is an **estimated mapping** from BANZ seconds to the earlier pose timeline. The BANZ video frame rate is a separate quantity. Retain only intervals contained in one eligible training clip with matching caption and split, a matching pose duration within three frames, and no overlap with held-out clips plus a two-frame buffer. Four usable frames are required. Estimated segment alignment still has noise.

We removed 130 overlapping News clips previously used as spelling negatives from the new fit. Keep the old evaluation set fixed for comparison. This does leave possible annotation noise in the old negative pool. The second phrase network used 22,550 examples (2,053 listed). The second word model and open letter experiment used 6,207 examples (4,938 labelled sequences and 1,269 comparison clips). The word model treats 1,233 sequences as listed. The open experiment uses all sequence targets.

## Evaluation

Development clips informed checkpoint choice, agreement thresholds and simulated timing shifts. Replacing both existing models reduced phrase coverage. We instead retained the original weights and tested a supplementary decision based on the mean score of agreeing networks. The phrase training run favoured correct rankings across distinct labels. The word run favoured stability when resampling or trimming. The threshold is 0.8033 for spelling and 0.9968 for phrases, with 0.90 for one repeated expression supported in development. The first pass always wins if accepted. Development gained three correct phrase options and two correct word options. **Following a false positive in each mode during testing, the additional results were restricted to manual review.** Test performance therefore informed the interaction design. A new independent evaluation is needed.

| Test sample | Listed / total usable | Ordinary correct / wrong | Extra optional correct / wrong |
| --- | ---: | ---: | ---: |
| Communication phrases | 58 / 797 | 11 / 0 | 3 / 1 |
| News phrases | 1 / 700 | 0 / 0 | 0 / 0 |
| News V2 unrelated turns | 0 / 57 | 0 / 0 | 0 / 0 |
| Communication spellings | 16 / 114 | 9 / 0 | 1 / 0 |
| News spellings | 6 / 161 | 4 / 0 | 0 / 0 |
| New BANZ-FS spellings | 55 / 155 | 2 / 1 | 7 / 1 |

All four extra phrase options read “well our time is up”. There is no evidence of broader phrase coverage. In the fresh spelling sample, seven of nine total correct results were the letter S. Report these as recovery opportunities, never as confirmed translations. No user had to choose the suggestion in this offline evaluation.

The new spelling test sample includes all 55 listed alphabetic attempts available on distinct ABC test dates outside the spelling training sources, covering 15 labels, plus 100 seeded unlisted examples. The translation test file contained no listed captions. We sampled 60 unrelated turns with up to nine words and at most 5 MB per clip. Three failed tracking. Translation test programmes can also occur in translation training. Every selected test clip is distinct from the selected training clips. The samples are purposive and cannot estimate real-world rates.

### Unrestricted spelling stays experimental

| Ungated whole words | 0.5 | Retrained |
| --- | ---: | ---: |
| Earlier Communication and News | 20 / 95 | 19 / 95 |
| New BANZ-FS sample | 23 / 155 | 56 / 155 |

On the new sample the character edit count fell from 297 to 196 over 474 reference characters. On the old set it rose from 157 to 164 over 416. The new sample includes short spellings and isolated letters. The new decoder got only one of 44 attempts at spellings unseen in its training data exactly right. There is no general-purpose name recognition claim. This CTC experiment stays out of the APK.

### Compatibility

Python and Java matched on 4,487 comparisons and 96 generated coordinate probes. The signed APK passed lint, model integrity and permissions checks, 60 Android unit tests including 38 simulated Google Translate tests on Android 9 and 15, and the private portal download check. Testing covers the reviewed-English keyboard and Android share intent. Real phone behaviour and installed Google Translate versions still require [device testing](../review/README.md#google-translate-compatibility). This app does not add a language inside Google Translate.

## Reproduce the training and comparison

Use the [0.5 local inputs and environment](signer-audit.md#reproduce-the-experiments), the original 0.5 assets as `.local/turns/stable-p-safe.bin` (phrases) and `timed-l-safe.bin` (lexicon), and the 0.5 experimental `long-c.bin`. The two shipped files are available in local commit `6af84fd`. Supply the [MM-WLAuslan camera 3 archive and train and validation labels](expanded-model.md#reproduce-the-experiment) at `.local/front`, `.local/new/train.dat` and `.local/new/valid.dat`. The validation manifest identifies entries to skip. The APK build downloads the pinned Holistic task file.

| Extra file in `.local` | Source | First 16 SHA-256 characters |
| --- | --- | --- |
| b-rec6.json | [Recognition train](https://drive.google.com/file/d/1RsTPWd89_AggSB6hBdu86w1O8sGu8xps/view) | 50a99107e5d90be6 |
| b-trans6.json | [Translation train](https://drive.google.com/file/d/1W7FsRIf49MvEAOM_KEuD_4GkWkcXUseB/view) | 3ea628941527068a |
| b-recTest6.json | [Recognition test](https://drive.google.com/file/d/1JXkY67msh2z6X962SvyRRO3LCmAJk59J/view) | fde6f733be732972 |
| b-transTest6.json | [Translation test](https://drive.google.com/file/d/1yhqkymDSko1RWr6QQNT1r-nlx6MtmJcw/view) | acc213bdbe84f60a |
| an6.xlsx | [News alignment](https://drive.google.com/file/d/1VDigDURA7SEdbJyhnk9xyv6Vo5USGZ7c/view) | 4e64a809387be723 |
| spot6.xlsx | [Sign spotting](https://drive.google.com/file/d/1DKjJOOhiIiySFRUx1C86wN5_kugkdefe/view) | d38b297d86dc15f7 |

The downloader uses Windows curl and the publisher's indexed ZIP revision. Run video extraction with MediaPipe 1.5.0 and OpenCV 5.1.0.95 in a separate environment. Training used PyTorch 2.9.1 with CUDA 12.8. Retraining can vary across hardware. Keep all clips, caches, checkpoints and individual predictions in ignored private storage.

```powershell
python tools/isolated_transfer.py
python tools/banz_clips.py
python tools/banz_clips.py --test
python tools/banz_vision.py
python tools/banz_vision.py --test
python tools/banz_training.py --videos
python tools/train_turns.py phrases wider-p --news --extra extended --seed 927 --epochs 51 --aux 2 --recall --threads 2 --device cuda
python tools/train_turns.py lexicon added-l --news --extra extended --seed 523 --epochs 75 --stress --threads 2 --device cuda
python tools/train_letters.py added-c --news --extra extended --seed 502 --epochs 135 --threads 2 --device cuda
python tools/compare_banz.py
$src="app/src/main/java/au/signaid/pilot"
javac -encoding UTF-8 -d .local/fit "$src/Connected.java" tools/ValidateConnected.java
java -cp .local/fit au.signaid.pilot.ValidateConnected .local/turns/candidate daily-dev news-dev daily-test news-test external-test
python -m unittest discover -s tools -v
```

The comparison writes the model bundles, replay cases and `results.json` to `.local/turns/candidate`. The APK pins the two bundles by digest in [Gradle](../app/build.gradle). The archived data is excluded from the app.

## Attribution and release constraints

[BANZ-FS by Xin Shen, Yan Ke, Xinyu Wang and Xin Yu, ICLR 2026](https://proceedings.iclr.cc/paper_files/paper/2026/hash/3d4c0a618d0acd7921493e4f30395c22-Abstract-Conference.html) and [MM-WLAuslan](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/dataset-download) list [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). [Auslan-Daily by Shen et al.](https://uq-cvlab.github.io/Auslan-Daily-Dataset/docs/en/dataset-download) lists [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). This private research adaptation selected examples, extracted and normalised poses, matched training intervals, and trained new weights. The public download links used here did not present an agreement for signature. No agreement was signed and no outside party was contacted. Resolve the [outstanding rights questions](training-data.md#rights-and-practical-access), including any further provider terms and broadcast permissions, before wider distribution or commercial use.
