# BitChat Project Plan

## 1. Overview
BitChat is a decentralized, serverless-first messaging application that allows users to communicate via Bluetooth and NFC. It supports mesh networking to extend range and uses Firebase for internet-based communication when available.

## 2. Key Features
- **Pure P2P Chat**: Bluetooth (Classic/BLE) and NFC based messaging.
- **Mesh Networking**: Device bridging (1 -> 2 -> 3) allowing Device 1 to talk to Device 3 through Device 2.
- **Multiple Connections**: Simultaneous connections to multiple peers.
- **Hybrid Chat**: Seamlessly switches between local P2P and Firebase (Internet).
- **Rich Media**: Support for sharing files, audio, and video messages.
- **WhatsApp-like UI**: Interactive chat, groups, and status/stories feature.
- **Profile Management**: Local profile with name, age, photo, and bio.
- **Settings**: Connection details, discovery management, and mesh status.

## 3. Technical Stack
- **UI**: Jetpack Compose
- **Dependency Injection**: Hilt & Dagger
- **Local Database**: Room (Offline-first persistence)
- **Networking**: 
    - Google Nearby Connections API (Mesh/P2P)
    - Firebase (Cloud Messaging/Storage)
- **Architecture**: MVVM + Clean Architecture

## 4. Implementation Roadmap
### Phase 1: Foundation
- Project setup (Hilt, Room, Navigation).
- Local Profile creation and persistence.
- Main UI scaffolding.

### Phase 2: P2P Connectivity & Settings
- Bluetooth discovery and connection management.
- Settings page for device/connection details.
- NFC pairing implementation.

### Phase 3: Messaging & Mesh
- Messaging protocol over P2P.
- Mesh networking (bridging) logic.
- Group chat functionality.

### Phase 4: Media & Cloud
- File, Audio, Video sharing.
- Firebase integration for internet fallback.
- Status/Stories feature.
