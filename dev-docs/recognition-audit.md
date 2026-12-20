# Why 172 signs failed and what changed

Sign Aid 0.3.0-pilot · 21 December 2026 · Private noncommercial evaluation

[Explore individual labels](vocabulary.html) · [Previous model](expanded-model.md) · [Acceptance criteria](system-requirements.md)

## Decision

Use 0.3 for further supervised device checks. On the same 12,860 archived attempts, rejections fell from **31.6% to 29.2%**. Accuracy among displayed suggestions rose from **98.19% to 98.59%**. The app produced 341 more correct answers and 31 fewer wrong ones. It still declined 3,757 attempts. Correct output across all attempts was 69.8%, short of the project's 80% goal. No public release or recruitment has taken place.

## Diagnosis of the original 172 labels

These were the 172 of 3,215 labels for which 0.2 displayed zero correct suggestions in four clips each. Across their 688 clips, 650 were declined and 38 displayed a wrong suggestion. The following categories partition all 688 attempts.

| What happened in 0.2 | Clips |
| --- | ---: |
| Correct first choice, insufficient lead over the runner-up | 183 |
| Correct first choice, low absolute score alone | 34 |
| Correct first choice, both checks failed | 154 |
| Different first choice, withheld | 276 |
| Different first choice, shown | 38 |
| No usable motion sequence | 3 |

**Confidence checks were part of the problem.** The correct label came first on 371 clips. It was second on 150 and third on 70. Eighteen labels ranked first on all four attempts but were always withheld. Fourteen never came first. Simply reducing the required lead in the initial experiments also admitted extra wrong answers.

**Some movements were hard to distinguish.** The older model chose “tongue” first on three “taste” clips, “square” on three “rectangle” clips and “overarm (swimming)” on every “similarity” clip. These are model confusions. The data alone cannot establish whether regional variation, English glosses, mouth patterns, camera quality or annotation errors explain each pair. The model has wrist, finger, arm and nose landmarks but lacks mouth shape, detailed facial grammar and sentence context. Mirrored scoring also needs scrutiny for direction-sensitive signs such as “left side”.

**Missing training examples were not the dominant factor.** Of these 172 labels, 171 had 12 usable training examples and one had 11. Twelve examples still provide limited coverage of signer variation.

**Tracking failures had a specific cause.** All three unusable attempts in the group were “crutches”. The hands were tracked, but the wrists spent too much of each repeated movement below the active-height boundary. A fallback now checks for visible hands in at least 80% of the interval and displacement of at least 0.22 shoulder widths. It applies to previously rejected cycles with at least five raised frames. The new system displayed two correct suggestions and declined the other two.

## Changes to inference

1. Retain the original temporal encoder and add a second encoder trained on the same 38,541 usable training performances. It measures intermediate finger joint vectors, wrist separation and fingertip movement. Both consider the original and mirrored pose.
2. For each encoder, mix the learned class direction with its normalised mean training embedding at weights of 65% and 35%, then normalise again. Average the two models’ scores. The second encoder alone produced more wrong suggestions than 0.2 on validation.
3. Require a minimum averaged score of 0.58. The required lead starts at 0.103 and is adjusted by 0.14 times the difference between the label’s nearest training-centre similarity and 0.68. Similarity is averaged across the two encoders. Larger overlap requires a larger lead. Packaged leads range from 0.070 to 0.143. These are scores, not probabilities.

The networks and class centres use only training IDs. The choice of settings used the validation set, so the original combined comparison is descriptive. The studio set was previously used to identify failures. The separately acquired ITW split was kept out of fitting and setting selection. All three evaluation splits use disjoint clip IDs. Signer identity may overlap. The [MM-WLAuslan paper](https://papers.nips.cc/paper/2024/file/812c59ba55c03a68a10c25017bdb696e-Paper-Datasets_and_Benchmarks_Track.pdf) describes ITW as a test with varied backgrounds. These are archived poses, not live phone sessions.

## Paired results

Each pair lists **0.2 → 0.3**. Precision is the fraction of displayed answers that were correct. Declines count as missed answers when measuring overall usefulness.

| Set | Clips | Correct first choice | Correct shown | Wrong shown | Declined | Precision |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Validation | 6,430 | 5,569 → 5,676 | 4,154 → 4,358 | 88 → 74 | 2,188 → 1,998 | 97.93% → 98.33% |
| Studio | 6,430 | 5,739 → 5,845 | 4,480 → 4,617 | 71 → 54 | 1,879 → 1,759 | 98.44% → 98.84% |
| Original combined | 12,860 | 11,308 → 11,521 | 8,634 → 8,975 | 159 → 128 | 4,067 → 3,757 | 98.19% → 98.59% |
| Additional ITW | 6,430 | 5,548 → 5,672 | 4,007 → 4,242 | 83 → 69 | 2,340 → 2,119 | 97.97% → 98.40% |
| Studio, every third frame | 6,430 | 5,692 → 5,769 | 4,348 → 4,525 | 64 → 65 | 2,018 → 1,840 | 98.55% → 98.58% |

The last row reuses studio clips. It had one additional wrong suggestion while answering 178 more attempts. The ITW rejection rate fell from 36.4% to 33.0%. This check includes one four-frame clip counted as a decline.

To see how sensitive the ITW results were to the mix of signs, we drew 10,000 bootstrap samples of 3,215 labels with replacement, keeping both clips and both models together for each label. The middle 95% of samples showed a **2.57 to 4.31 percentage point drop in rejections** and a **0.07 to 0.81 point gain in precision**. Correct answers per attempt rose by 2.83 to 4.48 points. These intervals describe variation across labels in this archive. They do not capture uncertainty about new signers or devices.

Performance on absent signs, idle footage, live tracking, battery use and the Google Translate handoff still needs independent testing. The second encoder increases APK size and computation.

## Which labels improved?

On the original four clips per label, 642 labels produced more correct answers, 346 fewer and 2,227 the same number. Across the original 172, the app produced 74 correct answers, 23 wrong answers and 591 declines. **53 labels recovered at least one correct answer**, including “collect”, “trumpet” and “crutches”. Of these, 35 had one correct result, 15 had two and three had three. The other 119 remained unresolved. Another 49 labels lost their last correct suggestion, leaving 168 labels with no correct suggestion. Forty of these 49 had only one correct answer previously.

On the separate ITW examples for the same 172 labels, correct suggestions fell from 96 to 93, wrong suggestions from 12 to seven and declines rose from 236 to 244. The group remains difficult. The original four clips selected these labels for failure, so the apparent recovery on that sample cannot establish a general gain for those labels.

Use the **Original 172 misses**, **Original misses still unresolved** and **New misses** filters in the [scorecard](vocabulary.html). Prioritise recurrent confusions and directional contrasts for Deaf-led review. Check the English cue and regional variants before collecting more samples. Avoid merging distinct signs solely because the network confuses them.

## Reproduction

Start with the [0.2 feature extraction and model](expanded-model.md#reproduce-the-experiment). Keep the original model at .local/new/catalogue.san. Its SHA-256 starts with 45131925. These commands assume that the cache also contains the original validation and studio raw files, labels, all.features and original evaluation outputs. The original asset is available in local commit 58a8df1. For the extra check use the [ITW labels](https://drive.google.com/file/d/19znN6LB5CGSE3jOsTteF9CMvoeSy8OWu/view) as .local/new/itw.dat and [camera 3 ITW poses](https://drive.google.com/file/d/1JCcbqVOy1C08GLWLSLvvHKMnXCJjfKUL/view) as .local/itw. Use the same Python, NumPy, CPU PyTorch and JDK versions as for 0.2.

```powershell
python tools/validate.py --folder .local/new --itw --model .local/new/catalogue.san
python tools/train.py --folder .local/new --articulation --name joints --hidden 192 --batch 256 --threads 8 --epochs 48 --seed 197 --cutoff .60 --gap .10
python tools/refine.py --stream catalogue
python tools/refine.py --stream joints
python tools/pair.py
python tools/validate.py --folder .local/new --reuse --model .local/new/pair.san
python tools/validate.py --folder .local/new --reuse --model .local/new/pair.san --studio
python tools/validate.py --folder .local/new --reuse --model .local/new/pair.san --studio --stride 3
python tools/validate.py --folder .local/new --reuse --model .local/new/pair.san --itw
python tools/audit.py
python tools/results.py --model .local/new/pair.san
```

The Java and Python paths agreed on the top choice for all 6,419 validation clips with an original usable feature sequence. Maximum top-three score deviation was below 0.000001. Additional low-cycle recoveries were evaluated directly in Java. The shipped paired model has SHA-256 `6981e2cb460dc62fb1feb3bec500358aaf71179aa3781b8b4968d3713d3ebfc9`.

Data credit goes to [Xin Shen and colleagues, MM-WLAuslan](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/dataset-download). The derived classifiers and class references retain [CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/). Keep testing noncommercial. No recruitment or publication is authorised by a score.
