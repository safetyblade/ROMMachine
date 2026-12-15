package com.swordfish.lemuroid.app.mobile.feature.help

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import com.swordfish.lemuroid.app.mobile.feature.gamemenu.ControllerSettingsActivity
import com.swordfish.lemuroid.app.mobile.feature.shelf.ShelfStore
import com.swordfish.lemuroid.app.mobile.shared.compose.ui.CartridgeLibraryTheme
import com.swordfish.lemuroid.app.shared.support.SupportActivity

/**
 * Standalone contextual Help Centre host for activities outside MainActivity
 * (such as Game Menu, Controller settings, and Support). Keeps active gameplay
 * sessions intact while displaying the same offline bundled article catalogue.
 */
class HelpCentreActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val articleId = intent.getStringExtra(EXTRA_ARTICLE_ID)
        val category = intent.getStringExtra(EXTRA_CATEGORY)
        setContent {
            CartridgeLibraryTheme(ShelfStore.readSavedAppearance(this)) {
                HelpCentreScreen(
                    modifier = Modifier.safeDrawingPadding(),
                    initialArticleId = articleId,
                    initialCategory = category,
                    onAction = { target ->
                        when (target) {
                            HelpActionTarget.OPEN_CONTROLLERS ->
                                startActivity(Intent(this, ControllerSettingsActivity::class.java))
                            HelpActionTarget.OPEN_SUPPORT ->
                                startActivity(SupportActivity.intent(this))
                            else -> finish()
                        }
                    },
                    onOpenSupport = { startActivity(SupportActivity.intent(this)) },
                    onBack = ::finish,
                )
            }
        }
    }

    companion object {
        const val EXTRA_ARTICLE_ID = "cartdeck.help.article"
        const val EXTRA_CATEGORY = "cartdeck.help.category"

        internal fun intent(
            context: Context,
            articleId: String? = null,
            category: HelpCategory? = null,
        ): Intent =
            Intent(context, HelpCentreActivity::class.java).apply {
                if (!articleId.isNullOrBlank()) putExtra(EXTRA_ARTICLE_ID, articleId)
                if (category != null) putExtra(EXTRA_CATEGORY, category.name)
            }
    }
}
