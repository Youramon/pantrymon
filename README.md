<img src="docs/logo.png" width="84" alt="Pantrymon AI logo" />

# Pantrymon AI

Local-first Android companion app for **Pantry Inventory**, **Shopping List**, **Meal Planner**, and **AI Chef** recommendations — designed to pair with [Fud AI](https://github.com/Youramon/foodramon-ai).

## How it pairs with Fud AI (100% local on-device)
1. **Reads today's logged nutrition & body metrics** from **Android Health Connect** (`NutritionRecord`, `WeightRecord`, `BodyFatRecord`, burned calories, and workouts).
2. **Computes daily targets & remaining macro/micro gaps** using your local profile (Mifflin-St Jeor / Katch-McArdle) or custom overrides.
3. **Suggests meals & manages pantry + shopping list** via your own API keys (**BYOK**: Google Gemini, OpenAI / OpenRouter / custom OpenAI-compatible, Anthropic Claude).
4. **Hands cooked recipes back to Fud AI** via `fudai://add-meal?d=...` (opens Fud AI's confirmation import sheet) or rich plain-text copy fallback.

## Kitchen & Recipes
- **Kitchen Equipment (optional)** (Settings → Kitchen Equipment): specify your stove type, heat scale (e.g. 1–9), burner sizes (e.g. 2 large, 2 small), oven, airfryer, microwave, and extra appliances so AI Chef and Meal Planner tailor recipes and cooking steps to your kitchen.
- **My recipes** (Settings, AI Chef, or planner menu): save suggestions, search them, scale servings, cook them with pantry deduction, put missing ingredients on the shopping list, and see how often you cooked them.
- **Export** any recipe as schema.org/Recipe JSON, or open it directly in [OpenCook](https://github.com/oliexdev/openCook).

## Sync between devices
Pantry and shopping list can be kept in sync across the devices of a household (Settings → Sync) — no account, no cloud:
- **Same Wi-Fi:** devices find each other automatically (NSD) while the app is open; you can also add `ip:port` manually.
- **Self-hosted server (optional):** `server/` contains a tiny Python server (Docker Compose included) for syncing outside your home network, see [server/README.md](server/README.md).
- Create a household on one device, share the code, join on the others. Per item, the most recent change wins; deletions propagate.
- Limits: sync only runs while the app is open; requests are signed but not encrypted on the local network (use a TLS proxy for the server); device clocks should be roughly correct (±5 min).

The shopping list's manual "+" editor also supports adding many items at once (one per line).

The app is available in English and German (Settings → Language), with light/dark mode and a choice of color themes, a custom hue, or wallpaper colors (Settings → Appearance).

## Open Source & F-Droid Readiness
- **Barcode scanning:** Uses 100% open-source **ZXing** (Apache 2.0) + OpenFoodFacts lookup with zero Google Play Services / ML Kit dependencies.
- **License:** [MIT](LICENSE)
- **Fastlane metadata:** `fastlane/metadata/android/` (EN/DE) and recipe template in `docs/fdroid-metadata.yml`.

## Building

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```
