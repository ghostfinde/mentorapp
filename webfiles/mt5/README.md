# MentorApp MT5 Trade Copier

`MentorApp_TradeCopier.mq5` is an MQL5 Expert Advisor that runs in the mentor's MetaTrader 5 terminal and publishes the
mentor's trades to MentorApp. Students' apps pick them up through `signals.php` and open them automatically.
No DLLs, no extra software.

## Install

1. In the dashboard open **MT5 copier** → *Create a token*. Copy the token (`mac_…`) — it is shown only once.
2. In MetaTrader 5: **File → Open Data Folder** → `MQL5/Experts` → copy `MentorApp_TradeCopier.mq5` there
   (download it from the MT5 copier page or `https://mentorapp.co.za/mt5/MentorApp_TradeCopier.mq5`).
3. Open **MetaEditor** (F4), open the file and press **Compile** (F7). It should compile with 0 errors.
4. **Tools → Options → Expert Advisors** → tick **Allow WebRequest for listed URL** and add `https://mentorapp.co.za`.
5. In the Navigator, drag **MentorApp_TradeCopier** onto **any one chart** (one chart per account is enough — it watches
   the whole account). Turn on **Algo Trading**.
6. Paste the token into `CopierToken`, set the other inputs, OK. The chart shows the copier status in the top-left corner.

## Inputs

| Input | Default | Meaning |
|---|---|---|
| CopierToken | — | Token from the dashboard (required). |
| ApiUrl | `https://mentorapp.co.za/api/copier/push.php` | Push endpoint. Heartbeats go to `heartbeat.php` next to it. |
| ProductApiCode | blank | Signal product/channel to publish to. Blank = the token's channel, else the mentor's default product. |
| SymbolMap | blank | Rename broker symbols for students, e.g. `XAUUSD.m=XAUUSD;US30.cash=US30`. |
| CopyPending | false | Also report pending orders. They are stored and published **only when they fill** (as a market BUY/SELL). |
| MagicFilter | 0 | Only copy trades with this magic number (0 = all, including manual trades). |
| SendModifies | true | Report SL/TP changes (recorded in the dashboard). |
| SendCloses | true | Report closes (recorded in the dashboard). |
| HeartbeatSeconds | 60 | How often the dashboard is told the terminal is online (min 15). |
| SendExistingOnStart | false | First run only: also publish positions that are already open. |

## What students receive

* Students' apps execute **market orders only**. A new market position → a market BUY/SELL signal with the entry price, SL, TP
  and (depending on the product's volume setting) your volume or the student's own lot settings.
* Pending orders (if `CopyPending`) are never sent as such: when the order fills, the filled position is published as a
  market BUY/SELL.
* SL/TP modifications and closes are **informational**: they show in the dashboard (Signals and MT5 copier pages) but the app
  does not change or close students' trades. Students manage their own exits.
* Positions that are older than the platform limit (default 10 minutes) when the copier first sees them — e.g. after the terminal
  was offline — are recorded but **not** published, so students never enter stale trades.

## Reliability

* The EA reacts to every trade transaction and also re-checks all positions/orders every 5 seconds, so nothing is missed after a
  reconnect.
* Events are queued in memory and retried with back-off until the server accepts them (up to 500 queued events).
* What was reported is saved in `MQL5/Files/MentorAppCopier_<account>.csv`, so restarting the terminal neither misses nor
  repeats trades; the server additionally ignores duplicates by ticket.

## Troubleshooting (shown on the chart as "Problem: …")

* **WebRequest blocked** → step 4 (the URL must be exactly `https://mentorapp.co.za`).
* **Token rejected** → the token was revoked or mistyped; create a new one.
* **No signal product found** → create a product in the dashboard or fix `ProductApiCode`.
* Questions: support@mentorapp.co.za
