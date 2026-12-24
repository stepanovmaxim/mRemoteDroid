# mRemoteDroid

**English** | [Русский](README.ru.md)

An RDP, SSH and VNC connection manager for Android in the spirit of [mRemoteNG](https://github.com/mRemoteNG/mRemoteNG), with a **built-in FreeRDP engine, its own SSH terminal and its own VNC client**. Sessions open right in the app, no third-party clients needed.

**Download:** [Google Play](https://play.google.com/store/apps/details?id=com.mremotedroid.app) · [APK from GitHub Releases](https://github.com/stepanovmaxim/mRemoteDroid/releases/latest)

## Features

### Protocols

- 🖥️ **Built-in RDP** (FreeRDP 3.35 + OpenSSL 3.5 LTS): full-screen sessions, landscape resolution matched to the screen, fit-to-screen in portrait, pinch zoom.
- 💻 **SSH**: terminal (xterm-256color, colors, copy and paste, pinch to change the text size), a key panel with Esc/Tab/Ctrl/Alt/arrows, F1–F12, symbols and Ctrl combinations, sign-in by password, keyboard-interactive or key (OpenSSH/PEM: Ed25519, ECDSA, RSA, including passphrase-protected keys), host key verification (the key is remembered and you are warned if it changes).
- 🖼️ **VNC**: own RFB client (3.3–3.8), VNC password, VeNCrypt with TLS (X509None/Vnc/Plain), Apple Remote Desktop; ZRLE, Hextile, RRE, CopyRect and Raw encodings; the same touch gestures as in RDP, pinch zoom; Ctrl+Alt+Del, Win, F1–F12, sending the clipboard to the server.

### Sessions

- ✋ **Touch control**: tap to click, double tap to double-click, long press for right click, long press and move to drag, two fingers for the mouse wheel (the content follows your fingers). In mouse pointer mode the screen works as a touchpad: a finger anywhere moves the pointer, which reaches every corner, and clicks happen at the pointer.
- ⌨️ **Keyboard**: Unicode input (Cyrillic and Latin regardless of the server's keyboard layout), Backspace/Enter, a key panel above the keyboard with Esc/Tab/Ctrl/Alt/Shift/Win, navigation and function keys, digits and key combinations. A physical keyboard (tablets, Samsung DeX) works with its shortcuts, arrows and function keys. Long-press the floating button to show or hide the keyboard.
- 🔘 **Floating session button** (draggable, its place is remembered): a tap opens a ring with the keyboard, mouse pointer and function keys one tap away, and a menu with rotation, scale, fit to screen, back to the connection list and disconnect.
- 🗔 **Several sessions at once** (up to 5): each session is a separate window with its own card in Recents. Switch through Recents, the connection list (open sessions are marked green, a tap returns to the session without reconnecting) or the notification. The server stops sending the picture to minimized sessions (Suppress Output), which saves traffic and battery. Swiping the card away closes the session.
- 🖥️ **Dynamic resolution** (as in mstsc): when the window changes (Samsung DeX, split screen, rotation), the server adjusts the desktop resolution to it. Uses the Display Control channel, Windows 8.1 / Server 2012 R2 and later; on older servers the picture is simply scaled.
- 🔍 **Desktop scale**: automatic by screen density (foldables, tablets) or set manually to 100–250% in the session menu and the main menu, applied on the fly (Windows 8.1 / Server 2012 R2 and later).
- 🔄 **Own session rotation setting**: auto, landscape or portrait. Auto follows the sensor even when system auto-rotation is off; the choice is remembered.
- 🔋 **Sessions survive a switched-off screen**: a foreground service with a notification showing the connected host or the number of open sessions.
- ♻️ **Reconnecting**: an RDP session reconnects by itself after a network drop; SSH, VNC and SFTP windows offer "Connect again".
- 🔊 **Sound**: on the device, on the server or off, for each connection.
- 📁 **Shared folder**: the server sees the app's "mRemoteDroid" folder as a drive; on the phone it opens from the menu or in the Files app. No all-files access permission is required.

### Connection management

- 🗂️ **Tree of folders and connections** with search and sorting; nested folders, renaming, moving connections and folders.
- 📥📤 **Import and export of mRemoteNG `confCons.xml`** (≥1.76, AES-GCM/PBKDF2; default file password `mR3m`), with passwords decrypted and encrypted.
- 📄 **Import of `.rdp`, RDCMan `.rdg` and CSV** (the host column is required); `.rdp` files can be opened from other apps. Passwords in `.rdp` and `.rdg` files are protected by Windows (DPAPI) and are not transferred; drive redirection settings from these files are not applied.
- 🔑 **Saved logins**: one login and password for many servers or a whole folder, changed in one place.
- 📌 **Shortcuts** to connections on the home screen; recent connections in the list and in the app icon menu.
- 🟢 **Server availability**: a dot next to the connection shows whether the port responds (the SSH server for a tunnel, the gateway for RD Gateway); can be turned off in the menu.
- ⏻ **Wake-on-LAN**: a MAC address in the connection (imported from mRemoteNG) and a wake command in the connection menu.

### SSH tools

- 📁 **Files over SFTP**: browse folders on the server, download and upload files and whole folders (with confirmation before replacing), create folders, rename, delete; transfer progress and cancellation; works through a jump host too. Open it with "Files (SFTP)" in the SSH connection menu.
- ⚡ **Snippets**: saved commands (menu → "Snippets" or the ⚡ button in the terminal), sent to the terminal with one tap, with or without Enter.
- 🔑 **SSH key generation** in the app: Ed25519, ECDSA P-256, RSA 3072. The public key can be copied or shared, and shown again for a saved key.
- 🔐 **SSH tunnels**: any RDP, VNC or SSH connection can go through an SSH server from your list (jump host / bastion). The tunnel opens on connect, closes with the session and reconnects by itself after a drop. mRemoteNG's `SSHTunnelConnectionName` field in confCons.xml is imported and exported.
- 🔀 **SSH port forwarding**: `L 8080:intranet:80`, `R 9000:localhost:22`, `D 1080` (SOCKS 4/4a/5); local ports listen on 127.0.0.1 only.

### Security and compatibility

- 🔐 **Passwords** are encrypted with AES-256/GCM using a key from Android Keystore; biometric unlock is optional.
- 📜 **Server certificates** (RDP and VNC): an unknown certificate is shown once with its fingerprint and remembered, and you are warned if it changes. The check can be turned off in Settings if many of your servers have invalid certificates.
- 💾 **Encrypted backup** of everything in one password-protected file: connections, passwords, SSH keys, saved logins, snippets, known servers and settings.
- 🌉 **RD Gateway** with a separate gateway login.
- 🏛️ **Older servers**: Windows Server 2008 / 2008 R2 (TLS 1.0, SHA1 certificates, RDP Security with RC4); newer servers still use TLS 1.2/1.3 and NLA.
- 🌐 **7 interface languages**, following the system language: English, Russian, German, Spanish, French, Italian, Chinese (on Android 13+ the language can be set for the app separately).
- ℹ️ **About screen**: version, links to the source code and the privacy policy, open-source licenses.

## Screenshots

| Tree | Connection | Session (demo) | Session menu |
|---|---|---|---|
| ![tree](docs/05-tree.png) | ![edit](docs/03-edit-filled.png) | ![session](docs/14-demo-session.png) | ![menu](docs/17-demo-menu.png) |

## Licenses and privacy

- mRemoteDroid is licensed under the [Apache License 2.0](LICENSE). The exceptions are third-party parts, which keep their own licenses: the FreeRDP Android client in `freeRDPCore/` is MPL 2.0, including the changes made to it here.
- Third-party components and their licenses: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) (FreeRDP: Apache 2.0 / MPL 2.0, OpenSSL: Apache 2.0, cJSON: MIT, Jetpack/Kotlin: Apache 2.0).
- Privacy policy: [PRIVACY.md](PRIVACY.md). The app collects nothing.
- mRemoteDroid is an independent project. It is not affiliated with mRemoteNG and contains none of its code; the `confCons.xml` format is supported for compatibility only.
- Google Play texts and Play Console answers: [docs/play-store/](docs/play-store/).

## Tech stack

- Kotlin + Jetpack Compose (Material 3), Room, Navigation Compose, androidx.biometric
- SSH: [JSch](https://github.com/mwiede/jsch) + Bouncy Castle (Ed25519/X25519 on all Android versions), Termux terminal
- `:freeRDPCore` module: the FreeRDP Android client (JNI + session screen), modified for immersive full screen, keyboard/IME, touch and keep-alive
- `minSdk 26`, `targetSdk 36`, ABIs: `arm64-v8a`, `x86_64`

## Project structure

```
app/                         the app (connection tree, import/export, settings)
  launch/EmbeddedRdpLauncher.kt   starts sessions (RDP: freerdp:// → SessionActivity; SSH/VNC: their own windows)
  remote/ssh/                SSH (JSch + terminal), host key verification
  remote/vnc/                VNC: RFB client and screen
terminal/                    Termux terminal (terminal-emulator + terminal-view, Apache 2.0), pty replaced with SSH transport
freeRDPCore/                 FreeRDP Android client
  src/main/cpp/              JNI bridge (built locally with the NDK)
  src/main/jniLibs/<abi>/    prebuilt libfreerdp3/winpr3/freerdp-client3/ssl/crypto/cjson + include/
.github/workflows/build-freerdp.yml   builds the FreeRDP native libraries on Linux (Release)
```

## Building

You need Android Studio (JBR 17+), Android SDK 36, NDK `27.2.12479018` and CMake `3.22.1`.

```bash
./gradlew assembleRelease
```

This produces one APK per ABI (`app-arm64-v8a-release.apk` for phones) and a universal one.

For Google Play, build an app bundle: `./gradlew bundleRelease` → `app-release.aab` (the ABI split is turned off automatically in this case).

**Release signing** uses a local `keystore.properties` (not in git):

```properties
storeFile=keystore/release.jks
storePassword=...
keyAlias=mremotedroid
keyPassword=...
```

Without it the release build is unsigned. Signature schemes: v2 + v3.

**The FreeRDP native libraries** are built in GitHub Actions, not on Windows: run the *Build FreeRDP Android libs* workflow, download the `freerdp-jnilibs` artifact and put the `.so` files and `include/` into `freeRDPCore/src/main/jniLibs/<abi>/` (it is worth stripping the `.so` files with `llvm-strip --strip-debug`).

## Debugging

The debug build can open a demo session without a server (the whole session UI; input is written to logcat as `LibFreeRDP: demo ...`):

```bash
adb shell am start -a android.intent.action.VIEW -d freerdp://demo.local -n com.mremotedroid.app.debug/com.freerdp.freerdpcore.presentation.SessionActivity
```

If a connection fails, capture the FreeRDP log like this:

```bash
adb logcat -s FreeRDP:* GlobalApp:* com.freerdp.*:*
```

## Version history

- **1.10.0**: quick buttons in RDP sessions: a tap on the floating button opens a ring with the keyboard, mouse pointer, function keys and session menu, what is switched on is highlighted, and the ring stays open until the next tap. The place of the button and the open ring are remembered. Fixed: the Back button could send Alt+F4 to the server and close a window there; the mouse pointer appeared over the open key panel.
- **1.9.0**: RDP and VNC server certificates are checked: an unknown one is shown once and remembered, a changed one causes a warning; the check can be turned off in the new Settings screen. RDP reconnects by itself after a network drop; "Connect again" for SSH, VNC and SFTP. Encrypted backup of connections, passwords, SSH keys, snippets and settings. Folders can be nested, renamed and moved, connections can be moved. SFTP copies whole folders. The sort order is remembered; the screen can be kept on during sessions. The biometric lock now also protects export, backup and its own switch. FreeRDP 3.35 and OpenSSL 3.5 LTS. Fixed: with a physical keyboard, Ctrl/Alt/Win shortcuts, arrows, Esc and function keys did not reach an RDP server; the SFTP progress bar stayed after an error or cancel, the SFTP connection dropped while choosing a file, crashes related to the clipboard and a mouse; clipboard text no longer gets into the system log.
- **1.8.0**: new key panel in RDP, SSH and VNC sessions: one even row above the keyboard that expands into navigation keys, F1–F12, digits or symbols, and key combinations (Ctrl+Alt+Del, Alt+Tab, Win+R...). Ctrl/Alt/Shift/Win: one tap for the next key, a second tap locks, a third releases; arrows and Backspace repeat while held. Fixed: PrtSc sent the wrong key in RDP, a locked modifier stayed pressed on the server after the keyboard was closed.
- **1.7.9**: a "Rate the app" item in the menu and on the About screen opens the Google Play page; the one-time Google Play rating dialog now appears only after 10 sessions over at least a week, and never again after that.
- **1.7.8**: the Esc/Shift/Ctrl/Win/Alt row now sits above the keyboard instead of at the top of the screen and no longer covers the top of the desktop.
- **1.7.7**: two fingers act as the mouse wheel, scrolling where the fingers are (or at the mouse pointer), and the content follows the fingers; a two-finger tap no longer right-clicks. The wheel of a real mouse also scrolls where the mouse is.
- **1.7.6**: touch without the pointer works as in 1.7.2, and the mouse pointer mode is the touchpad from 1.7.4 (a finger anywhere moves the pointer, it reaches the corners; hold or two-finger tap to right-click at the pointer).
- **1.7.5**: touch control returned to the 1.7.2 behavior: a tap clicks at once, a long press right-clicks on release, a long press with movement drags, a two-finger tap right-clicks; the previous mouse pointer is back.
- **1.7.4**: right click only by holding one finger (a two-finger tap no longer presses the right button), as in the Microsoft client.
- **1.7.3**: touchpad-style pointer mode (the pointer moves from anywhere on the screen and reaches the corners, clicks happen at the pointer); right click fires immediately on hold; drag by tapping, then touching and moving.
- **1.7.2**: right click by long press or immediately by a two-finger tap (RDP and VNC); the mouse pointer reaches the screen edges and its circle no longer leaves the screen.
- **1.7.1**: in landscape the RDP session menu is laid out in two columns when it does not fit.
- **1.7.0**: files over SFTP, snippets, SSH key generation; session windows moved to standard edge-to-edge (Google Play recommendations for Android 15).
- **1.6.1**: fixed a crash when closing an RDP session while it was connecting and a crash on 32-bit phones (the app now installs on 64-bit devices only).
- **1.6.0**: SSH tunnels and jump hosts for RDP/VNC/SSH, port forwarding (L/R/D), server availability indicator, Wake-on-LAN, Google Play review prompt.
- **1.5.0**: SSH (built-in terminal, password or key sign-in, host key verification) and VNC (own RFB client, VNC password, TLS, Apple Remote Desktop).
- **1.4.0**: import of `.rdp`, `.rdg` and CSV, saved logins and folder logins, shortcuts and recent connections, sound, shared folder, gateway login; default desktop scale in the main menu. Fixed: connecting through RD Gateway (it used the `/g` option, which this FreeRDP build does not have), the scale being reset when returning to an open Windows session, the keyboard appearing by itself on reconnect.
- **1.3.1**: desktop scale, so the desktop is no longer tiny on dense screens (foldables, tablets); a "Scale" menu item; on large screens the desktop follows the window in portrait too.
- **1.3.0**: dynamic resolution, the desktop adapts to the window size (Samsung DeX, split screen, rotation).
- **1.2.0**: interface in 7 languages, About screen with licenses, privacy policy, app data excluded from device-to-device transfer.
- **1.1.1**: native libraries built with 16 KB alignment (a Google Play requirement for Android 15+, NDK r28); the keep-alive service starts as soon as you connect, so the session is protected even if you minimize the app while connecting; AAB build for Google Play.
- **1.1.0**: several sessions at once, a "Connection list" menu item, Suppress Output for minimized sessions; the password is no longer put into the session window's intent (it is passed in memory).
- **1.0.3**: connecting to Windows Server 2008 / 2008 R2 (TLS 1.0 and SHA1 are allowed; OpenSSL 3 rejected them by default).
- **1.0.2**: in-app session auto-rotation, a "Rotation" menu item.
- **1.0.1**: disconnecting manually no longer shows "Connection lost".
- **1.0.0**: built-in RDP only (launching third-party clients removed), R8, v2+v3 signing, APKs per ABI.
