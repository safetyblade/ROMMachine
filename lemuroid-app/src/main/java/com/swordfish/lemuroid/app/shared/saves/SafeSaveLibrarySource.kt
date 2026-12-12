package com.swordfish.lemuroid.app.shared.saves

// B3-03 shipped this as a loader seam because the in-tree records could not
// yet feed BackupLibrary faithfully: snapshots recorded no origin, no source
// import id and no single aggregate hash, and SaveImportWorkflow persisted
// no completion records.
//
// B3-10 resolved that, field by field: SafeSaveStore captures now record
// origin + sourceImportId + an aggregate SHA-256 (pre-extension records
// record none of them and degrade honestly — see BackupOrigin.UNRECORDED),
// and SafeSaveImportService records every completed import run into the
// SafeSave index. The faithful mapping now exists as SafeSaveHostAdapter in
// this package; this seam remains the interface the host supplies.

/** Loader seam the host implements to feed the SafeSave screens a BackupLibrary built from real records. */
fun interface SafeSaveLibrarySource {
    fun load(): BackupLibrary
}
