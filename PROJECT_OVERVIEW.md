# BitChat - Project Overview

## 1. Vision
BitChat is a decentralized, offline-first communication platform that enables users to chat and share media without relying on a central server. It utilizes Bluetooth and NFC for peer-to-peer (P2P) connectivity and bridges connections to form a mesh network. When internet is available, it seamlessly integrates with Firebase for global reach.

## 2. Key Features

### P2P & Mesh Networking (Primary Focus)
- **Pure P2P:** Direct device-to-device communication using Bluetooth/NFC.
- **No Server Required:** Fully functional in environments with zero internet.
- **Connection Bridging (Mesh):** If Device A is connected to Device B, and Device B is connected to Device C, Device A can communicate with Device C via Device B.
- **Multiple Connections:** Supports simultaneous connections to multiple peers.
- **NFC Integration:** Quick pairing and connection initiation via NFC taps.

### Messaging & Media
- **Rich Messaging:** Text, emojis, and message status (Sent, Delivered, Read).
- **Media Sharing:** Support for high-quality Photos, Videos, Audio messages, and general Files.
- **Offline Storage:** All messages and media are stored locally using Room DB.
- **Internet Chat:** Firebase integration for messaging when both peers are online via the internet.

### Social Features
- **User Profiles:** Local profile creation with Name, Age, About, and Profile Picture.
- **Group Chats:** Create local P2P groups or internet-based groups.
- **Status Updates:** Share temporary status/stories (WhatsApp-like) with connected peers.

### UI & UX
- **Jetpack Compose:** A modern, interactive, and responsive UI.
- **Settings Page:** Comprehensive management of device visibility, discovery, and connection details.
- **Seamless Transition:** Automated switching between P2P and Internet modes based on connectivity.

## 3. Technical Architecture
- **Language:** Kotlin
- **UI:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Persistence:** Room Database
- **Backend/Internet:** Firebase (Auth, Firestore, Storage)
- **Networking:** Google Nearby Connections API / Manual Bluetooth Socket Management

## 4. Roadmap
1. **Foundation:** Hilt, Room, and Navigation setup.
2. **Profile & Onboarding:** Local profile creation and storage.
3. **P2P Discovery & Connection:** Implementing Bluetooth/NFC discovery logic.
4. **Messaging Core:** Text chat and local persistence.
5. **Mesh Logic:** Implementing the bridging protocol for multi-hop communication.
6. **Media & Groups:** File sharing and group management.
7. **Firebase Integration:** Adding internet-based chat fallback.
8. **Status & Polish:** Adding status updates and UI refinements.
