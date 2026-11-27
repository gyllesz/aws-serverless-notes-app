# Keeper

A Google Keep style notes app with two clients, a React web app and a native Android app, sharing one serverless AWS backend.

[Try the web app](https://d1ey2q0bsdlu4l.cloudfront.net)

## How it fits together

```mermaid
flowchart LR
  Web["React web app"] --> API["API Gateway"]
  Android["Android app (Kotlin)"] --> API
  API --> Lambda["Lambda"] --> DB[("DynamoDB")]
```

Nothing to host or patch: the web app is static files on S3 behind CloudFront, and both clients call the same API.

## Tech stack

- **Web:** React, JavaScript
- **Android:** Kotlin, Jetpack Compose, Room, Retrofit, WorkManager, Hilt
- **Backend:** AWS Lambda, API Gateway, DynamoDB
- **Hosting:** S3, CloudFront

## Android app

The Android app keeps working with no signal. A note you write offline saves on the phone straight away and syncs once you're back online.

![Airplane mode toggled on and off around a new note](android/docs/offline-first-flow.gif)

| Light | Dark |
|---|---|
| ![Notes waiting to sync, light theme](android/docs/screenshots/03-light-offline-pending.png) | ![Notes waiting to sync, dark theme](android/docs/screenshots/04-dark-offline-pending.png) |

It shows the same notes as the web app, gives deletes a 4-second undo, and is covered by 69 automated tests.

Setup and the full sync rules are in [android/README.md](android/README.md), and [android/LEARNING.md](android/LEARNING.md) walks through how it works in plain words.
