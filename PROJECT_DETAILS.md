# BitChat - Technical Specification & Requirements

## Project Goal
Create a decentralized, peer-to-peer (P2P) chat application that works seamlessly without internet using Bluetooth and NFC, while also supporting internet-based chat via Firebase.

## Key Features

### 1. Peer-to-Peer Communication (Primary Focus)
- **Offline First:** Primary focus on working without any server or internet.
- **Protocols:** Use Bluetooth Low Energy (BLE) and Bluetooth Classic. NFC for quick pairing.
- **Mesh Networking:** 
    - Support for multihop messaging.
    - Example: Device A connects to Device B, Device B connects to Device C. Device A should be able to message Device C using Device B as a bridge.
- **Discovery:** Automatic discovery of nearby devices running BitChat.
- **Multiple Connections:** Ability to maintain connections with multiple peers simultaneously.

### 2. Internet Chat (Secondary)
- **Firebase Integration:** Use Firebase for real-time messaging when internet is available.
- **Seamless Transition:** Automatically switch between P2P and Internet modes based on connectivity.

### 3. Messaging Features
- **Rich Media:** Support for Text, Images, Audio, Video, and general File sharing.
- **WhatsApp-like UI:** Familiar and interactive user interface.
- **Group Chats:** Create groups that work over P2P mesh or Internet.
- **Status/Stories:** Share temporary updates with contacts.

### 4. User Profiles
- **Local Profile:** Stored on-device. Includes Name, Age, Photo, and "About" section.
- **Profile Picture:** High-quality image support with local caching.

### 5. Technical Stack
- **Language:** Kotlin
- **UI Framework:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Database:** Room (for persisting chats, profiles, and mesh metadata)
- **Network:** Nearby Connections API (Google) or custom Bluetooth/Wi-Fi Direct implementation.
- **Architecture:** MVVM (Model-View-ViewModel) with Clean Architecture principles.

## UI/UX Plan
- **Setup/Onboarding:** User creates local profile.
- **Main Screen:** List of active chats (P2P & Internet combined).
- **Settings Screen:** 
    - Device visibility toggle.
    - Peer discovery management.
    - Connection details (Signal strength, Bridge status).
- **Chat Screen:** Interactive bubble-based chat with media attachment options.
- **Status Screen:** Vertical/Horizontal list of status updates.

## Data Persistence
- **Room DB Entities:**
    - `User`: Local and discovered peers.
    - `Message`: Text content, media URI, timestamp, sender/receiver, delivery status (P2P/Internet).
    - `Chat`: Group or direct chat metadata.
    - `Status`: Temporary updates.
