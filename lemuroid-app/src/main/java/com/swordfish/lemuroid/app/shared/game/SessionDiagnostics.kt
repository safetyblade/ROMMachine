package com.swordfish.lemuroid.app.shared.game

import android.content.Context
import com.swordfish.lemuroid.app.shared.support.SupportReport
import com.swordfish.lemuroid.lib.library.db.entity.Game

/** Shared Java/Kotlin entrypoint. Host milestones are not evidence of guest execution. */
object SessionDiagnostics {
    @JvmStatic
    fun stage(
        context: Context,
        stage: String,
        runtimeReceipt: String?,
    ) {
        runCatching {
            val checkpoint = GameSessionCheckpoint(context)
            val session = checkpoint.current()?.getProperty("session") ?: return
            val fields = mutableMapOf("lastNativeSampleAt" to System.currentTimeMillis().toString())
            runtimeReceipt?.let { fields["runtimeReceipt"] = it }
            checkpoint.observe(stage, fields, session)
        }
    }

    fun report(
        context: Context,
        title: String,
        system: String,
        requestedEngine: String,
        diagnostic: String? = null,
        game: Game? = null,
    ): SupportReport {
        val checkpoint = GameSessionCheckpoint(context)
        val record =
            checkpoint.current()?.takeIf {
                game == null || it.getProperty("cartridgeId") == game.cartridgeId
            }
        return SupportReport.create(
            source = "gameplay",
            category = "Game problem",
            diagnostic =
                buildString {
                    if (record != null) append(checkpoint.describe(record))
                    appendLine("requestedEngine=${record?.getProperty("requestedEngine") ?: requestedEngine}")
                    diagnostic?.let { appendLine(it) }
                },
            gameTitle = title,
            system = system,
            engine = record?.getProperty("actualEngine") ?: SupportReport.UNKNOWN,
            session = record?.getProperty("session"),
            cartridgeId = game?.cartridgeId ?: record?.getProperty("cartridgeId"),
            mediaFormat = record?.getProperty("mediaFormat"),
            launchStage = record?.getProperty("stage"),
        )
    }
}
