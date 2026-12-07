# MentorApp API contract

Base URL: `https://mentorapp.co.za/api/` (Android: `ApiConfig.BASE_URL`).
Website root: `https://mentorapp.co.za/` (Android: `ApiConfig.WEB_URL`). Uploads: `https://mentorapp.co.za/uploads/...`.

## Conventions (new MentorApp endpoints)

* JSON in, JSON out, UTF-8. `Content-Type: application/json`.
* Every response: `{ "success": true, ... }` or `{ "success": false, "error": "MACHINE_CODE", "message": "Human sentence" }`
  with a sensible HTTP status (400 bad input, 401 auth, 402 NO_BALANCE, 404 not found, 429 limits, 500/502 upstream).
* Identity headers sent by the app on every call (`api/ApiClient.kt`):
  * `X-Mentor-Code` – the mentor code the student joined with (uppercase alphanumerics).
  * `X-Device-Id` – random UUID per install (always present).
  * `X-User-Id` – account id if the student logged in (NOT trusted on its own).
  * `Authorization: Bearer <token>` – login token, if logged in.
  * `X-App-Version`.
* POST bodies built with `ApiClient.withIdentity()` also include `mentor_code`, `device_id`, and `user_id` (when logged in).
  Body values win over headers.
* A **student** is identified per mentor by `(mentor_id, device_id)`; when a valid Bearer token is present the student row is
  linked to that user account (and an account's balance follows it across devices for that mentor).
* Balances are **per mentor per student**. The server is the only authority.

## Error codes the app handles specially

| code | where | app behaviour |
|---|---|---|
| `INVALID_CODE` (404) | tenant/config | "mentor code not found" |
| `MENTOR_INACTIVE` (403) | tenant/config | treated like invalid; asks for a new code |
| `NO_BALANCE` (402) | scans/analyze, scans/consume | opens Scan Store |
| `MENTOR_KEY_LIMIT` (429) | scans/analyze, ai/* | "scanner busy, try again later" |
| `MENTOR_KEY_INVALID` (502) | scans/analyze, ai/* | "contact your mentor" (+WhatsApp button) |
| `LICENSE_INVALID` / `LICENSE_EXPIRED` | messages/* when a licence_key is sent and bad | licence prompt |

---

## Tenant

### `GET tenant/config.php?code=XXXX`
```json
{ "success": true, "tenant": {
  "mentor_id": 12, "code": "DEMO",
  "app_name": "Demo Trading Academy", "tagline": "Learn. Scan. Trade.",
  "logo_url": "uploads/logos/12.png", "splash_url": null,
  "skin": "midnight|neon|glass|royal|carbon",
  "accent_color": "#3B82F6", "background_color": "#0B1220",
  "modules": { "scanner": true, "bot": true, "signals": true, "education": true, "news": true },
  "scanner_name": "AI Chart Scanner",
  "strategies": [ { "key": "price_action", "name": "Price Action", "emoji": "🎯", "tagline": "..." } ],
  "broker_links": [ { "name": "Exness", "url": "https://...", "logo_url": null, "note": "Recommended" } ],
  "support_whatsapp": "27821234567", "support_email": "help@demo.co.za",
  "disclaimer": "...",
  "scan_packs": [ { "id": "3", "name": "Starter", "scans": 20, "price_zar": 150.00, "popular": false } ],
  "subscription_plans": [ { "id": "1", "name": "Monthly", "days": 30, "price_zar": 299.00, "description": "Signals + bot" } ],
  "free_scans": 5,
  "layout": { "home_template": "command", "background": "aurora", "card_style": "glass", "corner": "rounded",
              "font": "system", "icon_style": "gradient", "motion": "full", "dock": "floating", "show_greeting": true,
              "hero_label": "SIGNAL CHANNEL", "tools_order": ["scanner","bot","pulse","academy"],
              "tool_labels": { "scanner": {"title":"","subtitle":""}, "bot": {"title":"","subtitle":""},
                               "pulse": {"title":"","subtitle":""}, "academy": {"title":"","subtitle":""} } },
  "updated_at": "2026-11-28 10:00:00"
} }
```
`support_email` falls back to the platform support address `support@mentorapp.co.za` when the mentor has not set one.
`logo_url`/`splash_url` may be relative to the uploads root or absolute. `strategies` lists only the mentor's **enabled**
strategies in display order (built-in keys: price_action, scalping, swing, breakout, trend_following, support_resistance,
smart_money, supply_demand; mentors may add custom keys with their own prompt).

## Scans (AI Chart Scanner + AI-Algo Bot)

### `POST scans/analyze.php`
Body: `{ mentor_code, device_id, user_id?, image_base64 (JPEG, no data: prefix), strategy (key), symbol ("AUTO" or broker symbol), timeframe ("AUTO"|"M1".."W1"), source ("scanner"|"bot") }`

Server: resolve mentor (active) → student (create on first sight with min(`free_scans`, mentor's scan pool) scans, deducted from the pool; 0 when the pool is empty) → `balance > 0` else `402 NO_BALANCE`
→ load strategy prompt (mentor override → built-in) → resolve the platform Gemini key, or a saved mentor key during rollout
→ call Gemini `generateContent` with the image + prompt, JSON response mode → on 429/RESOURCE_EXHAUSTED `MENTOR_KEY_LIMIT`,
on a missing or rejected platform configuration `AI_ERROR`, on a rejected saved mentor key `MENTOR_KEY_INVALID` → parse JSON → **deduct 1 scan atomically only after a valid answer** → log.

Response:
```json
{ "success": true, "balance": 17, "model": "gemini-2.5-flash-lite",
  "result": { "trend": "BULLISH", "confidence": 72, "patterns": ["Hammer"], "support": "1.0820", "resistance": "1.0910",
              "bias": "...", "timeframe": "H1", "entry": "1.0850", "stop_loss": "1.0815 (below swing low)",
              "take_profit": "1.0920", "rr_ratio": "1:2.0", "strategy": "one sentence reason" } }
```
(The app splits "price (reason)" itself — return the model's strings as-is.)

### `GET scans/balance.php` → `{ success, balance, free_remaining, total_used }`
### `POST scans/consume.php` body `{ ...identity, feature }` → `{ success, balance }` or 402 `NO_BALANCE`
### `POST scans/refund.php` body `{ ...identity, scan_id }` (server-side use / admin) → `{ success, balance }`
### `POST scans/redeem.php` body `{ ...identity, code }` → `{ success, scans, balance }`
Errors: `CODE_NOT_FOUND` (404), `CODE_USED` (409), `CODE_EXPIRED` (410), `CODE_OTHER_MENTOR` (403), `RATE_LIMITED` (429).
Codes belong to one mentor; single-use unless `max_uses > 1`; one redemption per student per code.

## Payments (PayFast — SANDBOX for every mentor for now)

### `POST payments/payfast_create.php`
Body `{ ...identity, kind: "scan_pack"|"subscription", item_id }` → creates a `payments` row (status PENDING, unique reference)
```json
{ "success": true, "reference": "MA-12-AB12CD34", "sandbox": true,
  "checkout_url": "https://mentorapp.co.za/pay/payfast.php?ref=MA-12-AB12CD34",
  "return_url": "https://mentorapp.co.za/pay/return.php",
  "cancel_url": "https://mentorapp.co.za/pay/cancel.php" }
```
`pay/payfast.php` renders an auto-submitting form to `https://sandbox.payfast.co.za/eng/process` with a correct MD5 signature
(passphrase included), `return_url=…/pay/return.php?ref=`, `cancel_url=…/pay/cancel.php?ref=`, `notify_url=…/api/payments/payfast_itn.php`,
`m_payment_id=<reference>`, `amount`, `item_name`.

### `POST payments/payfast_itn.php` (PayFast → server)
Validate signature, source (sandbox: skip IP check), amount equals the payment row, and server-to-server validate against
`https://sandbox.payfast.co.za/eng/query/validate`. On `payment_status=COMPLETE` (idempotent): mark payment COMPLETE and credit
scans (scan_pack) or extend the subscription (subscription). Always answer 200.

### `GET payments/status.php?reference=...` → `{ success, status: "PENDING|COMPLETE|FAILED|CANCELLED", message, balance? }`
Only the student who created it can read it.

## Subscriptions
### `GET subscriptions/status.php` → `{ success, subscription: null | { type, expires_at: "Y-m-d H:i:s", days_left } }`
Buying a plan extends from max(now, current expiry).

## AI helpers (same server-side Gemini configuration; no scan charged; rate limited per student per day)
### `POST ai/tutor.php` body `{ ...identity, question, context }` → `{ success, answer }`
### `POST ai/narrate.php` body `{ ...identity, system, prompt, max_tokens }` → `{ success, text }`

## Messages (mentor → students)
Read/delete state is per student (device / account). `license_key` optional: without it the student gets the mentor's broadcast
messages; with a valid licence of this mentor they also get messages targeted at that licence's product.
* `GET messages/list.php?license_key=` → `{ success, unread, messages: [ { id, mentor_name, subject, message, created_at ("Y-m-d H:i:s"), timestamp (epoch ms), is_read, priority ("normal|high|urgent"), attachment_url } ] }` newest first
* `GET messages/detail.php?id=&license_key=` → `{ success, message: {...} }` (marks read)
* `POST messages/mark_read.php` `{ ...identity, license_key, message_id | all:true }` → `{ success }`
* `POST messages/delete.php` `{ ...identity, license_key, message_id }` → `{ success }` (hides for this student only)
* `GET messages/unread.php?license_key=` → `{ success, count, has_urgent, latest_id, latest_subject }`

## News
* `GET news/list.php` → `{ success, news: [ { id, title, body, image_url, link_url, category ("update|analysis|news|event"), impact ("low|medium|high"|null), created_at } ] }` newest first, max 50.

## Legacy endpoints the app still calls (keep their exact shapes)

Read the Kotlin sources listed to match field names exactly; scope everything to the mentor identified by `X-Mentor-Code`.

| Endpoint | Kotlin source |
|---|---|
| `trading_api.php?endpoint=validate_license|get_symbols|check_app_version|get_product_details|get_product_by_apicode|get_product_by_id|get_product_images` | `api/ApiService.kt` (Retrofit interface + `LicenseResponse`, `ProductDetails`, `ProductImagesResponse`, `VersionResponse` in `api/VersionResponse.kt`, `SymbolsResponse` in `models/Symbol.kt`), `utils/LicenseValidator.kt` (`isLicenseUsable`, `getStatusMessage` extension fns) |
| `signals.php?apiKey=|licenseKey=[&symbol=]` → `SignalsResponse { success, signals:[Signal] }` | `api/ApiService.kt`, `api/SignalListener.kt` |
| `register_user.php` (Volley JSON) | `RegisterActivity.kt` |
| `login_user.php` (Retrofit, `LoginRequest/LoginResponse`) | `LoginActivity.kt`, `api/ApiService.kt` |
| `update_subscription.php`, `check_subscription.php` | `api/ApiService.kt` |
| `community/get_feed.php, like_post.php, create_post.php (multipart), get_profile.php, follow_user.php, check_username.php, register.php`, comments endpoints | `fragments/*.kt`, `CreatePostActivity.kt`, `UserProfileActivity.kt`, `CommunityRegistrationActivity.kt`, `CommentsActivity.kt`, `adapters/*`, `utils/VolleyMultipartRequest.kt` |
| `messages/*` used by `MessageDetailActivity` via `api/MessagingApiService.kt` | `api/MessagingApiService.kt` |

Product images are served from `https://mentorapp.co.za/uploads/products/<file>` (see `utils/GlideModule.kt`, `utils/ImageUtils.kt`).

---

## Signals feed rules (`signals.php`)

* Only signals with `status = open` and `type` exactly `"BUY"` or `"SELL"` are returned (the app executes every signal as a
  MARKET order and treats anything that is not `"BUY"` as SELL). Pending orders, closed, cancelled and ignored signals are never returned.
* `comment` is always the product name (the app filters on it); the mentor's note is in the extra field `note`.
* `lots`: the mentor's volume, or the product's `default_lots` when the product's volume mode is "students use their own lot settings"
  (the app's per-symbol lot settings then override it).
* Extra fields (ignored by older apps): `note`, `source` (`portal` | `copier`).

## Mentor credits (dashboard only, no app impact)

* `mentors.scan_credits` (scan pool): bought by the mentor (scan bundles) or gifted by the super admin. Generating redeem codes costs
  codes × scans × uses; revoking returns the unredeemed part. Free scans for new students come from the pool. Mentor-side manual
  balance adjustments move scans between the pool and the student. Student scan-pack purchases (PayFast) do **not** touch the pool,
  nor do refunds of failed scans. `scans/redeem.php` is unchanged.
* `mentors.licence_credits`: bought at the platform licence price (default R150) or gifted. Issuing a key costs 1 credit
  (super admin issues for free). A licence purchase generates its keys automatically on the COMPLETE ITN.

## MT5 trade copier (mentor's terminal → server)

Auth: header `X-Copier-Token: mac_<40 hex>` (or `Authorization: Bearer …`, or `token` in the body). Tokens are created/revoked on the
dashboard "MT5 copier" page and stored as sha256 hashes. Errors: `COPIER_TOKEN_INVALID` (401), `MENTOR_INACTIVE` (403),
`NO_PRODUCT` (404), `RATE_LIMITED` (429).

### `POST copier/push.php`
```json
{ "product_api_code": "", "ea_version": "1.00",
  "events": [ { "event": "open|modify|close", "ticket": 123456, "symbol": "XAUUSD", "broker_symbol": "XAUUSD.m",
                "type": "BUY|SELL|BUY_LIMIT|SELL_LIMIT|BUY_STOP|SELL_STOP|BUY_STOP_LIMIT|SELL_STOP_LIMIT",
                "volume": 0.10, "price": 2650.50, "sl": 2640.0, "tp": 2670.0, "comment": "", "time": "2026.11.28 10:00:00",
                "age_seconds": 2 } ] }
```
→ `{ success, product: {name, api_code}, results: [ { ticket, event, status, signal_id, message } ] }` (max 50 events per call).
`status`: `published` | `pending` | `filled` | `duplicate` | `updated` | `closed` | `cancelled` | `ignored` | `unknown` | `error`.

* Target product: `product_api_code` (must be the mentor's) → token's product → mentor's default product → first active product.
* `open` + BUY/SELL → new signal (`source=copier`, `status=open`) exactly like a portal signal; deduped by (token, ticket).
  If the position is older than the platform's `copier_stale_minutes` (default 10) it is stored with `status=ignored` and not published.
* `open` + pending type → stored with `status=pending` (not published). A later `open` BUY/SELL with the same ticket (the filled
  position) turns it into an open market signal.
* `modify` → updates SL/TP (and the price of a pending order). `close` → `status=closed` + `closed_price`/`closed_at`
  (pending → `cancelled`). Both are informational: the app does not modify or close students' trades.

### `POST copier/heartbeat.php`
Body `{ product_api_code?, ea_version, account, server, broker, positions, pending, queued, connected }`
→ `{ success, server_time, token_name, product: {name, api_code} | null }`. Shown as online/offline on the dashboard.

## Tenant `layout` (app home screen, "Mentor OS")

Always present in `tenant/config.php` with every field filled; the server validates everything (unknown/invalid → default).

| field | values | default |
|---|---|---|
| `home_template` | `command` (hero channel card + 2-column tools) · `compact` (full-width rows) · `focus` (tools first, channel card below) | `command` |
| `background` | `aurora` · `stars` · `gradient` · `solid` | `aurora` |
| `card_style` | `glass` · `solid` · `outline` · `elevated` | `glass` |
| `corner` | `sharp` · `rounded` · `pill` | `rounded` |
| `font` | `system` · `rounded` · `condensed` · `serif` · `mono` | `system` |
| `icon_style` | `gradient` · `outline` · `solid` | `gradient` |
| `motion` | `full` · `reduced` | `full` |
| `dock` | `floating` · `classic` | `floating` |
| `show_greeting` | boolean | `true` |
| `hero_label` | text ≤ 24 chars (may be empty = no label) | `SIGNAL CHANNEL` |
| `tools_order` | permutation of exactly `scanner`, `bot`, `pulse`, `academy` | that order |
| `tool_labels.<tool>.title` / `.subtitle` | text ≤ 24 / ≤ 60 chars; empty = the app's default label | empty |

Stored in `mentors.layout_json`; edited on the dashboard page "Layout & style". Changing it bumps `updated_at`.
