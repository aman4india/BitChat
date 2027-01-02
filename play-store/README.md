# Play Store release

Draft listing for **BackRow** (`com.aman4india.backrow`).

## Listing

| Field | Text |
| --- | --- |
| Title (max 30) | BackRow: Offline Class Chat |
| Short description (max 80) | Chat with classmates nearby without internet. No account, no phone number. |
| Category | Communication |
| Audience | College students, 18 and over |

**Full description**

> The campus wifi is down, the lecture hall has no signal, and you still need to know which room the lab moved to.
>
> BackRow connects phones directly over Bluetooth and Wi-Fi, so you can message classmates around you without internet.
>
> - Join your class with a code, or start one and share the code
> - See which classmates are in range
> - Chat one to one, in study groups or with the whole class
> - Share photos, videos, audio and files with people in range
> - Add a friend by scanning their code
> - Out of range? Texts go encrypted over the internet, or through phones in between
> - Post a status that disappears after 24 hours
> - Remove, block or report anyone
>
> Only classmates, friends and people you write to can see you, unless you choose to show yourself to everyone nearby.
>
> There is no account and no phone number. Your chats are stored on your phone.
>
> A phone connects directly to up to 7 people at a time. Range depends on your phones and the building.

## Graphics

| File | Size |
| --- | --- |
| `icon-512.png` | 512 x 512, Play rounds the corners itself |
| `feature-graphic-1024x500.png` | 1024 x 500 |
| `screenshots/*.png` | 1080 x 1920, six phone screenshots |

The screens are the app's real Compose screens with sample data. After changing a screen, make them again:

```bash
SHOTS=/tmp/shots ./gradlew :app:testDebugUnitTest --tests '*StoreShotsTest'
```

Copy the pictures used in `source/build.js` to `source/screens`, then run `node play-store/source/build.js`. The name and tagline are at the top of that file.

## Build the release

**Once: make the upload key.** Run this in a folder outside the project, and choose a strong password when asked:

```bash
keytool -genkeypair -keystore backrow-upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```

`keytool` comes with Android Studio, in its `jbr/bin` folder. Back up the key and the password in a safe place, and never commit or send them to anyone.

Then make a file named `keystore.properties` in the project's main folder. Git ignores it. Use forward slashes in the path, also on Windows:

```properties
storeFile=/path/to/backrow-upload.jks
storePassword=your password
keyAlias=upload
```

**Every release:** raise `versionCode` in `app/build.gradle.kts`, then:

```bash
./gradlew :app:bundleRelease
```

Upload `app/build/outputs/bundle/release/app-release.aab`. Without a key or a report address the build stops and says why.

Keep Play App Signing on, which is the default for new apps. Google then holds the key that signs what people install, and a lost upload key can be replaced through Play Console.

## Before release

Must do:

- [x] Rename the app, its application id and its links. New launcher icon. Target API 36.
- [x] Make it a chat for people who know each other: hidden from strangers by default, classes joined by code, no age.
- [ ] Check the name BackRow in a trademark search. The application id can never change after the first upload.
- [x] Report a person, message or status from inside the app, and terms of use that people accept first.
- [x] Set the address that reports go to (`backrow.reportEmail` in `gradle.properties`).
- [ ] Read the reports that arrive there and act on them. Play expects it, and the child safety page promises it.
- [ ] Have someone who knows the law read the terms (`ui/terms/Terms.kt`). They name no company, address or governing law yet.
- [x] Public web pages, also linked in Settings: https://bpsctre.com/apps/backrow/privacy-policy and https://bpsctre.com/apps/backrow/child-safety
- [ ] Decide whether to keep the "Show me to everyone nearby" switch. It is off by default, but chatting with strangers is what Play's rules on anonymous and random chat are about.
- [x] Release signing is set up in the build.
- [ ] Make the upload key and keep a backup. See "Build the release".
- [x] Answers for the Play Console forms are drafted in [console-answers.md](console-answers.md).
- [ ] Check those answers, record the foreground service video and fill in the forms.
- [ ] Decide whether to stop asking for location on Android 13 and later. It needs a test on real phones.
- [ ] Test discovery, joining a class by typed code, groups and background mode on real phones in a real classroom.

Then: closed test with 12 testers for 14 days in a row (personal accounts created after 13 November 2023), apply for production, release.
