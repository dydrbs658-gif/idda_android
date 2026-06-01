# IDDA Android MVP v0.1

Android-only Kotlin + Jetpack Compose MVP for validating one question:

> 사람이 귀찮아도 사진 인증을 위해 실제로 움직이는가?

## Implemented

- Permission screen for notification, camera, and exact alarm flow
- Onboarding action selection
- Home action selection
- Time selection: 10 minutes, 30 minutes, 1 hour
- Local alarm scheduling with full-screen notification intent
- Alarm screen with authentication or delay
- 3-second delay screen
- Action-specific object selection
- Camera capture authentication flow
- Completion screen with random copy
- Local MVP metrics in `SharedPreferences`

## MVP Metrics

Stored locally in `SharedPreferences` under `idda_mvp`.

- `reservations`
- `auth_success`
- `delays`
- `action_{ACTION}_selected`

## Image Verification

For this MVP scaffold, camera capture success is treated as authentication success. This keeps false negatives near zero and focuses the test on movement caused by notification plus photo capture.

ML Kit or TensorFlow Lite can be added behind the same camera flow after the movement hypothesis is tested.

## Run

Open this directory in Android Studio and sync Gradle.

No server, login, ads, payments, subscriptions, widgets, community, sharing, or statistics screens are included.
