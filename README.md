# BitChat - Peer-to-Peer Mesh Chat

BitChat is a decentralized, serverless-first messaging application built with Jetpack Compose. It enables high-resiliency communication using Bluetooth and NFC mesh networking, with a seamless fallback to internet-based chat using Firebase.

## 🚀 Core Features

### 1. Peer-to-Peer (P2P) Networking (Main Focus)
- **Purely Serverless:** Chat without any internet or central server dependency.
- **Mesh Networking (Bridging):** Support for multi-hop messaging. (e.g., Device 1 → Device 2 → Device 3, where Device 2 acts as a bridge).
- **Multiple Connections:** Maintain active links with multiple peers simultaneously.
- **NFC Support:** Quick pairing and discovery via device tapping.
- **Seamless Offline Use:** Designed to work perfectly even when there is no internet.

### 2. Messaging & Media (WhatsApp-like)
- **Interactive Chat UI:** Modern bubble-based interface with delivery states (Pending, Sent, Delivered, Read).
- **Rich Media Sharing:** Support for Files, Audio, Video, and Images as messages.
- **Group Chats:** Create and manage groups over both P2P and Internet.
- **Status Feature:** Share temporary updates (stories) with your local and cloud contacts.

### 3. Profile & Persistence
- **Local Identity:** Create a local profile with Name, Age, Photo, and "About".
- **Local Database:** Room DB for offline-first message and peer persistence.
- **Firebase Sync:** Fallback to cloud messaging and media storage when internet is available.

## 🛠 Tech Stack
- **UI:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Database:** Room (Local Persistence)
- **Backend:** Firebase (Internet Fallback)
- **Networking:** Google Nearby Connections API (for Mesh P2P)

## 📋 Roadmap
- [ ] Phase 1: Foundation (Hilt, Room, Navigation Setup)
- [ ] Phase 2: User Profile & Local Identity
- [ ] Phase 3: P2P Discovery & Mesh Networking logic
- [ ] Phase 4: Chat UI & Media Handling
- [ ] Phase 5: Firebase Integration & Hybrid Mode
- [ ] Phase 6: Status, Groups & NFC
