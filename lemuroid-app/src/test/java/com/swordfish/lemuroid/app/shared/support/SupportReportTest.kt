package com.swordfish.lemuroid.app.shared.support

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.swordfish.lemuroid.app.gemrating.GemDiscIdentity
import com.swordfish.lemuroid.app.shared.game.SessionExitEvidence
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SupportReportTest {
    @Test fun confirmedPspIdentityCanPopulateReport() {
        val trace = "psp_guest_save=v4 disc=ULUS12345 request=0@-"

        fun report(system: String) = SupportReport.create("gameplay", "Game problem", trace, system = system)
        assertEquals("ULUS12345", report("psp")["discSerial"])
        assertEquals(SupportReport.NOT_CAPTURED, report("ps2")["discSerial"])
    }

    @Test
    fun sparseReportMatchesIntakeFieldLimits() {
        val report =
            SupportReport.create(
                "settings",
                "Game problem",
                "",
                gameTitle = "a".repeat(600),
                selectedEngineSHA256 = "NOT_APPLICABLE",
            )
        assertEquals(SupportReport.NOT_CAPTURED, report["selectedEngineSHA256"])
        assertEquals(SupportReport.NOT_CAPTURED, report["diagnostic"])
        assertEquals(512, report["game"].length)
    }

    @Test
    fun sourceDiscEvidenceRetainsCartridgeAndOnlyExportsConfirmedId() {
        val cartridge = "78bb531a-8ef3-4390-9713-3e6dfb7852e1"
        val disc = GemDiscIdentity.SourceDisc("redump:123", "Source title", "verified", false)
        val report = SupportReport.create("gameplay", "Input", null, cartridgeId = cartridge)
        val confirmed = report.withSourceDisc(GemDiscIdentity.Match.Confirmed(disc))
        assertEquals(cartridge, confirmed["cartridgeId"])
        assertEquals(disc.id, confirmed["sourceDiscId"])
        assertFalse(confirmed.json.contains(disc.title))
        val review = SupportReport.parse(confirmed.json).withSourceDisc(GemDiscIdentity.Match.Review(listOf(disc)))
        assertEquals("Source disc needs review", review["sourceDiscConfidence"])
        assertEquals(SupportReport.NOT_CAPTURED, review["sourceDiscId"])
        assertEquals(cartridge, review["cartridgeId"])
    }

    @Test
    fun structuredEvidenceSurvivesPlayerEditsAndRoundTrip() {
        val report =
            SupportReport
                .create(
                    "failure recovery",
                    "Crash or freeze",
                    "requestedEngine=Play!; actualEngine=UNKNOWN\nlastVerifiedStage=HOST_INIT\n" +
                        "selectedEngineVersion=abc123\nGL_RENDERER=Adreno 840\ncoreFrameCount=0",
                    system = "ps2",
                ).withPlayerDetails("Loading freezes", "Crash or freeze", "Every time")
        val reopened = SupportReport.parse(report.json)
        assertEquals("Play!", reopened.diagnosticValue("requestedEngine"))
        assertEquals("UNKNOWN", reopened.diagnosticValue("actualEngine"))
        assertEquals("HOST_INIT", reopened["lastVerifiedStage"])
        assertEquals("abc123", reopened["selectedEngineVersion"])
        assertEquals("0", reopened["coreFrameCount"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened.diagnosticValue("saveWrite"))
        assertEquals(report.json, reopened.json)
    }

    @Test
    fun p0DiagnosticFieldsRoundTripForReportCD9MFMNUFS78() {
        val engineVersion = "779680ade075d2d2a4c589c6a8d57a8e26c116c0-c52120d5f73a"
        val engineSha = "0123456789abcdef".repeat(4)
        val session = "2f618378-3838-4d0a-b356-5c7d60b9cea7"
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash or freeze",
                "selectedEngineVersion=$engineVersion\nlastVerifiedStage=GUEST_BOOT\n" +
                    "failure=PROCESS_EXIT\nstartupRecovery=false\nsaveWrite=UNKNOWN\n" +
                    "androidProcessExit=reason=1; status=0; timestamp=1764912000000\n" +
                    "process=cartdeck:game; pid=4242",
                gameTitle = "Perfect Dark",
                engine = "Xenia",
                session = session,
                launchStage = "GUEST_BOOT",
                selectedEngineSHA256 = engineSha,
                host = "xenia-host-fixture",
                hostBuild = "xenia-host-build-fixture",
                exitMatchStatus = "MATCHED",
                saveScope = SupportReport.UNKNOWN,
                androidExitStatus = SupportReport.AndroidExitStatus("1", "0", "4242", "1764912000000", "false"),
            )
        val reopened = SupportReport.parse(report.json)
        assertEquals(report.json, reopened.json)
        assertEquals(2, JSONObject(reopened.json).getInt("diagnosticSchemaVersion"))
        assertFalse(JSONObject(reopened.json).has("androidExitStatus"))
        assertEquals("1", reopened["androidExitReason"])
        assertEquals("0", reopened["androidExitCode"])
        assertEquals("4242", reopened["androidExitPid"])
        assertEquals("1764912000000", reopened["androidExitTimestamp"])
        assertEquals("false", reopened["androidShutdownIntent"])
        assertEquals(SupportReport.DIAGNOSTIC_SCHEMA_VERSION.toString(), reopened["diagnosticSchemaVersion"])
        assertEquals("Xenia", reopened["engine"])
        assertEquals(session, reopened["session"])
        assertEquals(engineVersion, reopened["selectedEngineVersion"])
        assertEquals(engineSha, reopened["selectedEngineSHA256"])
        assertEquals("cartdeck:game", reopened["processName"])
        assertEquals("xenia-host-fixture", reopened["host"])
        assertEquals("xenia-host-build-fixture", reopened["hostBuild"])
        assertEquals("MATCHED", reopened["exitMatchStatus"])
        assertEquals(SupportReport.UNKNOWN, reopened["saveScope"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["saveWriteAt"])
        assertEquals(
            "graphicsDriver=NOT_CAPTURED; nativeError=NOT_CAPTURED",
            reopened["captureUnavailableReason"],
        )
        assertEquals("PROCESS_EXIT", reopened.diagnosticValue("failure"))
        assertEquals("GUEST_BOOT", reopened.diagnosticValue("lastVerifiedStage"))
        assertEquals("false", reopened.diagnosticValue("startupRecovery"))
        assertEquals(SupportReport.UNKNOWN, reopened.diagnosticValue("saveWrite"))
        assertEquals(
            SupportReport.AndroidExitStatus("1", "0", "4242", "1764912000000", "false"),
            reopened.androidExitStatus,
        )
    }

    @Test
    fun sparseFailureReportExplainsMissingCaptureForReportCDHQ6K28G3AK() {
        val sparse =
            SupportReport.create(
                "failure recovery",
                "Crash or freeze",
                null,
                gameTitle = "Conflict: Desert Storm II",
                system = "PS2",
            )
        val reopened = SupportReport.parse(sparse.json)
        assertEquals(sparse.json, reopened.json)
        assertEquals(SupportReport.NOT_CAPTURED, reopened["engine"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["launchStage"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened.diagnosticValue("failure"))
        assertEquals(SupportReport.NOT_CAPTURED, reopened.diagnosticValue("lastVerifiedStage"))
        // HS-3: the sparse reason now also names missing graphics/native-error evidence.
        assertEquals(
            "engine=NOT_CAPTURED; failure=NOT_CAPTURED; lastVerifiedStage=NOT_CAPTURED; " +
                "graphicsDriver=NOT_CAPTURED; nativeError=NOT_CAPTURED",
            reopened["captureUnavailableReason"],
        )
        val withGraphicsEvidence =
            SupportReport.create(
                "failure recovery",
                "Crash or freeze",
                "graphicsDriver=vulkan-fixture; nativeError=0x2a",
                gameTitle = "Conflict: Desert Storm II",
                system = "PS2",
            )
        assertEquals(
            "engine=NOT_CAPTURED; failure=NOT_CAPTURED; lastVerifiedStage=NOT_CAPTURED",
            SupportReport.parse(withGraphicsEvidence.json)["captureUnavailableReason"],
        )
        val explained =
            SupportReport.create(
                "failure recovery",
                "Crash or freeze",
                null,
                gameTitle = "Conflict: Desert Storm II",
                system = "PS2",
                captureUnavailableReason = "Diagnostic capture was unavailable when the failure was recovered",
            )
        assertEquals(
            "Diagnostic capture was unavailable when the failure was recovered",
            SupportReport.parse(explained.json)["captureUnavailableReason"],
        )
    }

    @Test
    fun schemaVersion1ReportsWithoutDiagnosticFieldsStillParse() {
        val legacy =
            JSONObject(SupportReport.create("settings", "Other", null).json).apply {
                listOf(
                    "diagnosticSchemaVersion",
                    "processName",
                    "selectedEngineSHA256",
                    "host",
                    "hostBuild",
                    "exitMatchStatus",
                    "saveScope",
                    "saveWriteAt",
                    "captureUnavailableReason",
                    "androidExitStatus",
                    "androidExitReason",
                    "androidExitCode",
                    "androidExitPid",
                    "androidExitTimestamp",
                    "androidShutdownIntent",
                ).forEach { remove(it) }
            }
        val reopened = SupportReport.parse(legacy.toString())
        assertEquals(1, JSONObject(reopened.json).getInt("schemaVersion"))
        assertEquals(SupportReport.NOT_CAPTURED, reopened["diagnosticSchemaVersion"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["processName"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["selectedEngineSHA256"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["hostBuild"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["exitMatchStatus"])
        assertEquals(SupportReport.NOT_CAPTURED, reopened["captureUnavailableReason"])
        assertEquals(SupportReport.AndroidExitStatus(), reopened.androidExitStatus)
    }

    @Test
    fun recoveryIdAndUnmatchedExitAreIndependentOfSessionPid() {
        val session = "9a7e405d-4d9a-412b-9a39-996be5d06790"
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash",
                "pid=4242",
                session = session,
                androidExitStatus = SupportReport.AndroidExitStatus(),
            )
        assertEquals(SupportReport.NOT_CAPTURED, report.androidExitStatus.pid)
        assertEquals(
            report.withRecoveryIdentity(session).id,
            SupportReport.parse(report.json).withRecoveryIdentity(session).id,
        )
        assertFalse(report.id == report.withRecoveryIdentity(session).id)
    }

    @Test
    fun diagnosticV2RejectsNestedPayloadAndRedactsFlatEvidence() {
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash",
                "nativeError=password=fixture-secret; pipeline_ab_active=true",
                session = "/storage/emulated/0/private/session",
                androidExitStatus = SupportReport.AndroidExitStatus(shutdownIntent = "token=fixture-token"),
            )
        val json = JSONObject(report.json)
        assertEquals(2, json.getInt("diagnosticSchemaVersion"))
        assertFalse(json.has("androidExitStatus"))
        assertFalse(report.json.contains("fixture-secret"))
        assertFalse(report.json.contains("fixture-token"))
        assertFalse(report.json.contains("/storage/"))
        assertEquals("true", report["pipeline_ab_active"])
        json.put("androidExitStatus", JSONObject().put("reason", "1"))
        assertTrue(runCatching { SupportReport.parse(json.toString()) }.isFailure)
        json.remove("androidExitStatus")
        json.put("unexpectedField", "fixture")
        assertTrue(runCatching { SupportReport.parse(json.toString()) }.isFailure)
        json.remove("unexpectedField")
        json.put("androidExitPid", 42)
        assertTrue(runCatching { SupportReport.parse(json.toString()) }.isFailure)
        json.remove("androidExitPid")
        assertTrue(runCatching { SupportReport.parse(json.toString()) }.isFailure)
    }

    @Test
    fun legacyDraftExitObjectIsFlattenedWithoutChangingVersion() {
        val json = JSONObject(SupportReport.create("settings", "Other", null).json)
        json.put("diagnosticSchemaVersion", 1)
        json.remove("androidExitReason")
        json.put("androidExitStatus", JSONObject().put("reason", "1").put("status", "token=fixture-token"))
        val reopened = SupportReport.parse(json.toString())
        assertEquals("1", reopened["diagnosticSchemaVersion"])
        assertEquals("1", reopened.androidExitStatus.reason)
        assertFalse(JSONObject(reopened.json).has("androidExitStatus"))
        assertFalse(reopened.json.contains("fixture-token"))
    }

    private fun assertDistinctReportsSurviveReopenAndExportWithTheirOwnIdentity(context: Context) {
        val current = SupportReport.create("gameplay", "Sound", "frame_window=current", gameTitle = "Second cartridge")
        val historical = SupportReport.create("gameplay", "Sound", "frame_window=old", gameTitle = "First cartridge")
        val older =
            SupportReport.parse(
                JSONObject(historical.json)
                    .put("createdAtMillis", current.createdAtMillis - 1_000L)
                    .put("createdAt", "2026-11-27T20:00:00.000Z")
                    .put("versionCode", 91756280)
                    .toString(),
            )
        val store = SupportReportStore(context)
        store.save(older)
        store.save(current)
        val reopened = SupportReportStore(context)
        val retrieved = reopened.list().associateBy { it.id }

        assertEquals(setOf(older.id, current.id), retrieved.keys)
        for (report in listOf(older, current)) {
            val selected = retrieved.getValue(report.id)
            assertEquals(report.createdAtMillis, selected.createdAtMillis)
            assertEquals(report["versionCode"], selected["versionCode"])
            assertEquals(report["createdAt"], selected["createdAt"])
            assertEquals(report["diagnostic"], selected["diagnostic"])
            val archive = reopened.packageReport(selected)
            assertEquals(report.packageName, archive.name)
            ZipFile(archive).use { zip ->
                assertEquals(report.json, zip.getInputStream(zip.getEntry("report.json")).bufferedReader().readText())
                assertEquals(report.text, zip.getInputStream(zip.getEntry("report.txt")).bufferedReader().readText())
            }
            SupportTransport.copy(context, selected)
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            assertEquals(
                report.text,
                clipboard.primaryClip
                    ?.getItemAt(0)
                    ?.text
                    ?.toString(),
            )
            val email = SupportTransport.shareIntent(context, selected, archive, email = true)
            assertTrue(email.getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains(report.id))
            assertTrue(email.getParcelableExtra<Uri>(Intent.EXTRA_STREAM).toString().endsWith(report.packageName))
        }
    }

    @Test
    fun previewAndArchiveShareTheSameRedactedSnapshot() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash or freeze",
                "core=Play!\npath=/storage/emulated/0/Private/game.iso\n" +
                    "token=unstructured\nAuthorization: Bearer private-token\nuri=content://provider/private\n" +
                    "GL_RENDERER=Adreno (TM) 840",
                gameTitle = "Conflict: Desert Storm",
                system = "PS2",
                engine = "Play!",
            )
        for (value in listOf(report.text, report.json)) {
            assertFalse(value.contains("/storage/"))
            assertFalse(value.contains("content://provider"))
            assertFalse(value.contains("private-token"))
            assertFalse(value.contains("unstructured"))
            assertTrue(value.contains("Adreno (TM) 840"))
        }
        val store = SupportReportStore(context)
        store.save(report)
        assertEquals(report.id, store.list().single().id)
        ZipFile(store.packageReport(report)).use { zip ->
            assertEquals(2, zip.size())
            assertEquals(
                report.text,
                zip.getInputStream(zip.getEntry("report.txt")).bufferedReader().use { it.readText() },
            )
            assertEquals(
                report.json,
                zip.getInputStream(zip.getEntry("report.json")).bufferedReader().use { it.readText() },
            )
        }
        assertEquals(1, JSONObject(report.json).getInt("schemaVersion"))
        store.delete(report.id)
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun retainedHistoryIsBoundedAndExpiredReportsAreRemoved() {
        val store = SupportReportStore(ApplicationProvider.getApplicationContext<Context>())
        val latest = System.currentTimeMillis()
        repeat(12) { index ->
            val json =
                JSONObject(SupportReport.create("settings", "Other", null).json)
                    .put("createdAtMillis", latest - TimeUnit.MINUTES.toMillis(index.toLong()))
            store.save(SupportReport.parse(json.toString()))
        }
        val expired =
            JSONObject(SupportReport.create("settings", "Other", null).json)
                .put("createdAtMillis", latest - TimeUnit.DAYS.toMillis(15))
        store.save(SupportReport.parse(expired.toString()))
        assertEquals(10, store.list().size)
        assertEquals(latest, store.list().first().createdAtMillis)
        assertTrue(store.list().none { it.id == expired.getString("id") })
    }

    @Test
    fun persistedReportsExportAndEmailByIdentityWithReadOnlyAttachments() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // FileProvider caches its canonical root per authority. Exercise all attachments in this sandbox.
        assertDistinctReportsSurviveReopenAndExportWithTheirOwnIdentity(context)
        val report =
            SupportReport.create(
                "failure recovery",
                "Crash or freeze",
                "GL_VENDOR=Qualcomm; GL_RENDERER=Adreno (TM) 840",
                gameTitle = "Conflict: Desert Storm",
                system = "PS2",
                engine = "Play!",
            )
        val store = SupportReportStore(context)
        val archive = store.packageReport(report)
        val action = SupportTransport.shareIntent(context, report, archive, email = true)
        val uri = requireNotNull(action.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals(Intent.ACTION_SEND, action.action)
        assertEquals(Intent.ACTION_SENDTO, action.selector?.action)
        assertEquals("application/zip", action.type)
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.support", uri.authority)
        assertEquals(listOf(SupportTransport.EMAIL), action.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList())
        assertTrue(action.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().contains("PS2 | Conflict: Desert Storm"))
        assertTrue(action.getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains("Adreno (TM) 840"))
        assertEquals(uri, action.clipData?.getItemAt(0)?.uri)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, action.flags)
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        SupportTransport.copy(context, report)
        assertEquals(report.text, clipboard.primaryClip?.getItemAt(0)?.text)
    }

    @Test
    fun supportSubmissionUsesOnlyDedicatedProductionIntake() {
        val endpoint = SupportTicketTransport.checkedEndpoint()
        assertEquals("https://cartdeck-support-intake.vercel.app/api/support/intake", endpoint.toExternalForm())
        val rejected =
            listOf(
                "https://prestwich.dev/api/support/intake",
                "http://cartdeck-support-intake.vercel.app/api/support/intake",
                "https://cartdeck-support-intake.vercel.app/other",
                "https://cartdeck-support-intake.vercel.app:8443/api/support/intake",
                "https://cartdeck-support-intake.vercel.app/api/support/intake?redirect=true",
                "https://cartdeck-support-intake.vercel.app/api/support/intake#fragment",
                "https://cartdeck-support-intake.vercel.app.example.org/api/support/intake",
            )
        for (address in rejected) {
            assertTrue(address, runCatching { SupportTicketTransport.checkedEndpoint(URL(address)) }.isFailure)
        }
    }

    @Test
    fun ticketRequiresAcknowledgementForTheSameReport() {
        val id = SupportReport.create("settings", "Other", null).id
        val receipt = JSONObject().put("accepted", true).put("reportId", id).put("reference", "CD-58")
        assertEquals("CD-58", SupportTicketTransport.validateReceipt(id, receipt.toString()))
        assertTrue(
            runCatching { SupportTicketTransport.validateReceipt("another-report", receipt.toString()) }.isFailure,
        )
        assertTrue(SupportTicketTransport.enabled)
    }

    @Test
    fun androidExitIsScopedToProcessPidAndLaunchTime() {
        assertTrue(SessionExitEvidence.matches("cartdeck:game", 42, 14L, "cartdeck:game", 42, 13L))
        assertFalse(SessionExitEvidence.matches("cartdeck:ps2next", 42, 14L, "cartdeck:game", 42, 13L))
        assertFalse(SessionExitEvidence.matches("cartdeck:game", 41, 14L, "cartdeck:game", 42, 13L))
        assertFalse(SessionExitEvidence.matches("cartdeck:game", 42, 12L, "cartdeck:game", 42, 13L))
        assertFalse(SessionExitEvidence.matches("cartdeck:game", 0, 14L, "cartdeck:game", 0, 13L))
    }

    @Test
    fun anrTraceRetainsBoundedFramesForTheSelectedProcess() {
        val trace =
            """
            ----- pid 42 at 2026-11-26 -----
              at com.cartdeck.Engine.waitForFrame(Engine.kt:32)
            arbitrary personal data
            ----- end 42 -----
            ----- pid 55 at 2026-11-26 -----
              at com.other.Example.unrelated(Example.java:5)
            """.trimIndent()
        assertEquals(
            "  at com.cartdeck.Engine.waitForFrame(Engine.kt:32)",
            SessionExitEvidence.selectAnrFrames(trace, 42),
        )
        assertNull(SessionExitEvidence.selectAnrFrames(trace, 80))
    }
}
