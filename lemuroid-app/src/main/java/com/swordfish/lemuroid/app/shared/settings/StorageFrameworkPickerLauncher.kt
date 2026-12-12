package com.swordfish.lemuroid.app.shared.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.app.utils.android.displayErrorDialog
import com.swordfish.lemuroid.lib.android.RetrogradeActivity
import com.swordfish.lemuroid.lib.preferences.SharedPreferencesHelper
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import javax.inject.Inject

class StorageFrameworkPickerLauncher : RetrogradeActivity() {
    @Inject
    lateinit var directoriesManager: DirectoriesManager

    private val writeAccessMode: Boolean
        get() = intent.getBooleanExtra(EXTRA_WRITE_ACCESS, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            val intent =
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                    this.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    // PREP-10 Step 1: write is requested only in the deliberate
                    // write-access mode, never bundled into the read picker.
                    if (writeAccessMode) this.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    this.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                    this.addFlags(Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                    this.putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                }
            try {
                startActivityForResult(intent, REQUEST_CODE_PICK_FOLDER)
            } catch (e: Exception) {
                showStorageAccessFrameworkNotSupportedDialog()
            }
        }
    }

    private fun showStorageAccessFrameworkNotSupportedDialog() {
        val message = getString(R.string.dialog_saf_not_found, directoriesManager.getInternalRomsDirectory())
        val actionLabel = getString(R.string.ok)
        displayErrorDialog(message, actionLabel) { finish() }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        resultData: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, resultData)

        val newFolder = resultData?.data
        if (requestCode == REQUEST_CODE_PICK_FOLDER && resultCode == Activity.RESULT_OK && newFolder != null) {
            val preferences = SharedPreferencesHelper.getLegacySharedPreferences(this)
            val key = getString(com.swordfish.lemuroid.lib.R.string.pref_key_extenral_folder)
            val previous = preferences.getString(key, null)?.let(Uri::parse)
            val save: (Uri) -> Unit = { preferences.edit().putString(key, it.toString()).apply() }
            val accepted =
                if (writeAccessMode) {
                    upgradeLibraryFolderWriteAccess(
                        previous = previous,
                        selected = newFolder,
                        acquire = {
                            contentResolver.takePersistableUriPermission(
                                it,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                            )
                        },
                        save = save,
                    )
                } else {
                    acceptLibraryFolder(
                        previous = previous,
                        selected = newFolder,
                        acquire = {
                            contentResolver.takePersistableUriPermission(
                                it,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        },
                        save = save,
                    )
                }
            if (accepted) {
                startLibraryIndexWork()
            } else {
                // Decline-safe: a refused write upgrade changes nothing — the previous
                // folder, its read grant, browsing and launching continue exactly as before.
                displayErrorDialog(
                    if (writeAccessMode) {
                        "Write access to the selected folder could not be kept. " +
                            "Browsing and launching are unchanged."
                    } else {
                        "Read access to the selected folder could not be kept."
                    },
                    getString(R.string.ok),
                ) { finish() }
                return
            }
        }
        finish()
    }

    private fun startLibraryIndexWork() {
        LibraryIndexScheduler.scheduleLibrarySync(applicationContext)
    }

    companion object {
        private const val REQUEST_CODE_PICK_FOLDER = 1
        private const val EXTRA_WRITE_ACCESS = "cartdeck.writeAccess"

        fun pickFolder(context: Context) {
            context.startActivity(Intent(context, StorageFrameworkPickerLauncher::class.java))
        }

        /** PREP-10 Step 1: deliberate write-access request for the library folder. */
        fun pickFolderForWriteAccess(context: Context) {
            context.startActivity(
                Intent(context, StorageFrameworkPickerLauncher::class.java)
                    .putExtra(EXTRA_WRITE_ACCESS, true),
            )
        }
    }
}

/** Keep existing provider grants, which may also be used by existing cartridges or other app features. */
internal fun acceptLibraryFolder(
    previous: Uri?,
    selected: Uri,
    acquire: (Uri) -> Unit,
    save: (Uri) -> Unit,
): Boolean {
    try {
        acquire(selected)
    } catch (_: SecurityException) {
        return false
    }
    if (selected != previous) save(selected)
    return true
}

/**
 * PREP-10 Step 1: sibling seam for the deliberate read+write upgrade. The decline-safe
 * contract is inherited from [acceptLibraryFolder]: when the provider refuses the
 * write grant, nothing is saved and the previous folder and its read grant are
 * preserved exactly, so browsing and launching continue unchanged.
 */
internal fun upgradeLibraryFolderWriteAccess(
    previous: Uri?,
    selected: Uri,
    acquire: (Uri) -> Unit,
    save: (Uri) -> Unit,
): Boolean = acceptLibraryFolder(previous, selected, acquire, save)
