# AutoSync App Architecture

## Overview
AutoSync is an Android application that synchronizes files and folders between a local Android folder and Google Drive. The architecture is designed to support iOS in the future via Kotlin Multiplatform.

## Core Requirements
- Sync operations: create, update, rename, move, delete
- Large file support with resumable transfers
- Three sync modes: Upload-only, Download-only, Two-way
- Flexible scheduling: 1min, 3min, 5min, 1hr, daily
- Background execution with foreground service for active syncs
- Conflict resolution for two-way sync

## Architecture Layers

```
┌─────────────────────────────────────────────────────────────┐
│                        UI Layer                             │
│  (Android Compose: Status, Logs, Settings, Permissions)     │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                   Platform Layer (Android)                  │
│  ┌─────────────┐  ┌──────────────┐  ┌──────────────────┐   │
│  │ Foreground  │  │ WorkManager  │  │   Permissions    │   │
│  │  Service    │  │  Scheduler   │  │    Manager       │   │
│  └─────────────┘  └──────────────┘  └──────────────────┘   │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│              Core Sync Engine (KMP-Ready)                   │
│  ┌─────────────┐  ┌──────────────┐  ┌──────────────────┐   │
│  │    Sync     │  │   Conflict   │  │     Change       │   │
│  │ Coordinator │  │   Resolver   │  │    Detector      │   │
│  └─────────────┘  └──────────────┘  └──────────────────┘   │
│  ┌─────────────┐  ┌──────────────┐  ┌──────────────────┐   │
│  │   Queue     │  │    Retry     │  │      State       │   │
│  │  Manager    │  │   Manager    │  │    Tracker       │   │
│  └─────────────┘  └──────────────┘  └──────────────────┘   │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                    Storage Adapters                         │
│  ┌──────────────────────┐    ┌──────────────────────────┐  │
│  │  LocalFileAdapter    │    │   GoogleDriveAdapter     │  │
│  │  (Android SAF/File)  │    │   (Drive API v3)         │  │
│  └──────────────────────┘    └──────────────────────────┘  │
└─────────────────────────────────────────────────────────────┘
                              │
┌─────────────────────────────────────────────────────────────┐
│                    Data Layer                               │
│  ┌──────────────────────┐    ┌──────────────────────────┐  │
│  │   Room Database      │    │   DataStore Preferences  │  │
│  │ (Sync state, queue)  │    │   (Settings, tokens)     │  │
│  └──────────────────────┘    └──────────────────────────┘  │
└─────────────────────────────────────────────────────────────┘
```

## Module Structure

```
autosync-app/
├── app/                          # Android app module
│   ├── src/main/
│   │   ├── java/.../autosync/
│   │   │   ├── ui/               # Compose UI
│   │   │   ├── service/          # Foreground service
│   │   │   ├── worker/           # WorkManager workers
│   │   │   └── di/               # Dependency injection
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
│
├── core/                         # KMP-ready core module
│   ├── sync/                     # Sync engine
│   │   ├── SyncCoordinator.kt
│   │   ├── ChangeDetector.kt
│   │   ├── ConflictResolver.kt
│   │   └── SyncOperation.kt
│   ├── queue/                    # Operation queue
│   │   ├── SyncQueue.kt
│   │   └── QueuePersistence.kt
│   ├── retry/                    # Retry with backoff
│   │   └── RetryManager.kt
│   └── model/                    # Domain models
│       ├── SyncItem.kt
│       ├── SyncState.kt
│       └── SyncConfig.kt
│
├── adapter-local/                # Local filesystem adapter
│   └── LocalFileAdapter.kt
│
├── adapter-drive/                # Google Drive adapter
│   ├── DriveAdapter.kt
│   └── ResumableUploader.kt
│
└── data/                         # Data persistence
    ├── database/                 # Room database
    └── preferences/              # DataStore
```

## Key Components

### 1. SyncCoordinator
Central orchestrator that:
- Compares local and remote states
- Generates sync operations
- Manages operation queue
- Handles sync lifecycle (start, pause, resume, cancel)

### 2. ChangeDetector
Detects changes by:
- Comparing file metadata (size, modified time, hash)
- Tracking rename/move via file ID (inode on local, fileId on Drive)
- Maintaining last-known state in database

### 3. ConflictResolver
Handles two-way sync conflicts with strategies:
- `KEEP_BOTH`: Rename conflicting file with suffix
- `PREFER_LOCAL`: Local version wins
- `PREFER_REMOTE`: Remote version wins
- `ASK_USER`: Queue for user decision

### 4. StorageAdapter Interface
```kotlin
interface StorageAdapter {
    suspend fun listFiles(path: String): List<FileMetadata>
    suspend fun getFile(path: String): FileMetadata?
    suspend fun readFile(path: String): Flow<ByteArray>
    suspend fun writeFile(path: String, data: Flow<ByteArray>, resume: ResumeToken?): ResumeToken?
    suspend fun deleteFile(path: String)
    suspend fun moveFile(from: String, to: String)
    suspend fun createFolder(path: String)
    suspend fun getChanges(since: ChangeToken?): ChangeSet
}
```

### 5. SyncQueue
Persistent operation queue:
- Operations survive app restart
- Priority-based execution
- Chunk-based progress tracking for large files

### 6. RetryManager
Exponential backoff with:
- Configurable max retries
- Network-aware retry triggers
- Per-operation retry state

## Sync Flow

```
1. Scheduler triggers sync (WorkManager or ForegroundService)
2. SyncCoordinator fetches current state from both adapters
3. ChangeDetector compares states, generates operations
4. ConflictResolver handles any conflicts
5. Operations queued with priority (deletes last)
6. Queue executes operations with retry/resume support
7. State updated in database
8. UI notified of completion/errors
```

## Scheduling Strategy

| Interval | Method | Rationale |
|----------|--------|-----------|
| 1 min | Foreground Service + Handler | Reliable, battery-intensive |
| 3 min | Foreground Service + Handler | Reliable, battery-intensive |
| 5 min | Foreground Service + Handler | Reliable, moderate battery |
| 1 hr | WorkManager PeriodicWork | Battery-friendly |
| Daily | WorkManager PeriodicWork | Battery-friendly |

**Mode Selection:**
- Reliable Mode: Always uses ForegroundService during sync execution
- Battery-Friendly Mode: Uses WorkManager for scheduling, but still uses ForegroundService during actual sync to prevent interruption

## Data Models

### FileMetadata
```kotlin
data class FileMetadata(
    val id: String,           // Unique ID (inode or Drive fileId)
    val path: String,         // Relative path from sync root
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Instant,
    val hash: String?,        // MD5 or SHA256 for content comparison
)
```

### SyncOperation
```kotlin
sealed class SyncOperation {
    data class Create(val item: FileMetadata, val direction: Direction)
    data class Update(val item: FileMetadata, val direction: Direction)
    data class Delete(val path: String, val direction: Direction)
    data class Move(val from: String, val to: String, val direction: Direction)
}

enum class Direction { LOCAL_TO_REMOTE, REMOTE_TO_LOCAL }
```

### SyncState
```kotlin
data class SyncState(
    val status: SyncStatus,
    val lastSyncTime: Instant?,
    val nextSyncTime: Instant?,
    val currentOperation: String?,
    val progress: Float,        // 0.0 - 1.0
    val queuedOperations: Int,
    val completedOperations: Int,
    val errors: List<SyncError>,
)

enum class SyncStatus {
    IDLE, SYNCING, PAUSED, ERROR, WAITING_FOR_NETWORK
}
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

## Permissions Required

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />
<uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
```

## Future: iOS Support (KMP)

The `core` module is designed to be Kotlin Multiplatform compatible:
- No Android-specific dependencies
- Uses `expect/actual` for platform-specific implementations
- Adapters implemented per-platform

iOS will require:
- Swift UI for presentation
- Platform adapter using iOS FileManager
- Google Drive iOS SDK adapter
- Background App Refresh for scheduling
