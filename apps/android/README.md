# Android Companion App (`apps/android`)

**Status:** Implemented for **Phase 3** (`DEV-001`–`DEV-015`, `TBD-002`, `ADR-007`).

## Architecture & Safeguards
- **Target Range (`TBD-002`):** Android 10+ (`minSdk 29`) through Android 15 (`targetSdk 35`)
- **Distribution (`ADR-007`):** Private Enterprise APK / Managed Google Play
- **Explicit Permissions Only:** `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_CALL_LOG`, `READ_PHONE_STATE` (zero covert recording or unauthorized permissions)
- **Revocable Security (`EncryptedSharedPreferences`):** Device tokens (`dev_...`) stored locally encrypted via AndroidX `MasterKey` (AES256-GCM); HTTP 401/403 from server immediately clears credentials and displays revocation notice
- **Offline Queue + Idempotent Background Sync:** Room (`pending_call_events`) deduplicates Android call-log entries using deterministic UUIDs and syncs in batches of 50 via WorkManager (`CallSyncWorker`)
- **Honest Capability Disclosure:** Defaults to `Metadata Only (Recording Unavailable)` unless a verified system/dialer integration is present

## Build & Unit Tests
Requires Android SDK Platform 35 and Gradle 8.10.2 (also configured in `.github/workflows/ci.yml`):
```bash
cd apps/android
gradle testDebugUnitTest
```
