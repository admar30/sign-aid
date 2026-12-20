# Connected signing and spelling in Sign Aid

**See the [0.6 additional data and testing](banz-evaluation.md) and [0.5 signer audit](signer-audit.md).** The 0.4 training reader often selected another person in multi-person clips. The controls below are still current. All connected metrics and training instructions on this page are historical.

21 December 2026 · Private Android pilot · Keep recruitment and publication on hold

## What works

Start a review or select Sign Aid in an empty English source field in Google Translate. Choose the input before consenting to camera use. All modes run locally. The existing keyboard and sharing paths still take reviewed English only. The app does not add a language to Google's software.

- **One sign** keeps the pinned [3,215-label classifier and decision rule](recognition-audit.md). Its results do not describe the other modes.
- **Paced sentence** keeps recording for up to 20 seconds. Lower both hands for about half a second between signs. A 360 ms rest separates segments. A maximum of ten signs is permitted. Provisional words stay on the phone. Check every word and correct missed segments. The optional English transformation covers a small set of pronouns, time markers, verbs, objects, negative forms and questions. For example, the sequence “Tomorrow / Me / Go / School” can suggest “I will go to school tomorrow.” The signer chooses between that suggestion and the observed order. These examples test software rules. A Deaf Auslan lead still needs to assess the meanings.
- **Letter by letter** treats each segment as a separate letter. Lower both hands even between repeated letters. The base classifier includes 24 single-letter labels. A letter must rank first across the vocabulary with score at least 0.60 and margin at least 0.08. For O and Q, teach three examples of each using **My own signs**. Then enable **Use my O and Q for this draft** in Letter by letter. Only those two personal labels can fill a rejected segment. They use the existing on-device matcher with a stricter distance limit of 0.08. The personal fallback has synthetic tests only. Use the correction controls when a letter is missing or wrong.
- **Connected phrase** takes up to eight seconds of unsegmented movement and predicts one of 34 short expressions or declines. **Continuous fingerspelling** takes up to six seconds and checks a whole word against 88 spelling candidates. Both lists are accessible before capture. Both models use facial geometry, hands and upper body. There is no reliable interpretation of facial grammar, arbitrary names or open conversation. The camera may skip signs without marking a gap. Review for omissions, negation and changes of meaning.

After a rejection, retry, type or select manually from an alphabetical list. If **Check a possible match** appears, you can view an unconfirmed suggestion, back out or select **Use this wording for review**. Sending still requires approval. Manual selections and corrections never count as accurate recognition. The two research modes have extremely low coverage. Do not use them to communicate important information.

## Historical 0.4 results on the incorrect tracks

The test below uses pre-recorded poses and the Java inference engine. It excludes live camera tracking, the provisional preview and real phone latency. A supported example has an exact reference in the candidate list. Other examples check whether the model declines.

| Model | Supported | Other clips | Correct drafts | Wrong drafts | Declined |
| --- | ---: | ---: | ---: | ---: | ---: |
| Short expressions | 58 | 739 | 1 | 0 | 796 |
| Spelled words | 16 | 98 | 1 | 0 | 113 |
| Unrestricted letter sequence experiment | 24 | 90 | 0 | 0 | 114 |

Only “hello” and “SALLY” passed the confidence checks correctly on those test clips. The sparse output provides no credible estimate of accuracy on new signers. Removing the acceptance thresholds gave 8 correct and 103 wrong nonblank phrase outputs, and 1 correct and 28 wrong nonblank spelling outputs. A trial showing lower-confidence alternatives also gave poor results. It was removed. The unrestricted connectionist temporal classification (CTC) network is excluded from the APK. Use revision `d9fb6c2` for that historical experiment. Experiments informed feature selection, so use fresh recordings for independent release evaluation.

### Paced replay

[CheckPacing.java](../tools/CheckPacing.java) feeds the existing archived landmarks through the Java segmentation and recognition code. It assumes a 40 ms frame interval and adds a synthetic 500 ms hands-down gap between recordings. The segmenter is reset every third clip. No personal examples are used. Word and letter attempts count as correct only if precisely one segment is identified and the first displayed output matches the label.

| Set | Correct words / 6,430 | Wrong single outputs | Multiple segments | Correct letters / 48 | Wrong letters on letter clips | Other signs yielding letters / 6,382 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Validation | 4,289 | 72 | 95 | 32 | 0 | 1 |
| Studio | 4,544 | 50 | 91 | 34 | 0 | 0 |
| ITW | 4,212 | 71 | 52 | 21 | 1 | 2 |

A split into multiple segments is a separate failure. Those segments can produce extra words, so the single-output error column understates the number of incorrect drafts. Validation informed the letter filter. The pauses are simulated. Performance for natural transitions, rapid fingerspelling and unfamiliar signers is unknown.

## Data and evaluation

The additional models use [Auslan-Daily Communication by Shen et al.](https://uq-cvlab.github.io/Auslan-Daily-Dataset/docs/en/dataset-download), adapted under the publisher's stated [CC BY 4.0 licence](https://creativecommons.org/licenses/by/4.0/). The project remains private and noncommercial under the [existing model terms and rights review](training-data.md). We used published landmark coordinates and labels. No new participant recordings or source videos were collected. The 4,033,271,821-byte archive supplied pose tracks for 13,981 of 14,041 translation records. Sixty records lacked a matching key. Eleven more lacked four usable frames.

The translation workbook assigns a single split to each clip. The spelling annotations disagreed on 254 rows and included 48 clip IDs with multiple spelling split assignments. We used the translation clip assignment throughout. This avoids sharing a source clip between training and evaluation. The figures therefore differ from the official spelling benchmark. Signers and source programmes overlap. Two signers dominate. Timing is based on annotation intervals, with one frame of leading context where available.

- The expression model trained on 12,375 usable clips, including 1,943 labelled examples and 10,432 other clips. Candidates occurred at least ten times in training. We excluded character-specific names from this phrase list.
- The spelling models used 1,282 usable annotated training intervals plus 699 unannotated comparison clips. The word classifier includes spellings seen at least four times. Other spellings train the rejection class. The CTC experiment learned from A–Z targets with approximate timing anchors. Its failure to decode unseen samples is a reason to collect accurately time-aligned examples.
- The inputs are resampled to 48 frames with 106 values each, including eight facial measures covering brows, nose, lips, chin and head tilt. Five temporal layers learn from changes over time. The trained networks pool movement into a whole-utterance classification or emit CTC scores. The development sets selected checkpoints and thresholds of 0.95 for expressions and 0.50 for the spelling list. These scores are uncalibrated.
- The Java and Python implementations agreed on all final output labels and acceptances. Maximum score difference was below 0.000001. Ninety-six generated coordinate tests checked feature mapping. Live MediaPipe and the archive's pose detector may differ considerably.

## Reproduce the historical build at d9fb6c2

Use the [0.3 environment and existing raw validation, studio and ITW files](recognition-audit.md#reproduction). Put the [Communication workbook](https://docs.google.com/spreadsheets/d/1a9pWPdRNbOTdK905Ad66tOLlOVNpXhWu/edit) at `.local/daily.xlsx`, [spelling workbook](https://drive.google.com/file/d/17pxQVKvQqbChe4s05Ni74fzGsEMhCLmP/view) at `.local/spelling.xlsx` and [pose ZIP](https://drive.google.com/file/d/1K3SYjceVJga_3DETUrF-s3bBXz-J7KWq/view) at `.local/communication.zip`. Keep training files in local ignored storage. Use trusted local checkpoints only.

```powershell
python tools/daily.py
python tools/train_connected.py phrases
python tools/train_connected.py spell
python tools/train_connected.py lexicon
$src="app/src/main/java/au/signaid/pilot"
javac -encoding UTF-8 -d .local/fit "$src/Engine.java" "$src/Pose.java" "$src/Catalogue.java" "$src/Segments.java" "$src/Connected.java" tools/CheckPacing.java tools/ValidateConnected.java
java -cp .local/fit au.signaid.pilot.ValidateConnected
java -cp .local/fit au.signaid.pilot.CheckPacing
```

Training writes to the local cache only. The APK pins the two selected files in [Gradle](../app/build.gradle). Recheck every route and update the evidence before replacing them.

## Google Translate checks

Thirty simulated checks across Android 9 and 15 passed, including corrected spelling, an uncertain phrase, an approved spelling and a sentence containing negation. These checks inject recognition results and exercise real Sign Aid controls against a simulated editor. No physical phone was attached. Follow the [device checklist](../review/README.md#google-translate-compatibility) before making a compatibility claim. The portal verifies all three packaged assets. Keep study scores limited to One sign.
