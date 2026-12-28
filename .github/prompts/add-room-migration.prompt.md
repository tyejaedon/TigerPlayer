---
mode: agent
description: Add a Room schema change with the full migration gate - version bump, schema export, migration, and a data-survival test.
---

# Add a Room migration

Implement this schema change: **${input:change:Describe the schema change (e.g. add replayGainDb to CachedTrackEntity)}**

## Context — read this first

`TigerDatabase` currently ships at `version = 19` with `exportSchema = true`, schema JSONs
`11.json`–`19.json` under `app/schemas/com.tigerplayer.data.local.TigerDatabase/`, and registered
`AutoMigration`s covering `11 -> 19` (`#43` closed). A schema change without a migration crashes
existing users on launch with `IllegalStateException`, with no recovery path short of clearing app data.

`PlaybackHistoryEntity` is irreplaceable user data. `PlaylistTrackCrossRef` carries user-authored
ordering. Neither may be lost.

## Required steps — all four are mandatory

### 1. Confirm schema export is enabled

`app/build.gradle.kts` already sets `room.schemaLocation` to `$projectDir/schemas` and
`TigerDatabase` has `exportSchema = true`. Always commit the newly generated `app/schemas/` JSON
alongside the version bump (latest baseline is `19.json`).

### 2. Make the entity change and bump the version

Bump `version` in `TigerDatabase` by exactly one (e.g., `19 -> 20`) and update the comment on that
line to describe the new table/column and issue ID.

### 3. Write and register the migration

Prefer `@AutoMigration(from = 19, to = 20)` in `TigerDatabase` for purely additive changes. Use an
explicit `Migration` in `DatabaseModule` when columns are renamed, dropped, retyped, or need
backfilling.

```kotlin
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE ... ")
    }
}
```

Register explicit migrations via `.addMigrations(MIGRATION_19_20)` on the `Room.databaseBuilder(...)`
call in `DatabaseModule`.

**Never** use `fallbackToDestructiveMigration()`.

### 4. Write a migration test that proves data survives

In `app/src/androidTest`, using `MigrationTestHelper`:

- Create the DB at the old version and **insert representative rows**
- Run the migration
- Assert the rows still exist with correct values — not merely that the schema validates
- Cover `PlaybackHistoryEntity` and, if affected, `PlaylistTrackCrossRef` ordering

## Also consider

- Index any new column used in a `WHERE`, `ORDER BY`, or `JOIN`.
- Supply a sensible default for existing rows — `NOT NULL` without a default will fail the migration.
- Update the corresponding domain model mapping in the repository (`toDomainModel` / `toEntity`).

## Verify

```powershell
.\gradlew.bat :app:lintDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:connectedDebugAndroidTest   # requires a device/emulator
```

Report the new version number, the migration strategy chosen, and the test results.

