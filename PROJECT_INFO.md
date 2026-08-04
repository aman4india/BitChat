# BitChat - Peer-to-Peer & Mesh Networking Chat

## Project Overview
BitChat is a decentralized chat application that allows users to communicate without a central server using Bluetooth and NFC. It supports mesh networking to extend range and uses Firebase for internet-based communication when available.

## Core Features
### 1. Pure P2P Connectivity
- **Bluetooth focus:** Primary communication method for offline use.
- **NFC Support:** Quick pairing and connection initiation via device tapping.
- **Mesh Networking (Bridging):** Support for multi-hop messaging (e.g., Device 1 -> Device 2 -> Device 3, where Device 2 acts as a bridge).
- **Multiple Connections:** Ability to maintain multiple simultaneous peer connections.

### 2. Hybrid Messaging
- **Internet Chat:** Seamless transition to Firebase when internet is available.
- **Local Persistence:** Room Database for offline-first message and profile storage.
- **Rich Media Sharing:** Support for Files, Audio, Video, and Images.

### 3. WhatsApp-like Features
- **Interactive UI:** Bubble-style chat interface with real-time status updates.
- **Group Chats:** Create and manage groups in both P2P and Internet modes.
- **Status Updates:** Share temporary status/stories with connected peers.
- **User Profile:** Local profile with Name, Age, Photo, and "About" section.

## Technical Stack
- **UI:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Database:** Room (for local persistence)
- **Networking:** 
    - Google Nearby Connections API (for P2P Mesh)
    - Firebase (for Internet-based chat)
- **Language:** Kotlin

## Architecture
- **MVVM (Model-View-ViewModel)**
- **Clean Architecture Principles**
- **Repository Pattern**
