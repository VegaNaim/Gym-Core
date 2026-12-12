# Firebase setup

The Android client uses Firebase Authentication (email/password) and Cloud
Firestore. Each account's documents are stored under
`users/{uid}/routines`, `users/{uid}/sessions`, and `users/{uid}/set_logs`.

1. Create or select a Firebase project and register an Android app with package
   name `com.gymcore.app`.
2. Download its `google-services.json` and place it in `app/google-services.json`.
   This project-specific file is intentionally ignored by Git.
3. In Firebase Authentication, enable the **Email/Password** provider.
4. Create a Cloud Firestore database and deploy the repository's rules:
   `firebase deploy --only firestore:rules`.

The app keeps using Room while offline. It syncs on app resume, after routine
changes, and when a workout finishes. Records with the greater `updatedAt`
value win; Firestore wins exact timestamp ties. Deletions are retained as
tombstones so they propagate to other devices. The existing unscoped local
database is assigned to the first Firebase account that signs in; subsequent
accounts use separate Room database files.
