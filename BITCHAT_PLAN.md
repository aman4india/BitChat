# BitChat - Peer-to-Peer Mesh Networking Chat Application

## 1. Project Overview
BitChat is a decentralized, serverless-first messaging application that allows users to communicate via Bluetooth and NFC. It supports mesh networking to extend range and uses Firebase for internet-based communication when available.

## 2. Core Features
### 📡 Connectivity & Networking
- **Pure Peer-to-Peer (P2P):** Bluetooth Classic/BLE based messaging without a server.
- **Mesh Networking (Bridging):** Support for multi-hop communication (e.g., Device 1 -> Device 2 -> Device 3, where Device 2 acts as a bridge).
- **Multiple Connections:** Ability to maintain simultaneous active links with multiple peers.
- **NFC Support:** Tap-to-connect functionality for quick pairing and discovery.
- **Offline First:** Designed to work seamlessly in environments with no internet.

### 💬 Messaging & Social
- **Rich Interactive UI:** Bubble-style chat interface with real-time status updates (Pending, Sent, Delivered, Read).
- **Media Sharing:** Share files, audio, and video messages.
- **Group Chats:** Create and manage group conversations (P2P Mesh or Firebase).
- **Status Feature:** WhatsApp-like status/stories updates.
- **Internet fallback:** Seamless transition to Firebase when internet is available.

### 👤 Profile Management
- **Local Identity:** Profile stored on-device including Name, Age, Photo, and "About" bio.
- **Hilt & Dagger:** Robust dependency injection for a scalable architecture.
- **Local DB (Room):** Local persistence for chat history and profiles.

## 3. Technical Stack
- **UI:** Jetpack Compose
- **DI:** Hilt & Dagger
- **Database:** Room (Local)
- **Networking:** 
    - Google Nearby Connections API (P2P Mesh)
    - Firebase (Cloud Messaging/Storage)
- **Language:** Kotlin

## 4. Roadmap
- **Phase 1:** Setup Hilt, Room, and Navigation.
- **Phase 2:** Implement Local Profile & Settings UI.
- **Phase 3:** Bluetooth Discovery & P2P Bridging Logic.
- **Phase 4:** Messaging UI & Media Handling.
- **Phase 5:** Firebase Integration & Group Features.
