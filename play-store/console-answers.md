# Play Console answers

Drafts for **BackRow** version 1.0, based on what the code does. You sign these forms, so check each answer. Update them, and the [privacy policy](https://bpsctre.com/apps/backrow/privacy-policy), whenever the app handles data differently. Menu names and questions in Play Console may differ a little.

## Two decisions first

Both make the forms simpler and the review less risky. The answers below describe the app **as it is now**.

1. **"Show me to everyone nearby".** With it on, a phone broadcasts the person's name and description without encryption. That is the only reason to declare Name, and to answer No to "encrypted in transit". It also makes BackRow look more like an app for chatting with strangers.
2. **Location.** BackRow asks for location on every Android version. Google's setup page for Nearby Connections lists precise location only up to Android 12 (API 31). Newer versions have the "nearby devices" permissions instead. Changing this needs a test on real phones.

## Privacy policy

`https://bpsctre.com/apps/backrow/privacy-policy`

## App access

Choose: all functionality is available without special access. There is no login. If there is a field for notes:

> No account or login is needed. Accept the terms, enter any name and allow the permissions. BackRow connects phones directly, so messaging needs two Android phones with BackRow, Bluetooth and Wi-Fi on, a few metres apart. On phone A, start a class. On phone B, join it by scanning the QR code shown on phone A. Messages sent on one phone then appear on the other.

## Ads

No, the app has no ads. **Advertising ID:** No, it isn't used.

## Content rating

Use your contact email. Category: social networking, communication or the closest match.

| Question is about | Answer |
| --- | --- |
| Violence, fear, sexual content, drugs, gambling, bad language made by the app | No |
| People can interact or exchange content | Yes: texts, photos, videos, audio, files and statuses |
| People can block others | Yes |
| People can report others or content | Yes, by email to the developer |
| Chats are moderated | No. There is no server, so messages can't be seen or removed |
| Sharing the user's location with others | No |
| Digital purchases | No |

## Target audience

- Age group: **18 and over** only.
- Appeals to children: **No**. The app is for college students and asks people to confirm they are 18.
- If Play offers to block users it knows are minors, turn it on.

## Child safety standards

Needed for apps in the Social category. Fill it in if Play shows it for Communication.

| Question | Answer |
| --- | --- |
| Published standards | `https://bpsctre.com/apps/backrow/child-safety` |
| Report from inside the app | Yes: hold a message, use a chat's menu, or tap the flag on a status |
| Follows child safety laws and reports abuse material to the authorities | Yes, **only if you will do it** |
| Contact | Your name and `developeramankumar@gmail.com` |

## Data safety

### Overview

| Question | Answer |
| --- | --- |
| Does the app collect or share the data types listed? | Yes |
| Is all collected data encrypted in transit? | **No**, because of the broadcast name. **Yes** if the switch is removed |
| Can people create an account? | No |
| Can people ask for their data to be deleted? | No. The developer holds no copy. Relays are asked to delete messages after about 30 days but don't have to |

### Data types to tick

| Type | Collected | Shared | Temporary only | Required | Purpose | Why |
| --- | --- | --- | --- | --- | --- | --- |
| Personal info: **User IDs** | Yes | Yes | No | Optional | App functionality | Relays see the sender's and receiver's public keys when internet delivery is on |
| Personal info: **Name** | Yes | No | No | Optional | App functionality | Broadcast to phones in range only if the person turns the switch on. Leave out if the switch is removed |
| App info and performance: **Diagnostics** | Yes | No | No | Required | Analytics | Google's Nearby library reports connection speed and reliability, phone model, country, Android build and the app's package name to Google |

Google says people can turn this reporting off in their device settings, but not in BackRow, so "Required" is the careful answer. Check the Nearby entry in Google's SDK documentation before you submit.

### Left out, and why

- **Messages, photos, videos, audio, files:** only the sender and the receiver can read them. Google exempts data that is end-to-end encrypted. Files never go over the internet.
- **Location:** never read, stored or sent. Relays see an internet address but BackRow doesn't use it to find a place.
- **Email address and report text:** the person sends these from their own email app.
- **Contacts, phone number, advertising ID, crash logs:** not used.

## Foreground service

Type: **Connected device** (`FOREGROUND_SERVICE_CONNECTED_DEVICE`). Use case: **Continuous data transfer to an external device**, or enter your own.

**What it does**

> BackRow exchanges messages directly between phones over Bluetooth and Wi-Fi, without internet. The service keeps the connections to nearby phones open after the user closes the app, so they receive messages from classmates and friends in range. A permanent notification says "BackRow is on" and has a "Turn off" button. Users can also turn it off in Settings.

**If it is delayed or interrupted**

> The connections to nearby phones drop at once. Messages sent without internet don't arrive until the user opens the app again, and no notification tells them that a message is waiting.

**Video** (an unlisted YouTube link, about a minute, two phones in one shot if possible):

1. Open BackRow on both phones and show that they are connected.
2. On phone A, open Settings and show that "Keep BackRow running" is on.
3. Leave the app on phone A and pull down the "BackRow is on" notification.
4. Send a message from phone B. Show it arrive on phone A while the app is closed.
5. Tap "Turn off" in the notification and show it disappear.

The manifest also names the **location** service type. BackRow uses it only on Android 10 and 11, where Bluetooth scanning counts as location. If Play asks:

> Android 10 and 11 only allow Bluetooth scanning from a service of the location type. BackRow uses it only to find nearby phones. It never reads, stores or sends the user's position. Newer Android versions don't use this type.

BackRow doesn't ask for background location (`ACCESS_BACKGROUND_LOCATION`). Google can still treat such a service as background location, so this is the likeliest question from a reviewer.

## Everything else

| Form | Answer |
| --- | --- |
| News app | No |
| Government app | No |
| Financial features | None |
| Health features | None |
| Category | Communication |
| Contact email | `developeramankumar@gmail.com` (shown on the listing) |
| Website | `https://bpsctre.com` |

**Release notes for 1.0**

> First version. Chat with classmates nearby without internet, join classes with a code, and share photos and files with people in range.
