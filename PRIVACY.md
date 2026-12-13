# Privacy Policy

Last updated: December 13, 2026

Smart Island is designed to run locally on your Android device. This document explains what data the app accesses, what it stores locally, what permissions it declares (including Accessibility and Internet access), and every outbound network host the app can contact.

## What Smart Island Processes On-Device

When you grant the corresponding optional system permissions, Smart Island reads information locally on-device to render the floating pill and cards:

- **Notifications (`NotificationListenerService`)**: app name, package name, title, text, icons/artwork, action labels/intents, category, channel, and media session playback metadata/duration/position. Optional SQLite notification history stores up to your configured retention window and is excluded from cloud backup and device transfer (`res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`).
- **Accessibility Service (`SmartIslandOverlayService`, `res/xml/accessibility_service_config.xml`)**:
  - Draws the island overlay window (`TYPE_ACCESSIBILITY_OVERLAY`) so cards remain visible over apps and the lock screen when enabled.
  - Declares `canRetrieveWindowContent="true"` solely to inspect foreground window context/package for app-exclusion rules, lock screen detection, and notification shade/fullscreen hiding rules — never to log typed passwords, keystrokes, or screen text off-device.
  - Declares `canRequestFilterKeyEvents="true"` solely to support optional features you configure (back-press card dismissal and opt-in replacement of the system volume panel).
- **Local Settings & Secrets**:
  - Island settings are persisted locally in AndroidX DataStore (`smart_island_settings`).
  - Any custom weather provider API key (`weatherCustomKey`) is stored in a dedicated private preferences file (`smart_island_weather_secret.xml`) that is excluded from Android Auto Backup (`res/xml/backup_rules.xml`), Android 12+ Cloud Backup and Device Transfer (`res/xml/data_extraction_rules.xml`), and JSON settings exports.

## Permissions & Outbound Network Access (`INTERNET`)

Smart Island **does** declare `<uses-permission android:name="android.permission.INTERNET" />` in `AndroidManifest.xml`.
The app contains **no** analytics, telemetry, crash-reporting, or advertising SDKs, and **never** uploads notifications, notification history, contacts, messages, or device identifiers.

Every outbound HTTP request is gated by [`NetworkGate`](app/src/main/java/com/agupta07505/smartisland/util/NetworkGate.kt) and obeys both the master **Allow Internet Access** toggle (`allowNetworkChecks`) and an individual per-feature toggle in **Notifications & Privacy**:

| Host | Data Sent | Trigger | Toggle | Default |
| --- | --- | --- | --- | --- |
| `api.github.com` | Unauthenticated HTTPS `GET` (repo releases, contributors, commits, stats) | Opening **About** or **Updates & Downloads**, or tapping check for updates | Allow Internet Access + **GitHub Updates & Repo Info** | On |
| `api.open-meteo.com` | Rounded latitude/longitude (from device GPS/IP, or selected manual city), unit & hourly/current parameter flags | Active Weather/Wind idle widget or weather ticker refresh, or tapping **Refresh now** | Allow Internet Access + **Weather & City Search** (idle widgets default off) | On |
| `geocoding-api.open-meteo.com` | City search query & interface language | Typing & searching a city in Weather **Manual city** settings | Allow Internet Access + **Weather & City Search** | On |
| `air-quality-api.open-meteo.com` | Rounded coordinates | Active Weather widget with AQI readout enabled | Allow Internet Access + **Weather & City Search** | On |
| `lrclib.net` | Active track title, artist, album (if present), and track duration | Expanding the music card while **Synced Song Lyrics** is active | Allow Internet Access + **Online Song Lyrics (Opt-in)** | **Off (Opt-in)** |
| `ipwho.is` | Device/VPN IP address (implicit HTTP connection metadata) | 1) VPN connects with VPN Location enabled; OR 2) Weather `Auto` source fallback when Android location permission is denied & GPS missing | **VPN Exit Location (Opt-in)** for VPN; **Weather & City Search** for Auto-IP weather fallback | **Off (Opt-in)** for VPN; On if Auto weather enabled without GPS |
| `ipapi.co` | VPN exit IP address (fallback only if `ipwho.is` fails) | VPN connects after `ipwho.is` fallback | Allow Internet Access + **VPN Exit Location (Opt-in)** | **Off (Opt-in)** |

**User-configured weather endpoints:** If you manually change the weather provider to **Custom HTTPS server** and supply your own HTTPS URL and optional API key, Smart Island contacts the host you enter (over HTTPS only) using `NetworkPurpose.WeatherForecast`. That endpoint is governed by your custom URL and the **Weather & City Search** toggle.

**External links opened in your browser/apps:** Tapping outward links (such as `github.com`, `telegram.me`, `linkedin.com`, `instagram.com`, or Web Search on `www.google.com`) hands an `ACTION_VIEW` Intent to your browser or chosen app rather than connecting directly inside Smart Island. Placeholder UI example text (`example.com`) is never queried.

## Data Retention & Your Controls

- Disable **Allow Internet Access** in **Notifications & Privacy** to enforce strict offline operation across all features (`NetworkGate` blocks every outbound connection before opening a socket).
- Toggle **GitHub Updates & Repo Info**, **Weather & City Search**, **Online Song Lyrics (Opt-in)**, or **VPN Exit Location (Opt-in)** independently at any time.
- Revoke Accessibility, Overlay, Notification Listener, Location, or Usage Access permissions in Android Settings at any time.
- Clear app storage or uninstall Smart Island to delete all local settings, cached weather, private API key prefs, and SQLite notification history.

## Contact

For privacy questions, open an issue in this repository without sharing private notification content or API credentials.
