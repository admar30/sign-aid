# Expanded Auslan model

20 December 2026 · Sign Aid 0.2.0-pilot · Private, noncommercial research

This page records the 0.2 baseline. The [0.3 recognition audit](recognition-audit.md) compares both versions and explains how the decision rule changed.

**3,215 isolated sign labels.** The earlier 20-label limit came from a small sample selected to check camera capture and the English handoff. The new classifier learns from every label in the official training partition. A label is a gloss, a short written cue for a sign. It may have several possible meanings. The model does not interpret continuous Auslan, recover omitted context, translate facial grammar or decode a fingerspelled name.

[Search results by sign](vocabulary.html) · [Original baseline](pilot-results.md) · [Release requirements](system-requirements.md)

## Evidence

Results are from the phone's Java recogniser running on archived landmarks. The phone camera, tracker and Google Translate integration still need separate device checks. No live participant data was used.

**On the same 80 clips covering the original 20 labels, the number of correct suggestions went from 32 to 56.** The number of wrong suggestions stayed at two. Declines fell from 46 to 22. The old system ranked the correct sign first internally on 69 of 80 clips, compared with 71 of 80 for the new system. Most of the improvement on these signs came from accepting more correct results.

| Evaluation set | Clips | First rank right | Shown right | Shown wrong | Declined | Correct among shown |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Validation | 6,430 | 5,569 (86.6%) | 4,154 (64.6%) | 88 | 2,188 | 97.9% |
| Studio test | 6,430 | 5,739 (89.3%) | 4,480 (69.7%) | 71 | 1,879 | 98.4% |
| Combined | 12,860 | 11,308 (87.9%) | 8,634 (67.1%) | 159 | 4,067 | 98.2% |
| Studio test sampled every third frame | 6,430 | 5,692 (88.5%) | 4,348 (67.6%) | 64 | 2,018 | 98.5% |

The last row reuses studio clips and is excluded from the combined total. It simulates fewer frames without simulating a different camera or landmark estimator. The internal first choice can be suppressed by the confidence check. Tracking failures (11 validation and four studio) count as declines. On validation, Java and PyTorch agreed on every usable clip’s top label. The maximum absolute difference across the top three scores was below 0.000001.

**Release remains on hold.** Only 959 labels produced four correct suggestions out of four, and 172 produced no correct suggestions in four tries. Correct output on 67.1% of all attempts falls short of the project's 80% goal. The 98.2% figure applies only to suggestions the model displayed on in-vocabulary clips. It cannot predict performance on arbitrary signing. The original 14/40 development result used different clips, so it is excluded from the comparison.

The trained model SHA-256 is `451319254bc03dcea7c075ef8781babbca5635992415e3de2373e087c2e47d03`.

## What went into training

The [MM-WLAuslan paper](https://papers.nips.cc/paper/2024/file/812c59ba55c03a68a10c25017bdb696e-Paper-Datasets_and_Benchmarks_Track.pdf) describes simultaneous views of each signing performance. Camera 3 is the frontal view used here. The 38,580 unique training IDs each appear once. Other camera angles capture the same performances. They could support future robustness work but would not add new signer performances. Sentence-level Auslan-Daily footage needs different annotations and a translation model.

| Input | IDs | Role |
| --- | ---: | --- |
| [Train labels](https://drive.google.com/file/d/1b16U01MvX77V19RWiyzGzUgkRKYpGm3e/view) | 38,580 | 12 examples per label before tracking checks |
| [Validation labels](https://drive.google.com/file/d/1FRVWneh9wgU0FEz_v_GQynUrVbBIDN_6/view) | 6,430 | Two per label, kept out of fitting and threshold selection |
| [Studio test labels](https://drive.google.com/file/d/1yaAGxTmQYGJD31jH0zAIoPW5ugB3pyaO/view) | 6,430 | Two per label, separate test after model choices were fixed |

The three ID sets are disjoint. No usable validation feature tensor exactly matched a training tensor. Signer identity can overlap across partitions. Table 2 of the paper reports that 10 of the 12 studio test signers were absent from training and validation. This report scores the whole studio partition, without isolating those ten people.

The initial height rule rejected 89 training examples. An additional low-hand path with a movement check recovered 50, including examples of signs made near the legs. Of 38,580 clips, 38,541 qualified for fitting. There were 3,186 labels with all 12 examples, 23 with 11, four with ten, one with nine and one with seven. Tracking failures still count as misses during evaluation.

### Model and decision rule

The Android and archive paths share [Pose.java](../app/src/main/java/au/signaid/pilot/Pose.java). It uses the nose, shoulders, elbows, wrists and 21 landmarks on each hand. It normalises by shoulder and palm size, filters implausible coordinates, identifies the active interval and computes 16 time steps with 128 values each. These include finger distances and motion. Timing, scale, noise and mirror augmentation vary the input during training.

The classifier uses a per-frame projection, two temporal convolutions, average and maximum pooling with early and late summaries, and a 256-dimensional embedding. Each label has a learned direction. At inference the app averages the original and mirrored similarities. It shows a suggestion only if the highest cosine score reaches 0.60 and beats second place by at least 0.10. Neither number represents a probability. Search selections are never model inputs. A separate matcher preserves existing personal shortcuts.

The final rule was chosen on training-only development data. In the 1,800-label run, one of 12 clips per label was withheld as a known example. Another 200 complete labels were withheld as unknowns. The model ranked 1,565/1,800 known clips correctly, showed 1,177 correct and 22 wrong labels, and declined 601. On the 2,400 excluded clips it suggested a word 183 times (7.6%). These 200 labels were then included in the full fit. **This development test does not measure the final model’s unknown-sign rate.** An independent test of absent signs, idle footage and interruptions is still required.

## Reproduce the experiment

Use JDK 17, Python 3.13, NumPy 2.3.1 and PyTorch 2.9.1 CPU. The app has no Python or PyTorch dependency. The Windows pilot was trained for 48 epochs with seed 48, batch size 256 and eight CPU threads. Expect small floating-point differences across devices or library versions. Keep raw and derived records in ignored storage.

1. Create `.local/fit` and download the three linked label files as `.local/train.dat`, `.local/valid.dat` and `.local/stu.dat`.
2. Place the [camera 3 train/validation poses](https://drive.google.com/file/d/1D3xT1lnVr5aW7mEP15Cls1ZxgrvJgB7b/view) at `.local/front` and [camera 3 studio poses](https://drive.google.com/file/d/1ZZou1aFnrSAkQxORSJCj69WG-5FPSpHV/view) at `.local/studio`. Each path may be a complete gzip file or a folder containing contiguous numbered chunks starting at 0.part. The reader uses pickletools for literal data only. It never invokes a pickle deserialiser.
3. Run these commands from the repository root. With the current workstation’s existing feature cache, use `--folder .local/new` on all Python commands. The commands below assume a fresh checkout with the files at their default locations.

```powershell
New-Item -ItemType Directory -Force .local/fit | Out-Null
javac -encoding UTF-8 -d .local/fit app/src/main/java/au/signaid/pilot/Engine.java app/src/main/java/au/signaid/pilot/Pose.java tools/Encode.java
python tools/prepare.py
python tools/train.py --dev 2000 --hidden 192 --batch 256 --threads 8 --epochs 48 --seed 48 --cutoff .60 --gap .10 --name wider
python tools/train.py --hidden 192 --batch 256 --threads 8 --epochs 48 --seed 48 --cutoff .60 --gap .10
python tools/validate.py --model .local/catalogue.san
python tools/validate.py --studio --model .local/catalogue.san
python tools/validate.py --studio --reuse --stride 3 --model .local/catalogue.san
# To regenerate the historical scorecard, use tools/results.py from commit 58a8df1.
```

For the shipped run the encoder and download overlapped. Training started with `--stream` once all 38,580 training IDs were verified. The final evaluation waited for every validation ID. The non-streaming command uses the same split. The validator checks the Java prediction against the exported training software on the validation partition and compares the two model generations on identical raw poses. The scorecard contains only aggregate per-label counts. Each label has just four evaluation examples. Avoid ranking individual signs as reliable on that basis.

When adopting a new model, verify the evaluation first, then replace `app/src/main/assets/catalogue.san` and pin its SHA-256 in `app/build.gradle`. Run the [build and review checks](../README.md#build-and-check). Each invitation is tied to a specific APK digest. Keep earlier builds separate and revoke affected invitations if a data owner withdraws an example. Retrain from the updated input and re-run the tests before inviting anyone again.

## Attribution and limits

The classifier adapts [MM-WLAuslan by Xin Shen and colleagues, NeurIPS 2024](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/dataset-download), through landmark selection, temporal resampling, augmentation and neural classification. The adapted classifier and historical baseline are provided under [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Keep attribution and licence notices with the models. Obtain appropriate rights or retrain on separately authorised sources before any commercial use. The model authors and Google have not endorsed the app.

The bundled camera tracker uses MediaPipe. Its landmark estimates can differ from the archived points. The project still needs real device tests, unfamiliar signers, independent Deaf-led review of glosses and regional variants, and the full [acceptance tests](system-requirements.md#acceptance-tests). No recruitment or publication was performed.
