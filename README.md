# Serverless Notes App (Keeper)

A minimal Google Keep clone built as a full-stack serverless notes application with React and AWS.

The project demonstrates a production-style serverless architecture using AWS managed services.

## Architecture

Browser  
↓  
CloudFront (CDN)  
↓  
S3 Static Hosting (React)  
↓  
API Gateway (REST API)  
↓  
Lambda Functions  
↓  
DynamoDB

## Tech Stack

Frontend
- React
- JavaScript

Backend
- AWS Lambda
- API Gateway
- DynamoDB

Infrastructure
- S3
- CloudFront

## Android app

![Offline-first flow: a note written in airplane mode shows "Waiting to sync", then syncs when the network returns](android/docs/offline-first-flow.gif)

A note written in airplane mode is saved at once and syncs when the network returns.

| Light | Dark |
|---|---|
| ![Notes waiting to sync, light theme](android/docs/screenshots/03-light-offline-pending.png) | ![Notes waiting to sync, dark theme](android/docs/screenshots/04-dark-offline-pending.png) |

A native Kotlin client lives in [`android/`](android/README.md): Jetpack Compose, Room as the local
source of truth, Retrofit against the same API, offline-first sync with WorkManager, Hilt, and
69 JVM tests (MockWebServer, Robolectric, Turbine). It reads, creates and deletes notes like the web
app. Build and test with `cd android && ./gradlew testDebugUnitTest assembleDebug`. How it works:
[`android/LEARNING.md`](android/LEARNING.md).
