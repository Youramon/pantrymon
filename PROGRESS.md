# Pantrymon AI Build Progress

## Milestones
- [x] **Milestone 1:** Repo setup, Gradle/CI workflows, AndroidManifest, Domain Models, Room DB, Repositories, BackupCodec, FudAiHandoff & Milestone 1 Unit Tests
- [x] **Milestone 2:** Health Connect integration, OpenFoodFacts + CameraX/ML Kit Barcode scanner, Speech dictation, Material 3 Theme & Pantry / Shopping / Settings Compose UI + Unit Tests
- [x] **Milestone 3:** Multi-provider BYOK AI clients (Gemini, OpenAI/OpenRouter/Custom, Anthropic), Pantry/Shopping Vision & Text parsers, AI Chef with tool calling & Recipe Cards + Unit Tests
- [x] **Milestone 4:** Meal Planner data layer, Room v2 migration (`meal_plan_slots`, `saved_recipes`), Shopping Consolidator & Variante-1 compact AI planning engine + Unit Tests
- [x] **Milestone 5:** Planner Compose UI, 5th tab navigation, on-demand cooking instructions, shopping consolidation preview & favorites
- [x] **Milestone 6:** Crash fix for week plan generation, Markdown in chat, burned calories from Health Connect, OpenCook/JSON export, in-app language switch, recipe collection (Room v3)
- [x] **Milestone 7:** Custom Pantrymon AI app logo & adaptive icons, optional Kitchen Equipment settings (stove type, heat scale, burner sizes, oven, airfryer, microwave, extra appliances) wired into AI Chef, Meal Planner & cooking steps, version `0.2.0`
- [x] **Milestone 8:** Household sync (per-item last-write-wins with tombstones, Room v4, HMAC-signed `POST /sync`, in-app NanoHTTPD peer server + NSD discovery, self-hosted Python server), visible quick-add button and batch add in the shopping list, cost hint + recently-cooked dishes for AI prompts

## Last Verification
- **Milestone 1:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed (exit code 0; 15 unit tests passed).
- **Milestone 2:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed (exit code 0; 18 unit tests passed including `OpenFoodFactsClientTest` and `HealthNutritionAggregationTest`).
- **Milestone 3:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed (exit code 0; 30 unit tests passed including `PantryAiParserTest`, `ChefToolsTest`, and `AiWireSerializationTest`).
- **Milestone 4:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed (exit code 0; 39 unit tests passed including `MealPlanShoppingConsolidatorTest`, `MealPlanParserTest`, `MealPlanRepositoryTest`, and `BackupCodecTest`).
- **Milestone 5:** `./gradlew :app:testDebugUnitTest :app:assembleDebug` passed (exit code 0; 39 unit tests passed, clean Debug APK build with Planner UI & 5th navigation tab).
- **Milestone 6:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed (exit code 0; 66 tests passed including Robolectric UI tests and the Room 2 → 3 migration). Not yet tested on a device.
- **Milestone 7:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed (exit code 0; 73 tests passed including `KitchenEquipmentTest`, `BackupCodecTest`, `StringResourcesTest`, and Robolectric UI tests).
- **Milestone 8:** `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed (exit code 0; 129 unit tests, 0 failed, 0 skipped, including sync merge/store/auth/manager, peer round-trip, Kotlin↔Python interop and Robolectric UI tests); `python3 -m unittest discover -s server/tests` OK (11 tests). Not yet tested on a physical device (NSD discovery, background behavior); Docker image untested.
