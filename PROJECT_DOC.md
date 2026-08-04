# BitChat Project Documentation

## 1. Project Overview
BitChat is a decentralized, serverless-first messaging application designed for high-resiliency communication. It prioritizes Peer-to-Peer (P2P) connections via Bluetooth and NFC, while seamlessly integrating with Firebase for internet-based messaging.

## 2. Core Features

### 📡 Connectivity (Pure P2P Focus)
- **Bluetooth Chat:** No server required. Purely peer-to-peer.
- **Mesh Networking (Bridging):** Support for multi-hop messaging. (e.g., Device 1 → Device 2 → Device 3, where Device 2 acts as a bridge).
- **Multiple Connections:** Ability to maintain active links with multiple peers simultaneously.
- **NFC Support:** Quick pairing and discovery via device tapping.
- **Seamless Offline Use:** Designed to work perfectly even when there is no internet.

### 🌐 Hybrid Messaging
- **Internet Chat:** Firebase integration for messaging when internet is available.
- **Local Persistence:** Room Database for offline-first message and profile storage.
- **Hybrid Sync:** Seamless transition between P2P and Internet modes based on connectivity.

### 💬 Messaging Experience (WhatsApp-like)
- **Interactive Chat UI:** Modern bubble-based interface with delivery states (Pending, Sent, Delivered, Read).
- **Rich Media Sharing:** Support for Files, Audio, Video, and Images as messages.
- **Group Chats:** Create and manage groups over both P2P and Internet.
- **Status Feature:** Share temporary updates (stories) with your local and cloud contacts.

### 👤 Profile Management
- **Local Profile:** Create a local profile including Name, Age, Photo, and "About".
- **Local Database:** Room DB for local data persistence.

## 3. Technical Stack
- **UI Framework:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Database:** Room
- **Backend:** Firebase (Internet Fallback & Media Storage)
- **Networking:** Google Nearby Connections API (for Mesh P2P) or custom Bluetooth Socket management.

## 4. UI/UX Modules
- **Setup/Onboarding:** Local profile setup.
- **Settings Page:** 
    - Bluetooth/NFC toggles.
    - Discovery management.
    - Detailed connection info (Signal strength, active bridges, peer list).
- **Chat List:** Dashboard for all active local and internet conversations.
- **Chat Screen:** Interactive UI with media picker and voice notes.
- **Status Screen:** WhatsApp-like horizontal/vertical status updates.

## 5. Development Roadmap
1. **Phase 1: Foundation** - Setup Hilt, Room, and Navigation.
2. **Phase 2: Local Profile** - Implement profile creation and persistence.
3. **Phase 3: P2P Connectivity** - Bluetooth discovery, Nearby Connections integration, and Mesh bridging logic.
4. **Phase 4: Messaging UI** - Chat screens, media pickers, and local message storage.
5. **Phase 5: Hybrid Mode** - Integrate Firebase for internet-based fallback.
6. **Phase 6: Advanced Features** - Groups, Status updates, and NFC pairing.
