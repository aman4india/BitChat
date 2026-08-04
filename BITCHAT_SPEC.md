# BitChat - Project Specification

## 1. Vision
BitChat is a decentralized, serverless-first messaging application designed for high-resiliency communication. It prioritizes Peer-to-Peer (P2P) connections via Bluetooth and NFC, while seamlessly integrating with Firebase for internet-based messaging.

## 2. Core Features

### 📡 Connectivity (Pure P2P Focus)
- **Offline First:** Designed to work seamlessly without internet or any central server.
- **Protocols:** Bluetooth Classic/BLE for discovery and messaging. NFC for quick "Tap-to-Connect" pairing.
- **Mesh Networking (Bridging):** Support for multi-hop messaging.
    - *Example:* If Device 1 is connected to Device 2, and Device 2 is connected to Device 3, Device 1 can send messages to Device 3 using Device 2 as a bridge.
- **Multiple Connections:** Ability to maintain active links with multiple peers simultaneously to form a local cluster.

### 🌐 Hybrid Messaging
- **Internet Chat:** Firebase integration for messaging when internet is available.
- **Local Persistence:** Room Database stores all messages, profiles, and media locally.
- **Seamless Transition:** Automated switching between P2P and Internet modes based on connectivity.

### 💬 WhatsApp-like Experience
- **Interactive UI:** Bubble-style chat with real-time delivery statuses (Pending, Sent, Delivered, Read).
- **Rich Media Sharing:** Share Photos, Videos, Audio messages, and general Files.
- **Groups:** Create and manage groups that function over both P2P Mesh and Internet.
- **Status Feature:** Share temporary updates (stories) with your contacts.

### 👤 Profile Management
- **Local Identity:** Create a local profile (Name, Age, Photo, About).
- **Profile Picture:** High-quality image support with local caching.

## 3. Technical Stack
- **UI Framework:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Database:** Room
- **Networking:** 
    - Google Nearby Connections API (for Mesh/P2P)
    - Firebase (Auth, Firestore, Storage for Internet)
- **Architecture:** MVVM + Clean Architecture

## 4. UI/UX Modules
- **Setup/Onboarding:** Local profile creation.
- **Settings Page:** 
    - Bluetooth/NFC toggles.
    - Discovery management.
    - Detailed connection info (Signal strength, active bridges, peer list).
- **Chat List:** Integrated dashboard for all P2P and Cloud conversations.
- **Chat Screen:** interactive UI with media picker and voice notes.
- **Status Screen:** WhatsApp-like horizontal/vertical status updates.
