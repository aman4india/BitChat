# BitChat - Peer-to-Peer Mesh Messaging Application

## Project Overview
BitChat is a decentralized chat application that allows users to communicate without a central server using Bluetooth and NFC. It also supports internet-based chat via Firebase for a hybrid experience.

## Core Requirements

### 1. Peer-to-Peer Connectivity (Offline Mode)
- **Bluetooth P2P:** Use Bluetooth Classic or Bluetooth Low Energy (BLE) for direct device-to-device communication.
- **NFC Support:** Tap-to-connect functionality for quick pairing.
- **Mesh Networking (Multi-hop):** 
    - Implement a bridging mechanism where messages can hop through intermediate devices.
    - *Example:* If Device 1 is connected to Device 2, and Device 2 is connected to Device 3, Device 1 should be able to send a message to Device 3 via Device 2.
- **Multiple Connections:** Support simultaneous connections to multiple devices to form a local cluster.

### 2. Internet Connectivity (Online Mode)
- **Firebase Integration:** Use Firebase Realtime Database or Firestore for messaging when internet is available.
- **Hybrid Sync:** Seamlessly transition between P2P and Internet modes based on connectivity.

### 3. Messaging Features (WhatsApp-like)
- **Interactive UI:** Bubble-style chat interface with real-time status updates (Sending, Sent, Delivered, Read).
- **Rich Media Sharing:** Share files, audio messages, and video messages.
- **Group Chats:** Create and manage groups in both P2P and Internet modes.
- **Status Updates:** Share temporary status (stories) with connected peers.

### 4. User Profile
- **Local Identity:** Create a profile stored in the local database.
- **Profile Details:** Name, Age, Photo (Profile Picture), and "About" section.

### 5. Technical Stack
- **UI:** Jetpack Compose (Modern Android Toolkit).
- **Dependency Injection:** Hilt & Dagger.
- **Database:** Room (for local persistence and offline-first architecture).
- **Backend:** Firebase (Internet-based chat, Auth, and Storage).
- **Language:** Kotlin.

## Architecture
- **MVVM (Model-View-ViewModel):** For clear separation of concerns.
- **Clean Architecture:** Domain, Data, and UI layers.
- **Repository Pattern:** To abstract data sources (Local DB, P2P, Firebase).

## UI/UX Modules
- **Settings Page:** Manage device visibility, discovered peers, and connection details.
- **Chat Dashboard:** List of active conversations (P2P and Cloud).
- **Chat Screen:** Interactive message interface with media attachment support.
- **Profile Setup:** Initial onboarding and profile management.
- **Status Screen:** WhatsApp-like horizontal/vertical status list.
