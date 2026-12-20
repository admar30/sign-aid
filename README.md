# Sign Aid

Sign Aid is a proposed Android input method for people who want to use Auslan with Google Translate. A phone camera captures a short signed request. The signer checks an English draft before the keyboard inserts it into Google Translate's source field. Google Translate can then translate that English into the language the user selected.

**Decision as of 20 December 2026** — Proceed with a limited research prototype. Adding Auslan to Google's own language picker would require Google's involvement. No app, trained model or Google product change is included in this repository.

1. [Feasibility and project costs](dev-docs/feasibility.md) explains what can be built and what would stop the project.
2. [Training data audit](dev-docs/training-data.md) records dataset access, licence questions and measurements from the published labels.
3. [System requirements](dev-docs/system-requirements.md) defines the Android workflow, tests and release criteria.
4. [Original market analysis](market-analysis.md) compares existing products.

This is a local GWZ workspace. Use `gwz status` at the root. Keep participant records, recordings, external datasets and model files outside version control.
