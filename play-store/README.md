# Play Store release

Draft listing under the working name **BackRow**. The name is not final and the app itself still says BitChat.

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
> - See which classmates are in range
> - Chat one to one or in study groups
> - Share photos, videos, audio and files with people in range
> - Add a classmate by scanning their code
> - Out of range? Texts go encrypted over the internet, or through phones in between
> - Post a status that disappears after 24 hours
> - Remove or block anyone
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

The screens are the app's real Compose screens with sample data, except that "BitChat" was replaced by "BackRow". After the rename, make them again:

```bash
SHOTS=/tmp/shots ./gradlew :app:testDebugUnitTest --tests '*StoreShotsTest'
```

Copy the pictures used in `source/build.js` to `source/screens`, then run `node play-store/source/build.js`. The name and tagline are at the top of that file.

## Before release

Must do:

- [ ] Choose the name, check it in a trademark search, then rename the app. The application id can never change after the first upload, so drop `bitchat` from it too. The link scheme `bitchat-friend://` also carries the old name.
- [ ] Replace the launcher icon, which is still Android Studio's default.
- [ ] Target API 36. The app targets 35, and Play has required 36 for new apps since 31 August 2026.
- [ ] Report a person or message from inside the app. Blocking exists, reporting doesn't.
- [ ] Terms of use that people accept before they can post.
- [ ] Public web pages: privacy policy and child safety standards, with a contact address.
- [ ] Make it a chat for people who know each other: show yourself only to friends and classmates by default, join a class by code, and stop broadcasting age. Otherwise Play may treat it as anonymous or random chat, which has to shut out minors.
- [ ] Release signing with Play App Signing, and an app bundle.
- [ ] Play Console forms: data safety, content rating, target audience, foreground service (with a video).
- [ ] Test discovery, groups and background mode on real phones in a real classroom.

Then: closed test with 12 testers for 14 days in a row (personal accounts created after 13 November 2023), apply for production, release.
