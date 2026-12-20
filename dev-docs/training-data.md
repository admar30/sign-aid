# Auslan training data audit

20 December 2026 | [Feasibility decision](feasibility.md) | [System requirements](system-requirements.md)

**The public data supports starting research. A release needs fresh phone recordings.** The best directly accessible sentence resource I found has 25,110 annotation rows. In its everyday-language subset, two signer IDs account for 12,953 of 14,041 clips. Standard test scores cannot tell us how reliably a new customer will be understood.

The [0.6 data audit](banz-evaluation.md) covers new BANZ-FS recognition and News V2 examples, timing alignment and fresh test results. The [0.5 training audit](signer-audit.md) describes how the pilot used both Auslan-Daily pose archives, how the signer reader changed and what was withheld.

## What was checked

After the [initial experiment](pilot-results.md), the [expanded model](expanded-model.md) used the full MM-WLAuslan camera 3 training partition. The annotation audit below records the earlier feasibility stage.

I followed the research teams' links to the [Auslan-Daily archive](https://drive.google.com/drive/folders/17E5wgq1ig7-WynNskG-8tTMoOnGlVh4V?usp=sharing) and [MM-WLAuslan archive](https://drive.google.com/drive/folders/1EQ1Nh3lidEcu1QLFw0IjRN7YqEq1N48q?usp=sharing). I read the [translation task instructions](https://drive.google.com/file/d/1rEDLVpQP1AWuabs0q7glBD6jbRmKkFsV/view?usp=drivesdk) and analysed the full tabular extract of both Auslan-Daily translation workbooks. The archive listings showed downloadable files for pose, video and labels. No videos were downloaded or decoded. The figures below measure annotation coverage. They do not establish that every clip is present, correctly aligned or correctly translated.

### Results from the released tables

| Measurement | [Communication](https://docs.google.com/spreadsheets/d/1a9pWPdRNbOTdK905Ad66tOLlOVNpXhWu/edit?usp=drivesdk&rtpof=true) | [News](https://docs.google.com/spreadsheets/d/1Ue_3LMYpucj8YY_Ce0z9mWiuC8RILtzS/edit?usp=drivesdk&rtpof=true) |
| --- | ---: | ---: |
| Rows with a clip name and English subtitle | 14,041 | 11,069 |
| Train / development / test rows | 12,441 / 800 / 800 | 9,669 / 700 / 700 |
| Unique clip names | 14,041 | 11,069 |
| Distinct subtitle strings | 10,623 | 10,865 |
| Distinct signer IDs after trimming whitespace | 49 | 22 |
| Clips from the two most frequent signer IDs | 12,953 (92.3%) | 2,833 (25.6%) |
| Test signer IDs also seen in training | 9 of 9 | 21 of 21 |
| Test rows from source videos seen in training | 800 of 800 | 700 of 700 |
| Test rows whose exact subtitle appeared in training | 230 (28.8%) | 38 (5.4%) |
| Training subtitles with at least 10 clips across at least 5 signers | 7 | 2 |

**Implications for a phone app**

- The same English sentence can legitimately occur several times. No clip name repeats within either workbook. Repeated labels and shared people and programmes still make it easier to exploit familiar content. Evaluate on people and sessions kept entirely outside development.
- In Communication, 37 of 49 signer IDs have fewer than ten clips. The two leading IDs contribute 7,519 and 5,434. Removing both would leave 1,088 rows. Only seven exact subtitle strings meet the illustrative 10-clip, 5-signer screen. Different wording can express the same idea, so a Deaf Auslan reviewer should group meanings before estimating coverage of any phrase list.
- News can teach useful movements and timing, but a presenter interpreting a news broadcast differs from a customer signing spontaneously at arm's length. The authors describe omissions and paraphrases in broadcast captions. [Shen et al., sections 3 and 6](https://papers.nips.cc/paper/2023/file/feb34ce77fc8b94c85d12e608b23ce67-Paper-Datasets_and_Benchmarks.pdf#page=9)

### How to reproduce the count

Use the two linked files separately. Read one row per clip. Ignore spreadsheet index columns. Require nonblank `Video_Name`, `Video_Clip_Name`, `Subtitle`, `Split` and `Signer_ID`. No rows failed those checks. Trim surrounding whitespace from signer IDs, which affects 105 News rows. Keep distinct IDs scoped to each file. Preserve subtitle case, spaces and punctuation for exact matches.

Group by `Split`, then count rows and unique values. For each test row check membership in the training sets of signer IDs, source names and subtitle strings separately. For the last row group training rows by exact subtitle, count rows and distinct trimmed signer IDs per group, and apply both limits. Count each passing string once. The 10 and 5 cutoffs are diagnostic choices.

**Version discrepancy.** The [2023 paper, Table 2](https://papers.nips.cc/paper/2023/file/feb34ce77fc8b94c85d12e608b23ce67-Paper-Datasets_and_Benchmarks.pdf#page=5) reports 25,106 segments in total, including 11,065 News segments and 18 News signers. The News file inspected here was modified on 5 May 2025 and has four more training rows and 22 trimmed IDs. An ID is not proof of a unique individual. Reconcile the version with the provider and freeze a manifest before comparing results. Do not silently drop rows to match the paper.

## Which sources are useful?

| Source | Evidence and likely use | Access and reuse decision |
| --- | --- | --- |
| [Auslan-Daily](https://proceedings.neurips.cc/paper_files/paper/2023/hash/feb34ce77fc8b94c85d12e608b23ce67-Abstract.html) | More than 45 hours of source material. Includes aligned sentences, pose tracks, some fingerspelling and isolated labels. Strongest candidate for a sentence translation baseline. | [Publisher lists CC BY 4.0](https://uq-cvlab.github.io/Auslan-Daily-Dataset/docs/en/dataset-download). Confirm scope separately for television footage, subtitles, poses and model use. |
| [MM-WLAuslan](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/introduction) | Over 282,000 video views of 3,215 individual signs by 73 signers. Synchronous camera views capture the same performance. Useful for learning visual features and testing isolated signs. No sentence supervision. | [CC BY-NC-SA 4.0](https://uq-cvlab.github.io/MM-WLAuslan-Dataset/docs/en/dataset-download). Separate noncommercial experiments from any commercial model lineage unless additional rights are obtained. |
| [Expanded Auslan Corpus](https://auslan.org.au/about/corpus/) | The original archive covers 300 hours and 100 signers. Signbank reports annotation files for 357 clips at varying depths. Valuable for natural discourse. The 300 hours cannot be counted as paired text. | Monash offers [Full](https://shop.monash.edu/expanded-auslan-corpus-full.html) to eligible tertiary researchers and [Lite](https://shop.monash.edu/expanded-auslan-corpus-lite.html) more broadly under licence. Obtain terms and an inventory of translated clips before budgeting on access. |
| [BANZ-FS and News V2](https://openreview.net/pdf?id=GMR9BUsPbq#page=20) | More than 35,000 fingerspelling instances across related sign languages. News V2 extends the first News set. Table 6 lists 16,604 / 1,000 / 1,000 V2 rows. The printed 29,669 total spans both versions. Do not add it to V1. | The paper describes noncommercial terms and an end-user agreement for BANZ-FS. Check the V2 release and applicable terms separately. Neither is included in the audited row counts. |
| [Auslan Signbank](https://auslan.org.au/) | Dictionary and vocabulary reference. A citation form of a sign cannot teach sentence grammar or all regional variants. | The site lists [CC BY-NC-ND 4.0](https://creativecommons.org/licenses/by-nc-nd/4.0/). Exclude from training unless specifically cleared. |
| [UCI original](https://www.archive.ics.uci.edu/dataset/114/australian%2Bsign%2Blanguage%2Bsigns) and [high-quality series](https://archive.ics.uci.edu/dataset/115/australian%2Bsign%2Blanguage%2Bsigns%2Bhigh%2Bquality) | 95 individual signs recorded with instrumented equipment. Useful for historical algorithm comparisons. | Exclude from the phone video baseline. These time series do not supply visual face and hand sequences paired with English sentences. |

### Rights and practical access

The [CC BY deed](https://creativecommons.org/licenses/by/4.0/) permits commercial reuse of covered material with attribution and other conditions. It also cautions that other rights may apply. Auslan-Daily includes material from *Sally & Possum* and ABC broadcasts. [ABC's own online terms, section 4](https://help.abc.net.au/hc/en-us/articles/360001548096-ABC-Terms-of-Use) limit reuse from its services. These terms do not establish what permissions the research team secured. Ask the team what was licensed and seek clarification from rights holders where needed. Do not assume the dataset label clears every third-party asset.

For each source, record what can be used for evaluation, training, commercial use, distributing model weights and sharing with a partner such as Google. Check performer permissions, retention, attribution and withdrawal procedures. Keep unclear assets out of training until resolved. The [noncommercial share-alike deed](https://creativecommons.org/licenses/by-nc-sa/4.0/) warrants separate review before distributing adaptations. This is a planning assessment of published terms.

For storage planning, the listings showed about 4.0 GB and 6.9 GB for the two Auslan-Daily pose archives, 17.4 GB for the Communication signer video ZIP and 76.7 GB for just one MM-WLAuslan RGB training view. These are compressed decimal sizes. Start with annotations and one permitted sample before allocating space for extraction and reprocessing.

## Data to collect for a pilot

Commission the first set directly with paid Deaf Auslan partners. It should be possible to run the pilot entirely on these recordings if none of the external material is cleared. The following is a starting experiment, with no guarantee of sufficient coverage.

| Allocation | Adult signers | Supported requests | Other signing and non-signing | Total clips |
| --- | ---: | ---: | ---: | ---: |
| Train | 40 | 2,400 | 800 | 3,200 |
| Tune model and rejection threshold | 10 | 600 | 200 | 800 |
| Locked test | 10 | 600 | 200 | 800 |
| Total | 60 | 3,600 | 1,200 | 4,800 |

1. Agree on 20 distinct low-risk meanings. Elicit each three times per person using situations, varying the wording, camera and session. Avoid asking everyone to copy a single demonstration. Include both regional varieties, handedness, varied lighting, skin tones, signing speeds, backgrounds and phone positions in each split.
2. Per person collect ten unsupported signed messages, including near misses and changes of meaning, and ten clips of pauses, ordinary gestures, interrupted framing or bystanders. Mix front and rear camera recordings. Capture continuous sessions separately to measure false starts during idle time.
3. Two fluent reviewers independently check the intended meaning, natural English paraphrase, signing boundaries, negation and any ambiguous details. Adjudicate conflicts with a Deaf Auslan lead. Keep unclear cases identified and out of the clean training set. Preserve unsupported examples for rejection tests.
4. Split by person before processing. Keep sessions, alternate views and derivatives together. Reserve new locations for testing. Never tune against the locked set. A failed attempt followed by retraining requires a new independent test set for a release claim.
5. If accuracy plateaus, compare learning curves at 10, 20 and 40 training signers. Inspect confusion between similar meanings with Deaf reviewers. Collect more examples only where the failure analysis supports doing so. A free-form translator needs a separate corpus of natural, contextual conversations and fresh evaluation.
