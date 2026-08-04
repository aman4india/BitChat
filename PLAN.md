# BitChat - Project Plan

## 1. Overview
BitChat is a decentralized, serverless chat application designed for seamless communication. It prioritizes Peer-to-Peer (P2P) connections via Bluetooth and NFC, while also supporting internet-based chat via Firebase for a hybrid experience.

## 2. Core Features
### P2P Connectivity
- **Pure Peer-to-Peer:** Communication without any central server.
- **Bluetooth/NFC Focus:** Main focus on local connectivity for offline use.
- **Mesh Networking:** Multi-hop messaging (Device 1 -> Device 2 -> Device 3 bridging).
- **Multiple Connections:** Connect to multiple devices simultaneously.

### Messaging & Social
- **WhatsApp-like Experience:** Rich, interactive UI for messaging.
- **Media Sharing:** Support for Files, Audio, and Video messages.
- **Group Chats:** Create and manage groups in both P2P and Internet modes.
- **Status Feature:** Share temporary updates with contacts.

### Profile Management
- **Local Profile:** Stored on-device (Name, Age, Photo, About).
- **Profile Picture:** Customizable local profile picture.

### Internet fallback
- **Firebase Integration:** Uses Firebase and local DB for internet-based chat.
- **Seamless Transition:** Move between Bluetooth and Internet chat without friction.

## 3. Technical Stack
- **UI:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Database:** Room (Local Persistence)
- **Networking:** 
    - Nearby Connections API (P2P)
    - Firebase (Cloud)
- **Architecture:** MVVM / Clean Architecture

## 4. Screens & UI Flow
1. **Onboarding/Profile:** Create local profile (Name, Age, Photo).
2. **Main Chat List:** All active P2P and Cloud conversations.
3. **Chat Screen:** Interactive message interface with media attachments.
4. **Settings Page:** 
    - Device connection details.
    - Visibility toggle.
    - Mesh network status.
5. **Status/Stories:** WhatsApp-like status updates.

## 5. Development Roadmap
- **Phase 1:** Setup Hilt, Room, and Navigation.
- **Phase 2:** Implement Local Profile & Settings Page.
- **Phase 3:** Bluetooth Discovery & P2P Connection logic.
- **Phase 4:** Messaging UI & Local Storage.
- **Phase 5:** Mesh Networking (Bridging) logic.
- **Phase 6:** Firebase Integration & Media Sharing.
