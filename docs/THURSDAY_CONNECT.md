# Thursday Connect — Cross-Device Continuity & Sync Guide

**Thursday Connect** links **Thursday Music (Android)** and the companion **Thursday Music Desktop** client ([desktop-thursdaymusic.vercel.app](https://desktop-thursdaymusic.vercel.app)) over your local Wi-Fi network without a centralized cloud relay.

> **Security notice:** Current local sync traffic uses HTTP (`45970`/`45971`) with incomplete endpoint authentication. Use Thursday Connect only on **trusted private networks** until TLS and mandatory `pair_token` validation ship across both Android and Desktop clients (see [SECURITY_AND_COMPLIANCE.md](SECURITY_AND_COMPLIANCE.md)).

---

## Requirements

- **Thursday Music (Android)** and **Thursday Music Desktop** on the **same Wi-Fi network** (or connected via USB with ADB port forwarding if your router enforces client isolation).
- Local Network / Multicast Discovery enabled (mDNS service `_echomusic._tcp.` — legacy service identifier kept for desktop compatibility).

---

## 1. Pairing Devices (6-Digit Code)

Pairing works in both directions:

### From Android
1. Open **Settings → Thursday Connect** (directly below **Account**).
2. Under **Available Devices**, tap your desktop device.
3. Android shows a **6-digit pairing code** that refreshes every **60 seconds**.
4. Enter that code in the pairing prompt on **Thursday Music Desktop** and click **Pair**.

### From Desktop
1. Open **Settings → Thursday Connect** on Desktop (or pick an unpaired phone in the output picker).
2. Click **Pair** next to your Android device.
3. Enter the displayed 6-digit code in the pairing dialog on Android and tap **Pair**.

To disconnect, choose **Unpair** from **Settings → Thursday Connect** on either device.

---

## 2. What Syncs Automatically

Once paired, Thursday Connect syncs every **5 minutes** in the background (or immediately via **Force Sync**):

| Data Type | Direction | Details |
| --- | --- | --- |
| **Google / YouTube Music Account** | Bidirectional | Transfers active session state so Desktop signs in automatically (skips if already matched). |
| **Local Playlists** | Bidirectional | Merges locally created playlists and tracks deduplicated by `syncId`, title, and `videoId`. |
| **Spotify Playlists** | Android → Desktop | Syncs connected Spotify playlists; tracks resolve via YouTube Music on playback. |
| **Podcast Episode Progress** | Bidirectional | Merges playback positions and completion state, keeping the most recent / furthest progress. |

---

## 3. Playback Handoff & Remote Control

Thursday Connect uses a single active playback device model:

- **From Android:** Tap the audio output control in the player or mini-player and pick your desktop device or **This Phone**.
- **From Desktop:** Click the device output control in the player bar or **Now Playing** to switch playback between Desktop and your paired phone.
- Play/Pause, Seek, Next/Previous, Shuffle, Repeat, Volume, and queue selection mirror across both devices.

---

## 4. Troubleshooting

- **Devices don't appear:** Confirm both devices share the same Wi-Fi subnet and VPNs are disabled.
- **Public / campus Wi-Fi client isolation:** Connect via USB and forward ports:
  ```bash
  adb forward tcp:45870 tcp:45870
  adb reverse tcp:45871 tcp:45871
  ```
- **Spotify playlists missing:** Verify Spotify is connected on Android, then tap **Force Sync**.
