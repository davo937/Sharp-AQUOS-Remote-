# Sharp AQUOS Remote (starter)

Native Android starter for the Sharp AQUOS LC-55LE653U. Kotlin + Jetpack Compose; direct TCP control on port 10002.

## Open and run
1. Install Android Studio with Android SDK 35 and JDK 17.
2. Open this folder in Android Studio.
3. Let Gradle sync, then run the `app` configuration on an Android device.
4. Connect the phone to the same LAN as the TV. Enter the TV IP, port, username, and password, then tap Connect.

Defaults are based on the previous Termux setup: `192.168.8.145`, port `10002`, username/password `0000`.

## Current controls
- Manual connect/disconnect
- Volume query and absolute volume setting (0–60)
- Relative volume +/- by querying the actual current volume first
- Power, mute, channel up/down, and input 1–9
- Local command history
- Serialized request/response handling

## Protocol notes
Commands are sent as ASCII with a carriage-return terminator. Implemented command tokens follow the `sharp-aquos-remote-control` source previously used:
- Setup: `RSPW2`
- Volume: `VOLM?`, `VOLMnn`
- Power: `POWR?`, `POWR0`, `POWR1`
- Mute: `MUTE?`, `MUTE1`, `MUTE2`
- Input: `IAVD?`, `IAVDn`
- Channel: `CHUP0`, `CHDW0`

Authentication follows the observed library sequence: wait for a `Login` prompt, send username and password on separate newline-terminated lines, then send `RSPW2` and require an `OK` setup response.

The Sharp protocol's response framing and login handshake have not yet been verified against the physical TV in this Android implementation. The original library handled TCP data events rather than a documented formal framing protocol, so the first on-device test should be connection/setup, then read volume. If setup fails, capture the exact status/error and adjust framing before adding more commands.

## Next steps
1. Verify login/setup and volume query against the TV.
2. Add UDP/local-network discovery (subject to Android nearby-device/local-network permission behavior).
3. Add custom command buttons and macro editor.
4. Research and verify the TV's WIDE/View Mode command mapping, including Dot by Dot, before exposing those options.
5. Add settings persistence and a polished remote layout.
