# BitChat - Technical Specification

## 1. Project Vision
BitChat is a decentralized, serverless-first messaging application designed to work seamlessly without internet using Bluetooth and NFC. It also supports internet-based chat via Firebase as a fallback. The main goal is high-resiliency communication through P2P mesh networking.

## 2. Core Features

### 📡 Connectivity (Pure P2P)
- **Bluetooth P2P:** Main focus on device-to-device communication without a server.
- **NFC Support:** Quick pairing and connection initiation via device tapping.
- **Mesh Networking (Bridging):** Support for multi-hop messaging. 
  - *Example:* If Device 1 is connected to Device 2, and Device 2 is connected to Device 3, Device 1 can message Device 3 using Device 2 as a bridge.
- **Multiple Connections:** Ability to maintain active links with multiple peers simultaneously.

### 🌐 Hybrid Internet Mode
- **Firebase Integration:** Real-time messaging fallback when internet is available.
- **Sync Logic:** Local database (Room) syncs with Firebase when online.

### 💬 Messaging Experience (WhatsApp-like)
- **Interactive UI:** Bubble-based chat, message timestamps, and delivery statuses.
- **Media Sharing:** Full support for sharing:
  - 📂 Files (Documents, etc.)
  - 🎤 Audio messages
  - 📹 Video messages
  - 📸 Images
- **Group Chats:** Create and manage groups that work over both P2P and Internet.
- **Status Feature:** Share temporary updates (text/image) with contacts.

### 👤 User Profile
- **Local Profile:** Stored on-device; includes:
  - Name
  - Age
  - About
  - Profile Picture
- **Discovery:** Profile info shared locally during P2P discovery.

## 3. Technical Stack
- **UI:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Persistence:** Room Database
- **Networking:**
  - Google Nearby Connections API (P2P Mesh)
  - Firebase Firestore/Realtime Database (Internet)
- **Architecture:** MVVM + Clean Architecture

## 4. UI/UX Plan
- **Onboarding:** Local profile setup.
- **Settings Page:** 
  - Bluetooth/NFC toggle.
  - Device visibility & discovery management.
  - Connection status (Signal strength, Bridges).
- **Main Dashboard:** List of active chats.
- **Chat Screen:** Media attachment bar, interactive messages.
- **Status Screen:** WhatsApp-like horizontal/vertical status updates.
