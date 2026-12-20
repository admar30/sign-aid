# Sign Aid market analysis

20 December 2026 · Phone camera to written text · Public product and research review

**The idea has been tried, and products already deliver parts of it.** A person can point a phone at a signer and see recognized letters or phrases. A signer can also use a supported phone to translate connected American Sign Language (ASL) into English sentences. The remaining question is how well a phone held by the other person can capture a natural conversation while the signer can still check and correct the translation.

**Recommendation** — Hold off on a general-purpose app. Test whether Deaf signers and staff at a retail counter prefer this arrangement to using the signer's own phone or typing. Existing products make that comparison possible before investing in development.

## What has already been built

| Product or project | How it works | Availability and limits |
| --- | --- | --- |
| [Google Live Transcribe](https://support.google.com/accessibility/android/answer/9158064?hl=en) and [Gboard](https://blog.google/products-and-platforms/devices/pixel/american-sign-language-sign-to-text-pixel-11/) | The signer uses the front camera. The software translates ASL into English sentences in real time. In Live Transcribe, the signer can show the message to the other person. | Released on supported Android devices. Google lists select Pixel, Samsung and Motorola phones for [Gboard's December rollout](https://blog.google/products-and-platforms/platforms/android/Android-Drop-December-2026/). |
| [Sign-Speak SignCaption](https://blog.sign-speak.com/see-the-google-announcement-we-have-sign-language-ai) | The mobile browser shows the signer a camera preview and puts signed and spoken messages in one conversation. | Available on iPhone and Android. The walkthrough shows the signer framing themselves. It does not establish performance when a listener holds the phone. |
| [SignSync](https://signsync.org/) | The listener points the phone at a signer. The developer describes live, offline ASL captions and fingerspelling. | Closest match to the proposed interaction. Invite-only Android beta, with iOS in development. The team describes missed signs and gives no accuracy figure. |
| [SilentTalk](https://play.google.com/store/apps/details?hl=en&id=com.codingminds.silenttalk) | Point the phone at another person and read the result on screen. | Google Play listing specifies the ASL alphabet. That covers spelling, leaving conversational translation unproven. |
| [SignBridge](https://apps.apple.com/iq/app/signbridge-lsf-signs/id6786380083) | Point an iPhone or iPad at a person using French Sign Language. Each recognized sign displays a corresponding phrase. | Free and offline according to the App Store listing. The developer describes a [short list of supported signs](https://apps.apple.com/ga/app/signbridge-signes-lsf/id6786380083). |
| [SoftBank SureTalk](https://www.suretalk.mb.softbank.jp/technology/) | A smartphone or computer camera captures signed sequences for translation into written Japanese. | SoftBank limits the [conversation feature](https://www.suretalk.mb.softbank.jp/function/) to selected sites, including municipal offices. |
| [IASLS, 2022](https://easychair.org/publications/open/QF38#page=3) | Researchers built a phone app that switches to the rear camera, sends a clip to a server and displays recognized text. | Research prototype with a 1,000-word classifier. It establishes a rear-camera precedent, with no evidence here of a current retail release. |

An alphabet reader can spell a name. A phrase lookup can show a sentence when it recognizes one sign. Translating a new sentence requires understanding the relationships among signs, facial expressions and context. ASL has its own grammar, and British Sign Language is a separate language. [US National Institute on Deafness and Other Communication Disorders](https://www.nidcd.nih.gov/health/american-sign-language)

## Demand and competition

**Interest in mobile tools is credible.** In a 2023 US study, 29 of 32 Deaf or hard-of-hearing ASL users selected mobile apps as an acceptable format. Visiting a business ranked highest for willingness to try automatic translation. Twenty-nine participants also raised at least one data privacy concern. The study did not establish willingness to pay or comfort with a stranger operating the camera. [Tran et al., sections 4.1–4.4](https://www.microsoft.com/en-us/research/wp-content/uploads/2023/10/Automatic_Sign_Language_Translation_Perspectives.pdf#page=2)

**The paying audience is uncertain.** A US study estimated that 2.8% of adults used a sign language, based on 2010–2018 surveys. The study included hearing signers and measured sign language use generally. It gives no count of people who need or would buy this app. [Mitchell and Young](https://pubmed.ncbi.nlm.nih.gov/36423340/)

**A standalone subscription faces competition.** Google distributes the feature inside existing apps. SignCaption lists a free trial and a Pro plan at $19.99 per month for 60 AI minutes, with a temporary free promotion through December. The plan also includes video captioning and export, so its price tells us little about what someone would pay for occasional conversations alone. [Sign-Speak pricing](https://www.sign-speak.com/)

## How the market changes by language

Australia illustrates why a launch market matters. About 16,200 people reported using Auslan at home in the 2021 Census. Google's ASL launch left Auslan support unannounced. An Auslan product would need its own market assessment. [Deaf Australia](https://www.deafaustralia.org.au/news/census-2026---write-auslan) [Centre for Accessibility Australia](https://www.accessibility.org.au/google-launches-ai-sign-to-text-feature-for-deaf-users/)

An [Auslan-to-English prototype](https://devpost.com/software/s2t) demonstrated recognition on a small dataset and listed a mobile app as future work. A practical alternative already exists at [Libraries ACT](https://www.library.act.gov.au/whats-new/news-and-events/april-2026/exciting-new-auslan-service-launched-in-libraries-act), which announced a trial connecting visitors to live Auslan interpreters via QR code. A venue deciding what to buy may value two-way communication as much as instant text.

## What would make the idea worth revisiting?

The main trade-off is who holds the phone. A staff member holding it leaves both of the customer's hands free. It can also leave the customer unable to see a translation error. Google's joint evaluation reports that the model follows the largest person in frame and can generate unintended text during pauses. Live Transcribe lets the signer review the result before sharing it. [Google DeepMind and AISLAC, sections 3–5](https://storage.googleapis.com/deepmind-media/DeepMind.com/Blog/putting-sign-language-ai-into-users-hands/aislac-joint-impact-report-for-sl2t-1-0.pdf#page=4)

**Suggested market test.** Pay Deaf ASL users to design and try short retail exchanges with staff, such as finding an item or changing a pickup time. Compare typing, signer-operated translation and an opt-in staff-held phone with a way for the signer to check the text. Record whether the intended request was understood, how often anyone had to correct it, how long it took and which approach each person would choose again. Ask the business separately whether it would fund a pilot.

Revisit development if signers prefer the staff-held option, it reduces misunderstandings or effort compared with existing tools, and a buyer will pay for that improvement. A faster exchange that leaves a wrong pickup time uncorrected counts as a failure.

*Scope and limits.* This review emphasizes ASL to English because no launch language or country was specified. It includes examples from other markets and excludes tools that only turn text or speech into signing. Findings reflect public documentation, app listings and research. No apps were tested hands-on. I found no independent field comparison establishing reliable, unrestricted conversation translation with a listener-held phone.
