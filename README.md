# Godanist

An offline-first Japanese & English Android keyboard built around the **Godan (五段)** layout and powered natively by **Google Mozc** (`libmozc.so`) + **SudachiDict**.

## Features
- **Godan+ & Godan (Original)** layouts with Gboard-inspired tactile light/dark styling
- **QWERTY** (English & Japanese Romaji) + 2-page Symbol/Number layer
- **Native Mozc Engine** (`libmozc.so`): real-time conversion, 1st-character consonant prediction, multi-phrase prediction, Zero-Query Next-Word Prediction, and N-gram user history learning
- **100% Offline**: no `INTERNET` permission requested

## Building Mozc Native Artifacts (WSL2 / Linux)
```bash
bash tools/mozc/build_mozc_android.sh
```

## License
- App source code: [MIT License](LICENSE) © 2026 sunium_ion
- Third-party notices: [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)
