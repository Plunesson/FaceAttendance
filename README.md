# Face Recognition Attendance System

A multi-device Android demo that takes class attendance by recognizing faces with the phone camera.
An **admin** registers students (a short face scan), a **teacher** starts a session and points the camera at the class, and each **student** can check their own attendance. Face templates are stored in the cloud, so a student registered on one phone can be recognized on any other phone.

> **Status: prototype / demo.** It works end to end, but it is not production-hardened. Read [Known Limitations](#known-limitations) before using it with real data.

---

## Features

| Role | What they can do |
|---|---|
| **Admin** | Register students with a live face scan (name + roll number), update a student's face, create teacher accounts, delete accounts. Temporary passwords are generated and shown once. |
| **Teacher** | Create classrooms, add students by name or roll number, start a live attendance session (green box = recognized and logged, red box = "Recognizing..."), mark students manually from a checklist if the camera fails, view session history and fix absentees afterwards. |
| **Student** | Log in (forced password change on first login) and see a per-class "My Attendance" dashboard with MARKED / MISSED for every session. |

How recognition works: ML Kit finds faces in each camera frame, each face is cropped and turned into a 192-number embedding by MobileFaceNet (TFLite), and the embedding is compared with the class's stored templates using cosine similarity. A score of **0.70 or higher** counts as a match and writes one attendance record per student per session.

## Tech Stack

- **Language / UI:** Kotlin, Jetpack Compose (Material 3)
- **Camera:** CameraX (`ImageAnalysis`, back camera by default with a front/back toggle)
- **Face detection:** ML Kit Face Detection (bundled model)
- **Face recognition:** TensorFlow Lite with a MobileFaceNet model (112x112 input, 192-d embedding)
- **Backend:** Firebase Authentication (Email/Password) and Cloud Firestore
- **Local storage:** Room (an on-device backup of the face templates the admin registers)
- **Architecture:** MVVM, Kotlin coroutines + Flow, Hilt for dependency injection
- **Build:** Android Gradle Plugin 8.5.2, Kotlin 1.9.24, `minSdk 26`, `targetSdk 34`

## Prerequisites

- **Android Studio** Koala (2024.1.1) or newer
- **JDK 17** (the project compiles with Java 17; Android Studio's bundled JDK 17 is fine. Check **Settings -> Build, Execution, Deployment -> Build Tools -> Gradle -> Gradle JDK = 17**)
- A **Google account** to create a free Firebase project
- A **physical Android phone (Android 8.0 / API 26 or higher)** with a camera. Two phones are ideal for testing the multi-device flow. Emulators work for login screens, but face recognition is much better tested on real hardware.
- The **`MobileFaceNet.tflite`** model file (see step 3 below)

---

## Setup

You must create **your own Firebase project**. The repository does not include anyone's Firebase configuration.

### 1. Clone and open

```bash
git clone <your-repo-url>
cd FaceAttendance
```

Open the folder in Android Studio and let the first Gradle sync finish (it will fail on `google-services.json` until step 2 is done).

### 2. Create your Firebase project

1. Go to the [Firebase console](https://console.firebase.google.com/) and click **Add project**. Analytics is not needed.
2. **Add an Android app** to the project:
   - Android package name: `com.example.faceattendance`
   - App nickname: anything. SHA-1 is not required for Email/Password sign-in.
3. Download **`google-services.json`** and place it here:

   ```
   FaceAttendance/
   └── app/
       └── google-services.json      <-- here (next to app/build.gradle.kts)
   ```

   It must be directly inside the `app/` folder, not in `app/src/`. Do not commit your own copy to a public repository.
4. **Authentication:** Build -> Authentication -> Get started -> Sign-in method -> enable **Email/Password**.
5. **Firestore:** Build -> Firestore Database -> Create database. Choose a region close to you. Start in **production mode** (the rules in step 4 replace the defaults).

### 3. Add the face model

The app needs a MobileFaceNet TFLite model and will tell you at load time if the file does not match.

- **File name (exactly):** `MobileFaceNet.tflite`
- **Location:**

  ```
  FaceAttendance/
  └── app/
      └── src/
          └── main/
              └── assets/
                  └── MobileFaceNet.tflite      <-- here
  ```

  Create the `assets` folder if it does not exist.
- **Required shapes:** input `[1, 112, 112, 3]` (float), output `[1, 192]`. Models that output 128 values will **not** work with this app.
- **Where to get it:** use a 192-d MobileFaceNet TFLite model. A commonly used one is `mobile_face_net.tflite` from the `estebanuri/face_recognition` GitHub repository (in its `assets` folder); rename it to `MobileFaceNet.tflite`. Check the file's license and shapes yourself. The simplest option for a team is for the project owner to share the exact file they tested with.
- **Checksum:** compare your copy with the project owner's file so everyone runs the same model:
  - Windows: `certutil -hashfile MobileFaceNet.tflite SHA256`
  - macOS / Linux: `sha256sum MobileFaceNet.tflite`

  Project owner: paste the SHA-256 of your working file here -> `TODO: <sha256>`

All teammates must use the **same model**. Templates made by one model cannot be matched by another.

### 4. Publish the Firestore security rules

The same rules are in `firestore.rules` at the repository root. In the Firebase console go to **Firestore Database -> Rules**, replace everything with the text below, and click **Publish**.

```
rules_version = '2';

service cloud.firestore {
  match /databases/{database}/documents {

    function signedIn() {
      return request.auth != null;
    }
    function myUser() {
      return get(/databases/$(database)/documents/users/$(request.auth.uid));
    }
    function isAdmin() {
      return signedIn() && myUser().data.role == 'admin';
    }
    function isTeacher() {
      return signedIn() && myUser().data.role == 'teacher';
    }

    // users/{uid}
    match /users/{uid} {
      allow read: if signedIn() && (
        request.auth.uid == uid ||
        isAdmin() ||
        (isTeacher() && resource.data.role == 'student')
      );
      allow create: if isAdmin();
      // Admin can edit anything; a user may only flip their own mustChangePassword to false.
      allow update: if isAdmin() || (
        signedIn() && request.auth.uid == uid &&
        request.resource.data.diff(resource.data).affectedKeys().hasOnly(['mustChangePassword']) &&
        request.resource.data.mustChangePassword == false
      );
      allow delete: if isAdmin();
    }

    // face_templates/{studentUid}: the only place teachers read faces from.
    // Read: admins and teachers. Write: admins only.
    match /face_templates/{studentUid} {
      allow read: if isAdmin() || isTeacher();
      allow create, update: if isAdmin() &&
        request.resource.data.keys().hasOnly(['embedding', 'dim', 'updatedAt']) &&
        request.resource.data.embedding is list &&
        request.resource.data.embedding.size() > 0 &&
        request.resource.data.updatedAt == request.time;
      allow delete: if isAdmin();
    }

    // classrooms/{classId}
    match /classrooms/{classId} {
      allow read: if signedIn() && (
        isAdmin() ||
        resource.data.teacherUid == request.auth.uid ||
        request.auth.uid in resource.data.studentIds
      );
      allow create: if isTeacher() && request.resource.data.teacherUid == request.auth.uid;
      allow update: if signedIn() &&
        resource.data.teacherUid == request.auth.uid &&
        request.resource.data.teacherUid == resource.data.teacherUid;
      allow delete: if signedIn() && resource.data.teacherUid == request.auth.uid;
    }

    // sessions/{sessionId}
    match /sessions/{sessionId} {
      allow read: if signedIn();
      allow create: if isTeacher() && request.resource.data.teacherUid == request.auth.uid;
      allow update: if signedIn() &&
        resource.data.teacherUid == request.auth.uid &&
        request.resource.data.diff(resource.data).affectedKeys().hasOnly(['endedAt']);
      allow delete: if isAdmin();
    }

    // attendance/{recordId}: create-only; recordId = sessionId_studentUid (one per student per session)
    match /attendance/{recordId} {
      allow read: if signedIn() && (
        isAdmin() || isTeacher() || resource.data.studentUid == request.auth.uid
      );
      allow create: if isTeacher() &&
        request.resource.data.keys().hasOnly(['sessionId', 'classId', 'studentUid', 'markedBy', 'timestamp']) &&
        request.resource.data.markedBy in ['auto', 'manual'] &&
        recordId == request.resource.data.sessionId + '_' + request.resource.data.studentUid &&
        request.resource.data.timestamp == request.time &&
        get(/databases/$(database)/documents/sessions/$(request.resource.data.sessionId)).data.teacherUid == request.auth.uid;
      allow update: if false;
      allow delete: if isAdmin();
    }
  }
}
```

### 5. Create the first Admin account (one-time, manual)

Nobody can create accounts in the app until an admin exists, and the security rules deliberately do not let the app create the very first one. Do this once in the Firebase console:

1. **Authentication -> Users -> Add user**
   - Email: `admin@demo.app`
   - Password: `Admin@123` (change it after first login if you like)
   - Copy the generated **User UID**.
2. **Firestore Database -> Start collection** (or Add document in the `users` collection):
   - Collection ID: `users`
   - Document ID: **paste the User UID** from step 1 (not an auto-ID)
   - Fields:

     | Field | Type | Value |
     |---|---|---|
     | `role` | string | `admin` |
     | `name` | string | `Demo Admin` |
     | `mustChangePassword` | boolean | `false` |
     | `createdAt` | timestamp | (now) |

Console writes bypass the security rules, which is why this works before any admin exists.

### 6. Build and run

1. Sync Gradle, connect a phone with USB debugging on (or use wireless debugging), and press **Run**.
2. Grant the camera permission when asked.
3. Log in as the admin (below).

---

## Test Accounts and Logins

| Role | Login | Password |
|---|---|---|
| **Admin** | `admin@demo.app` | `Admin@123` (whatever you set in step 5) |
| **Teacher** | Whatever email the admin enters when creating the teacher, for example `teacher1@demo.app` (any address containing `@` is accepted; it does not need to be a real inbox) | A temporary password shown **once** on the admin's screen |
| **Student** | `<rollno>@school.demo`, always lowercase. Roll no `101` logs in as `101@school.demo` | A temporary password shown **once** on the admin's screen after the face scan |

Teachers and students are asked to **change their temporary password on first login**. Write the temporary password down when the admin screen shows it; it is not displayed again.

## Quick Test Walkthrough

1. **Admin:** log in -> *Accounts* tab -> create a teacher (name + email), note the password.
2. **Admin:** *Register* tab -> enter a student's name and roll number -> *Scan face* and follow the on-screen hints. Note the student credentials. Repeat for a few people.
3. **Teacher** (ideally on a second phone): log in, change the password, create a class, add the students, tap **Start session**. Wait for the "Loading faces..." spinner to finish, then point the camera at a registered student. The box turns green and reads "checkmark Name logged".
4. Tap **Manual mark** to tick a student who was not recognized, then **End session**.
5. **Teacher:** *History* tab -> open the session to see present/absent, and mark someone present afterwards if needed.
6. **Student:** log in -> *My Attendance* shows MARKED / MISSED per session.

## How the Data Is Stored

| Where | What |
|---|---|
| Firebase Auth | Logins (email + password) |
| Firestore `users/{uid}` | role, name, rollNo, mustChangePassword, createdAt |
| Firestore `face_templates/{studentUid}` | 192-number face embedding (the shared source of truth used by teachers) |
| Firestore `classrooms/{classId}` | teacherUid, name, studentIds |
| Firestore `sessions/{sessionId}` | classId, teacherUid, startedAt, endedAt |
| Firestore `attendance/{sessionId_studentUid}` | sessionId, classId, studentUid, markedBy (`auto` / `manual`), timestamp |
| Room (admin phone only) | A backup copy of the faces that admin registered |

## Project Structure

```
app/src/main/java/com/example/faceattendance/
  data/        local (Room), model, repository (Auth, Users, Classrooms, Sessions, FaceTemplates)
  di/          Hilt modules
  ml/          face detection, cropping, quality checks, MobileFaceNet embedder, matcher
  ui/          admin, auth, camera, common, home, navigation, student, teacher, theme
  util/        credential generator, date formatting
firestore.rules   security rules (publish in the Firebase console)
```

## Troubleshooting

| Symptom | Likely cause |
|---|---|
| Gradle sync fails mentioning `google-services.json` | The file is missing or not in `app/`. |
| Login says the account "has no profile" | The admin's `users/{uid}` document is missing, or its Document ID is not the Auth User UID. |
| `PERMISSION_DENIED` anywhere | The rules in step 4 were not published, or the logged-in user's `role` field is wrong. |
| "Model" error when starting a scan or session | `MobileFaceNet.tflite` is missing, misnamed, in the wrong folder, or has different shapes (see step 3). |
| Session shows "Could not download the faces from the cloud" | No internet, or the rules were not published. The message includes the Firestore error code. **Manual mark** still works. |
| Students are never recognized | The student was not registered (check the admin *Accounts* tab), the model differs between devices, or the lighting is poor. |
| Cannot register a roll number again after deleting it | See the Auth deletion limitation below. |

---

## Known Limitations

This is a prototype. Please keep these in mind when you test.

- **Internet is required to start a session.** Face templates live in Firestore (cloud) and are downloaded fresh each time a teacher starts a session, so recognition cannot start offline. If the download fails, the camera stays off and only **Manual mark** is available.
- **Deleting an account in the app does not delete the Firebase Auth login.** The app removes the user's profile and face template, which blocks that login from using the app, but the Firebase Auth user still exists. To reuse the same roll number (or email), delete the user manually in the Firebase console under **Authentication -> Users**.
- **No liveness detection.** The app does not check that a face is a live person, so a photo or a screen showing a face held up to the camera may be accepted. Do not use this for anything security-sensitive.
- **Face data is biometric data.** Embeddings are stored in your Firestore project. Keep your Firebase project private and the security rules published, and get consent before registering real people.
- **Broad read access in the rules.** Any signed-in user can read session documents, and any teacher can read all attendance records (the schema stores no teacher id on attendance records).
- **Accuracy is not benchmarked.** Matching uses a fixed cosine-similarity threshold (0.70) and a simple box crop without landmark alignment. Results depend on lighting, distance and the model used.
- **Admin-phone labels.** The "enrolled on this device" labels on admin screens reflect that phone's local Room backup only.
- **No automated tests.** The app has been tested manually.

## Contributing

Fork, create a branch, and open a pull request. Please do not commit `google-services.json`, your Firebase credentials, or any real student data.
