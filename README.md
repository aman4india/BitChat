# BitChat

An Android app for chatting with people around you without internet, and with the people you've met when they are far away. In range, phones exchange messages directly over Bluetooth and Wi-Fi, using Google's Nearby Connections. Out of range, texts go end-to-end encrypted over public relays. There is no account and no BitChat server. Built with Jetpack Compose.

## What it does

- **Finds people in range** and shows them on a radar. BitChat connects to everyone in range at the same time, up to 7 people, and reconnects when someone drops out.
- **Direct chats** with pending, sent, delivered and read marks. A message for someone who can't be reached is stored on your phone and sent when they can, even if you closed the app in between.
- **Internet delivery** for texts. Phones swap keys when they first connect over Bluetooth. After that, a text to someone out of range goes over the internet. It can be switched off in Settings.
- **Photos, videos, audio and files.**
- **Group chats.** Members who are away get your messages when they are back in range, or over the internet. A group introduces its members to each other, so they can write to it even if they never met.
- **Status.** Text posts that disappear after 24 hours, passed to the people you connect to.
- **Offline history.** Profile, people, chats and groups are stored on the phone in Room.

## How internet delivery works

Each phone makes its own key pair. The private key stays on the phone, apart from Android's own encrypted backup. Messages use the open [Nostr](https://github.com/nostr-protocol/nips) formats: NIP-44 encryption inside a NIP-59 gift wrap, sent to several public relays at once (`NostrRelayPool.PUBLIC_RELAYS`). The receiving phone fetches, decrypts and confirms them. Until that confirmation arrives, the message stays in the sender's outbox and is sent again.

Relays can see your internet address and which key a message is for, but not its text or who wrote it. They are run by volunteers and promise nothing about keeping messages.

## Limits

- You have to meet someone, or share a group with them, before you can reach them over the internet.
- Photos, videos, audio, files and statuses only go to phones in direct range. Nothing is passed on through other phones.
- BitChat receives messages only while it is running.
- Connections in range are accepted automatically, and the first key someone gives you is trusted. Someone close by could pose as a person you haven't met yet, and a group member vouches for the keys of the others. The encryption has not been independently audited, so don't use it for sensitive conversations.
- Losing the phone without a backup means losing the key. Friends then have to meet your new phone.
- Profile photos stay on your own phone.
- NFC pairing is not implemented.

## Build and test

Open the project in Android Studio, or:

```bash
./gradlew :app:assembleDebug
```

```bash
./gradlew :app:testDebugUnitTest
```

`TwoPhonesTest` runs two complete copies of the messaging code against each other over a simulated radio, and `InternetDeliveryTest` does the same over a simulated relay. `NostrTest` checks the encryption against the official test vectors and the relay connection against a small local relay. Discovery and transfer speed can only be checked on two real phones.

To save a picture of every screen while testing, set `SHOTS` to a folder:

```bash
SHOTS=/tmp/bitchat-shots ./gradlew :app:testDebugUnitTest --tests '*ScreensTest'
```

## Credits

Set in [Anek Latin](https://github.com/EkType/Anek) by Ek Type, under the SIL Open Font License (`licenses/AnekLatin-OFL.txt`).
