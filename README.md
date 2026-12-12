# Pantrymon AI

Local-first Android companion app for **Pantry Inventory**, **Shopping List**, **Meal Planner**, and **AI Chef** recommendations — designed to pair with [Fud AI](https://github.com/Youramon/foodramon-ai).

## How it pairs with Fud AI (100% local on-device)
1. **Reads today's logged nutrition & body metrics** from **Android Health Connect** (`NutritionRecord`, `WeightRecord`, `BodyFatRecord`).
2. **Computes daily targets & remaining macro/micro gaps** using your local profile (Mifflin-St Jeor / Katch-McArdle) or custom overrides.
3. **Suggests meals & manages pantry + shopping list** via your own API keys (**BYOK**: Google Gemini, OpenAI / OpenRouter / custom OpenAI-compatible, Anthropic Claude).
4. **Hands cooked recipes back to Fud AI** via `fudai://add-meal?d=...` (opens Fud AI's confirmation import sheet) or rich plain-text copy fallback.

## Building

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```
