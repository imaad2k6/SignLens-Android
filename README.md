# SignLens (Android)

Real-time ASL letter recognition app scaffold with clean Compose UI, CameraX preview, frame analysis pipeline, MVVM state, hold-to-form-word logic, and TTS.

## Run the app

1. Open this folder in Android Studio (Flamingo+).
2. Let Gradle sync (wrapper files are included in the repo).
3. Use Android Studio's embedded JDK (Settings -> Build Tools -> Gradle -> Gradle JDK).
4. Run on a physical Android device (API 26+) and allow camera permission.

## Current status

- CameraX live preview: implemented
- Frame analyzer pipeline: implemented
- Predictor abstraction: implemented (`HeuristicSignPredictor` placeholder)
- Word formation by hold duration: implemented
- Text to speech: implemented
- Translation action: UI + placeholder logic implemented

## Next upgrade (model integration)

Replace `HeuristicSignPredictor` with TensorFlow Lite inference:

- Add model file in `app/src/main/assets/model/asl_model.tflite`
- Preprocess frame to model input shape (for example `224x224`)
- Run interpreter and map output argmax to `A-Z`
- Return confidence as `[0..1]`
