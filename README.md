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

The app is available in English and German (Settings → Language), with light/dark mode and a choice of color themes, a custom hue, or wallpaper colors (Settings → Appearance).

## Building

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
