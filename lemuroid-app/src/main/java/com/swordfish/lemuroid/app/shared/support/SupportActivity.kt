package com.swordfish.lemuroid.app.shared.support

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import coil.load
import com.swordfish.lemuroid.R
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import com.swordfish.lemuroid.app.shared.support.SupportDesign.action
import com.swordfish.lemuroid.app.shared.support.SupportDesign.card
import com.swordfish.lemuroid.app.shared.support.SupportDesign.dp
import com.swordfish.lemuroid.app.shared.support.SupportDesign.header
import com.swordfish.lemuroid.app.shared.support.SupportDesign.label
import com.swordfish.lemuroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class SupportActivity : ComponentActivity() {
    private val store by lazy { SupportReportStore(this) }
    private val submissions by lazy { SupportSubmissionStore(this) }
    private val screenshots by lazy { SupportScreenshot(this) }
    private var connectivityCallback: ConnectivityManager.NetworkCallback? = null
    private val chooseScreenshot =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val report = currentReport
            if (uri == null || report == null) return@registerForActivityResult
            lifecycleScope.launch {
                val digest =
                    withContext(Dispatchers.IO) {
                        runCatching { screenshots.importImage(report, uri) }.getOrNull()
                    }
                if (currentReport?.id != report.id) return@launch
                if (digest == null) {
                    message("Could not attach this image.")
                } else {
                    val updated = report.withScreenshot(digest)
                    if (attachmentFromEditor) showReport(updated) else showPreview(updated)
                }
            }
        }
    private var attachmentFromEditor = false
    private var navigateBack: () -> Unit = { finish() }
    private var pendingExport: SupportReport? = null
    private val exportZip =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
            finishExport(it, "zip")
        }
    private val exportJson =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
            finishExport(it, "json")
        }
    private val exportText =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            finishExport(it, "txt")
        }

    private fun startExport(
        report: SupportReport,
        name: String,
        launcher: androidx.activity.result.ActivityResultLauncher<String>,
    ) {
        if (pendingExport != null) return
        pendingExport = report
        runCatching { launcher.launch(name) }.onFailure {
            pendingExport = null
            message("Could not open device storage. You can still copy or share the report.")
        }
    }

    private fun finishExport(
        uri: android.net.Uri?,
        extension: String,
    ) {
        val report = pendingExport
        pendingExport = null
        if (uri == null || report == null) return
        runIo("Report exported to the selected location.", "Could not export the selected report.") {
            checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { output ->
                when (extension) {
                    "json" -> output.write(report.json.toByteArray())
                    "txt" -> output.write(report.text.toByteArray())
                    else -> store.packageReport(report).inputStream().use { it.copyTo(output) }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowCompat
            .setDecorFitsSystemWindows(window, false)
        SupportDesign.applyWindowBarContrast(this)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onBackPressedDispatcher.addCallback(this) { navigateBack() }
        attachmentFromEditor = savedInstanceState?.getBoolean("attachmentFromEditor") ?: false
        pendingExport =
            savedInstanceState?.getString("export")?.let { runCatching { SupportReport.parse(it) }.getOrNull() }
        val report =
            (savedInstanceState?.getString(EXTRA_REPORT) ?: intent.getStringExtra(EXTRA_REPORT))
                ?.let { runCatching { SupportReport.parse(it) }.getOrNull() }
        when {
            report == null -> showHome()
            savedInstanceState?.getBoolean("preview") == true -> showPreview(report)
            else -> showReport(report)
        }
        registerConnectivityRetry()
        retryPendingSubmissions()
    }

    override fun onDestroy() {
        connectivityCallback?.let { callback ->
            runCatching {
                getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback)
            }
        }
        connectivityCallback = null
        super.onDestroy()
    }

    private fun hasActiveNetwork(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork ?: return false
        return manager
            .getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    /** Silent retry for reports the player already explicitly submitted (ticket §8: never auto-send a fresh report). */
    private fun registerConnectivityRetry() {
        val manager = getSystemService(ConnectivityManager::class.java)
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    retryPendingSubmissions()
                }
            }
        connectivityCallback = callback
        runCatching { manager.registerDefaultNetworkCallback(callback) }
    }

    private fun retryPendingSubmissions() {
        if (!SupportTicketTransport.enabled || !hasActiveNetwork()) return
        lifecycleScope.launch {
            val pending =
                withContext(Dispatchers.IO) {
                    runCatching {
                        store.list().filter { report ->
                            val record = submissions.load(report.id)
                            record.state == SupportSubmissionState.PENDING_SUBMISSION ||
                                (
                                    record.state == SupportSubmissionState.SUBMISSION_FAILED &&
                                        record.lastError?.startsWith("Rejected:") != true
                                )
                        }
                    }.getOrDefault(emptyList())
                }
            pending.forEach { attemptSubmission(it, silent = true) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("attachmentFromEditor", attachmentFromEditor)
        outState.putBoolean("preview", preview)
        editorSnapshot?.invoke()?.let { currentReport = it }
        pendingExport?.let { outState.putString("export", it.json) }
        currentReport?.let { outState.putString(EXTRA_REPORT, it.json) }
        super.onSaveInstanceState(outState)
    }

    private var currentReport: SupportReport? = null
    private var editorSnapshot: (() -> SupportReport?)? = null
    private var preview = false

    private data class HelpFaqItem(
        val category: String,
        val question: String,
        val answer: String,
    )

    private fun helpFaqItems(): List<HelpFaqItem> =
        listOf(
            HelpFaqItem(
                category = "Saves & SafeSave",
                question = "Why didn't my imported GBA or console .sav appear on resume?",
                answer =
                    "If the game already has an automatic resume state, normal Resume reloads that snapshot " +
                        "instead of reading the battery save. Tap 'Launch Fresh (Load Imported Save)' on the " +
                        "SafeSave receipt or restart the cartridge once to boot directly from your imported save.",
            ),
            HelpFaqItem(
                category = "Saves & SafeSave",
                question = "How do I undo a save import or recover older progress?",
                answer =
                    "SafeSave always backs up your existing save before replacing it. Open SafeSave -> " +
                        "Backup library (or expand 'Technical details & rollback' on the import receipt) to " +
                        "restore your previous progress byte-for-byte.",
            ),
            HelpFaqItem(
                category = "Profiles & JUNIOR",
                question = "How do Profiles and JUNIOR Playroom keep saves separate?",
                answer =
                    "Owner keeps your original saves untouched. Standard Player and JUNIOR profiles store " +
                        "their own battery saves and save states in isolated per-player storage on supported " +
                        "consoles. Leaving JUNIOR Playroom always requires fresh Parent / Manager authentication.",
            ),
            HelpFaqItem(
                category = "Storage & ROMs",
                question = "What does 'Clean safe cache' delete?",
                answer =
                    "Safe cache cleanup only removes disposable thumbnails and staged temporary ROM copies. " +
                        "Your ROM folders, in-game saves, save states, SafeSave backups, " +
                        "installed console content, and BIOS files are strictly protected.",
            ),
            HelpFaqItem(
                category = "SmartVisual",
                question = "How do I enable HD 3D, Widescreen, or return to Authentic?",
                answer =
                    "Open the in-game menu -> SmartVisual. Modern Graphics options (HD 3D, HD Textures, " +
                        "Edge Smoothing, Widescreen) appear per console capability, and you can switch back " +
                        "to Authentic at any time without affecting saves.",
            ),
            HelpFaqItem(
                category = "Consoles & BIOS",
                question = "Where do PS1, PS2, or DS BIOS files belong?",
                answer =
                    "Use CARTVAULT -> Storage Browser -> Console storage (Firmware & BIOS) to inspect " +
                        "missing BIOS files and import them safely into CARTDECK's managed BIOS directory.",
            ),
        )

    private fun showHome() {
        currentReport = null
        navigateBack = { finish() }
        val palette = SupportDesign.paletteFor(this)
        val column = screen("Support", "Search answers in the Help Centre or send a report.")
        column.card().apply {
            label("Help Centre & FAQ", 18, palette.accent, bold = true)
            label(
                "Quick answers for SafeSave, Profiles & JUNIOR, Storage Health, and SmartVisual.",
                14,
                palette.muted,
            )
            action("Browse Help Centre & FAQ", primary = true) { showHelpCentre() }
        }
        column.card().apply {
            label("Report a problem", 18, palette.accent, bold = true)
            action("Report an application problem") {
                showReport(SupportReport.create("settings", "Application problem", null))
            }
            action("Report a game problem") {
                showReport(SupportReport.create("settings", "Game problem", null))
            }
            action("Previous reports") { showHistory() }
        }
        column.card().apply {
            label("Contact", 18, palette.accent, bold = true)
            label(SupportTransport.EMAIL)
            action("Copy support email address") {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("CARTDECK support email", SupportTransport.EMAIL))
                message("Support email address copied.")
            }
        }
        privacy(column)
    }

    private fun showHelpCentre(
        initialQuery: String = "",
        initialCategory: String? = null,
    ) {
        currentReport = null
        navigateBack = ::showHome
        val palette = SupportDesign.paletteFor(this)
        val allItems = helpFaqItems()
        val categories = listOf("All") + allItems.map { it.category }.distinct()
        var activeCategory = initialCategory ?: "All"
        var queryText = initialQuery

        val column = screen("Help Centre & FAQ", "Search answers built from real CARTDECK behaviour.")
        column.action("Back to Support", onClick = ::showHome)

        val searchCard = column.card()
        searchCard.label("Search topics", 16, palette.accent, bold = true)
        val searchBox = field(searchCard, "Search e.g. saves, JUNIOR, SmartVisual, cache…", initialQuery)

        val categoryBar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        searchCard.addView(categoryBar)

        val resultsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(resultsContainer, LinearLayout.LayoutParams(-1, -2))

        fun renderResults() {
            resultsContainer.removeAllViews()
            val q = queryText.trim().lowercase(Locale.ROOT)
            val filtered =
                allItems.filter { item ->
                    (activeCategory == "All" || item.category == activeCategory) &&
                        (
                            q.isEmpty() ||
                                item.question.lowercase(Locale.ROOT).contains(q) ||
                                item.answer.lowercase(Locale.ROOT).contains(q) ||
                                item.category.lowercase(Locale.ROOT).contains(q)
                        )
                }
            if (filtered.isEmpty()) {
                resultsContainer.card().apply {
                    label("No matching Help Centre articles.", 15, palette.muted)
                    action("Report a problem instead", primary = true) {
                        showReport(SupportReport.create("settings", "Application problem", null))
                    }
                }
                return
            }
            filtered.forEach { item ->
                val faqCard = resultsContainer.card()
                faqCard.label(item.category.uppercase(Locale.ROOT), 12, palette.accent, bold = true)
                val answerView =
                    faqCard.label(item.answer, 14, palette.muted).apply {
                        visibility = if (q.isNotEmpty()) android.view.View.VISIBLE else android.view.View.GONE
                    }
                faqCard.action(item.question) {
                    answerView.visibility =
                        if (answerView.visibility == android.view.View.VISIBLE) {
                            android.view.View.GONE
                        } else {
                            android.view.View.VISIBLE
                        }
                }
            }
        }

        val catButtons = mutableMapOf<String, android.widget.Button>()
        for (group in categories.chunked(2)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            categoryBar.addView(row)
            for (cat in group) {
                val btn =
                    android.widget.Button(this).apply {
                        text = cat
                        isSelected = cat == activeCategory
                        SupportDesign.style(this)
                        setOnClickListener {
                            catButtons[activeCategory]?.isSelected = false
                            activeCategory = cat
                            isSelected = true
                            renderResults()
                        }
                    }
                catButtons[cat] = btn
                row.addView(
                    btn,
                    LinearLayout.LayoutParams(0, -1, 1f).apply {
                        marginEnd = this@SupportActivity.dp(4)
                        topMargin = this@SupportActivity.dp(5)
                    },
                )
            }
        }

        searchBox.addTextChangedListener(
            object : android.text.TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) = Unit

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) {
                    queryText = s?.toString().orEmpty()
                    renderResults()
                }

                override fun afterTextChanged(s: android.text.Editable?) = Unit
            },
        )
        renderResults()
    }

    private fun showHistory(returnTo: () -> Unit = ::showHome) {
        currentReport = null
        navigateBack = returnTo
        val palette = SupportDesign.paletteFor(this)
        val column = screen("Previous reports", "Reports saved on this device.")
        column.action("Back", onClick = returnTo)
        val reportsCard = column.card()
        lifecycleScope.launch {
            val reports = withContext(Dispatchers.IO) { runCatching { store.list() }.getOrNull() }
            if (reports == null) {
                reportsCard.label("Could not read saved reports.", color = palette.muted)
                return@launch
            }
            if (reports.isEmpty()) reportsCard.label("No saved reports.", color = palette.muted)
            reports.forEach { report ->
                val subject = report["game"].takeUnless { it == SupportReport.NOT_CAPTURED } ?: report["category"]
                val submission =
                    withContext(Dispatchers.IO) { runCatching { submissions.load(report.id) }.getOrNull() }
                val stateSuffix =
                    when {
                        submission == null -> ""
                        submission.state == SupportSubmissionState.SUBMITTED && submission.reference != null ->
                            " · ${submission.state.label} · ${submission.reference}"
                        else -> " · ${submission.state.label}"
                    }
                val identity = "${report["createdAt"]} · ${report["versionCode"]} · ${report.id.take(8)}"
                reportsCard.action("$subject · $identity$stateSuffix") {
                    showPreview(report, saved = true)
                }
            }
        }
    }

    private fun evidenceSummary(
        column: LinearLayout,
        report: SupportReport,
    ) {
        val palette = SupportDesign.paletteFor(this)
        val quick = column.card()
        val isSession = report["source"] in setOf("gameplay", "failure recovery")
        val unknown =
            setOf(
                SupportReport.NOT_CAPTURED,
                SupportReport.UNKNOWN,
                SupportReport.NOT_SUPPORTED,
                SupportReport.NOT_APPLICABLE,
            )
        val actual = report.diagnosticValue("actualEngine")
        val stage = report.diagnosticValue("lastVerifiedStage", "stage", "launchStage")
        val version = report.diagnosticValue("selectedEngineVersion")
        quick.label(
            when {
                !isSession -> "App and device information ready"
                actual !in unknown && stage !in unknown && version !in unknown -> "Engine evidence available"
                else -> "Partial engine evidence"
            },
            16,
            palette.accent,
            bold = true,
        )
        if (isSession) {
            quick.label("Requested engine: ${report.diagnosticValue("requestedEngine")}")
            quick.label("Observed engine: $actual")
            quick.label("Engine version: $version")
            quick.label("Last verified stage: $stage")
            quick.label("Save status: ${report.diagnosticValue("saveWrite")}")
            quick.label("Unknown or missing evidence is retained as such.", color = palette.muted)
            var expanded = false
            val details =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    visibility = android.view.View.GONE
                }
            lateinit var toggle: android.widget.Button
            toggle =
                quick.action("Show diagnostic evidence") {
                    expanded = !expanded
                    details.visibility = if (expanded) android.view.View.VISIBLE else android.view.View.GONE
                    toggle.text = if (expanded) "Hide diagnostic evidence" else "Show diagnostic evidence"
                }
            SupportDiagnosticReview.rows(report).forEach { (label, value) ->
                details.label("$label: $value").setTextIsSelectable(true)
            }
            quick.addView(details)
        }
    }

    private fun showReport(report: SupportReport) {
        currentReport = report
        navigateBack = ::showHome
        val column = screen("Report a problem", "Review your report before you share it.")
        cartridge(column, report)
        evidenceSummary(column, report)

        var sourceDisc = report
        val identity = GemDiscIdentity(this)

        @Suppress("DEPRECATION")
        val sourceGame = intent.getSerializableExtra(EXTRA_SOURCE_GAME) as? Game
        if (intent.getStringExtra(EXTRA_SOURCE_REPORT) == report.id && sourceGame != null &&
            sourceGame.systemId in identity.routedSystems() && identity.isInstalled()
        ) {
            val source = column.card()
            val status =
                source.label(
                    report["sourceDiscConfidence"].takeUnless { it == SupportReport.NOT_CAPTURED }
                        ?: "Source disc evidence is optional.",
                )
            var checking = false
            source.action("Check source disc") {
                if (checking) return@action
                checking = true
                status.text = "Checking source disc…"
                lifecycleScope.launch {
                    val match = runCatching { identity.resolveRaw(sourceGame) }.getOrNull()
                    if (!column.isAttachedToWindow) return@launch
                    checking = false
                    sourceDisc = report.withSourceDisc(match)
                    status.text = sourceDisc["sourceDiscConfidence"]
                }
            }
        }

        val details = column.card()
        details.label("What went wrong?", 19, bold = true)
        val categories =
            listOf(
                "Crash or freeze" to R.drawable.ic_menu_restart,
                "Game will not start" to R.drawable.ic_menu_disk,
                "Slow performance" to R.drawable.ic_menu_fast_forward,
                "Graphics or display" to R.drawable.ic_menu_image,
                "Sound" to R.drawable.ic_menu_mute,
                "Controller or input" to R.drawable.ic_menu_controls,
                "Save or loading" to R.drawable.ic_menu_save,
                "Library or shelf" to R.drawable.ic_menu_load,
                "CARTLINK" to R.drawable.cartdeck_brand_cartlink,
                "General application problem" to R.drawable.ic_menu,
                "Other" to R.drawable.ic_menu,
            )
        val options =
            (listOf(report["category"] to R.drawable.ic_menu) + categories)
                .let { if (categories.any { category -> category.first == report["category"] }) categories else it }
        val category = choices(details, options, report["category"])
        val description =
            field(details, "Describe what happened (optional)", report["description"]).apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                gravity = android.view.Gravity.TOP or android.view.Gravity.START
                minLines = 4
                filters = arrayOf(android.text.InputFilter.LengthFilter(2_000))
            }
        details.label("How often does it happen?", 16, bold = true)
        val frequency =
            choices(
                details,
                listOf("Not sure", "Every time", "Sometimes", "Happened once").map { it to 0 },
                report["frequency"].takeUnless { it == SupportReport.NOT_CAPTURED } ?: "Not sure",
            )
        val reply =
            if (SupportTicketTransport.enabled) {
                field(details, "Reply email address (optional)", report["replyAddress"]).apply {
                    inputType = android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                }
            } else {
                null
            }
        val snapshot = {
            val draft = sourceDisc.withPlayerDetails(description.text.toString(), category(), frequency())
            if (reply == null) {
                draft
            } else {
                runCatching { draft.withReplyAddress(reply.text.toString().trim()) }.getOrElse {
                    reply.error = "Enter a valid reply email address."
                    null
                }
            }
        }
        editorSnapshot = snapshot
        val palette = SupportDesign.paletteFor(this)
        val attachments = column.card()
        attachments.label("Screenshot", 16, bold = true)
        if (report.screenshotDigest == null) {
            attachments.action("Attach a screenshot") { snapshot()?.let { chooseAttachment(it, fromEditor = true) } }
        } else {
            attachments.label("Screenshot attached", color = palette.accent)
            attachments.action("Remove screenshot") { snapshot()?.let { showReport(it.withScreenshot(null)) } }
        }
        column.action("Review report", primary = true) { snapshot()?.let { showPreview(it) } }
        column.action("Previous reports") { snapshot()?.let { draft -> showHistory { showReport(draft) } } }
        column.action("Support home") { showHome() }
        privacy(column)
    }

    private fun field(
        parent: LinearLayout,
        hint: String,
        value: String,
    ): EditText =
        EditText(this).also {
            it.hint = hint
            it.setText(value.takeUnless { text -> text == SupportReport.NOT_CAPTURED }.orEmpty())
            SupportDesign.input(it)
            parent.addView(
                it,
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = this@SupportActivity.dp(10) },
            )
        }

    private fun choices(
        parent: LinearLayout,
        options: List<Pair<String, Int>>,
        initial: String,
    ): () -> String {
        val palette = SupportDesign.paletteFor(this)
        var selected = initial.takeIf { value -> options.any { it.first == value } } ?: options.first().first
        val buttons = mutableMapOf<String, android.widget.Button>()
        val columns = if (resources.configuration.screenWidthDp >= 360) 2 else 1
        for (group in options.chunked(columns)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            parent.addView(row)
            for ((label, icon) in group) {
                val button =
                    android.widget.Button(this).apply {
                        text = label
                        isSelected = label == selected
                        SupportDesign.style(this)
                        if (icon != 0) {
                            val size = this@SupportActivity.dp(18)
                            val drawable = context.getDrawable(icon)?.mutate()
                            drawable?.setBounds(0, 0, size, size)
                            setCompoundDrawablesRelative(drawable, null, null, null)
                            compoundDrawablePadding = this@SupportActivity.dp(8)
                            compoundDrawableTintList =
                                android.content.res.ColorStateList
                                    .valueOf(palette.accent)
                        }
                        setOnClickListener {
                            buttons[selected]?.isSelected = false
                            selected = label
                            isSelected = true
                        }
                    }
                buttons[label] = button
                row.addView(
                    button,
                    LinearLayout.LayoutParams(0, -1, 1f).apply {
                        marginEnd = this@SupportActivity.dp(4)
                        bottomMargin = this@SupportActivity.dp(5)
                    },
                )
            }
        }
        return { selected }
    }

    private fun cartridge(
        column: LinearLayout,
        report: SupportReport,
    ) {
        val game = report["game"].takeUnless { it == SupportReport.NOT_CAPTURED } ?: return
        val palette = SupportDesign.paletteFor(this)
        val card = column.card()
        val artwork =
            intent
                .getStringExtra(EXTRA_ARTWORK)
                ?.takeIf { intent.getStringExtra(EXTRA_ARTWORK_REPORT) == report.id }
        card.addView(
            android.widget.ImageView(this).apply {
                contentDescription = "$game artwork"
                scaleType = android.widget.ImageView.ScaleType.FIT_START
                load(artwork) {
                    fallback(R.drawable.cartdeck_pink_front_base)
                    error(R.drawable.cartdeck_pink_front_base)
                }
            },
            LinearLayout.LayoutParams(dp(74), dp(90)),
        )
        card.label(game, 20, bold = true)
        val metadata = listOf(report["console"], report["engine"]).filterNot { it == SupportReport.NOT_CAPTURED }
        if (metadata.isNotEmpty()) card.label(metadata.joinToString(" · "), color = palette.muted)
    }

    private fun privacy(column: LinearLayout) {
        val palette = SupportDesign.paletteFor(this)
        column.card().apply {
            label("Privacy", 16, palette.accent, bold = true)
            label(
                "Review your diagnostics and image before sharing. Content stays on this device until you send it.",
            )
        }
    }

    private fun chooseAttachment(
        report: SupportReport,
        fromEditor: Boolean,
    ) {
        currentReport = report
        attachmentFromEditor = fromEditor
        AlertDialog
            .Builder(this)
            .setTitle("Attach a screenshot")
            .setMessage("Review your image for personal information before sharing.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Choose image") { _, _ -> chooseScreenshot.launch("image/*") }
            .show()
            .also(SupportDesign::style)
    }

    private fun showPreview(
        report: SupportReport,
        saved: Boolean = false,
    ) {
        currentReport = report
        val palette = SupportDesign.paletteFor(this)
        val column = screen(if (saved) "Report details" else "Review report", "Diagnostic report")
        preview = true
        navigateBack = if (saved) ({ showHistory() }) else ({ showReport(report) })
        column.action("Back", onClick = navigateBack)
        cartridge(column, report)
        evidenceSummary(column, report)
        val draft = report.id !in activeSubmissions && submissions.load(report.id).state == SupportSubmissionState.DRAFT
        if (report.screenshotDigest == null) {
            if (draft) {
                column.action("Attach a screenshot") {
                    chooseAttachment(report, fromEditor = false)
                }
            }
        } else {
            if (draft) column.action("Remove screenshot from report") { showPreview(report.withScreenshot(null)) }
            val image =
                android.widget.ImageView(this).apply {
                    adjustViewBounds = true
                    maxHeight = (240 * resources.displayMetrics.density).toInt()
                    contentDescription = "Selected screenshot"
                }
            column.addView(image)
            lifecycleScope.launch {
                val preview =
                    withContext(Dispatchers.IO) {
                        screenshots.attachment(report)?.let { android.graphics.BitmapFactory.decodeFile(it.path) }
                    }
                if (preview != null) image.setImageBitmap(preview)
            }
        }
        column.action("Save report in CARTDECK") {
            runIo("Report saved in CARTDECK. Find it in Previous reports.", "Could not save the report.") {
                store.save(report)
            }
        }
        if (SupportTicketTransport.enabled) {
            val stored = submissions.load(report.id)
            val submission =
                if (report.id in activeSubmissions && stored.state != SupportSubmissionState.SUBMITTED) {
                    stored.copy(state = SupportSubmissionState.SUBMITTING)
                } else {
                    stored
                }
            column.card().apply {
                label("Submission", 18, palette.accent, bold = true)
                label("Status: ${submission.state.label}")
                if (submission.state == SupportSubmissionState.SUBMITTED && submission.reference != null) {
                    label("Support reference ${submission.reference}", color = palette.accent)
                }
                submission.lastError
                    ?.takeIf { submission.state == SupportSubmissionState.SUBMISSION_FAILED }
                    ?.let { label(it, color = palette.muted) }
            }
            when (submission.state) {
                SupportSubmissionState.SUBMITTING ->
                    column.action("Submitting…") {}.apply { isEnabled = false }
                SupportSubmissionState.SUBMITTED -> Unit
                SupportSubmissionState.PENDING_SUBMISSION, SupportSubmissionState.SUBMISSION_FAILED ->
                    column.action("Retry submission", primary = true) { confirmSubmit(report) }
                else -> column.action("Submit support ticket", primary = true) { confirmSubmit(report) }
            }
        }
        if (report.id !in activeSubmissions) {
            column.action("Delete local report") {
                AlertDialog
                    .Builder(this)
                    .setTitle("Delete this local report?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Delete") { _, _ ->
                        lifecycleScope.launch {
                            val deleted =
                                withContext(Dispatchers.IO) { runCatching { store.delete(report.id) }.isSuccess }
                            if (deleted) showHome() else message("Could not delete the local report.")
                        }
                    }.show()
                    .also(SupportDesign::style)
            }
        }
        column.action("Edit report") { editReport(report) }
        column.action("Previous reports") { showHistory() }
        val advanced = column.card()
        advanced.label("Advanced diagnostics", 18, palette.accent, bold = true)
        var advancedExpanded = false
        lateinit var advancedToggle: android.widget.Button
        advancedToggle =
            advanced.action("Show advanced diagnostics") {
                advancedExpanded = !advancedExpanded
                if (advancedExpanded) {
                    advancedToggle.text = "Hide advanced diagnostics"
                    advanced.action("Copy diagnostic report") { copy(report) }
                    advanced.action("Export diagnostic package") {
                        startExport(report, report.packageName, exportZip)
                    }
                    advanced.action("Export JSON report") {
                        startExport(report, "CARTDECK-CD-${report.id}.json", exportJson)
                    }
                    advanced.action("Export text report") {
                        startExport(report, "CARTDECK-CD-${report.id}.txt", exportText)
                    }
                    advanced.action("Share diagnostic package") {
                        packageFor(report) { SupportTransport.share(this@SupportActivity, report, it, email = false) }
                    }
                    advanced.action("Send by email") {
                        packageFor(report) { SupportTransport.share(this@SupportActivity, report, it, email = true) }
                    }
                    advanced.action("Open text-only email draft") {
                        runCatching { SupportTransport.textEmail(this@SupportActivity, report) }
                            .onFailure {
                                message("No compatible email app. You can copy, export or share the report.")
                            }
                    }
                    advanced.label(report.text, 13).setTextIsSelectable(true)
                } else {
                    showPreview(report, saved)
                }
            }
        privacy(column)
    }

    private fun confirmSubmit(report: SupportReport) {
        AlertDialog
            .Builder(this)
            .setTitle("Submit this diagnostic report?")
            .setMessage("This sends the reviewed report and its selected attachments to CARTDECK Support.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Submit") { _, _ -> submitTicket(report) }
            .show()
            .also(SupportDesign::style)
    }

    /** Editing a submitted report forks a new draft; the submitted report stays on record untouched. */
    private fun editReport(report: SupportReport) {
        if (report.id !in activeSubmissions && submissions.load(report.id).state == SupportSubmissionState.DRAFT) {
            showReport(report)
            return
        }
        lifecycleScope.launch {
            val fork =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val now = System.currentTimeMillis()
                        val createdAt =
                            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
                                .apply {
                                    timeZone = TimeZone.getTimeZone("UTC")
                                }.format(Date(now))
                        val forked =
                            SupportReport.parse(
                                SupportSubmission.forkJson(report.json, UUID.randomUUID().toString(), now, createdAt),
                            )
                        report.screenshotDigest?.let { digest ->
                            screenshots.copyFor(report.id, digest, forked.id)
                        }
                        store.save(forked)
                        forked
                    }.getOrNull()
                }
            if (fork == null) {
                message("Could not start a new draft from this report.")
            } else {
                message("Editing a copy. The original report stays on record.")
                showReport(fork)
            }
        }
    }

    private fun submitTicket(report: SupportReport) {
        if (!hasActiveNetwork()) {
            lifecycleScope.launch {
                val queued =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            store.save(report)
                            submissions.transition(report.id, SupportSubmissionState.PENDING_SUBMISSION)
                        }.isSuccess
                    }
                if (queued) {
                    message("Report saved in CARTDECK and queued for submission.")
                    if (currentReport?.id == report.id) showPreview(report, saved = true)
                } else {
                    message("Could not save or queue the report. You can still copy or export it.")
                }
            }
            return
        }
        attemptSubmission(report, silent = false)
    }

    private fun attemptSubmission(
        report: SupportReport,
        silent: Boolean,
    ) {
        lifecycleScope.launch {
            if (!activeSubmissions.add(report.id)) return@launch
            var savedLocally = false
            try {
                val state = withContext(Dispatchers.IO) { submissions.load(report.id).state }
                if (state == SupportSubmissionState.SUBMITTED ||
                    (silent && state == SupportSubmissionState.DRAFT)
                ) {
                    return@launch
                }
                if (!silent && currentReport?.id == report.id) showPreview(report)
                savedLocally = withContext(Dispatchers.IO) { runCatching { store.save(report) }.isSuccess }
                if (!savedLocally) {
                    if (!silent) message("Could not save the report. You can still copy or export it.")
                    return@launch
                }
                val outcome =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            submissions.transition(report.id, SupportSubmissionState.SUBMITTING)
                            SupportTicketTransport.send(report, store.packageReport(report))
                        }
                    }
                outcome.fold(
                    onSuccess = { reference ->
                        // SUBMITTED is only ever set from a receipt the transport has already validated.
                        submissions.transition(
                            report.id,
                            SupportSubmissionState.SUBMITTED,
                            reference = reference,
                        )
                        if (silent) {
                            message("Report submitted. Support reference $reference")
                        } else {
                            AlertDialog
                                .Builder(this@SupportActivity)
                                .setTitle("Report submitted.")
                                .setMessage("Support reference $reference")
                                .setPositiveButton("Close", null)
                                .show()
                                .also(SupportDesign::style)
                        }
                    },
                    onFailure = { error ->
                        val errorText =
                            when (error) {
                                is SupportPermanentRejectedException -> "Rejected: ${error.message}"
                                is java.net.UnknownHostException -> "Could not resolve the support server."
                                is javax.net.ssl.SSLException ->
                                    "Could not establish a secure connection to support."
                                is java.net.SocketTimeoutException -> "The support server did not respond in time."
                                else -> "Submission could not be confirmed."
                            }
                        submissions.transition(
                            report.id,
                            SupportSubmissionState.SUBMISSION_FAILED,
                            lastError = errorText,
                        )
                        if (!silent) {
                            val toast =
                                if (error is SupportPermanentRejectedException) {
                                    "Submission rejected (${error.statusCode}). Edit the report, or copy/export it."
                                } else {
                                    "Submission could not be confirmed. Retry, email, copy or export the report."
                                }
                            message(toast)
                        }
                    },
                )
            } finally {
                activeSubmissions.remove(report.id)
                if (!silent && currentReport?.id == report.id && preview) showPreview(report, saved = savedLocally)
            }
        }
    }

    private fun packageFor(
        report: SupportReport,
        action: (File) -> Unit,
    ) {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { runCatching { store.packageReport(report) }.getOrNull() }
            if (file == null) {
                message("Could not create the diagnostic package. You can still copy the report.")
            } else {
                runCatching { action(file) }.onFailure {
                    message("No compatible app opened. You can still copy or export the report.")
                }
            }
        }
    }

    private fun runIo(
        success: String,
        error: String,
        action: () -> Unit,
    ) {
        lifecycleScope.launch {
            val completed = withContext(Dispatchers.IO) { runCatching(action).isSuccess }
            message(if (completed) success else error)
        }
    }

    private fun copy(report: SupportReport) {
        runCatching { SupportTransport.copy(this, report) }
            .onSuccess { message("Diagnostic report copied.") }
            .onFailure { message("Could not copy the diagnostic report.") }
    }

    private fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun screen(
        title: String,
        subtitle: String? = null,
    ): LinearLayout {
        editorSnapshot = null
        preview = false
        return SupportDesign.column(this).also {
            it.header(title, subtitle)
            setContentView(SupportDesign.frame(this, it))
        }
    }

    companion object {
        private val activeSubmissions =
            java.util.concurrent.ConcurrentHashMap
                .newKeySet<String>()
        private const val EXTRA_REPORT = "support.report"
        private const val EXTRA_ARTWORK = "support.artwork"
        private const val EXTRA_ARTWORK_REPORT = "support.artworkReport"
        private const val EXTRA_SOURCE_GAME = "support.sourceGame"
        private const val EXTRA_SOURCE_REPORT = "support.sourceReport"

        fun intent(
            context: Context,
            report: SupportReport? = null,
            game: Game? = null,
        ): Intent =
            Intent(context, SupportActivity::class.java).apply {
                report?.let { putExtra(EXTRA_REPORT, it.json) }
                if (report != null && game != null) {
                    putExtra(EXTRA_SOURCE_GAME, game)
                    putExtra(EXTRA_SOURCE_REPORT, report.id)
                }
                game?.displayCoverUrl()?.let {
                    putExtra(EXTRA_ARTWORK, it)
                    putExtra(EXTRA_ARTWORK_REPORT, report?.id)
                }
            }
    }
}
