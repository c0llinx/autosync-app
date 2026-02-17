# AutoSync

A cross-platform-ready file synchronization app (Android first) that syncs selected local folders to Google Drive.

## Platform Constraints

### Android
- **1-5 minute sync intervals**: Use Foreground Service with persistent notification for guaranteed execution
- **>=15 minute sync intervals**: Use WorkManager periodic scheduling (more battery-efficient)
- **Battery optimization**: Users must disable battery optimization for reliable 1-minute sync
- **During active sync**: Always uses Foreground Service to prevent interruption

### iOS (Future)
- **Important**: iOS cannot guarantee 1-minute background sync. BGTaskScheduler is opportunistic.
- iOS version will provide:
  - Near-real-time sync while app is foregrounded
  - Opportunistic background sync tasks via BGTaskScheduler
  - Optional push-triggered sync (if server component exists)

## Features

- **Sync Modes**: Upload-only, Download-only, Two-way sync
- **Sync Intervals**: 1min, 3min, 5min, 15min, 30min, 1hr, daily
- **Conflict Resolution**: Keep both, Prefer local, Prefer remote, Ask user
- **Large File Support**: Resumable uploads for files > 5MB
- **Reliable Execution**: Foreground Service guarantees completion
- **Resume on Failure**: Persistent queue survives app restart

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                        UI Layer                             │
│  (Jetpack Compose: Status, Logs, Settings, Permissions)     │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                   Platform Layer (Android)                  │
│  SyncForegroundService │ SyncWorker │ SyncScheduler         │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│              Core Sync Engine (Platform-Agnostic)           │
│  SyncCoordinator │ ChangeDetector │ ConflictResolver        │
│  RetryManager │ SyncStateStore                              │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                    Storage Adapters                         │
│  LocalFileAdapter (SAF) │ DriveAdapter (Drive API v3)       │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                    Data Layer                               │
│  Room Database (queue, state) │ DataStore (preferences)     │
└─────────────────────────────────────────────────────────────┘
```

## Module Structure

```
autosync-app/
├── app/                          # Android app module
│   ├── ui/                       # Compose screens
│   ├── service/                  # SyncForegroundService
│   ├── worker/                   # SyncWorker (WorkManager)
│   ├── scheduler/                # SyncScheduler
│   └── receiver/                 # BootReceiver
│
├── core/                         # Platform-agnostic sync engine
│   ├── sync/                     # SyncCoordinator, ChangeDetector, ConflictResolver
│   ├── retry/                    # RetryManager
│   ├── logging/                  # SyncLogger interface
│   ├── adapter/                  # StorageAdapter interface
│   └── model/                    # Domain models
│
├── adapter-local/                # Android SAF adapter
│   └── LocalFileAdapter.kt
│
├── adapter-drive/                # Google Drive adapter
│   ├── DriveAdapter.kt
│   └── ResumableUploader.kt
│
└── data/                         # Room + DataStore
    ├── database/                 # Entities, DAOs, Database
    ├── preferences/              # SyncPreferences
    └── repository/               # SyncStateStoreImpl
```

## Scheduling Strategy

| Interval | Method | Battery Impact |
|----------|--------|----------------|
| 1 min | Foreground Service + Ticker | High |
| 3 min | Foreground Service + Ticker | High |
| 5 min | Foreground Service + Ticker | Medium |
| 15+ min | WorkManager Periodic | Low |

### Reliability Modes

1. **Reliable Mode** (default for 1-5 min intervals)
   - Uses Foreground Service with persistent notification
   - Internal ticker triggers sync at configured interval
   - Keeps running until sync queue is empty
   - Higher battery usage

2. **Battery-Friendly Mode** (default for 15+ min intervals)
   - Uses WorkManager for scheduling
   - Sync timing is opportunistic (OS may batch/delay)
   - Lower battery usage
   - Still uses Foreground Service during active sync

## Sync Queue

Operations are persisted to Room database:
- Survives app restart
- Priority-based execution (creates → updates → deletes)
- Resume support for interrupted large file uploads
- Retry with exponential backoff

## Conflict Resolution

For two-way sync:
1. **KEEP_BOTH**: Renames conflicting file with timestamp suffix
2. **PREFER_LOCAL**: Local version overwrites remote
3. **PREFER_REMOTE**: Remote version overwrites local
4. **ASK_USER**: Queues conflict for user decision

## Permissions

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
```

## Battery Optimization

For best reliability with 1-minute sync intervals:
1. User must set app battery usage to "Unrestricted"
2. Disable battery optimization for the app
3. The app will prompt user to do this

## iOS Portability Plan

The `core` module is designed for Kotlin Multiplatform:

### Interfaces to Implement (iOS)

```swift
// ILocalFileSystem - iOS FileManager implementation
class IOSLocalFileAdapter: StorageAdapter {
    // Uses iOS FileManager API
    // Handles security-scoped bookmarks for folder access
}

// IRemoteDrive - Google Drive iOS SDK
class IOSDriveAdapter: StorageAdapter {
    // Uses Google Drive iOS SDK
    // Handles OAuth via GTMAppAuth
}

// Scheduler - iOS BGTaskScheduler
class IOSSyncScheduler {
    // Uses BGAppRefreshTask for opportunistic background sync
    // Uses BGProcessingTask for longer syncs
    // Foreground sync when app is active
}
```

### iOS Limitations
- Cannot guarantee 1-minute background sync (iOS limitation)
- Background sync is opportunistic (system decides when)
- Best-effort timing, not guaranteed intervals
- Consider push notifications for real-time sync

### iOS Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                    SwiftUI Layer                            │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                 iOS Platform Layer                          │
│  BGTaskScheduler │ FileManager │ GTMAppAuth                 │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│              Core Sync Engine (Shared KMP)                  │
│  (Same as Android - compiled to iOS framework)              │
└─────────────────────────────────────────────────────────────┘
```

## Prerequisites

- **Java Development Kit (JDK)**: JDK 17 or higher
- **Android Studio**: Arctic Fox or newer (recommended)
- **Android SDK**: API 34 (Android 14) or higher
- **Google Cloud Console**: OAuth credentials for Google Drive API

## Google Cloud Setup

Before running the app, you need to configure Google Drive API access:

### 1. Create a Google Cloud Project

1. Go to [Google Cloud Console](https://console.cloud.google.com/)
2. Create a new project or select an existing one
3. Enable the **Google Drive API**:
   - Navigate to **APIs & Services** → **Library**
   - Search for "Google Drive API"
   - Click **Enable**

### 2. Configure OAuth Consent Screen

1. Go to **APIs & Services** → **OAuth consent screen**
2. Choose **External** (unless you have a Google Workspace)
3. Fill in the required fields:
   - App name: `AutoSync` (or your preferred name)
   - User support email: Your email
   - Developer contact: Your email
4. Add scopes:
   - `.../auth/drive.file` (View and manage Google Drive files created by this app)
5. Add test users (your Gmail account for testing)
6. Save and continue

### 3. Create OAuth 2.0 Client ID

1. Go to **APIs & Services** → **Credentials**
2. Click **Create Credentials** → **OAuth client ID**
3. Choose **Android** as application type
4. Enter the following details:
   - **Package name**: `com.autosync.app`
   - **SHA-1 certificate fingerprint**: Get this from your debug keystore (see below)

#### Get Your Debug SHA-1 Fingerprint:

```bash
# Navigate to your project directory
cd /path/to/autosync-app

# Get SHA-1 from debug keystore
./gradlew signingReport

# Look for the SHA1 line under Variant: debug
# Example output:
# SHA1: A1:B2:C3:D4:E5:F6:G7:H8:I9:J0:K1:L2:M3:N4:O5:P6:Q7:R8:S9:T0
```

5. Copy the SHA-1 and paste it in Google Cloud Console
6. Click **Create**

**Important**: For production releases, you'll need to add another OAuth client with your release keystore's SHA-1.

## Building the App

### Command Line

```bash
# Clean build
./gradlew clean

# Build debug APK (outputs to app/build/outputs/apk/debug/)
./gradlew :app:assembleDebug

# Build release APK (requires keystore configuration)
./gradlew :app:assembleRelease

# Install debug APK to connected device
./gradlew :app:installDebug

# Run all unit tests
./gradlew test

# Run all instrumented tests (requires emulator/device)
./gradlew connectedAndroidTest

# Check for compilation errors without building
./gradlew :app:compileDebugKotlin
```

### Android Studio

#### Opening the Project

1. Launch **Android Studio**
2. Click **File** → **Open**
3. Navigate to the `autosync-app` folder
4. Click **OK**
5. Wait for Gradle sync to complete

#### Running the App

1. **Connect a device or start an emulator**:
   - Physical device: Enable USB debugging and connect via USB
   - Emulator: Use AVD Manager (Tools → Device Manager)

2. **Select build variant** (optional):
   - Click **Build** → **Select Build Variant**
   - Choose `debug` or `release`

3. **Run the app**:
   - Click the green **Run** button (▶) in the toolbar
   - Or press **Shift + F10** (Windows/Linux) or **Ctrl + R** (Mac)
   - Or right-click `app` module → **Run 'app'**

4. **First-time setup in the app**:
   - Grant storage permissions when prompted
   - Tap **Connect Google Account** and sign in
   - Select a local folder to sync
   - Select or create a Google Drive folder
   - Configure sync settings (mode, interval, etc.)
   - Tap **Start Sync**

#### Building APK in Android Studio

1. **Build debug APK**:
   - Click **Build** → **Build Bundle(s) / APK(s)** → **Build APK(s)**
   - APK location: `app/build/outputs/apk/debug/app-debug.apk`

2. **Build release APK** (for distribution):
   - First, configure signing in `app/build.gradle.kts` or use **Build** → **Generate Signed Bundle/APK**
   - Follow the wizard to create/use a keystore
   - APK location: `app/build/outputs/apk/release/app-release.apk`

#### Viewing Logs

1. Open **Logcat** (bottom toolbar)
2. Filter by package: `com.autosync.app`
3. Useful log tags:
   - `GoogleAuthManager` - Google Sign-In issues
   - `SyncCoordinator` - Sync operations
   - `DriveAdapter` - Google Drive API calls
   - `LocalFileAdapter` - Local storage operations

#### Debugging

1. Set breakpoints by clicking the gutter next to line numbers
2. Click the **Debug** button (🐛) or press **Shift + F9**
3. Use **Debug** window to inspect variables and step through code

## Troubleshooting

### Google Sign-In Fails

**Error**: "Developer error: SHA-1 fingerprint not configured"

**Solution**:
1. Get your SHA-1: `./gradlew signingReport`
2. Add it to Google Cloud Console OAuth client
3. Wait 5-10 minutes for changes to propagate
4. Uninstall and reinstall the app

### Build Fails with KSP Error

**Error**: "Compilation error in KSP"

**Solution**:
```bash
./gradlew clean
./gradlew :app:assembleDebug
```

### Gradle Sync Fails

**Error**: "Could not resolve dependencies"

**Solution**:
1. Check internet connection
2. **File** → **Invalidate Caches** → **Invalidate and Restart**
3. Update Android Studio to latest version
4. Update Gradle: Edit `gradle/libs.versions.toml`

### Files Not Syncing

**Common causes**:
- Battery optimization enabled (disable for reliable sync)
- No network connection
- Google account not signed in
- Permissions not granted
- Sync interval too short (requires battery unrestricted)

**Check logs**:
```bash
adb logcat | grep -i "autosync\|sync"
```

## Technology Stack

- **Language**: Kotlin 1.9+
- **UI**: Jetpack Compose + Material 3
- **DI**: Hilt
- **Async**: Kotlin Coroutines + Flow
- **Database**: Room
- **Preferences**: DataStore
- **Networking**: OkHttp + Google Drive API v3
- **Background**: WorkManager + Foreground Service
- **Testing**: JUnit 5, MockK, Turbine

## Notes

- **1-minute background sync is Android reliable-mode only; iOS cannot guarantee same timing.**
- **User must set battery unrestricted for best reliability on Android.**
- Large file uploads (>5MB) use resumable upload protocol
- Sync queue persists across app restarts
- Network failures trigger automatic retry with exponential backoff
