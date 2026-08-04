# BitChat - Pure Peer-to-Peer & Internet Hybrid Chat

## 1. Project Overview
BitChat is a decentralized, serverless-first messaging application designed to work seamlessly without internet using Bluetooth and NFC mesh networking. It also integrates Firebase for internet-based chat, providing a robust hybrid communication experience.

## 2. Core Features

### 📡 Connectivity & Networking
- **Pure Peer-to-Peer (P2P):** Bluetooth (Classic/BLE) and NFC based messaging without any central server.
- **Mesh Networking (Bridging):** 
    - Support for multi-hop communication (e.g., Device 1 ↔ Device 2 ↔ Device 3).
    - Device 2 acts as a bridge, allowing Device 1 to send messages to Device 3.
- **Multiple Connections:** Ability to maintain active links with multiple peers simultaneously.
- **NFC Support:** Tap-to-connect functionality for quick discovery and pairing.
- **Offline Seamless Focus:** The app remains fully functional without an internet connection.

### 💬 Messaging & Social (WhatsApp-like)
- **Interactive UI:** Bubble-style chat interface with real-time status updates (Sending, Sent, Delivered, Read).
- **Multimedia Sharing:** Share files, high-quality images, audio messages, and video messages.
- **Group Chats:** Create and manage groups that function over both P2P mesh and Firebase.
- **Status/Stories:** Share temporary updates with contacts.
- **Internet Chat:** Seamless transition to Firebase when internet is available.

### 👤 Profile Management
- **Local Identity:** Comprehensive local profile including:
    - Name
    - Age
    - Profile Picture
    - "About" bio
- **Persistence:** Local profile data and chat history stored in Room DB.

## 3. Technical Stack
- **UI Framework:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Database:** Room (Offline-first persistence)
- **Networking:** 
    - Google Nearby Connections API (for P2P Mesh)
    - Firebase (Cloud Firestore/Realtime DB & Storage for internet mode)
- **Architecture:** MVVM + Clean Architecture principles

## 4. UI/UX Roadmap
- **Step 1: Onboarding:** User creates their local profile.
- **Step 2: Settings Page:** 
    - Bluetooth/NFC visibility and discovery management.
    - Connection details (Signal strength, Bridge status, active peer list).
- **Step 3: Chat List:** Dashboard for all local and internet conversations.
- **Step 4: Chat Interface:** Rich message interface with media attachments and voice notes.
- **Step 5: Status Screen:** Vertical/Horizontal list of status updates.

## 5. Development Phases
1. **Phase 1:** Setup Hilt, Room, and Navigation.
2. **Phase 2:** Implement Profile & Settings UI.
3. **Phase 3:** Bluetooth Discovery & P2P Bridging Logic.
4. **Phase 4:** Messaging & Media Handling.
5. **Phase 5:** Firebase Integration & Status Feature.
