package com.youramon.pantrymon.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.graphics.Insets
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import kotlin.math.roundToInt
import com.youramon.pantrymon.AppContainer
import com.youramon.pantrymon.FakeAndroidKeyStore
import com.youramon.pantrymon.MainActivity
import com.youramon.pantrymon.PantrymonApp
import com.youramon.pantrymon.model.ChefIngredientUsage
import com.youramon.pantrymon.model.ChefMealProposal
import com.youramon.pantrymon.model.ChefMessage
import com.youramon.pantrymon.model.KitchenEquipment
import com.youramon.pantrymon.model.MealPlanSlot
import com.youramon.pantrymon.model.MealSlotType
import com.youramon.pantrymon.model.PantryItemDraft
import com.youramon.pantrymon.model.PlannedIngredient
import com.youramon.pantrymon.model.PlannedMeal
import com.youramon.pantrymon.model.StoveHeatScale
import com.youramon.pantrymon.model.ThemeColor
import com.youramon.pantrymon.model.ThemeMode
import com.youramon.pantrymon.model.ThemePalette
import com.youramon.pantrymon.ui.theme.dynamicColorsAvailable
import com.youramon.pantrymon.ui.planner.PlannerUiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Runs the real MainActivity on a German device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30, 35], qualifiers = "de-w400dp-h850dp-xxhdpi", application = PantrymonApp::class)
class AppUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val container: AppContainer
        get() = ApplicationProvider.getApplicationContext<PantrymonApp>().container

    /** The app shows nothing until the theme is loaded. */
    @Before fun waitForApp() = rule.waitUntil(10_000) {
        rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().isNotEmpty()
    }

    /** AppCompat keeps the language in a static field, which would leak into the next test. */
    @After fun resetLanguage() = rule.runOnUiThread {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    }

    private fun waitForText(text: String, substring: Boolean = false) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    private fun screenshot(name: String) {
        val dir = System.getenv("SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        // captureToImage() waits for a hardware frame that never comes under Robolectric.
        val image = rule.runOnUiThread {
            val view = WindowInspector.getGlobalWindowViews().last { it.width > 0 }
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(dir, "$name-${android.os.Build.VERSION.SDK_INT}.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 90, it)
        }
    }

    // Android 13+ switches the language itself, which Robolectric does not simulate.
    @Config(sdk = [30])
    @Test fun languageCanBeSwitchedInSettings() {
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("English"))
        screenshot("settings-de")
        rule.onNodeWithText("English").performClick()
        waitForText("Settings")
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Language"))
        assertEquals("en", java.util.Locale.getDefault().language)
        screenshot("settings-en")
    }

    @Test fun plannedMealOpensInOpenCook() {
        val date = PlannerUiState.defaultWeekMonday().toString()
        runBlocking {
            container.mealPlanRepository.upsertSlot(
                MealPlanSlot(
                    id = MealPlanSlot.slotId(date, MealSlotType.LUNCH), dateIso = date, slotType = MealSlotType.LUNCH,
                    meal = PlannedMeal(
                        title = "Linsen-Bolognese", summary = "Viel **Protein**.", prepTimeMinutes = 30, calories = 640,
                        protein = 34.0, carbs = 88.0, fat = 14.0, fiber = 19.0,
                        ingredients = listOf(PlannedIngredient("Linsen", 80.0, "g"), PlannedIngredient("Pasta", 90.0, "g")),
                        instructions = listOf("Linsen **20 Minuten** kochen.", "Mit Pasta servieren.")
                    )
                )
            )
        }
        rule.onAllNodesWithText("Planer").onFirst().performClick()
        waitForText("Linsen-Bolognese")
        rule.onAllNodesWithText("Linsen-Bolognese").onFirst().performClick()
        waitForText("Exportieren")
        screenshot("meal")
        rule.onNodeWithText("Exportieren").performScrollTo().performClick()
        waitForText("In OpenCook öffnen")
        rule.onNodeWithText("In OpenCook öffnen").performClick()

        var started: Intent? = null
        rule.waitUntil(10_000) {
            started = shadowOf(rule.activity.application).nextStartedActivity ?: started
            started != null
        }
        assertEquals("com.food.opencook", started!!.`package`)
        assertEquals("text/plain", started!!.type)
        val connection = URL(started!!.getStringExtra(Intent.EXTRA_TEXT)).openConnection() as HttpURLConnection
        val page = connection.inputStream.use { it.readBytes() }.decodeToString()
        assertTrue(page, "Linsen-Bolognese" in page && "Linsen 20 Minuten kochen." in page)
    }

    @Test fun themeColorCanBeChanged() {
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        val list = rule.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText("Farbe: Grün"))
        screenshot("color-green")
        rule.onNodeWithContentDescription("Blau").performClick()
        waitForText("Farbe: Blau")
        screenshot("color-blue")
        rule.onNodeWithContentDescription("Eigene Farbe").performClick()
        waitForText("Farbe: Eigene Farbe")
        rule.onNodeWithContentDescription("Farbton wählen")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(300f) }
        rule.waitUntil(5_000) {
            rule.waitForIdle() // lets the save, which starts on the main thread, finish
            runBlocking { container.settingsStore.themeColor.first() } == ThemeColor(ThemePalette.CUSTOM, 300)
        }
        screenshot("color-custom")
        rule.onNodeWithText("Dunkel").performClick()
        val wallpaper = "Passend zum Hintergrundbild"
        if (!dynamicColorsAvailable) rule.onNodeWithContentDescription(wallpaper).assertDoesNotExist()
        listOfNotNull("Orange", "Rot", "Grau", wallpaper.takeIf { dynamicColorsAvailable }, "Grün").forEach { name ->
            rule.onNodeWithContentDescription(name).performClick()
            waitForText("Farbe: $name")
            screenshot("color-dark-$name")
        }
        if (dynamicColorsAvailable) {
            rule.onNodeWithText("Hell").performClick()
            rule.onNodeWithContentDescription(wallpaper).performClick()
            waitForText("Farbe: $wallpaper")
            screenshot("color-light-wallpaper")
        }
    }

    @Test fun chatRecipeIsSavedCookedAndRestocked() {
        runBlocking {
            container.pantryRepository.addItems(listOf(PantryItemDraft(name = "Reis", quantity = 500.0, unit = "g")))
            container.chefRepository.append(
                ChefMessage(
                    isUser = false,
                    content = "### Idee\n\n**Viel Protein**, wenig Aufwand:\n\n- schnell\n- günstig",
                    mealProposals = listOf(
                        ChefMealProposal(
                            name = "Curry-Reis", servings = 2.0, calories = 1200, protein = 80.0, carbs = 140.0, fat = 30.0,
                            pantryIngredients = listOf(ChefIngredientUsage("Reis", 200.0, "g")),
                            missingIngredients = listOf(ChefIngredientUsage("Kokosmilch", 1.0, "cans")),
                            instructions = listOf("Reis **kochen**.", "Servieren.")
                        )
                    )
                )
            )
        }
        rule.onAllNodesWithText("Koch-KI").onFirst().performClick()
        waitForText("Curry-Reis")
        screenshot("chat")
        rule.onNodeWithText("Speichern").performScrollTo().performClick()
        waitForText("Gespeichert")
        screenshot("chat-saved")

        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onNodeWithText("Meine Rezepte").performClick()
        waitForText("Noch nicht gekocht")
        rule.waitForIdle()
        screenshot("recipes")
        rule.onNodeWithText("Curry-Reis").performClick()
        waitForText("Portionen: 2")
        waitForText("Es fehlt: Kokosmilch")
        screenshot("recipe")
        rule.onNodeWithText("Fehlendes auf die Einkaufsliste (1)").performScrollTo().performClick()
        rule.onNodeWithText("Jetzt kochen").performScrollTo().performClick()
        waitForText("1× gekocht", substring = true)
        rule.waitUntil(5_000) { runBlocking { container.pantryRepository.snapshot().single().quantity == 300.0 } }

        rule.onNodeWithContentDescription("Zurück").performClick()
        rule.onNodeWithContentDescription("Zurück").performClick()
        rule.onAllNodesWithText("Einkauf").onFirst().performClick()
        waitForText("Kokosmilch")
        rule.onNode(isToggleable()).performClick()
        waitForText("1 Abgehakte in Vorrat übernehmen")
        assertEquals(setOf("Reis"), pantryNames())
        screenshot("shopping")
        rule.onNodeWithText("1 Abgehakte in Vorrat übernehmen").performClick()
        waitForText("1 Artikel in den Vorrat übernommen")
        assertEquals(setOf("Reis", "Kokosmilch"), pantryNames())
    }

    @Test fun kitchenEquipmentCanBeConfiguredInSettings() {
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Küchenausstattung"))
        rule.onNodeWithText("Küchenausstattung").performClick()

        waitForText("Herd / Kochfeld")
        rule.onNodeWithText("Herd / Kochfeld").performClick()

        val list = rule.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText("1–9"))
        rule.onNodeWithText("1–9").performClick()
        list.performScrollToNode(hasText("2 groß · 2 klein"))
        rule.onNodeWithText("2 groß · 2 klein").performClick()

        list.performScrollToNode(hasText("Airfryer / Heißluftfritteuse"))
        rule.onNodeWithText("Airfryer / Heißluftfritteuse").performClick()
        list.performScrollToNode(hasText("Mikrowelle"))
        rule.onNodeWithText("Mikrowelle").performClick()

        list.performScrollToNode(hasText("Speichern"))
        rule.onNodeWithText("Speichern").performClick()

        waitForText("Herd (1–9, 2 groß, 2 klein) · Airfryer · Mikrowelle")
        val saved = runBlocking { container.settingsStore.currentCookingPreferences().kitchenEquipment }
        assertTrue(saved.hasStove)
        assertEquals(com.youramon.pantrymon.model.StoveHeatScale.ONE_TO_NINE, saved.stoveHeatScale)
        assertEquals(2, saved.stoveLargeBurners)
        assertEquals(0, saved.stoveMediumBurners)
        assertEquals(2, saved.stoveSmallBurners)
        assertTrue(saved.hasAirfryer)
        assertTrue(saved.hasMicrowave)
    }

    private fun pantryNames() = runBlocking { container.pantryRepository.snapshot().map { it.name }.toSet() }

    companion object {
        @JvmStatic @BeforeClass fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Test fun shoppingQuickAddButtonAddsItemWithoutQuantity() {
        rule.onAllNodesWithText("Einkauf").onFirst().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("Brot")
        rule.onNodeWithTag("quickAddButton").assertTextContains("Hinzufügen").performClick()
        rule.waitUntil(10_000) {
            runBlocking { container.shoppingRepository.snapshot() }.any { it.name == "Brot" && it.quantity == null }
        }
    }

    @Test fun syncSettingsCreateHouseholdShowsCode() {
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Synchronisierung"))
        rule.onNodeWithText("Synchronisierung").performClick()
        rule.onNodeWithTag("syncSwitch").performClick()
        rule.onNodeWithTag("createHousehold").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("householdCode").fetchSemanticsNodes().isNotEmpty() }
        val code = container.syncConfig.currentCode()
        assertTrue(code, Regex("[A-Z2-7]{4}(-[A-Z2-7]{4}){3}").matches(code.orEmpty()))
        assertTrue(runBlocking { container.settingsStore.syncPrefs.first() }.enabled)
    }

    @Test fun shoppingBatchAddAddsOneItemPerLineAfterConfirmation() {
        rule.onAllNodesWithText("Einkauf").onFirst().performClick()
        rule.onNodeWithContentDescription("Einkaufsartikel hinzufügen").performClick()
        rule.onNodeWithTag("batchSwitch").performClick()
        rule.onNodeWithTag("batchField").performTextInput("Milch\nEier\nBrot")
        rule.onNodeWithTag("batchAddButton").performClick()
        waitForText("3 Artikel hinzufügen?")
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(10_000) {
            runBlocking { container.shoppingRepository.snapshot() }.map { it.name }.toSet() == setOf("Milch", "Eier", "Brot")
        }
        assertTrue(runBlocking { container.shoppingRepository.snapshot() }.all { it.quantity == null })
    }

    @Test fun costHintIsShownInCookingPreferencesAndKitchenEquipment() {
        val hint = "Je mehr du hier angibst"
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Küchenausstattung"))
        rule.onNodeWithText("Küchenausstattung").performClick()
        waitForText(hint, substring = true)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Kochpräferenzen", substring = true))
        rule.onAllNodesWithText("Kochpräferenzen", substring = true).onFirst().performClick()
        waitForText(hint, substring = true)
    }

    @Test fun pantryBatchAddAddsOneItemPerLineAfterConfirmation() {
        rule.onAllNodesWithText("Vorrat").onFirst().performClick()
        rule.onNodeWithText("Manuell").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("batchSwitch").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("batchSwitch").performClick()
        rule.onNodeWithTag("batchField").performTextInput("Mehl\nZucker\nSalz")
        rule.onNodeWithTag("batchAddButton").performClick()
        waitForText("3 Artikel hinzufügen?")
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(10_000) {
            runBlocking { container.pantryRepository.snapshot() }.map { it.name }.toSet() == setOf("Mehl", "Zucker", "Salz")
        }
        assertTrue(runBlocking { container.pantryRepository.snapshot() }.all { it.quantity == null })
    }

    @Test fun shoppingQuickAddCardStaysCompactAndShowsAddButton() {
        rule.onAllNodesWithText("Einkauf").onFirst().performClick()
        rule.onNodeWithTag("quickAddButton").assertExists()
        assertTrue(rule.onNodeWithTag("quickAddCard").getBoundsInRoot().height <= 260.dp)
        screenshot("shopping-quick-add")
    }

    @Test fun cookingPreferencesPantryOnlyAndLimitPersist() {
        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Kochpräferenzen", substring = true))
        rule.onAllNodesWithText("Kochpräferenzen", substring = true).onFirst().performClick()
        waitForText("Detailgrad der Anleitungen")

        val list = rule.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasText("Speichern"))
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasText("Speichern") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }

        list.performScrollToNode(hasTestTag("pantryOnlySwitch"))
        rule.onNodeWithTag("pantryOnlySwitch").performClick()

        list.performScrollToNode(hasTestTag("pantryLimitSwitch"))
        rule.onNodeWithTag("pantryLimitSwitch").performClick()
        list.performScrollToNode(hasTestTag("pantryLimitValue"))
        rule.onNodeWithTag("pantryLimitValue").assertTextContains("20")

        list.performScrollToNode(hasText("30"))
        rule.onNodeWithText("30").performClick()
        rule.onNodeWithTag("pantryLimitValue").assertTextContains("30")

        list.performScrollToNode(hasTestTag("estimatePieceWeightsSwitch"))
        rule.onNodeWithTag("estimatePieceWeightsSwitch").performClick()

        list.performScrollToNode(hasText("Speichern"))
        rule.onNodeWithText("Speichern").performClick()
        waitForText("Küchenausstattung")

        rule.waitUntil(10_000) {
            rule.waitForIdle()
            val prefs = runBlocking { container.settingsStore.currentCookingPreferences() }
            prefs.pantryOnlyMode && prefs.maxPantryItemsForAi == 30 && !prefs.estimatePieceWeights
        }
    }

    @Test fun pantryEditorIgnoresAccidentalDiagonalOrShortDownSwipe() {
        rule.onAllNodesWithText("Vorrat").onFirst().performClick()
        rule.onNodeWithText("Manuell").performScrollTo().performClick()
        waitForText("Zutat hinzufügen")

        rule.onNodeWithText("Datum wählen…").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Name der Zutat").performTextInput("Hafermilch")

        rule.onNodeWithText("Kategorie").performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x + 260f, center.y + 130f),
                durationMillis = 150L
            )
        }
        rule.waitForIdle()

        rule.onNodeWithText("Zutat hinzufügen").performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x, center.y + 90f),
                durationMillis = 120L
            )
        }
        rule.waitForIdle()

        rule.onNodeWithText("Zutat hinzufügen").assertExists()
        rule.onNodeWithText("Hafermilch").assertExists()
    }

    @Test fun chefInputStaysFlushAboveKeyboard() {
        rule.onAllNodesWithText("Koch-KI").onFirst().performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefInputBar").fetchSemanticsNodes().isNotEmpty()
        }

        val density = rule.activity.resources.displayMetrics.density
        val statusBarPx = (40f * density).roundToInt()
        val navBarPx = (24f * density).roundToInt()
        val imePx = (320f * density).roundToInt()

        fun dispatchInsets(imeBottomPx: Int) {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navBarPx))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeBottomPx))
                .build()
            rule.runOnUiThread {
                ViewCompat.dispatchApplyWindowInsets(rule.activity.window.decorView, insets)
            }
            rule.waitForIdle()
        }

        dispatchInsets(0)
        val rootHeight = rule.onRoot().getBoundsInRoot().height
        val beforeBounds = rule.onNodeWithTag("chefInputBar").getBoundsInRoot()

        dispatchInsets(imePx)
        val afterBounds = rule.onNodeWithTag("chefInputBar").getBoundsInRoot()

        assertTrue("Expected chefInputBar bottom (${afterBounds.bottom}) above IME (${rootHeight - 318.dp})", afterBounds.bottom <= rootHeight - 318.dp)
        assertTrue("Expected chefInputBar flush with IME top without double bottom gap (${afterBounds.bottom} vs ${rootHeight - 324.dp})", afterBounds.bottom >= rootHeight - 324.dp)
        assertTrue("Expected chefInputBar height >= 48.dp, got ${afterBounds.height}", afterBounds.height >= 48.dp)
        assertTrue("Expected chefInputBar below status bar, got top=${afterBounds.top}", afterBounds.top >= 40.dp)
        assertTrue("Expected chefInputBar to lift substantially (${beforeBounds.bottom} -> ${afterBounds.bottom})", afterBounds.bottom < beforeBounds.bottom - 150.dp)
        rule.onNodeWithTag("chefInputField").assertIsDisplayed()

        dispatchInsets(0)
        val restoredBounds = rule.onNodeWithTag("chefInputBar").getBoundsInRoot()
        assertTrue("Expected chefInputBar to restore near ${beforeBounds.bottom}, got ${restoredBounds.bottom}", restoredBounds.bottom >= beforeBounds.bottom - 2.dp)
    }

    @Test fun kitchenEquipmentSavedTogglesRenderThumbOnRight() {
        runBlocking {
            container.settingsStore.setThemeMode(ThemeMode.LIGHT)
            container.settingsStore.setThemeColor(ThemeColor())
            container.settingsStore.saveKitchenEquipment(
                KitchenEquipment(
                    hasStove = true,
                    stoveHeatScale = StoveHeatScale.ONE_TO_NINE,
                    stoveLargeBurners = 2,
                    stoveSmallBurners = 2,
                    hasOven = true,
                    hasAirfryer = true,
                    hasMicrowave = true
                )
            )
        }

        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Küchenausstattung"))
        rule.onNodeWithText("Küchenausstattung").performClick()

        waitForText("Herd / Kochfeld")

        val density = rule.activity.resources.displayMetrics.density
        val sampleOffsetPx = (10f * density).roundToInt()

        fun captureWindowBitmap(): Pair<Bitmap, IntArray> = rule.runOnUiThread {
            val view = WindowInspector.getGlobalWindowViews().last { it.width > 0 }
            val loc = IntArray(2).also { view.getLocationInWindow(it) }
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            bmp to loc
        }

        fun luminance(argb: Int): Float {
            val r = android.graphics.Color.red(argb) / 255f
            val g = android.graphics.Color.green(argb) / 255f
            val b = android.graphics.Color.blue(argb) / 255f
            return 0.2126f * r + 0.7152f * g + 0.0722f * b
        }

        fun assertThumbOnRight(tag: String, phase: String) {
            val bounds = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
            val (bmp, winLoc) = captureWindowBitmap()
            val cx = (((bounds.left + bounds.right) / 2f) - winLoc[0]).roundToInt()
            val cy = (((bounds.top + bounds.bottom) / 2f) - winLoc[1]).roundToInt().coerceIn(0, bmp.height - 1)
            val leftX = (cx - sampleOffsetPx).coerceIn(0, bmp.width - 1)
            val rightX = (cx + sampleOffsetPx).coerceIn(0, bmp.width - 1)
            val leftLum = luminance(bmp.getPixel(leftX, cy))
            val rightLum = luminance(bmp.getPixel(rightX, cy))
            assertTrue(
                "$phase: Expected $tag thumb on right (rightLum=$rightLum > leftLum=$leftLum + 0.2f)",
                rightLum - leftLum > 0.2f
            )
        }

        val list = rule.onAllNodes(hasScrollToNodeAction()).onFirst()
        list.performScrollToNode(hasTestTag("microwaveSwitch"))
        rule.waitForIdle()
        rule.onNodeWithTag("ovenSwitch").assertIsOn()
        rule.onNodeWithTag("airfryerSwitch").assertIsOn()
        rule.onNodeWithTag("microwaveSwitch").assertIsOn()

        assertThumbOnRight("ovenSwitch", "initial")
        assertThumbOnRight("microwaveSwitch", "initial")

        list.performScrollToNode(hasText("Herd / Kochfeld"))
        rule.waitForIdle()
        list.performScrollToNode(hasTestTag("microwaveSwitch"))
        rule.waitForIdle()

        assertThumbOnRight("ovenSwitch", "afterScroll")
        assertThumbOnRight("microwaveSwitch", "afterScroll")

        rule.onNodeWithTag("microwaveSwitch").performClick()
        rule.onNodeWithTag("microwaveSwitch").assertIsOff()
        rule.onNodeWithTag("microwaveSwitch").performClick()
        list.performScrollToNode(hasText("Herd / Kochfeld"))
        list.performScrollToNode(hasTestTag("microwaveSwitch"))
        rule.waitForIdle()
        rule.onNodeWithTag("microwaveSwitch").assertIsOn()
        assertThumbOnRight("microwaveSwitch", "afterToggleAndScroll")
    }

    @Test fun chatRecipeCardOpensInFullscreenAndClosesBackToChat() {
        runBlocking {
            container.pantryRepository.addItems(
                listOf(PantryItemDraft(name = "Kokosmilch", quantity = 400.0, unit = "ml"))
            )
            container.chefRepository.append(
                ChefMessage(
                    isUser = false,
                    content = "Hier ist ein passendes Abendessen.",
                    mealProposals = listOf(
                        ChefMealProposal(
                            name = "Thai-Curry",
                            servings = 2.0,
                            prepTimeMinutes = 25,
                            calories = 640,
                            protein = 35.0,
                            carbs = 65.0,
                            fat = 24.0,
                            pantryIngredients = listOf(ChefIngredientUsage("Kokosmilch", 200.0, "ml")),
                            missingIngredients = listOf(ChefIngredientUsage("Currypaste", 2.0, "EL")),
                            instructions = listOf(
                                "Currypaste anbraten.",
                                "Mit Kokosmilch ablöschen.",
                                "Gemüse zugeben.",
                                "Kurz köcheln lassen.",
                                "Mit Fischsauce abschmecken.",
                                "Mit Limette servieren."
                            ),
                            whyItFits = "Verbraucht vorhandene Kokosmilch."
                        )
                    )
                )
            )
        }

        rule.onAllNodesWithText("Koch-KI").onFirst().performClick()
        waitForText("Thai-Curry")
        waitForText("6 Zubereitungsschritte anzeigen")

        rule.onNodeWithText("Thai-Curry").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefRecipeFullscreen").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("chefRecipeFullscreen").assertIsDisplayed()
        rule.onNode(
            hasText("6. Mit Limette servieren.") and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("chefRecipeFullscreen"))
        ).performScrollTo().assertIsDisplayed()

        rule.onNode(
            hasText("Fehlendes auf Einkaufsliste") and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("chefRecipeFullscreen"))
        ).performScrollTo().performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodes(
                hasText("Fehlende Zutaten auf Einkaufsliste") and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("chefRecipeFullscreen"))
            ).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithContentDescription("Schließen").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefRecipeFullscreen").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Fehlende Zutaten auf Einkaufsliste").performScrollTo().assertIsDisplayed()

        rule.onNodeWithContentDescription("Im Vollbild öffnen").performScrollTo().performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefRecipeFullscreen").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Schließen").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefRecipeFullscreen").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun plannerMealCanBeAttachedAsContextInChefChat() {
        val slotDate = com.youramon.pantrymon.ui.planner.PlannerUiState.defaultWeekMonday()
        val slot = com.youramon.pantrymon.model.MealPlanSlot(
            id = "${slotDate}_dinner",
            dateIso = slotDate.toString(),
            slotType = com.youramon.pantrymon.model.MealSlotType.DINNER,
            servings = 2.0,
            meal = com.youramon.pantrymon.model.PlannedMeal(
                title = "Karotten-Linsen-Suppe",
                summary = "Wärmend und proteinreich.",
                calories = 520,
                protein = 28.0,
                carbs = 62.0,
                fat = 14.0,
                ingredients = listOf(
                    com.youramon.pantrymon.model.PlannedIngredient(
                        name = "Karotten",
                        amount = 200.0,
                        unit = "g"
                    )
                ),
                instructions = listOf("Alles 20 Minuten köcheln lassen.")
            )
        )
        runBlocking {
            container.mealPlanRepository.upsertSlot(slot)
        }

        rule.onAllNodesWithText("Planer").onFirst().performClick()
        waitForText("Karotten-Linsen-Suppe")
        rule.onNodeWithText("Karotten-Linsen-Suppe").performScrollTo().performClick()
        waitForText("Im Chat fragen")
        rule.onNodeWithText("Im Chat fragen").performScrollTo().performClick()

        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefAttachedContext").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Kontext: Karotten-Linsen-Suppe").assertIsDisplayed()
        assertTrue(runBlocking { container.chefRepository.snapshot().isEmpty() })

        rule.onNodeWithContentDescription("Kontext entfernen").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefAttachedContext").fetchSemanticsNodes().isEmpty()
        }

        rule.onNodeWithContentDescription("Gericht als Kontext wählen").performClick()
        waitForText("Aus dem Wochenplaner")
        waitForText("Karotten-Linsen-Suppe")
        rule.onNodeWithText("Karotten-Linsen-Suppe").performClick()

        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("chefAttachedContext").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Kontext: Karotten-Linsen-Suppe").assertIsDisplayed()
    }

    @Test fun cookingWithUnitMismatchPromptsManualDeduction() {
        val tofuId = runBlocking {
            val tofu = com.youramon.pantrymon.model.PantryItem(
                name = "Tofu",
                quantity = 2.0,
                unit = "pack",
                location = com.youramon.pantrymon.model.PantryLocation.FRIDGE,
                category = com.youramon.pantrymon.model.PantryCategory.PROTEIN
            )
            container.pantryRepository.addItem(tofu)
            container.savedRecipeRepository.save(
                com.youramon.pantrymon.model.SavedRecipe(
                    title = "Tofu-Pfanne",
                    calories = 420,
                    protein = 28.0,
                    carbs = 20.0,
                    fat = 22.0,
                    servings = 1.0,
                    ingredients = listOf(
                        com.youramon.pantrymon.model.PlannedIngredient(
                            name = "Tofu",
                            amount = 200.0,
                            unit = "g"
                        )
                    ),
                    instructions = listOf("Tofu anbraten.")
                )
            )
            tofu.id
        }

        rule.onAllNodesWithText("Einstellungen").onFirst().performClick()
        rule.onNodeWithText("Meine Rezepte").performClick()
        waitForText("Tofu-Pfanne")
        rule.waitForIdle()
        rule.onNodeWithText("Tofu-Pfanne").performClick()
        waitForText("Portionen: 1")
        rule.onNodeWithText("Jetzt kochen").performScrollTo().performClick()

        rule.waitUntil(10_000) {
            rule.onAllNodesWithTag("pantryMismatchDialog").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Tofu").assertIsDisplayed()
        rule.onNodeWithText("Rezept: 200 g · Vorrat: 2 pack").assertIsDisplayed()
        rule.onNodeWithTag("pantryMismatchConfirm").performClick()

        rule.waitUntil(10_000) {
            val remaining = runBlocking { container.pantryRepository.snapshot() }
            remaining.singleOrNull { it.id == tofuId }?.quantity == 1.0
        }
    }
}
