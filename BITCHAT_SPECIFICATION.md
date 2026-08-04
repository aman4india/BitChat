# BitChat - Peer-to-Peer Mesh Messaging System

## 1. Project Objective
Create a decentralized, serverless chat application using Bluetooth and NFC for P2P communication, with a fallback to Firebase for internet-based messaging. The core focus is seamless offline operation and multi-hop mesh networking.

## 2. Core Technical Requirements
- **UI Framework:** Jetpack Compose
- **DI:** Hilt & Dagger
- **Local Database:** Room (Offline-first persistence)
- **Networking:**
    - **P2P:** Google Nearby Connections API (supports Bluetooth, Wi-Fi Direct, and BLE).
    - **Internet:** Firebase (Firestore/Realtime DB).
- **Architecture:** MVVM + Clean Architecture.

## 3. Features Spec

### A. Connectivity & Mesh
- **Bluetooth/NFC Pairing:** Tap-to-connect via NFC or scan via Bluetooth.
- **Mesh Networking (Multihop):** 
    - Support for bridging: Device 1 -> Device 2 -> Device 3. 
    - Device 1 can send messages to Device 3 through Device 2.
- **Multiple Connections:** Ability to be connected to multiple peers simultaneously to form a local cluster.

### B. Chat & Media (WhatsApp-like)
- **Interactive UI:** Bubble-style chat with real-time status (Sending, Sent, Delivered, Read).
- **Media Support:** Share images, audio, video, and general files.
- **Groups:** Create local or cloud-synced group chats.
- **Status/Stories:** Temporary updates visible to connected peers.

### C. User Profile
- **Local Identity:** Name, Age, About, and Profile Picture.
- **Privacy:** Data is primarily stored locally; shared with peers during discovery.

### D. Settings & Management
- **Connection Details:** View signal strength, active bridges, and peer list.
- **Visibility Toggle:** Control discovery status.

## 4. Implementation Roadmap
1. **Phase 1: Foundation** - Setup Hilt, Room, and Navigation.
2. **Phase 2: Local Profile** - Implement profile creation and persistence.
3. **Phase 3: P2P Connectivity** - Bluetooth discovery, Nearby Connections integration, and Mesh bridging logic.
4. **Phase 4: Messaging UI** - Chat screens, media pickers, and local message storage.
5. **Phase 5: Hybrid Mode** - Integrate Firebase for internet-based fallback.
6. **Phase 6: Advanced Features** - Groups, Status updates, and NFC pairing.
