# MentorApp server — cPanel deployment guide

Everything in this folder is uploaded to the web root of **https://mentorapp.co.za** (usually `public_html/`).
Plain PHP 8.0+ and MySQL/MariaDB — no Composer, no framework, no Node.

```
public_html/
  index.php  join.php  privacy.php  terms.php  .htaccess
  api/        JSON API used by the Android app (+ api/lib = shared code, blocked from the web)
  admin/      mentor dashboard + super-admin area
  pay/        PayFast checkout / return / cancel pages
  assets/     site.css, app.js
  uploads/    logos, splash images, product & news images (scripts cannot run here)
  mt5/        MentorApp_TradeCopier.mq5 (MT5 Expert Advisor, downloadable) + README.md
  database/   mentorapp.sql (new installs) + upgrade_002.sql (upgrade an existing DB); blocked from the web
  includes/   website layout (blocked from the web)
```

Platform support address everywhere (site, legal pages, mentors' default support email, notices): **support@mentorapp.co.za**
(`SUPPORT_EMAIL` in `config.local.php`; the public address can also be changed under *Platform settings*).

## 0. Upgrading an existing installation

Run each upgrade file **once, in order**, on a database imported from an older `mentorapp.sql` (back up first):

* `database/upgrade_002.sql` — mentor billing/credits + MT5 copier (details below).
* `database/upgrade_003.sql` — adds `mentors.layout_json` for the *Layout & style* page (app home template, background,
  cards, corners, font, icons, motion, dock, greeting, hero label, tool order and labels). Existing mentors keep the defaults
  until they save the page. No other steps.

* `database/upgrade_004.sql` and `database/upgrade_005.sql` — bank transfer proofs and review notices.
* `database/upgrade_006.sql` — mentor-collected student scan pack payments, proof review and private student chat. In **Scan packs → Payment methods & terms**, enable the methods students can use. Approved packs come out of the mentor's scan pool.
* `database/upgrade_007.sql` — adds Telegram and Discord contact links to **Modules & support** and links proofs sent from chat to their purchases.
* `database/upgrade_008.sql` — adds one-at-a-time licence issuance and a subscription policy per key. Apply it before updating the PHP files. Confirmed licence purchases add credits. Existing keys keep their product policy, and unassigned purchased keys can be used one at a time for the same product and type.

* `database/upgrade_009.sql` — adds student licence purchases to the payment proof workflow.
* `database/upgrade_010.sql` — adds optional USD prices for scan packs and one-time licences and records USD order amounts. Apply it before updating the PHP files. In **Mentor billing → Payment methods & terms**, enable a USD payment method, then enter USD base prices on scan packs and licences. The server calculates rand prices from a cached [Frankfurter reference rate](https://frankfurter.dev/) and locks the payable amount on each new order. Android checkout uses ZAR in South Africa and USD elsewhere. Rand-only items are available in South Africa.

### Upgrade 002 details

If you already imported the first `mentorapp.sql`:
1. **Back up** the database (cPanel → Backup, or phpMyAdmin → Export).
2. Upload the new files over the old ones (keep your `api/config.local.php`). Optionally add
   `'SUPPORT_EMAIL' => 'support@mentorapp.co.za'` to `config.local.php` (it is also the default).
3. phpMyAdmin → select the database → **Import** `database/upgrade_002.sql` (run it **once**).
4. Existing mentors now have an **empty scan pool and 0 licence credits** → their new students get 0 free scans and they cannot
   create redeem codes or licence keys until they buy credits. As super admin, open **Credits & purchases** and gift starter
   credits if you want a smooth transition (the upgrade gives DEMO 1,000 scans and 5 licence credits).
5. Check **Platform settings**: licence price (R150) and scan bundles (`1000=700`, `4000=2500`).

New installs skip this section — `mentorapp.sql` already contains everything.

## 1. Requirements

* PHP **8.0 or newer** with the `pdo_mysql`, `curl`, `openssl`, `fileinfo`, `mbstring` extensions (all on by default in cPanel's
  *Select PHP Version* / *MultiPHP Manager*).
* MySQL 5.7+ or MariaDB 10.3+.
* An SSL certificate for mentorapp.co.za (cPanel *SSL/TLS Status* → AutoSSL, free).

## 2. Point the domain at the hosting

In your domain registrar, set the nameservers (or the A record) to the ones your host gave you. Wait until
`https://mentorapp.co.za` shows the cPanel default page. Then run **AutoSSL** (cPanel → *SSL/TLS Status* → *Run AutoSSL*).

> The root `.htaccess` forces HTTPS. If you upload it before SSL works you will get a redirect/certificate error —
> just finish AutoSSL first.

## 3. Create the database

1. cPanel → **MySQL® Databases**.
2. *Create New Database*: e.g. `mentorapp` → cPanel names it `cpaneluser_mentorapp`.
3. *Add New User*: e.g. `mentor` with a long generated password → `cpaneluser_mentor`.
4. *Add User To Database*: give that user **ALL PRIVILEGES** on the database.
5. cPanel → **phpMyAdmin** → select the database → **Import** → choose `database/mentorapp.sql` → *Go*.
   (Character set utf8mb4; the file creates every table and the seed data.)

## 4. Upload the files

cPanel → **File Manager** → `public_html/` → *Upload* a zip of this folder → *Extract*. Make sure the hidden
`.htaccess` files were included (File Manager → *Settings* → *Show Hidden Files*): there is one in the root, `uploads/`,
`database/`, `includes/`, `api/lib/` and `admin/inc/`.

Folder permissions: `uploads/` and its sub-folders must be writable by PHP (0755 is normal on cPanel).

## 5. Create `api/config.local.php`

1. In File Manager copy `api/config.local.example.php` to **`api/config.local.php`**.
2. Edit it:
   * `DB_NAME`, `DB_USER`, `DB_PASS` — from step 3 (`DB_HOST` stays `localhost`).
   * `SITE_URL` — `https://mentorapp.co.za` (no trailing slash).
   * `APP_KEY` — 64 random hex characters. Generate one, e.g. on your PC: `openssl rand -hex 32`, or with any password
     generator set to hex. Keep this key so stored secrets can still be decrypted.
   * `GEMINI_API_KEY` — optional server fallback for AI scans, tutor answers and explanations. A super admin can set or replace the encrypted platform key under **Platform settings**. The CRM key takes precedence over the server setting, and existing mentor keys cover apps without a platform key.
   * PayFast — see step 7. Leave `PAYFAST_SANDBOX => true`.
3. Save. This file is never committed to git and is blocked from web access.

## 6. PHP limits (chart uploads)

Scanner images arrive as base64 JSON (a few MB). In cPanel → **MultiPHP INI Editor** (or *Select PHP Version → Options*)
set for mentorapp.co.za:

```
post_max_size = 12M
upload_max_filesize = 5M
max_execution_time = 120
memory_limit = 256M
```

## 7. PayFast (sandbox for every mentor)

The platform runs **PayFast sandbox mode for all mentors** (`PAYFAST_SANDBOX = true`). No real money moves.

* Default credentials in the example file are PayFast's public sandbox test merchant:
  `merchant_id 10000100`, `merchant_key 46f0cd694581a`, passphrase `jt7NOE43FZPn`.
* If you register your own sandbox account at https://sandbox.payfast.co.za, put **its** merchant id/key in
  `config.local.php` and set `PAYFAST_PASSPHRASE` to **exactly** the passphrase you saved under *Settings → Security* on that
  sandbox account (or `''` if you did not set one). A wrong passphrase makes every signature/ITN fail.
* **ITN / notify URL**: the server sends it with every payment, so nothing has to be configured on PayFast's side:
  `https://mentorapp.co.za/api/payments/payfast_itn.php`. It must be reachable from the internet over HTTPS (it is, once SSL works).
* Test card on the sandbox payment page: use the sandbox *wallet* / test card PayFast shows there.
* Flow: app → `api/payments/payfast_create.php` (creates a PENDING payment) → WebView opens `pay/payfast.php?ref=…`
  (signed auto-submit form) → PayFast → **ITN** to `api/payments/payfast_itn.php` (signature, amount, server-to-server
  `/eng/query/validate`; credits once) → PayFast redirects to `pay/return.php` → the app polls `api/payments/status.php`.
* Going live later: set `PAYFAST_SANDBOX => false` with your live merchant id/key/passphrase. Per-mentor merchant accounts are
  prepared (`mentors.payfast_*` columns + `PAYFAST_ALLOW_MENTOR_ACCOUNTS`) but switched off.

The same ITN URL also handles **mentor purchases** (licence keys and scan bundles bought on *Billing & credits*, references
`MP-…`), paid to the platform merchant in the same sandbox mode. After paying, PayFast returns the mentor to
`admin/billing.php?ref=…`.

Payments that never got an ITN show as PENDING under *Dashboard → Payments*, with the reason in the *Note* column
(e.g. "Bad signature" = passphrase mismatch).

## 8. First login (super admin)

Open **https://mentorapp.co.za/admin/**

| Login | Email | Temporary password |
|---|---|---|
| Super admin | `admin@mentorapp.co.za` | `MentorAdmin#2026` |
| DEMO mentor | `demo@mentorapp.co.za` | `DemoMentor#2026` |

The DEMO mentor starts with a scan pool of 1,000 (2,000 gifted, 1,000 pre-funding the sample code `DEMO-FREE10`) and 5 licence credits.

Both are forced to choose a new password (min 10 characters) on first login. Change them immediately.

Then check *Platform settings* (super admin): the read-only box shows whether `APP_KEY`, curl/openssl/fileinfo and
`uploads/` are OK, and lets you set the **Play Store URL / APK link** used by the website's "Download the app" buttons and the
app's update check.

## 9. Create a mentor

Super admin → **Mentors** → *Create a mentor*: code (what students type, e.g. `JOHNFX`), app name, contact name and login email.
A temporary password is shown **once** — send it to the mentor. Applications from the website's "Become a mentor" form appear under
**Applications** with a *Create mentor* shortcut.

To work inside a mentor's dashboard as super admin, press **Manage** next to the mentor.

The mentor then, in their dashboard:
1. **Branding** — app name, tagline, logo, splash, skin, colours (live preview).
   **Layout & style** — home template, background effect, card style, corners, font, icons, motion, dock, greeting, hero label,
   tool order and tool labels, with a live phone preview and "Reset to defaults".
2. **Modules & support** — modules on/off, scanner name, free scans, WhatsApp/email, disclaimer.
3. **Scan packs / Subscription plans** — prices in ZAR (min R5).
4. **Mentor code & share** — link `https://mentorapp.co.za/join.php?code=CODE` and a QR code for students.

## 9b. Pricing and credits (how money and scans flow)

| What | Who pays whom | Effect |
|---|---|---|
| Licence keys | Mentor → platform, **R150 per key** (editable: *Platform settings*), 1–100 per purchase | On the COMPLETE ITN the keys are generated for the chosen product (expiry/devices chosen at purchase, defaults from the product) and listed on *Licences* with "bought on / reference"; CSV export. |
| Licence credits | Gift from super admin, or left over | Issuing a key by hand on *Licences* costs 1 credit. Mentors can no longer create keys for free; the super admin can. |
| AI scan bundles | Mentor → platform: **R700 = 1,000 scans**, **R2,500 = 4,000 scans** (editable list) | Adds to the mentor's **scan pool**. |
| Redeem codes | From the pool | Generating N codes × X scans × U uses deducts N·X·U; revoking returns the unredeemed part. Students redeem exactly as before. |
| Free scans for new students | From the pool | A new student gets min(free_scans, pool); 0 when the pool is empty. |
| Manual student adjustment | Pool ↔ student | Adding scans to a student takes them from the pool; removing returns them. |
| Student scan packs / subscriptions | Student → PayFast (platform sandbox for now) | Credited to the student; **do not** touch the mentor's pool. Refunds of failed scans don't either. |

Every pool movement is in `mentor_credit_ledger` (mentor: *Billing & credits*; super admin: *Credits & purchases*, where
credits can also be gifted/removed with a note).

## 9c. MT5 trade copier

Mentor → *MT5 copier* → create a token → install `mt5/MentorApp_TradeCopier.mq5` in MetaTrader 5 (see `mt5/README.md`:
copy to `MQL5/Experts`, compile, allow WebRequest for `https://mentorapp.co.za`, attach to any chart, paste the token).
New market positions become signals for the chosen product exactly like *Signals → Send a trade*; pending orders are published
only when they fill; SL/TP changes and closes are recorded (informational — the app opens trades only). Positions older than
10 minutes when first seen (`copier_stale_minutes`) are not published. Per product, choose whether students trade the mentor's
volume or their own app lot settings.

## 10. Test with code DEMO

The seed creates mentor **DEMO** (skin midnight, all modules on, 5 free scans, 3 scan packs, 2 plans, a news post, a broadcast
message, product *Demo Gold Signals* with licence key `DEMO-LICENSE-0001`, and redeem code `DEMO-FREE10` worth 10 scans).

1. Open `https://mentorapp.co.za/api/tenant/config.php?code=DEMO` in a browser — you should see JSON with `"success":true`.
2. `https://mentorapp.co.za/join.php?code=DEMO` shows the branded join page.
3. In the app enter code **DEMO**: branding loads, the balance shows 5 scans.
4. With the platform Gemini key configured, run a scan in the app: the mentor's *Scan log* shows it and the
   balance drops to 4 (failed scans are never charged).
5. Redeem `DEMO-FREE10` in the app's Scan Store → +10 scans.
6. Buy a scan pack → PayFast sandbox → complete → the balance increases (watch *Payments*).
7. Enter licence `DEMO-LICENSE-0001` for signals; send a trade under *Signals*.
8. *Billing & credits*: buy 2 licence keys (R300, sandbox) → after the ITN two new keys appear on *Licences* with the `MP-…` reference.
9. Buy a 1,000-scan bundle → the pool grows by 1,000; generate 5 codes × 10 scans → the pool drops by 50.
10. *MT5 copier*: create a token, attach the EA on a demo MT5 account, open a small trade → it appears under *Signals* (source MT5).

## 11. Optional

* **Android App Links** (open the app straight from `https://mentorapp.co.za/join?code=…`): create
  `public_html/.well-known/assetlinks.json` with the app's package `com.mticon.mentorapp` and the SHA-256 fingerprint of your
  release signing key (Play Console → *App integrity*). Without it the link still works via the join page.
* **Cron**: none required. Rate-limit rows clean themselves up. If you want, add a daily cron in cPanel to purge old rows:
  `mysql -u USER -pPASS DB -e "DELETE FROM rate_limits WHERE window_start < UNIX_TIMESTAMP() - 172800; DELETE FROM auth_tokens WHERE expires_at < NOW();"`
* **Backups**: cPanel → *Backup* → download a database backup regularly; also keep a copy of `api/config.local.php`
  (the `APP_KEY` is needed to decrypt stored secrets).
* Delete `database/` from the server after importing if you like (it is blocked from the web either way).

## Security notes

* All SQL uses PDO prepared statements; output is HTML-escaped; every dashboard form has a CSRF token.
* Dashboard sessions: HttpOnly + Secure + SameSite=Lax cookies (Lax so the PayFast return keeps the mentor logged in; every POST
  is CSRF-protected); passwords with `password_hash`.
* MT5 copier tokens are random 160-bit values stored as SHA-256 hashes, shown once, revocable, rate limited.
* App login tokens are stored as SHA-256 hashes with a 90-day expiry.
* The platform Gemini key is server-only. Previously saved mentor keys are encrypted with AES-256-GCM (`APP_KEY`).
* Uploads: images only (MIME sniffed with fileinfo + getimagesize), 3 MB cap, random file names, PHP execution disabled in `uploads/`.
* Rate limits (per IP / device / student): login & register, redeem codes, licence checks, payments, AI tutor/narrate per day
  (`AI_TUTOR_DAILY_LIMIT`, `AI_NARRATE_DAILY_LIMIT` in config).
* `api/lib`, `api/config*.php`, `database/`, `includes/`, `admin/inc` are denied by `.htaccess`.
