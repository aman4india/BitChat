# BitChat - Project Specification

## 1. Overview
BitChat is a decentralized, hybrid messaging application built with Jetpack Compose. It prioritizes Peer-to-Peer (P2P) connectivity via Bluetooth and NFC, allowing seamless communication without a server. It also supports internet-based chat via Firebase for a full "WhatsApp-like" experience.

## 2. Core Features

### A. Connectivity (The Main Focus)
- **Pure Peer-to-Peer:** Direct device-to-device communication using Bluetooth (Classic/BLE).
- **No Server Dependency:** Fully functional in offline environments.
- **NFC Support:** Quick discovery and pairing via device tapping.
- **Mesh Networking (Bridging):** Support for multi-hop messaging.
    - Example: Device 1 connected to Device 2, Device 2 connected to Device 3. Device 1 can message Device 3 using Device 2 as a bridge.
- **Multiple Connections:** Ability to maintain simultaneous active links with multiple peers.

### B. Messaging & Social
- **WhatsApp-like UI:** Highly interactive, bubble-based chat interface.
- **Rich Media Sharing:** Send and receive:
    - 📁 Files (Documents, PDFs)
    - 🎤 Audio Messages
    - 📹 Videos
    - 📸 Photos
- **Group Chats:** Create and manage groups in both P2P Mesh and Internet modes.
- **Status Feature:** Share temporary updates (stories) with your contacts.
- **Delivery States:** Real-time feedback for Pending, Sent, Delivered, and Read statuses.

### C. Profile Management
- **Local Identity:** Create a local profile stored on-device.
- **Details:** Name, Age, About (Bio), and Profile Picture.
- **Privacy:** Profile info is shared locally with peers during discovery.

### D. Hybrid Connectivity
- **Seamless Fallback:** Automatically switches to Firebase for messaging when internet is available.
- **Persistence:** Local database (Room) for message history and offline access.

## 3. Technical Stack
- **UI:** Jetpack Compose (Modern Android Toolkit)
- **Dependency Injection:** Hilt & Dagger
- **Local Database:** Room (for offline-first architecture)
- **Networking:** 
    - Google Nearby Connections API (for Mesh P2P)
    - Firebase (Auth, Firestore, Storage for Internet mode)
- **Architecture:** MVVM + Clean Architecture principles

## 4. UI/UX Modules
1. **Onboarding:** Local profile setup.
2. **Settings Page:** 
    - Bluetooth/NFC visibility controls.
    - Connection details (Signal strength, bridge status, peer list).
3. **Chat Dashboard:** Unified list of P2P and Cloud conversations.
4. **Chat Interface:** interactive UI with media pickers and voice note support.
5. **Status Screen:** Horizontal/Vertical list of status updates.
