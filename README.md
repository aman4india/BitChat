# BitChat

An Android app for chatting with people around you without internet. Phones find each other and exchange messages directly over Bluetooth and Wi-Fi, using Google's Nearby Connections. Built with Jetpack Compose.

## What it does

- **Finds people in range** and shows them on a radar. BitChat connects to everyone in range at the same time, up to 7 people, and reconnects when someone drops out.
- **Direct chats** with pending, sent, delivered and read marks. A message for someone who is away is stored on your phone and sent when they are back, even if you closed the app in between.
- **Photos, videos, audio and files.**
- **Group chats.** Each member receives the group from someone who already has it while they are in range of each other. Members who were away get your messages when they are back in range of you.
- **Status.** Text posts that disappear after 24 hours, passed to the people you connect to.
- **Offline history.** Profile, people, chats and groups are stored on the phone in Room.

## Limits

- Messages go only to phones in direct range. They are not relayed through other phones.
- BitChat receives messages only while it is running.
- Connections are accepted automatically and a sender's identity is not verified, so don't use it for sensitive conversations.
- Profile photos stay on your own phone.
- The Firebase code in `InternetMessageSync` is not used for sending. Before turning it on, add Firebase Authentication and Firestore security rules.
- NFC pairing is not implemented.

## Build and test

Open the project in Android Studio, or:

```bash
./gradlew :app:assembleDebug
```

```bash
./gradlew :app:testDebugUnitTest
```

`TwoPhonesTest` runs two complete copies of the messaging code against each other over a simulated radio. Discovery and transfer speed can only be checked on two real phones.

To save a picture of every screen while testing, set `SHOTS` to a folder:

```bash
SHOTS=/tmp/bitchat-shots ./gradlew :app:testDebugUnitTest --tests '*ScreensTest'
```

## Credits

Set in [Anek Latin](https://github.com/EkType/Anek) by Ek Type, under the SIL Open Font License (`licenses/AnekLatin-OFL.txt`).
