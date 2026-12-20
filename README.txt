Megent Android app — patched source v1.21

Changes in this patch:
- Updated Gemini chat and fallback model IDs to currently listed Gemini Developer API models.
- Replaced the retired Gemini 3.1 TTS preview model with the current 3.8 Flash TTS model.
- Updated the image-generation model and fallback.
- Improved HTTP/API error reporting and handled empty Gemini responses safely.
- Increased app version to 1.21 (versionCode 22).

Requirements:
- Android 10 (API 29) or newer.
- Java 17 and Android Gradle Plugin 8.7.3 / Gradle 8.9 to build.
- A Gemini API key entered in Megent Settings.

Build:
- Open this project in Android Studio and build the app debug APK, or
- Push the project to GitHub and run the included Build Megent APK workflow.

Note: This ZIP contains patched source code, not a newly compiled/installable APK.
The old APK bundled in the original archive has been intentionally excluded so it
cannot be mistaken for the patched build.
