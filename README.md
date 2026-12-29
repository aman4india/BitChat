# BitChat

An Android app for chatting with people around you without internet, and with your friends when they are far away. In range, phones exchange messages directly over Bluetooth and Wi-Fi, using Google's Nearby Connections. Out of range, texts go end-to-end encrypted over public relays. Phones in between can also pass texts on without any internet. There is no account and no BitChat server. Built with Jetpack Compose.

## What it does

- **Finds people in range** and shows them on a radar. BitChat connects to everyone in range at the same time, up to 7 people, and reconnects when someone drops out.
- **Direct chats** with pending, sent, delivered and read marks. A message for someone who can't be reached is stored on your phone and sent when they can, even if you closed the app in between.
- **Friend codes.** Scan a friend's QR code, or open the link they send you, and you can chat without ever having met. Only one of you has to do it.
- **Internet delivery** for texts. Phones swap keys when they first connect over Bluetooth, or through a friend code. After that, a text to someone out of range goes over the internet. It can be switched off in Settings.
- **Bridging** for texts, without internet. If A can't reach C but B is near both, or walks from one to the other, B's phone carries A's text to C.
- **Remove and block.** Both are in a chat's menu. Blocked people are listed under People, where you can unblock them.
- **Background mode.** BitChat stays connected after you close it, shows a permanent "BitChat is on" notification, and starts again with the phone. Turn it off from the notification or in Settings.
- **Photos, videos, audio and files.**
- **Group chats.** Members who are away get your messages when they are back in range, or over the internet. A group introduces its members to each other, so they can write to it even if they never met.
- **Status.** Text posts that disappear after 24 hours, passed to the people you connect to.
- **Offline history.** Profile, people, chats and groups are stored on the phone in Room.

## How internet delivery works

Each phone makes its own key pair. The private key stays on the phone, apart from Android's own encrypted backup. Messages use the open [Nostr](https://github.com/nostr-protocol/nips) formats: NIP-44 encryption inside a NIP-59 gift wrap, sent to several public relays at once (`NostrRelayPool.PUBLIC_RELAYS`). The receiving phone fetches, decrypts and confirms them. Until that confirmation arrives, the message stays in the sender's outbox and is sent again.

Relays can see your internet address and which key a message is for, but not its text or who wrote it. They are run by volunteers and promise nothing about keeping messages.

## How friend codes work

A code or link (`FriendLink`) holds the owner's id, name, public key and a random secret. Whoever opens it stores the key and sends the owner an encrypted request with that secret, over the internet or through phones nearby. The owner's phone accepts a request only if the secret is right, so knowing someone's public key isn't enough to write to them. Until the owner's phone answers, every text carries the secret too, and the request is repeated.

Anyone who gets hold of the link can use it. "Make a new code" replaces the secret, which stops old codes and links from working. The link uses its own scheme, `bitchat-friend://`, because there is no website behind it. Many messengers don't make such links tappable, so BitChat can also find one in a copied message. The scanner works without internet or Google Play services.

## How bridging works

A text for someone out of range is sealed with the same encryption as internet delivery and handed to every BitChat phone nearby (`MessageBridge`). Each one offers it to the phones it meets until one of them is the recipient. A text passes through at most 3 phones and is dropped after 24 hours. The confirmation comes back the same way, or by any other route that works. A text that was never confirmed starts again with a new parcel.

Carriers can't read a text, but they can see which key it is for, and the first one knows whose phone it came from. A phone carries at most 200 texts for others.

## Limits

- You have to meet someone, use their friend code or share a group with them before you can reach them over the internet or through other phones.
- A friend link is only as safe as the way it was sent: someone who can change it on the way could put their own key in it. Scanning the code from your friend's screen avoids that. There is no way yet to compare keys.
- Photos, videos, audio, files and statuses only go to phones in direct range.
- With background mode off, BitChat receives and carries messages only while it is open and for a minute after.
- While a phone sleeps, messages over the internet can be up to about 15 minutes late. Some phones stop background apps anyway, unless BitChat's battery use is set to Unrestricted.
- On Android 10 and 11, finding people nearby after a phone restart needs the app to be opened once.
- Connections in range are accepted automatically, and the first key someone gives you is trusted. Someone close by could pose as a person you haven't met yet, and a group member vouches for the keys of the others. The encryption has not been independently audited, so don't use it for sensitive conversations.
- Blocking recognises a person's id and key. It hides their messages, also in shared groups, but someone who reinstalls BitChat is a new person to it. If they still have your friend code, make a new one. Your texts to shared groups still reach a blocked member, and their phone may still carry sealed texts for you.
- Losing the phone without a backup means losing the key. Friends then have to meet your new phone or use its new code.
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

`TwoPhonesTest` runs two complete copies of the messaging code against each other over a simulated radio, and `InternetDeliveryTest` does the same over a simulated relay. `BridgeTest` checks phones in a line with no internet. `FriendTest` adds people by code, and `FriendLinkAppTest` opens a link in the real app. `RemoveAndBlockTest` checks that every route is shut. `BackgroundTest` starts the real app and its background service. `NostrTest` checks the encryption against the official test vectors and the relay connection against a small local relay. Discovery and transfer speed can only be checked on two real phones.

To save a picture of every screen while testing, set `SHOTS` to a folder:

```bash
SHOTS=/tmp/bitchat-shots ./gradlew :app:testDebugUnitTest --tests '*ScreensTest'
```

## Credits

Set in [Anek Latin](https://github.com/EkType/Anek) by Ek Type, under the SIL Open Font License (`licenses/AnekLatin-OFL.txt`).
