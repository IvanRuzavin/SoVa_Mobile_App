# SoVa backend (Cloudflare Worker)

Sits between the app and the Claude API so the API key never ships in the APK.
Only the two Firebase users listed in `ALLOWED_EMAILS` can call it.

## One-time setup
1. Get a Claude API key at https://console.anthropic.com (Settings → API keys) and add some credit (Billing).
   Optional: set a monthly spend limit there.
2. Create a free Cloudflare account at https://dash.cloudflare.com/sign-up.
3. In `wrangler.toml`, replace the two placeholder emails in `ALLOWED_EMAILS` with your two Firebase login emails.
4. In this folder (`backend/`):
   ```
   npm install
   npx wrangler login
   npx wrangler secret put ANTHROPIC_API_KEY     (paste the key when asked)
   npx wrangler deploy
   ```
   `deploy` prints the URL, e.g. `https://sova-backend.<your-subdomain>.workers.dev`.
5. Add that URL to the project's `local.properties` (in the root folder, next to `sdk.dir`):
   ```
   sova.backendUrl=https://sova-backend.<your-subdomain>.workers.dev
   ```
   Then Sync Gradle and run the app again.

## Day to day
- Logs: `npx wrangler tail`
- After editing `src/index.ts`: `npx tsc --noEmit` then `npx wrangler deploy`
- Health check: open the URL in a browser; it should show `{"ok":true,...}`
