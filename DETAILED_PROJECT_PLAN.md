# BitChat - Peer-to-Peer Mesh Chat Application

## 1. Project Goal
Build a decentralized, serverless-first messaging application using Bluetooth and NFC for P2P communication, with a fallback to internet-based chat via Firebase. The focus is on a seamless offline experience with advanced features like multi-hop mesh networking.

## 2. Core Features

### 📡 Connectivity & Networking
- **Pure P2P (Offline):** Bluetooth Classic/BLE for discovery and messaging. No central server.
- **NFC Integration:** Tap-to-connect pairing for instant P2P setup.
- **Mesh Networking (Bridging):** 
    - Supports multi-hop: Device A -> Device B -> Device C.
    - Device A can send messages to Device C using Device B as a bridge.
- **Multiple Connections:** Ability to maintain multiple simultaneous peer connections.
- **Internet Fallback:** Seamless transition to Firebase when internet is available.

### 💬 Messaging & Social
- **Rich Interactive UI:** Bubble-based chat with delivery states (Sent, Delivered, Read).
- **Media Sharing:** Send/Receive files, audio messages, and video messages.
- **Groups:** Create and manage group chats (P2P Mesh or Firebase).
- **Status/Stories:** Temporary updates shared with contacts (WhatsApp-like).

### 👤 Profile Management
- **Local Identity:** Create a local profile (Name, Age, About, Photo).
- **Local Profile Picture:** Stored on-device and shared with peers.

## 3. Technical Architecture
- **UI Framework:** Jetpack Compose
- **Dependency Injection:** Hilt & Dagger
- **Local Database:** Room (Offline-first persistence for messages, peers, and profiles).
- **Remote Backend:** Firebase (Firestore/Realtime DB for internet chat, Firebase Storage for media).
- **P2P Engine:** Google Nearby Connections API (supports Mesh) or custom Bluetooth Socket management.

## 4. UI/UX Modules
1. **Onboarding:** Local profile setup.
2. **Main Dashboard:** Integrated list of P2P and Cloud chats.
3. **Settings Page:**
    - Device connection status (Signal, Peers).
    - Visibility and discovery controls.
    - Mesh topology view.
4. **Chat Interface:** Full-featured chat with media attachment support.
5. **Status View:** List of recent updates from contacts.

## 5. Development Roadmap
- **Step 1:** Foundation & DI Setup (Hilt, Room).
- **Step 2:** Profile Creation & Local Identity.
- **Step 3:** Bluetooth Discovery & Connection (Settings Page).
- **Step 4:** P2P Messaging & Bridge Logic (Mesh).
- **Step 5:** Media Sharing & Interactive Chat UI.
- **Step 6:** Firebase Integration (Internet Fallback).
- **Step 7:** Groups, Status Updates & Polishing.
