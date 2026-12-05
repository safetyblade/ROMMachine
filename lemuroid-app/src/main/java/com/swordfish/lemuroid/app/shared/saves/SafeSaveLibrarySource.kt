package com.swordfish.lemuroid.app.shared.saves

// B3-03 host adapter status: NOT a mapping — a loader seam, because the in-tree
// records cannot yet feed BackupLibrary faithfully (B2-10's named next
// assignment, inspected here against the actual tree):
//
// What EXISTS in-tree:
// - SafeSaveSnapshotRecord / SafeSaveIndex / SafeSaveJournalRecord
//   (retrograde-app-shared, com.swordfish.lemuroid.lib.saves.safesave), written
//   by SafeSaveStore captures.
// - SaveImportWorkflow (this package), which keeps its stage in memory only.
//
// What is MISSING for a faithful mapping, field by field:
// - BackupRecord.origin: SafeSaveSnapshotRecord records platform / engine /
//   saveType / groupName but nothing that distinguishes IMPORT_SAFETY vs
//   MANUAL_CAPTURE vs PRE_RESTORE. Deriving origin from groupName or saveType
//   would be inventing data.
// - BackupRecord.sha256: a snapshot records per-file SHA-256 values
//   (SafeSaveFileRecord) and a total size, but no single recorded aggregate
//   hash for the snapshot; BackupRecord.sha256 is defined as the hash exactly
//   as recorded, and RecordedBackupValidator requires a full 64-hex value.
// - BackupRecord.sourceImportId and every ImportHistoryRecord field:
//   SaveImportWorkflow persists no completion records — there is no journal or
//   index of finished import runs in-tree to map from, and SafeSaveJournalRecord
//   carries free-form kind/stage/result strings with no import identity.
//
// Until the store/workflow layer records those fields, the host supplies the
// library through this seam instead of an invented mapping.

/** Loader seam the host implements to feed the SafeSave screens a BackupLibrary built from real records. */
fun interface SafeSaveLibrarySource {
    fun load(): BackupLibrary
}
