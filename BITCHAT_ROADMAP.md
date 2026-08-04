# BitChat - Peer-to-Peer Mesh Messaging

BitChat is a decentralized, serverless-first messaging application built with Jetpack Compose. It enables high-resiliency communication using Bluetooth and NFC mesh networking, with a seamless fallback to Firebase for internet-based messaging.

## 🚀 Core Features

### 1. Peer-to-Peer (P2P) Networking (Main Focus)
- **Purely Serverless:** Chat without any internet or central server dependency.
- **Mesh Networking (Bridging):** Support for multi-hop messaging. (e.g., Device 1 → Device 2 → Device 3, where 2 acts as a bridge).
- **Multiple Connections:** Ability to maintain active links with multiple peers simultaneously.
- **NFC Support:** Quick pairing and discovery via device tapping.

### 2. Messaging & Media (WhatsApp-like)
- **Interactive Chat UI:** Modern bubble-based interface with delivery states.
- **Rich Media Sharing:** Support for Files, Audio, Video, and Images.
- **Group Chats:** Create and manage groups over both P2P and Internet.
- **Status/Stories:** Share temporary updates with your local and cloud contacts.

### 3. Profile & Persistence
- **Local Identity:** Create a local profile with Name, Age, Photo, and "About".
- **Local Database:** Room DB for offline-first message and peer persistence.
- **Firebase Sync:** Fallback to cloud messaging and media storage when internet is available.

## 🛠 Tech Stack
- **UI:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Database:** Room (Local)
- **Backend:** Firebase (Internet Fallback)
- **Networking:** Google Nearby Connections API (for Mesh P2P)

## 📋 Roadmap

### Phase 1: Foundation
- [ ] Project setup with Hilt, Room, and Navigation.
- [ ] Local profile creation and persistence.
- [ ] Interactive Settings page for connection management.

### Phase 2: P2P & Mesh Logic
- [ ] Bluetooth discovery and P2P connection management.
- [ ] Implementation of bridging logic for Mesh networking.
- [ ] NFC-based quick pairing.

### Phase 3: Messaging & Media
- [ ] Chat UI implementation with local storage.
- [ ] Rich media handling (Audio/Video/Files).
- [ ] Multi-device group chat logic.

### Phase 4: Internet Fallback & Social
- [ ] Firebase integration for internet-based chat.
- [ ] Status/Stories feature implementation.
- [ ] UI/UX polishing and performance optimization.
