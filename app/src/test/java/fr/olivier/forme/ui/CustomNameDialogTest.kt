package fr.olivier.forme.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.olivier.forme.feature.library.data.LibraryRepository
import fr.olivier.forme.feature.library.ui.CUSTOM_NAME_FIELD_TAG
import fr.olivier.forme.feature.library.ui.CustomNameDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * V2.30: "Personnaliser le nom" of a library entry. Default screen size: a filled text field in a dialog never gets
 * idle under Robolectric at w411dp-xxhdpi (see EditIntakeDialogTest).
 */
@RunWith(AndroidJUnit4::class)
class CustomNameDialogTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun savesTheNewNameAndOffersTheOriginalBack() {
        var saved: String? = null
        var reset = false
        rule.setContent {
            CustomNameDialog(
                LibraryRepository.EntryNames(french = "Tirage vertical", english = "Lat Pulldown", custom = "Tirage poitrine"),
                onSave = { saved = it },
                onReset = { reset = true },
                onDismiss = {},
            )
        }
        rule.onNode(hasText("Nom anglais : Lat Pulldown")).assertExists()
        rule.onNodeWithTag(CUSTOM_NAME_FIELD_TAG).performTextReplacement(" ")
        rule.onNode(hasText("Enregistrer")).assertIsNotEnabled() // blank: nothing to save
        rule.onNodeWithTag(CUSTOM_NAME_FIELD_TAG).performTextReplacement("Tirage devant")
        rule.onNode(hasText("Enregistrer") and hasClickAction()).performClick()
        assertEquals("Tirage devant", saved)
        rule.onNode(hasText("Nom d'origine") and hasClickAction()).performClick()
        assertTrue(reset)
    }
}
