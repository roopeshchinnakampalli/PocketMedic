# PocketMedic: step 1 test app

A bare SwiftUI app that loads MedGemma 2 E4B on the iPhone with LiteRT-LM,
answers a question about one photo, and shows memory, load time and speed.

## Build
1. `brew install xcodegen` (once), then `xcodegen` in this folder to create `PocketMedic.xcodeproj`.
2. Open it in Xcode. Under Signing & Capabilities pick your Team, and change the
   bundle ID if Xcode asks (it must be unique).
3. Plug in the iPhone, choose it as the run destination, and press Run.

## Get the model onto the phone
1. Accept the terms at https://huggingface.co/litert-community/medgemma-2-e4b-it-litert-lm
2. On the Mac: `pip install -U huggingface_hub && hf auth login` (paste your token there, not in chat),
   then `hf download litert-community/medgemma-2-e4b-it-litert-lm medgemma-2-e4b-it.litertlm --local-dir ~/Models`
3. Finder > your iPhone > Files > PocketMedic: drag `medgemma-2-e4b-it.litertlm` in.
4. In the app tap "Check again", then "Load MedGemma 2".

## What to record
Load time, peak memory, headroom, time to first words, tokens/s, and whether
iOS closes the app. Try GPU on/off and context 2,048 / 4,096 / 8,192.

## Build check
Every push runs `.github/workflows/build.yml` on GitHub's macOS runners to
confirm the app compiles (no signing, no model needed).
