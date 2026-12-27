# Trading Bot

A Java-based options trading analysis bot that integrates with the Schwab API to analyze various options strategies.

## Features

- **Options Chain Analysis**: Fetch and analyze options data from Schwab API with an adaptive retry mechanism (supporting automatic fallback down to `strikeCount = 50` on `502 Body buffer overflow` errors)
- **Multiple Trading Strategies**:
  - Put Credit Spread (PCS)
  - Call Credit Spread (CCS)
  - Iron Condor
  - Long Call LEAP
  - RSI Bollinger Bull Put Spread (oversold signal-based)
  - RSI Bollinger Bear Call Spread (overbought signal-based)
  - Bullish Broken Wing Butterfly (3-leg directional strategy)
  - Bullish ZEBRA (Zero Extrinsic Back Ratio Spread)
  - **OTM Short Put** (single-leg naked / cash-secured put; configurable delta, DTE, and max loss)
  - **Short Strangle** (two-leg naked put and call; configurable delta ranges per leg, DTE, and max loss)

- **Technical Screeners**:
  - RSI Bollinger Crossovers (Bullish/Bearish)
  - Moving Average Crossovers
  - Average True Range (ATR) Volatility filter
  - Volatility Screener (IV over HV / cross-volatility screening)
  - Multi-day Price Drop (Selectable lookback from 0-N days, with pre-configured Intraday Drop, 5-Day Drop, 1-Month Drop, and 3-Month Drop templates)
  - 52-Week High Drop (Percentage decline from yearly high)
- **Unified Mathematical Filter System**: Options strategies, individual option legs, and technical screeners use a unified, declarative mathematical expression filtering engine (`MathExpression`, `MathExpressionParser`, `MathExpressionEvaluator`) — legacy scalar options/leg filter properties (`minDTE`, `maxDTE`, `maxLossLimit`, `minDelta`, `minReturnOnRisk`, etc.) are retired in favor of `conditions: [...]` (e.g. `DTE >= 25`, `MAX_LOSS <= 1000`, `RETURN_ON_RISK >= 12%`, `LOWER_BREAKEVEN_PRICE <= LOWER_EXPECTED_MOVE_PRICE`, `UPPER_BREAKEVEN_PRICE >= UPPER_EXPECTED_MOVE_PRICE`, `SHORT_LEG.DELTA <= 0.2`, `DAYS_TO_NEXT_EARNINGS >= DTE`), with support for arithmetic offsets (`DTE - 10`), percentages, and multi-leg dotted navigation, while two-leg spread strategies (`PutCreditSpreadStrategy`, `CallCreditSpreadStrategy`, `ZebraStrategy`) share `AbstractTwoLegSpreadStrategy`. Includes a **3-Tier Waterfall + LEAPS Expected Move ($1\sigma$) Engine** (`ExpectedMoveCalculator`) memoized per `(symbol, expiryDate)` across LEAPS geometric lognormal (`DTE > 365`), Tier 1 5-strike `60/30/10` blend (`1–365 DTE`), Tier 2 `0.85x` ATM straddle (`0DTE` / fallback), and Tier 3 annualized IV linear fallback, surfaced in the row-click Trade Details panel and Telegram notifications. The Execute Strategy UI provides dynamic dropdown condition builders with predefined metrics (moving averages, Bollinger bands, volume averages, Expected Move bounds) and inline companion custom text fields (revealed seamlessly when selecting `✏️ Custom...` without modal popups).
- **Strategy History & Similar Trades**: Synchronously records historical trade executions into Supabase (`historical_trades` table) upon strategy completion using SHA-256 deterministic trade hashes for duplicate prevention. Trade hashes incorporate strategy ID, ticker symbol, expiry date, calendar day, and full leg details (`action`, `optionType`, `strike`, `quantity`) to ensure distinct strike setups on the same ticker and expiry are uniquely persisted. Uses PostgREST upsert (`on_conflict=trade_hash` with `resolution=merge-duplicates`) so that when the same trade opportunity is scanned multiple times on a specific day (e.g. morning vs. evening execution), the **latest** trade details (such as updated underlying price, return on risk, net credit, and execution timestamp) are saved into the history table rather than retaining stale earlier entries. In-memory batch deduplication prevents intra-batch PostgreSQL unique constraint conflicts. Any database save failure is recorded with `ERROR` severity and immediately surfaced on the frontend dashboard and fails scheduled GitHub Action workflows (exit code `1`). Each trade row on the dashboard includes a **History button (🕒)** that opens an interactive modal listing matching historical trades filtered dynamically by symbol, expiry date, and leg structure, with automatic candidate deduplication and a dedicated **Date Found** column.


- **Term-Type Grouping & Single-Click Expand/Collapse**: Strategy execution results on the Options Dashboard are categorized and ordered by term duration (Extra Long, Long, Medium 2, Medium, Short, Daily, Other). All term groups are rendered collapsed by default to keep the dashboard uncluttered. A header action button allows collapsing or expanding all term categories with a single click, dynamically synchronizing its state (`▶ Expand All` / `▼ Collapse All`) with manual individual group interactions and search filter operations.
- **Greek Exposure Pill Labels**: Every strategy card on the Options Dashboard displays four colored Greek indicator pills — Δ (Delta), Γ (Gamma), Θ (Theta), V (Vega) — color-coded green for positive exposure, red for negative, and gray for neutral. Static Greek polarities are configured centrally by strategy type in `strategy-greeks.yml` (reducing boilerplate in `strategies-config.yml`) and flow through the full stack, persisted as part of the `filterConfig` JSON in Supabase.

- **Earnings Calendar**: A dedicated monthly calendar view (`/earnings-calendar.html`) backed by Supabase (`earnings_events` & `earnings_sync_status`) and hydrated in-memory via `EarningsRepository` (6-hour Caffeine cache + 30-day FinnHub lookback window that automatically backfills reported `epsActual` and `revenueActual`). Displays a header freshness badge showing when the earnings calendar cache was last updated (`America/Chicago` CDT/CST with relative age), alongside all cached earnings events as color-coded chips (BMO = amber, AMC = purple) with hover tooltips indicating each ticker's pull date. Click any day to see a detailed table of that day's events including symbol, reporting timing, quarter, EPS and revenue estimates/actuals, and a per-symbol **Last Pulled** column (`YYYY-MM-DD` and relative age). Navigate months with Prev/Next or jump to today.
- **Securities Analysis Screen & Indicator Tracker**: A dedicated screen (`/securities.html`) under Research that dynamically discovers all securities files (`securities/*.yaml`) and renders collapsible blocks. Expanding a block lazy-loads precalculated technical indicators stored in Supabase with zero live Schwab API overhead, enriched with lightweight Expected Move snapshot availability (`expectedMoveUpdatedAt`). Securities are displayed in modern, responsive non-tabular cards featuring dynamic indicator trackers (SMAs, EMAs, RSI, Bollinger Bands, Volume, Volatility), price action progression flows, trading playbook callouts configured via `securities-filters.yml`, and an on-demand **🎯 Expected Move** modal (`GET /api/securities/{symbol}/expected-moves`) reading pre-calculated multi-expiry $1\sigma / 2\sigma$ Expected Move snapshots persisted in `latest_expected_moves` during option strategy executions (`ExpectedMoveSnapshotService`).

- **Robust Architecture**: Full Spring Dependency Injection (DI) system with constructor-based bean management (`@RequiredArgsConstructor`), direct Supabase repository injection (`SupabaseService` retired), atomic `ExecutionStateTracker.tryStartGlobalExecution` locking paired with JDK 21 virtual-thread execution (`AsyncExecutionConfig` + semaphore-bounded `SchwabApiExecutor`), Spring-managed Caffeine TTL caches (`PriceHistoryCache`, `QuotesCache`, `TechnicalIndicatorCache`, `OptionChainCache`, `IVDataRepository`, `EarningsRepository`) and `FilterLogStore`, and Jakarta Bean Validation (`@Valid` request DTOs handled centrally in `GlobalApiExceptionHandler`). Request-to-domain translation is centralized in `ExecutionRequestMapper`, focused domain helpers keep source files concise (`StrategyVolatilityResolver`, `TechnicalRuleBuilder`, `StockIndicatorCalculator`, `ExpirationCycleClassifier`), all external HTTP integrations (`SupabaseClient` with centralized PostgREST JSON CRUD helpers and shared `ExecutionResultCodecs`, `ThinkOrSwimAPIs`, `FinnHubAPIs`, `TokenProvider`, `TelegramUtils`, `SchwabTokenGenerator`) run on Spring 6's native `RestClient` (`JdkClientHttpRequestFactory`), live execution status and filter logs stream via Server-Sent Events (`SseEmitter` on `/api/events/stream`) with automatic polling fallback via `execution-stream.js` (`syncActiveExecutionStatus`), securities lists and learning guides load dynamically (`SecuritiesResolver`, memoized `LearningCenterService` sourced from `strategy-greeks.yml` and `option-greeks.yml`), credentials remain empty in git (`application.properties` uses `spring.profiles.default=local` with git-ignored `application-local.properties`), and `BearerTokenFilter` enforces a strict `Content-Security-Policy` header with zero inline scripts or event handlers (`page-bootstrap.js` + `data-action` event delegation + centralized `state.js`/`CardStore` holding row payloads and card `filterConfig` with zero JSON in DOM attributes + on-demand KaTeX/Marked/Mermaid loading via `ensureMarkdownAssetsLoaded` and `ensureMermaidLoaded`).
- **High Test Coverage**: Comprehensive TestNG unit and Spring integration test suite (`ApplicationContextSmokeTest` via `@SpringBootTest` + `MockMvc`) integrated with `jacoco-maven-plugin` enforcing a minimum of **90.00%** instruction coverage across all core business logic, caches, services, technical indicators, and REST APIs. Frontend reliability is verified via 28 modular Jest / JSDOM unit test suites (`npm test`, enforcing >= **90%** lines/statements/functions coverage with clean teardown via `jest.setup.js` and `helpers/test-barrel.js`) and Playwright E2E desktop + `390×844` mobile suites (`npm run test:e2e`, `npm run test:e2e:mobile`, covering all 15 frontend pages with shared fixtures in `helpers/mock-api.js`) across layered native ES Modules (`js/core/`: `state`, `formatters`, `dom-actions`, `auth-api`, `execution-stream`; `js/components/`: `modals-help`, `filter-schemas`, `filter-panel`, `results-filter-bar`, `table-sorter`, `trade-table`, `trade-details-modal`, `card-dialogs-templates`, `custom-cards`, `strategy-cards`, `screener-table`, `screener-form-hydrator`, `condition-builder`, `tech-filters-form`, `log-screening-funnel`, `log-tree-renderer`, `security-card`, `expected-move-view`, `expected-move-modal`, `strategy-form-hydrator`, `learning-core`; `js/pages/`: `login-page`, `dashboard`, `screeners-dashboard`, `screener-execute`, `custom-execute`, `config-page`, `logs-page`, `earnings-calendar`, `securities`, `learning-strategies`, `learning-greeks`, `learning-guides`; routed by `page-bootstrap.js`, alongside `theme.js` exposing `window.TradingBotTheme`).

## Prerequisites

- Java 21+
- Maven
- Schwab Developer Account (for API access)
- Telegram Account (for notifications)

## Configuration

### Local Secrets Setup

`src/main/resources/application.properties` stores **empty defaults** for all API keys and activates `spring.profiles.default=local` when no explicit profile (`production`, `test`, `e2e`) is set:

1. Copy `application-local.properties.example` to `application-local.properties` in the repository root (already git-ignored and excluded from `.dockerignore`).
2. Populate your `schwab.*`, `finnhub.api-key`, `telegram.*`, and `supabase.*` credentials in `application-local.properties`, or pass them as environment variables (`REFRESH_TOKEN`, `APP_KEY`, `APP_SECRET`, `FINNHUB_API_KEY`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`, `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`).

### Schwab API Setup

1. Register for a Schwab Developer account
2. Create an application to get your `app_key` and `pp_secret`
3. Run the main method in `SchwabTokenGenerator` to generate a refresh token

### Telegram Bot Setup

To receive trade alerts via Telegram:

#### Step 1: Create a Telegram Bot

1. Open Telegram and search for **@BotFather**
2. Start a chat and send `/newbot`
3. Follow the prompts to choose a name and username
4. Copy the **Bot Token** provided by BotFather

#### Step 2: Get Your Chat ID

**Option A (Recommended):** Use @userinfobot

1. Search for **@userinfobot** in Telegram
2. Send `/start`
3. Copy the **User ID** - this is your Chat ID

**Option B:** Use getUpdates API

1. Start a chat with your bot and send any message
2. Open: `https://api.telegram.org/botYOUR_TOKEN/getUpdates`
3. Find `"chat":{"id":XXXXXXXXX}` in the response

#### Step 3: Update Configuration

Add to `src/test/resources/test.properties`:

```properties
telegram_bot_token=YOUR_BOT_TOKEN_HERE
telegram_chat_id=YOUR_CHAT_ID_HERE
```

### IV Data Tracking & Filtering

The bot can automatically collect and store daily Implied Volatility (IV) data for your securities. This data is used for calculating **IV Rank**, **IV Percentile**, and **Expected Move ($1\sigma$)** price boundaries for better trade timing and strike selection. Users can filter trades using any of these metrics, and the UI provides a detailed "Volatility Context (1Y)" panel and expandable `EM (1σ, <Tier>)` Trade Details line when clicking on individual trades. For full calculation details, see [docs/implied-volatility.md](docs/implied-volatility.md) and [docs/expected-move.md](docs/expected-move.md).

**IV Rank** measures where current IV sits within its 1-year absolute high/low range:
`(currentIV - minIV) / (maxIV - minIV) × 100`

**IV Percentile** counts the percentage of trading days in the past year where IV was *lower* than today's IV. It is more robust to one-off outlier spikes (e.g., earnings panic) since it measures frequency, not distance from the extremes:
`(count of days where historical IV < current IV) / totalDays × 100`

Both metrics are computed from the same single Supabase query per symbol (shared via `IVDataRepository.ivStatsCache`), so there is no extra round-trip cost for enabling both filters simultaneously. A minimum of historical daily records (configurable via `supabase.iv-min-records` in `application.properties`, default 20) is required to calculate IV Rank and IV Percentile; if fewer records exist for a symbol, the system fails open (allows the trade). If `supabase.iv-min-records` or `earnings.cache-validity-days` (default 5 days) is missing or unconfigured, the system fails fast at startup and execution time, surfacing clear error alerts directly to the UI layer. Configure them in `strategies-config.yml` via `minIVRank`, `maxIVRank`, `minIVPercentile`, and `maxIVPercentile`. All four are available as form fields in the Execute page (`/execute.html`). In addition, individual option leg filters validate contract IV via `minVolatility` and `maxVolatility` in `LegFilter`.

**Supported Databases:**

- **Supabase**: Store data in a PostgreSQL database (see [`docs/database-schema.md`](docs/database-schema.md))



# Supabase Credentials (if enabled)
supabase_url=https://YOUR_PROJECT_ID.supabase.co
# Use Service Role Key for backend write access (Security Best Practice)
supabase_service_role_key=YOUR_SERVICE_ROLE_KEY
```

**Running IV Data Collection:**

```bash
# Using quotes ensures compatibility with PowerShell and CMD
mvn spring-boot:run "-Dspring-boot.run.arguments=--app.job.name=IV_DATA"
```

This automated test runs daily (recommended via cron/scheduler) to collect ATM IV data for PUT and CALL options (~30 DTE) for all securities in your `securities/` folder.

For detailed setup instructions:

- Supabase Database: See [`docs/database-schema.md`](docs/database-schema.md) (Updated for `service_role` RLS policies and unified `filter_config` schemas)
- Authentication (Used for dashboard login): See [`docs/auth-setup.md`](docs/auth-setup.md)

> ⚠️ **Supabase Security**: All tables have **Row-Level Security (RLS) enabled** with `"Service Role Full Access"` policies (`TO service_role USING (true) WITH CHECK (true)`). The backend uses the `service_role` key (server-side only). See [`docs/database-schema.md`](docs/database-schema.md) for table schemas and RLS policies.

### Security Technical Indicators Persistence (`latest_security_indicators`)

During technical screener and options strategy execution (both via daily scheduled cron jobs and web UI executions), the bot evaluates **all available technical indicators in the application** (RSI 14, Bollinger Bands 20/2, SMAs 20/50/100/200, EMAs 9/21, Volume SMAs 20/50, Highs 5/20/252, ATR 14, HV Rank 20, Market Cap, and summaries).

All computed indicator values are persisted to the Supabase table `latest_security_indicators` with:
- Exactly **1 row per security** (`symbol` as Primary Key).
- Automatic **in-place upsert (`resolution=merge-duplicates`)** replacing previous indicator values whenever fresh indicators are calculated.
- Zero live API overhead when viewing the **Securities** screen, as indicator values are directly retrieved from this pre-populated database table.


## Usage

### Running Strategy Analysis

#### 1. Via the Web Interface (Static HTML/JS)

Run `mvn spring-boot:run` to start the Spring Boot application with the built-in web dashboard. To run the application automatically as a Windows background service whenever your laptop boots, see the [Windows Service Deployment Guide](docs/deployment.md#windows-service-setup--auto-start-local-deployment) or execute `scripts/install-service.bat`.
The user interface features a clean, highly structured scrollable sidebar navigation divided into logical **Options**, **Screeners**, **Research**, **Learning Center**, and **System** blocks for superior workspace organization:

- **Options Dashboard (`/index.html`)**: Exclusively monitors options strategy runs and displays checkbox filters for option strategies inside a responsive, vertically scrollable collapsible container (`overscroll-behavior: contain`, `50dvh` mobile cap) so all strategies remain accessible and selectable across mobile and desktop viewports. Results are grouped into collapsible **Term Type** blocks (e.g., `EXTRA LONG TERM | 330+`, `MEDIUM TERM | 40 - 185`, `SHORT TERM | 25 - 55`, `DAILY | 0 - 1`) with dynamically computed min & max DTE ranges derived from the underlying strategies' filter configurations (`DTE` conditions, `targetDTE`). Strategy identity (`strategyId`) is purely based on `Alias - TermType` (or `StrategyType - TermType`), strictly decoupled from the underlying securities universe. Securities files (`securitiesFile`) and inline symbols (`securities`) are transparently surfaced inside the collapsible **Filter Details** section of each card. Applied technical filters (`technicalFilters`) are parsed and rendered as formatted indicator blocks with human-readable conditions, thresholds, periods, and lookback windows (preventing raw `[object Object]` values). This guarantees that trade deduplication hashes in `historical_trades` and the similar trades popup remain 100% stable even if securities lists or files are added, modified, or renamed. Each trade table includes a live **"Today"** performance column (color-coded `+$X.XX (+Y.YY%)` / `-$X.XX (-Y.YY%)`) fetched from Schwab in real time, sortable by today's % change.
- **Screeners Dashboard (`/screeners.html`)**: Exclusively displays technical stock screener results and allows quick execution/cancel triggers for screeners.
- **Execute Strategy (`/execute.html`)**: Build custom configurations for any strategy type, dynamically compose trade-level, leg-specific, and technical filter criteria using mathematical expression rules (`conditions: [...]`), adjust strategy options, and view interactive "speech balloon" tooltips for every field. Dynamic condition builder rows feature inline **ℹ Info** icons next to the variable selector that update in real time to explain whichever variable is currently selected, complemented by native option tooltips while browsing dropdown entries. Right-hand condition values dynamically adapt: variables requiring predefined values (such as Bollinger Band `LOWER_BAND` / `UPPER_BAND` or Moving Average indicator targets like `SMA50`, `SMA200`, `EMA21`) render as contextual dropdown selectors with custom value opt-ins, while numerical filters present standard text inputs with seamless switching and value preservation. Technical Filters (Moving Averages, Volume, Historical Volatility, and Price Drop) are converted into structured, modular condition blocks with compact companion controls (`HV Period`, `Lookback Days`) and cohesive design tokens aligned across dark and light themes. Form input fields feature lightened, theme-aware placeholder styling (`--text-placeholder`) so unpopulated parameter defaults/hints are immediately distinguishable from actual entered filter values. Configurable **Earnings Filters** replace the legacy `ignoreEarnings` checkbox with preset rules (e.g. *No Earnings Before Expiration*, *Safe Close*, *Capture Earnings Premium*) and custom expression conditions (`DAYS_TO_NEXT_EARNINGS`, `EARNINGS_NEAREST_TO_DTE`, `DTE`). Includes the shared **Results Filter Bar** component (`data-results-filter`) reused from the Options and Screeners Dashboards to search across saved custom executions by **Ticker** or **Expiry Date** (*On or Before* / *On or After*). Previous execution results show collapsible filter details, an **"⬆ Load"** button to quickly reload parameters (trade conditions, leg conditions, scalar inputs, and technical filters) into the form, a single-click **"▶ Execute"** button to reload parameters and re-execute the custom strategy while replacing results in-place within the same result card (without creating a duplicate card), and a **"🗑 Delete"** button. The section header features a responsive **"▶ Execute All"** button with a dynamic count badge to re-execute all custom strategies sequentially with live progress tracking and cancellation support.
- **Execute Screener (`/execute-screener.html`)**: Run one-off technical screeners with fully configurable conditions (RSI, Bollinger, Moving Averages, Price Drop, etc.) without modifying `strategies-config.yml`. Includes interactive **ℹ Info** icons and hover tooltips for Screener Types, Securities, and all Technical Filter conditions. Standardized action buttons (**"⬆ Load"**, **"▶ Execute"**, and **"🗑 Delete"**) match the Execute Strategy screen, allowing users to reload parameters, trigger single-click re-executions that update results in-place within the same result card without duplicate card creation, or delete execution records with animated feedback. A matching **"▶ Execute All"** button in the header enables one-click sequential batch re-execution across all custom screeners with real-time card-level status indicators.
- **Securities (`/securities.html`)**: Multi-timeframe technical indicator tracker and dynamic catalog discovering all securities YAML files with priority-tiered alerts and trading playbooks.
- **Earnings Calendar (`/earnings-calendar.html`)**: Interactive monthly calendar tracking upcoming corporate earnings events across all securities universes, displaying both the overall cache pull timestamp in the header and per-ticker pull dates in event tooltips and the day-detail table. Includes a **"↻ Refresh Earnings"** action button (`POST /api/earnings-calendar/refresh`) with live progress tracking to force-fetch fresh earnings from FinnHub for all stocks across all predefined YAML files regardless of cache age. During options strategy execution, earnings data is pulled upfront for every configured symbol before any technical, IV, or DTE filter stage runs (irrespective of whether `earningsFilters` is configured), using a 5-day cache validity window (`> 5` days considered stale) and forward-only cache updates that retain historical past events while replacing all future events (`>= today`) to eliminate stale rescheduled dates.
- **Option Strategies (`/option-strategies.html`)**: Learning Center directory displaying educational guides, Greek polarities, directional biases, and structural mechanics for options strategies. Clicking any strategy card redirects to a dedicated full-page guide (`/strategy-detail.html?strategy=<file>.md`) rendering the markdown documentation from `static/descriptions/` with an interactive strategy switcher.
- **Option Greeks (`/option-greeks.html`)**: Learning Center directory detailing core risk parameters, sensitivity derivatives, and mathematical mechanics for options pricing and automated risk management. Displays interactive cards with Greek symbols ($\Delta, \Gamma, \Theta, \mathcal{V}, \rho$, Vanna, Charm, Volga), order classification chips (First-Order vs. Second-Order), partial derivatives ($\partial V / \partial S, \partial^2 V / \partial S^2$, etc.), position exposures, and impact summaries. Clicking any Greek card opens a dedicated markdown guide (`/greek-detail.html?greek=<id>`) loaded from `static/descriptions/greeks/` with a quick Greek switcher dropdown and direct links to Option Strategies.
- **Volatility Guide (`/volatility.html`)**: Learning Center reference and deep-dive into Historical Volatility (HV), Implied Volatility (IV), IV Rank (IVR), IV Percentile (IVP), post-earnings IV crush, and CBOE VIX market regime filters with dynamic KaTeX mathematical formulations and bot decision rules.
- **Expected Move Guide (`/expected-move.html`)**: Learning Center technical specification for how Implied Volatility feeds the 3-Tier Waterfall + LEAPS Expected Move ($1\sigma$) Engine, pre-flight guardrails, worked dollar examples, and strategy breakeven normalization with interactive Mermaid diagrams and KaTeX equations.
- **Strategy Config (`/config.html`)**: Read-only view of all strategy configurations with full parameter descriptions including configured securities universes and technical filters.
- **Execution Logs (`/logs.html`)**: Real-time per-filter logs featuring a two-tier funnel: a top-level **Stock Screening Funnel** (aggregating universe-level technical and fundamental filters with qualified stock badges and an expandable eliminated failure breakdown) followed by qualified-only **Options Analysis** symbol cards (displaying expiration dates, candidate trade flows, and leg filter tables).
- **Swagger API Docs (`/swagger-ui.html`)**: Interactive REST API documentation.

All frontend calls go through Spring Boot REST APIs (`/api/*`) — Supabase keys are never exposed to the browser.

#### 2. Via CLI (Scheduled Background Jobs)

```bash
# Using quotes ensures compatibility with PowerShell and CMD
mvn spring-boot:run "-Dspring-boot.run.arguments=--app.job.name=SCREENER"
```

This will:

1. Fetch options chain data for configured securities
2. Analyze trades based on your strategy filters
3. Print results to console
4. Send alerts to Telegram (if configured)

### Configuring Securities Files Per Strategy

Each strategy and screener resolves its symbol universe from three sources, all configured via `securitiesFile` and/or `securities` in `strategies-config.yml`. Multiple names can be combined with commas; duplicates are automatically deduplicated.

```json
{
  "alias": "My Strategy",
  "strategyType": "PUT_CREDIT_SPREAD",
  "securitiesFile": "QQQ, portfolio",
  "securities": "TSLA, CRWD"
}
```

---

#### 1. Static YAML Files

Pre-defined symbol lists bundled inside the JAR (`src/main/resources/securities/`):

| Key | File | Description |
|---|---|---|
| `portfolio` | `securities/1_portfolio.yaml` | Personal holdings watchlist |
| `tracking` | `securities/2_tracking.yaml` | Tracked stocks (not yet in portfolio) |
| `bullish` | `securities/3_bullish.yaml` | High-conviction bullish candidates |
| `2026` | `securities/4_2026.yaml` | 2026 watchlist |
| `top100` | `securities/top100.yaml` | Top 100 liquid stocks by volume |

Edit the corresponding `.yaml` file to add/remove symbols.

#### 2. Inline Symbols (`securities` field)

Pass a comma-separated list of ticker symbols directly in the JSON config. These are merged with any `securitiesFile` symbols:

```json
"securities": "TSLA, CRWD, PLTR"
```

#### 3. Dynamic Wikipedia Index Lists ✨ **New**

Specify a magic keyword to fetch the live constituent list from Wikipedia at runtime. Lists are **cached in memory for 24 hours** (configurable via `securities.wiki.cache-hours` in `application.properties`). A hard `IllegalStateException` is thrown if Wikipedia is unreachable.

| Keyword | Index | Source | ~Size |
|---|---|---|---|
| `SPY` | S&P 500 | [Wikipedia – List of S&P 500 companies](https://en.wikipedia.org/wiki/List_of_S%26P_500_companies) | ~503 tickers |
| `QQQ` | Nasdaq-100 | [Wikipedia – Nasdaq-100](https://en.wikipedia.org/wiki/Nasdaq-100) | ~100 tickers |

```json
"securitiesFile": "QQQ"                  // Only Nasdaq-100
"securitiesFile": "SPY, portfolio"        // S&P 500 + personal watchlist
"securitiesFile": "QQQ, tracking, 2026"  // Mix of dynamic + static
```

**API Call Optimization:** The `OptionChainCache` ensures each symbol is fetched only once, even if it appears in multiple sources. Cache hit/miss statistics are logged at the end of every execution run.

## Securities Analysis Dashboard

A dedicated research interface accessible at `/securities.html` under the **Research → Securities** sidebar navigation.

### Key Architecture & Capabilities

1. **Dynamic File Discovery**:
   - Discovers all securities lists under `src/main/resources/securities/*.yaml` automatically (e.g. `1_portfolio.yaml`, `2_tracking.yaml`, `3_bullish.yaml`, `4_2026.yaml`, `top100.yaml`).
   - Cleanly formats filenames into human-readable titles (e.g. `1_portfolio.yaml` → `Portfolio`, `top100.yaml` → `Top 100`).
   - Renders collapsible accordion blocks displaying file badge and symbol count.

2. **Supabase Precalculated Indicator Sourcing**:
   - Zero live Schwab API calls are initiated on page load or block expansion.
   - All indicators are precalculated universally during daily scheduled screener jobs and manual screener runs via `TechnicalIndicatorPreCalculationService`.
   - Indicators and their respective configuration parameters are bundled together and upserted into the `latest_security_indicators` table (1 row per security).
   - Multi-config ready: Columns store JSONB structures keyed by configuration name (e.g. `default`: `{ period: 14, oversoldThreshold: 30.0, ... }`).

3. **Non-Tabular Card / Tile Grid & Calculation Specifications**:
   - When a block expands, each security is presented in a modern, 2-column card layout:
     - **Left Column**:
       - Alert pill badge (e.g. `⚡ PUSH PAST DAILY 50 SMA ($219.37)`, `⚡ RSI OVERSOLD (28.4)`, `⚡ TOUCHING LOWER BB`).
       - Ticker label and large bold company name.
       - Technical narrative summary.
       - **Price Action Progression**: Visual step sequence showing Support Floor (`100 SMA` / `50 SMA` / `BB Lower`) → Intermediate Reference (`50 SMA` / `20 SMA` / `BB Mid`) → **Latest Close** highlighted in a glowing emerald green pill box.
     - **Right Column**:
       - **Dynamic Indicator Tracker**: Metrics list with Moving Averages (`SMA 20/50/100/200`, `EMA 9/21/50`), RSI status badges, Bollinger Bands, Volume / Volume SMA, and Volatility (`ATR 14`, `HV Rank 20`).
       - **Trading Playbook**: Key signals and tactical triggers (e.g. momentum upside targets and support levels).

   - **Detailed Calculation Conditions & Priority Logic** (`securities.js`):
     - **Primary Alert Pill (Top Badge) — Priority Waterfall**:
       | Priority | Condition | Badge Text | Style / Color |
       | :--- | :--- | :--- | :--- |
       | **1 (Highest)** | `data.rsiOversold` (`RSI < 30.0`) | `⚡ RSI OVERSOLD (${rsi})` | Danger (Red) |
       | **2** | `data.rsiBullishCrossover` (`prevRsi <= 30 && rsi > 30`) | `⚡ RSI BULLISH CROSSOVER` | Success (Green) |
       | **3** | `sma50 != null && price > sma50` | `⚡ PUSH PAST DAILY 50 SMA ($${sma50})` | Success (Green) |
       | **4** | `data.priceTouchingLowerBand` (`price <= bbLower`) | `⚡ TOUCHING LOWER BB` | Warning (Orange) |
       | **5** | `sma20 != null && price > sma20` | `⚡ ABOVE DAILY 20 SMA ($${sma20})` | Success (Green) |
       | **Fallback** | None of the above | `⚡ MOMENTUM TRACKER` | Neutral (Slate) |

     - **Dynamic Indicator Tracker Status Badges**:
       - `Daily EMA 50 / Daily SMA 50`: Displays `(Cleared)` in green when `price > ema50 && price > sma50`.
       - `Daily EMA 21 / Daily SMA 20`: Displays `(Cleared)` in green when `price > ema21 && price > sma20`.
       - `RSI (14)`: Displays `Oversold` (`rsi < 30`), `Overbought` (`rsi > 70`), or `Neutral` (`30 <= rsi <= 70`).
       - `Bollinger Bands (20, 2σ)`: Displays `At Lower` (`priceTouchingLowerBand`), `At Upper` (`priceTouchingUpperBand`), or `Inside`.

     - **Trading Playbook Content — Priority Decision Tree**:
       | Priority | Condition | Tactical Message Generated | Formulas / Variables |
       | :--- | :--- | :--- | :--- |
       | **1 (Momentum)** | `sma50 && price > sma50` | `Reclaiming $${sma50} activates upside momentum toward $${targetPrice}. Catch dips into $${dipFloor}-$${dipCeiling}.` | `targetPrice = round(price * 1.10)`<br>`dipFloor = round(sma100 || sma50 * 0.96)`<br>`dipCeiling = round(sma50)` |
       | **2 (Oversold)** | `data.rsiOversold` | `RSI reached oversold threshold (${rsi}). Watch for reversal wick near $${reversalLevel}.` | `reversalLevel = bbLower || round(price * 0.98)` |
       | **3 (Reversion)** | `data.priceTouchingLowerBand` | `Testing Lower Bollinger Band ($${bbLower}). Mean reversion target towards BB Middle ($${bbMiddle}).` | `bbMiddle = bbMiddle || price` |
       | **4 (Default)** | Fallback | `Consolidating above support $${floorVal}. Trend strength confirmed while above $${midVal}.` | `floorVal` & `midVal` from Price Action Progression |

     - **Price Action Progression Hierarchy**:
       - `Support Floor`: Highest priority to `100 SMA Floor` (`$${sma100}`); falls back to `50 SMA Floor` (`$${sma50}`), then `BB Lower` (`$${bbLower}`).
       - `Intermediate Reference`: If both 50 & 100 SMA exist, evaluates `50 SMA` (`$${sma50}`); else `20 SMA` (`$${sma20}`), else `BB Mid` (`$${bbMiddle}`), else `Prev Ref`.
       - `Latest Close`: Highlighted current close price (`$${price}`).

4. **Master Indicator Catalog & Whitelist Registry (`securities-filters.yml`)**:
   - `securities-filters.yml` serves as the authoritative single source of truth for all supported technical indicators, allowed periods, and universal pre-calculation:
     ```yaml
     filters:
       rsi:
         enabled: true
         period: 14
         periods: [14]             # Allowed RSI periods across all strategies/screeners
         oversold: 30.0
         overbought: 70.0
       bollinger:
         enabled: true
         period: 20
         periods: [20]             # Allowed Bollinger Bands periods
         stdDev: 2.0
       moving_averages:
         enabled: true
         periods: [20, 50, 100, 200] # Allowed SMA periods
       exponential_moving_averages:
         enabled: true
         periods: [9, 21, 50]      # Allowed EMA periods
       volume:
         enabled: true
         sma_periods: [20, 50]     # Allowed Volume SMA periods
       volatility:
         enabled: true
         atr_period: 14
         atr_periods: [14]         # Allowed ATR periods
         hv_period: 20
         hv_periods: [20]          # Allowed Historical Volatility periods
       highs:
         enabled: true
         periods: [5, 20, 252]     # Allowed High/Drop periods (HIGH_5D, HIGH_20D, HIGH_252D, etc.)
     ```
   - **Startup & Runtime Validation**:
     - `StrategiesConfigLoader` automatically validates all strategy and screener rules against `securities-filters.yml` during Spring Boot startup (`@PostConstruct init()`). If an invalid indicator or unconfigured period (e.g. `SMA17` or `RSI period 7`) is defined in `strategies-config.yml`, the application fails fast immediately on bootstrap.
     - Custom screener executions submitted via REST (`POST /api/screeners/execute/custom-screener`) are validated at runtime; any unconfigured indicator or period rejects the request with `400 Bad Request`.
   - **Deterministic Pre-Calculation**:
     - `TechnicalIndicatorPreCalculationService` queries `SecuritiesFilterConfig` to generate the complete universal technical indicator suite and filter conditions, guaranteeing that all whitelisted indicators are calculated and cached into Supabase in a single pass.

5. **REST API Endpoints**:
   - `GET /api/securities/groups`: Returns discovered securities blocks metadata (`id`, `fileName`, `displayName`, `symbolCount`, `symbols`).
   - `GET /api/securities/filter-config`: Returns parsed active filter settings.
   - `POST /api/securities/data`: Accepts `{ "symbols": ["NVDA", "AAPL", ...] }` and returns precalculated indicators from Supabase.

## Learning Center (Option Strategies, Option Greeks, Volatility & Expected Move)

A dedicated educational and strategy guide portal accessible under the **Learning Center** sidebar navigation (`/option-strategies.html`, `/option-greeks.html`, `/volatility.html`, and `/expected-move.html`).

### Architecture & Capabilities

1. **Option Strategies Catalog (`/option-strategies.html`)**:
   - Discovers all option strategy documentation dynamically from `src/main/resources/static/descriptions/*.md` via `GET /api/learning/strategies`.
   - Parses strategy title, directional bias (Bullish, Neutral, Bearish), Greeks profile (Delta, Gamma, Theta, Vega), and summary overview from the markdown files.
   - Interactive filtering with responsive bias chip toggles (All, Bullish, Neutral, Bearish) and full-text search across strategy names, Greek polarities, and narrative summaries.
   - Seamless responsive experience across desktop, tablet, and mobile browsers.

2. **Strategy Detail & Deep-Dive (`/strategy-detail.html`)**:
   - Renders the full markdown guide with formatted Greek tables, entry/exit criteria, profit/loss profiles, and execution guidelines via `marked.js`.
   - Top navigation bar with quick strategy switcher dropdown to hop between strategies.
   - Direct "**▶ Execute Strategy**" CTA button linking to `/execute.html?strategy=<TYPE>` with the chosen strategy automatically pre-selected in the custom execution form.
   - Fully optimized for mobile with touch scrolling and horizontal scroll protection on data tables and code blocks.

3. **Option Greeks Catalog (`/option-greeks.html`)**:
   - Comprehensive reference directory for all primary options Greeks: **First-Order Greeks** (Delta $\Delta$, Theta $\Theta$, Vega $\mathcal{V}$, Rho $\rho$) and **Second-Order Greeks** (Gamma $\Gamma$, Vanna $\partial\Delta/\partial\sigma$, Charm $\partial\Delta/\partial t$, Volga $\partial^2 V/\partial\sigma^2$).
   - Dynamic catalog discovered via `GET /api/learning/greeks` with markdown guides in `src/main/resources/static/descriptions/greeks/`.
   - Interactive filter chips for derivative order classification (`All Greeks`, `First-Order`, `Second-Order`) and instant search across Greek symbols, partial derivative formulas, names, and risk management impacts.
   - Cards display custom Greek symbol avatars, mathematical partial derivative formulas, position exposure rules (e.g. Long Calls: $+\Delta$ | Long Puts: $-\Delta$), concise summary descriptions, and primary trading impacts.

4. **Option Greek Detail & Guide (`/greek-detail.html`)**:
   - In-depth mathematical definitions, Black-Scholes partial differential derivations, practical trading implications (directional positioning, time decay, IV crush, dealer hedging flows, pin risk), and automated trading bot guardrails.
   - Interactive Greek switcher dropdown to quickly navigate across all 8 Greeks.
   - Direct reciprocal link to the Option Strategies catalog.
   - Fully responsive on mobile with clean typography and KaTeX/markdown formatting.

5. **Volatility Guide (`/volatility.html`)**:
   - Comprehensive educational guide covering Historical Volatility (HV, $\sigma_{\text{daily}} \times \sqrt{252}$), Implied Volatility (IV backed out from options models), Volatility Risk Premium (VRP), and post-earnings IV crush.
   - Mathematical formulations for IV Rank (IVR) and IV Percentile (IVP), with detailed analysis of single-day outlier skew and why IV Percentile is the preferred metric for algorithmic bots.
   - CBOE Volatility Index (VIX) market regimes ($<20$, $20-30$, $>30$) and diagnostic rules for differentiating idiosyncratic (company-specific) catalysts from systemic market-wide panic.
   - Rendered from `src/main/resources/static/descriptions/Volatility.md` via `renderMarkdown` with complete KaTeX mathematical formatting.

6. **Expected Move Guide (`/expected-move.html`)**:
   - Complete technical documentation for how IV is calculated across the codebase (`IVDataCollector` 30-day variance interpolation, `IVDataRepository`, contract IV, chain IV) and how the 3-Tier Waterfall + LEAPS Expected Move ($1\sigma$) Engine computes, memoizes, and filters trade setups.
   - Rendered from `src/main/resources/static/descriptions/expected-move.md` via `renderMarkdown` and Mermaid.js with full KaTeX mathematical formatting and architecture flowcharts.

7. **REST Endpoints**:
   - `GET /api/learning/strategies`: Returns catalog metadata for all option strategies.
   - `GET /api/learning/strategies/{id}`: Returns parsed metadata for a single strategy by filename or ID.
   - `GET /api/learning/greeks`: Returns catalog metadata for all Option Greeks.
   - `GET /api/learning/greeks/{id}`: Returns parsed metadata for a single Greek by ID or filename.

## Technical Indicator Strategies

### RSI Bollinger Bull Put Spread

Triggered when **oversold conditions** are detected:

- RSI (14-day) < 30
- Price touching or below Lower Bollinger Band (20-day, 2 SD)
- Volume >= 100,000 shares (real-time via Quotes API, configurable)

**Trade Setup:**

- Sell Put at ~30 Delta (below current price)
- Buy Put at ~15-20 Delta (further below)
- DTE: 30 days

### RSI Bollinger Bear Call Spread

Triggered when **overbought conditions** are detected:

- RSI (14-day) > 70
- Price touching or above Upper Bollinger Band (20-day, 2 SD)
- Volume >= 100,000 shares (real-time via Quotes API, configurable)

**Trade Setup:**

- Sell Call at ~30 Delta (above current price)
- Buy Call at ~15-20 Delta (further above)
- DTE: 30 days

### Configuring Technical Filters

Technical filters are configured in **3 steps** for clear separation:

```java
// STEP 1: Define WHAT indicators to use (with their settings)
TechnicalIndicators indicators = TechnicalIndicators.builder()
    .rsiFilter(RSIFilter.builder()
        .period(14)
        .oversoldThreshold(30.0)   // RSI < 30 = Oversold
        .overboughtThreshold(70.0) // RSI > 70 = Overbought
        .build())
    .bollingerFilter(BollingerBandsFilter.builder()
        .period(20)
        .standardDeviations(2.0)
        .build())
    .build();

// STEP 2: Define WHAT CONDITIONS to look for (separate from indicators)
FilterConditions oversoldConditions = FilterConditions.builder()
    .rsiCondition(RSICondition.OVERSOLD)           // RSI < 30
    .bollingerCondition(BollingerCondition.LOWER_BAND)  // Price at lower band
    .minVolume(1_000_000L)                         // Minimum 1M shares
    .build();

FilterConditions overboughtConditions = FilterConditions.builder()
    .rsiCondition(RSICondition.OVERBOUGHT)         // RSI > 70
    .bollingerCondition(BollingerCondition.UPPER_BAND)  // Price at upper band
    .minVolume(1_000_000L)                         // Minimum 1M shares
    .build();

// STEP 3: Combine indicators + conditions into filter chains
TechnicalFilterChain oversoldFilterChain = TechnicalFilterChain.of(indicators, oversoldConditions);
TechnicalFilterChain overboughtFilterChain = TechnicalFilterChain.of(indicators, overboughtConditions);
```

### Options Strategy Mathematical Expression Filters (`conditions`)

Options strategy filters are configured using declarative mathematical expressions under `conditions: [...]` in `strategies-config.yml`. This unifies technical indicators and options filters under the same `MathExpression` evaluation engine, removing fragmented property fields and hardcoded thresholds.

#### Supported Operators
- `>=`, `<=`, `>`, `<`, `==`, `!=`
- Percentage scaling: `* 90%` (e.g., `VOLUME_SMA20 >= VOLUME_SMA50 * 90%`)
- Arithmetic offsets: `+ X`, `- X` (e.g., `EARNINGS_NEAREST_TO_DTE <= DTE - 10`)
- Literal percentage values: `RETURN_ON_RISK >= 12%`, `IV_PERCENTILE >= 30%`
- Ticker universe filtering under `filter:` via `includeOnly` (whitelist) and `excludeIf` (blacklist, always takes precedence) — e.g., run `top100` while excluding `["TSLA", "NVDA"]`

#### Supported Variables

| Category | Variable | Description |
|:---|:---|:---|
| **Expiry & IV** | `DTE` | Days until option contract expiration |
| | `IV_RANK` | Implied Volatility rank (0–100) from historical IV cache |
| | `IV_PERCENTILE` | Implied Volatility percentile (0–100) from historical IV cache |
| | `CURRENT_IV` | Saved 30-day constant-maturity ATM implied volatility (`%`) |
| | `HV_RANK` | 20-day realized Historical Volatility rank (0–100) |
| **Earnings** | `DAYS_TO_NEXT_EARNINGS` | Calendar days until the company's next earnings announcement |
| | `EARNINGS_NEAREST_TO_DTE` | Days until the earnings event closest to the expiry date |
| **Expected Move ($1\sigma$)** | `LOWER_EXPECTED_MOVE_PRICE` | Lower $1\sigma$ Expected Move price boundary (`$`) |
| | `UPPER_EXPECTED_MOVE_PRICE` | Upper $1\sigma$ Expected Move price boundary (`$`) |
| | `DOWNSIDE_EXPECTED_MOVE_DOLLARS` | Downside $1\sigma$ Expected Move dollar distance (`$`) |
| | `UPSIDE_EXPECTED_MOVE_DOLLARS` | Upside $1\sigma$ Expected Move dollar distance (`$`) |
| | `DOWNSIDE_EXPECTED_MOVE_PCT` | Downside $1\sigma$ Expected Move percentage of spot (`%`) |
| | `UPSIDE_EXPECTED_MOVE_PCT` | Upside $1\sigma$ Expected Move percentage of spot (`%`) |
| **Trade Risk & Return** | `MAX_LOSS` | Maximum dollar loss for the trade setup |
| | `NET_CREDIT` | Total credit received for the trade |
| | `TOTAL_DEBIT` | Total debit paid for the trade |
| | `RETURN_ON_RISK` | Return on risk percentage (`netCredit / maxLoss * 100`) |
| | `CAGR` | Annualized compound return on risk percentage |
| | `BREAK_EVEN_PRICE` | Trade breakeven stock price |
| | `BREAK_EVEN_PCT` | Percentage distance from current stock price to breakeven |
| | `UPPER_BREAK_EVEN_PRICE` | Upper breakeven price (Strangle, Iron Condor, BWB) |
| | `UPPER_BREAK_EVEN_PCT` | Upper breakeven percentage distance |
| | `UPPER_BREAK_EVEN_DELTA` | Upper breakeven delta |
| | `LOWER_BREAKEVEN_PRICE` | Strategy-aware lower breakeven price (`$` — PCS, Short Put, IC, Strangle, BWB) |
| | `UPPER_BREAKEVEN_PRICE` | Strategy-aware upper breakeven price (`$` — CCS, IC, Strangle, BWB, LEAP, ZEBRA) |
| | `ANNUALIZED_EXTRINSIC_PCT` | Annualized net extrinsic value to capital percentage |
| | `CURRENT_PRICE` | Current underlying stock price |
| | `OPTION_PRICE_PCT` | Option price percentage relative to stock price (LEAP) |
| | `COST_SAVINGS_PCT` | Cost savings percentage relative to stock purchase (LEAP) |
| **Leg Metrics** | `DELTA` | Absolute value of leg delta (e.g. `0.20`) |
| *(Dotted or Leg-level)* | `SIGNED_DELTA` | Signed delta (negative for puts, positive for calls) |
| | `OPEN_INTEREST` | Contract open interest |
| | `VOLUME` | Contract trading volume |
| | `MARK` | Contract mark price |
| | `BID`, `ASK` | Contract bid / ask quotes |
| | `LAST` | Contract last traded price |
| | `IV` | Contract implied volatility |
| | `GAMMA`, `THETA`, `VEGA`, `RHO` | Option Greeks |
| | `STRIKE_PRICE` | Option strike price |

#### Leg Prefix Routing
Multi-leg conditions can be written directly on the strategy filter using dotted notation. The parser (`FilterParser`) automatically routes leg conditions to the corresponding `LegFilter` for early pruning and attaches them to `FilterPipeline<TradeSetup>`:

| Strategy | Leg Prefix | Examples |
|:---|:---|:---|
| **Credit Spreads (PCS / CCS)** | `SHORT_LEG.*`, `LONG_LEG.*` | `SHORT_LEG.DELTA <= 0.2`, `SHORT_LEG.OPEN_INTEREST >= 500` |
| **Iron Condor** | `PUT_SHORT.*`, `PUT_LONG.*`, `CALL_SHORT.*`, `CALL_LONG.*` | `PUT_SHORT.DELTA <= 0.15`, `CALL_SHORT.DELTA <= 0.15` |
| **Short Strangle** | `PUT_SHORT.*`, `CALL_SHORT.*` | `PUT_SHORT.DELTA <= 0.2`, `CALL_SHORT.DELTA <= 0.2` |
| **Broken Wing Butterfly** | `LEG1.*`, `LEG2.*`, `LEG3.*` | `LEG1.DELTA >= 0.50`, `LEG2.DELTA <= 0.40` |
| **ZEBRA** | `SHORT_LEG.*`, `LONG_LEG.*` | `SHORT_LEG.DELTA >= 0.45`, `LONG_LEG.DELTA >= 0.65` |

#### YAML Configuration Examples

##### Nested Leg Objects (Recommended Standard)
```yaml
optionsStrategies:
  - alias: "PCS"
    enabled: true
    termType: "Short Term"
    strategyType: "PUT_CREDIT_SPREAD"
    filter:
      conditions:
        - "DTE >= 25"
        - "DTE <= 50"
        - "MAX_LOSS <= 1000"
        - "RETURN_ON_RISK >= 12%"
      shortLeg:
        conditions:
          - "DELTA <= 0.2"
          - "OPEN_INTEREST >= 500"
      earningsFilters:
        conditions:
          - "DAYS_TO_NEXT_EARNINGS >= DTE"
    securitiesFile: "portfolio"
```

##### Flat Dotted Notation (Alternative)
```yaml
    filter:
      conditions:
        - "MAX_LOSS <= 1000"
        - "SHORT_LEG.DELTA <= 0.2"
        - "SHORT_LEG.OPEN_INTEREST >= 500"
```

## Testing & CI/CD Coverage

The project enforces a **minimum 85% instruction coverage** (currently standing at **85.02%**) for all core business logic using JaCoCo. This is enforced locally during Maven verification and via GitHub Actions for any Pull Request targeting the `develop` or `main` branch.

### Unit Tests

Unit tests run locally without making real external API calls (Schwab, Supabase, Telegram are mocked).
To execute all unit tests and generate the coverage report:

```bash
mvn clean verify
# OR
mvn test
```

_Coverage reports are generated at `target/site/jacoco/index.html`._

### Test Architecture

- **Package Mirroring**: The test suite (`src/test/java`) mirrors the main source package structure (`com.hemasundar.*`) for consistent access to package-private components.
- **Suite Separation**: Unit tests are isolated from functional tests to ensure fast CI gates and prevent rate-limiting.

### Functional Tests

Functional tests interact with real external APIs. To prevent rate-limiting and unnecessary data writes, they are **excluded from the default build**.
To execute functional tests:

```bash
mvn test -DsuiteXmlFile=FunctionalTests.xml
```

## API Methods

The `ThinkOrSwinAPIs` class provides the following methods for interacting with Schwab's Market Data API:

### Option Chain

```java
// Get full option chain for a symbol (features adaptive retry loop down to strikeCount = 50 on 502 buffer overflows)
OptionChainResponse chain = schwabApi.getOptionChain("AAPL");
```

### Price History

```java
// Get yearly price history with daily frequency
PriceHistoryResponse history = ThinkOrSwinAPIs.getYearlyPriceHistory("AAPL", 1);

// Get price history with custom parameters
PriceHistoryResponse history = ThinkOrSwinAPIs.getPriceHistory(
    "AAPL", "year", 1, "daily", 1, null, null, false, true);
```

### Quotes

```java
// Get quotes for multiple symbols
Map<String, QuotesResponse.QuoteData> quotes = ThinkOrSwinAPIs.getQuotes(
    List.of("AAPL", "TSLA", "AMZN"));

// Get quote for a single symbol
QuotesResponse.QuoteData quote = ThinkOrSwinAPIs.getQuote("TSLA");

// Access quote data
long volume = quote.getQuote().getTotalVolume();
double lastPrice = quote.getQuote().getLastPrice();
```

### Expiration Chain

```java
// Get all available expiration dates for a symbol
ExpirationChainResponse expirations = ThinkOrSwinAPIs.getExpirationChain("AAPL");

// Access expiration dates
expirations.getExpirationList().forEach(exp -> {
    System.out.println(exp.getExpirationDate() + " - DTE: " + exp.getDaysToExpiration());
});
```

### Market Hours

```java
// Get market hours for all equity and option markets
MarketHoursResponse hours = ThinkOrSwinAPIs.getMarketHours();

// Get market hours for a single market type
String equityHours = ThinkOrSwinAPIs.getMarketHour("equity", "2024-04-15");
```

### Movers

```java
// Get top 10 movers for the S&P 500
String movers = ThinkOrSwinAPIs.getMovers("$SPX", "PERCENT_CHANGE_UP", 0);
```

### Instruments

```java
// Search for instruments by symbol
String results = ThinkOrSwinAPIs.getInstruments("AAPL", "symbol-search");

// Get instrument by CUSIP
String instrument = ThinkOrSwinAPIs.getInstrumentByCusip("037833100");
```

> 📄 For full API documentation, see [`SchwabAPI/schwab-market-data-api.md`](SchwabAPI/schwab-market-data-api.md)

## Strategy Dashboard

The execution results dashboard is now maintained in a separate repository. It is a static HTML/JS application deployed to GitHub Pages that fetches live strategy results from Supabase.

### Setup (Separate Repo)

1. Initialize the dashboard repository from the provided standalone export.
2. Configure GitHub Secrets (`SUPABASE_URL`, `SUPABASE_ANON_KEY`) in the new repo.
3. Enable GitHub Pages to deploy from the new repo.

## Deployment

### Authentication (Supabase Auth)

The app uses **Supabase Auth** with Google and Apple OAuth for user authentication. API endpoints (`/api/*`) are protected with JWT verification using the **Supabase JWKS public key endpoint** — no shared secret is required.

#### How It Works

1. Users sign in via Google or Apple on the `/login.html` page
2. Supabase issues a JWT (signed with ECC P-256 / ES256)
3. The frontend automatically attaches the JWT to all API requests
4. The backend `BearerTokenFilter` fetches Supabase's public key from the JWKS endpoint (cached 24 hours) and verifies the JWT signature — **no secret needed**
5. Access is restricted to specific emails via `security.allowed-emails` (or `ALLOWED_EMAILS` environment variable)
6. User roles (**Admin** vs **Read Only**) are resolved based on `security.readonly-emails` (or `READONLY_EMAILS` environment variable):
   - **Admin / Normal User**: Has full execution and configuration privileges across all screens.
   - **Read Only User**: Limited to viewing allowed screens defined in `roles-config.yml` (default: Options Dashboard `/index.html` and Screeners Dashboard `/screeners.html`). Strategy execution forms, action buttons, and other pages are hidden/restricted, and mutating endpoints (`POST /api/execute`, `DELETE`, etc.) return `403 Forbidden`.

> **JWKS endpoint**: `https://<project-ref>.supabase.co/auth/v1/.well-known/jwks.json` (auto-derived from `SUPABASE_URL`)

#### Role-Based Access Control (`roles-config.yml`)

The screens viewable by read-only users are externalized in `src/main/resources/roles-config.yml`:

```yaml
readonly:
  allowed-pages:
    - /
    - /index.html
    - /screeners.html
    - /earnings-calendar.html
    - /config.html
    - /option-strategies.html
    - /strategy-detail.html
```

#### Supabase Dashboard Setup

1. **Enable Google OAuth**: Authentication → Providers → Google → Enable → Add OAuth credentials from [Google Cloud Console](https://console.cloud.google.com/apis/credentials)
2. **Enable Apple OAuth** (optional): Authentication → Providers → Apple → Enable
3. **Set Site URL**: Authentication → URL Configuration → Site URL → `https://your-cloud-run-url`
4. **Set Redirect URLs**: Authentication → URL Configuration → Add `https://your-cloud-run-url/login.html`

#### Local Development

For local development, authentication is **bypassed** when `SUPABASE_URL` is not set in the environment. All API requests pass through without JWT verification.

---

### Google Cloud Run (CI/CD via GitHub Actions)

The web app is deployed to **Google Cloud Run** automatically on every push to `main` via `.github/workflows/deploy-cloud-run.yml`.

#### First-Time GCP Setup

1. **Create a GCP project** at [console.cloud.google.com](https://console.cloud.google.com)
2. **Enable APIs** — In the GCP Console, enable:
   - Cloud Run API
   - Artifact Registry API
   - Cloud Build API
3. **Create Artifact Registry repository:**
   ```bash
   gcloud artifacts repositories create trading-bot \
     --repository-format=docker \
     --location=us-central1
   ```
4. **Create a Service Account** with the following roles:
   - Cloud Run Admin
   - Artifact Registry Writer
   - Service Account User
5. **Download the Service Account JSON key** and save its contents

For detailed GCP setup notes and deployment options, see [`docs/deployment.md`](docs/deployment.md).

#### Configure GitHub Secrets

Go to your repo → **Settings → Secrets and variables → Actions** → **New repository secret** and add:

| Secret                      | How to Get It                                                      |
| --------------------------- | ------------------------------------------------------------------ |
| `GCP_PROJECT_ID`            | GCP Console → Dashboard → Project ID (e.g., `my-trading-bot-123`)  |
| `GCP_SA_KEY`                | Full JSON content of the Service Account key file downloaded above |
| `SUPABASE_URL`              | Supabase Dashboard → Settings → API → Project URL                  |
| `SUPABASE_ANON_KEY`         | Supabase Dashboard → Settings → API → `anon` / `public` key        |
| `SUPABASE_SERVICE_ROLE_KEY` | Supabase Dashboard → Settings → API → `service_role` key           |
| `ALLOWED_EMAILS`            | Comma-separated list of authorized Google/Apple email addresses    |

#### Deploy

After configuring secrets:

1. Push to `main` branch — GitHub Actions automatically builds, pushes, and deploys
2. Or trigger manually: **Actions → Deploy to Google Cloud Run → Run workflow**

The deployed app URL is printed at the end of the workflow:

```
https://trading-bot-<hash>-uc.a.run.app
```

#### How the Pipeline Works

```
Push to main → GitHub Actions → Docker Build → Artifact Registry → Cloud Run
                                                                    ↓
                                              HTTPS URL with env vars injected
```

1. Builds a Docker image using the multi-stage `Dockerfile`
2. Pushes to **Google Artifact Registry** (tagged with commit SHA + `latest`)
3. Deploys to Cloud Run with:
   - 512Mi RAM, 1 CPU
   - `min-instances=1` (always-on, no cold starts)
   - HTTPS enabled automatically
   - Environment variables injected from GitHub Secrets

#### Production Environment Variables

These are injected into the Cloud Run container at deploy time:

| Variable                    | Purpose                                                                                 |
| --------------------------- | --------------------------------------------------------------------------------------- |
| `SUPABASE_URL`              | Supabase REST API base URL (also used to derive the JWKS endpoint for JWT verification) |
| `SUPABASE_ANON_KEY`         | Public key for frontend auth initialization                                             |
| `SUPABASE_SERVICE_ROLE_KEY` | Admin key for backend write operations                                                  |
| `ALLOWED_EMAILS`            | Comma-separated list of authorized email addresses                                      |

---

### Oracle Cloud Free Tier

See [`ORACLE_CLOUD_DEPLOYMENT.md`](ORACLE_CLOUD_DEPLOYMENT.md) for deployment to an **Oracle Cloud Always-Free** compute instance.

## Project Structure

mvn test -DsuiteXmlFile=FunctionalTests.xml

````

## API Methods

The `ThinkOrSwinAPIs` class provides the following methods for interacting with Schwab's Market Data API:

### Option Chain
```java
// Get full option chain for a symbol
OptionChainResponse chain = ThinkOrSwinAPIs.getOptionChainResponse("AAPL");
````

### Price History

```java
// Get yearly price history with daily frequency
PriceHistoryResponse history = ThinkOrSwinAPIs.getYearlyPriceHistory("AAPL", 1);

// Get price history with custom parameters
PriceHistoryResponse history = ThinkOrSwinAPIs.getPriceHistory(
    "AAPL", "year", 1, "daily", 1, null, null, false, true);
```

### Quotes

```java
// Get quotes for multiple symbols
Map<String, QuotesResponse.QuoteData> quotes = ThinkOrSwinAPIs.getQuotes(
    List.of("AAPL", "TSLA", "AMZN"));

// Get quote for a single symbol
QuotesResponse.QuoteData quote = ThinkOrSwinAPIs.getQuote("TSLA");

// Access quote data
long volume = quote.getQuote().getTotalVolume();
double lastPrice = quote.getQuote().getLastPrice();
```

### Expiration Chain

```java
// Get all available expiration dates for a symbol
ExpirationChainResponse expirations = ThinkOrSwinAPIs.getExpirationChain("AAPL");

// Access expiration dates
expirations.getExpirationList().forEach(exp -> {
    System.out.println(exp.getExpirationDate() + " - DTE: " + exp.getDaysToExpiration());
});
```

### Market Hours

```java
// Get market hours for all equity and option markets
MarketHoursResponse hours = ThinkOrSwinAPIs.getMarketHours();

// Get market hours for a single market type
String equityHours = ThinkOrSwinAPIs.getMarketHour("equity", "2024-04-15");
```

### Movers

```java
// Get top 10 movers for the S&P 500
String movers = ThinkOrSwinAPIs.getMovers("$SPX", "PERCENT_CHANGE_UP", 0);
```

### Instruments

```java
// Search for instruments by symbol
String results = ThinkOrSwinAPIs.getInstruments("AAPL", "symbol-search");

// Get instrument by CUSIP
String instrument = ThinkOrSwinAPIs.getInstrumentByCusip("037833100");
```

> 📄 For full API documentation, see [`SchwabAPI/schwab-market-data-api.md`](SchwabAPI/schwab-market-data-api.md)

## Strategy Dashboard

The execution results dashboard is now maintained in a separate repository. It is a static HTML/JS application deployed to GitHub Pages that fetches live strategy results from Supabase.

### Setup (Separate Repo)

1. Initialize the dashboard repository from the provided standalone export.
2. Configure GitHub Secrets (`SUPABASE_URL`, `SUPABASE_ANON_KEY`) in the new repo.
3. Enable GitHub Pages to deploy from the new repo.

## Deployment

### Authentication (Supabase Auth)

The app uses **Supabase Auth** with Google and Apple OAuth for user authentication. API endpoints (`/api/*`) are protected with JWT verification using the **Supabase JWKS public key endpoint** — no shared secret is required.

#### How It Works

1. Users sign in via Google or Apple on the `/login.html` page
2. Supabase issues a JWT (signed with ECC P-256 / ES256)
3. The frontend automatically attaches the JWT to all API requests
4. The backend `BearerTokenFilter` fetches Supabase's public key from the JWKS endpoint (cached 24 hours) and verifies the JWT signature — **no secret needed**
5. Access is restricted to specific emails via `security.allowed-emails` (or `ALLOWED_EMAILS` environment variable)
6. User roles (**Admin** vs **Read Only**) are resolved based on `security.readonly-emails` (or `READONLY_EMAILS` environment variable), with read-only screens configured in `roles-config.yml`

> **JWKS endpoint**: `https://<project-ref>.supabase.co/auth/v1/.well-known/jwks.json` (auto-derived from `SUPABASE_URL`)

#### Supabase Dashboard Setup

1. **Enable Google OAuth**: Authentication → Providers → Google → Enable → Add OAuth credentials from [Google Cloud Console](https://console.cloud.google.com/apis/credentials)
2. **Enable Apple OAuth** (optional): Authentication → Providers → Apple → Enable
3. **Set Site URL**: Authentication → URL Configuration → Site URL → `https://your-cloud-run-url`
4. **Set Redirect URLs**: Authentication → URL Configuration → Add `https://your-cloud-run-url/login.html`

#### Local Development

For local development, authentication is **bypassed** when `SUPABASE_URL` is not set in the environment. All API requests pass through without JWT verification.

---

### Google Cloud Run (CI/CD via GitHub Actions)

The web app is deployed to **Google Cloud Run** automatically on every push to `main` via `.github/workflows/deploy-cloud-run.yml`.

#### First-Time GCP Setup

1. **Create a GCP project** at [console.cloud.google.com](https://console.cloud.google.com)
2. **Enable APIs** — In the GCP Console, enable:
   - Cloud Run API
   - Artifact Registry API
   - Cloud Build API
3. **Create Artifact Registry repository:**
   ```bash
   gcloud artifacts repositories create trading-bot \
     --repository-format=docker \
     --location=us-central1
   ```
4. **Create a Service Account** with the following roles:
   - Cloud Run Admin
   - Artifact Registry Writer
   - Service Account User
5. **Download the Service Account JSON key** and save its contents

For detailed GCP setup notes and deployment options, see [`docs/deployment.md`](docs/deployment.md).

#### Configure GitHub Secrets

Go to your repo → **Settings → Secrets and variables → Actions** → **New repository secret** and add:

| Secret                      | How to Get It                                                      |
| --------------------------- | ------------------------------------------------------------------ |
| `GCP_PROJECT_ID`            | GCP Console → Dashboard → Project ID (e.g., `my-trading-bot-123`)  |
| `GCP_SA_KEY`                | Full JSON content of the Service Account key file downloaded above |
| `SUPABASE_URL`              | Supabase Dashboard → Settings → API → Project URL                  |
| `SUPABASE_ANON_KEY`         | Supabase Dashboard → Settings → API → `anon` / `public` key        |
| `SUPABASE_SERVICE_ROLE_KEY` | Supabase Dashboard → Settings → API → `service_role` key           |
| `ALLOWED_EMAILS`            | Comma-separated list of authorized Google/Apple email addresses    |

#### Deploy

After configuring secrets:

1. Push to `main` branch — GitHub Actions automatically builds, pushes, and deploys
2. Or trigger manually: **Actions → Deploy to Google Cloud Run → Run workflow**

The deployed app URL is printed at the end of the workflow:

```
https://trading-bot-<hash>-uc.a.run.app
```

#### How the Pipeline Works

```
Push to main → GitHub Actions → Docker Build → Artifact Registry → Cloud Run
                                                                    ↓
                                              HTTPS URL with env vars injected
```

1. Builds a Docker image using the multi-stage `Dockerfile`
2. Pushes to **Google Artifact Registry** (tagged with commit SHA + `latest`)
3. Deploys to Cloud Run with:
   - 512Mi RAM, 1 CPU
   - `min-instances=1` (always-on, no cold starts)
   - HTTPS enabled automatically
   - Environment variables injected from GitHub Secrets

#### Production Environment Variables

These are injected into the Cloud Run container at deploy time:

| Variable                    | Purpose                                                                                 |
| --------------------------- | --------------------------------------------------------------------------------------- |
| `SUPABASE_URL`              | Supabase REST API base URL (also used to derive the JWKS endpoint for JWT verification) |
| `SUPABASE_ANON_KEY`         | Public key for frontend auth initialization                                             |
| `SUPABASE_SERVICE_ROLE_KEY` | Admin key for backend write operations                                                  |
| `ALLOWED_EMAILS`            | Comma-separated list of authorized email addresses                                      |

---

### Oracle Cloud Free Tier

See [`ORACLE_CLOUD_DEPLOYMENT.md`](ORACLE_CLOUD_DEPLOYMENT.md) for deployment to an **Oracle Cloud Always-Free** compute instance.

## Project Structure

```
src/
├── main/java/com/hemasundar/
│   ├── api/            # REST API controllers, ExecutionRequestMapper & GlobalApiExceptionHandler
│   ├── apis/           # External API integrations via Spring RestClient (Schwab, FinnHub)
│   ├── config/         # Spring config, BearerTokenFilter, TechnicalFilterChainParser
│   ├── dto/            # Data Transfer Objects (Trade, StrategyResult, etc.)
│   ├── events/         # Internal Spring application events for execution & log updates
│   ├── pojos/          # Data models
│   ├── options/        # Options strategies, filters & ExpectedMoveCalculator
│   ├── services/       # Services (StrategyExecutionService, ExecutionEventBroadcaster, ExecutionStateTracker, Supabase)
│   ├── technical/      # Technical indicators & screeners
│   └── utils/          # Utilities (SecuritiesResolver, FilterParser, JavaUtils, etc.)
├── main/resources/
│   └── static/         # Frontend HTML, layered CSS (css/*.css), native ES Modules (js/{core,components,pages}/*.js)
└── test/
    ├── java/           # TestNG unit & @SpringBootTest smoke tests
    ├── javascript/     # Jest / JSDOM unit tests
    ├── e2e/            # Playwright E2E desktop & 390x844 mobile audit suite across all 15 pages (npm run test:e2e, npm run test:e2e:mobile)
    └── resources/      # Test configuration files
```

## Logging

The application uses **Logback** (Spring Boot's native logging framework) for logging with XML configuration.

### Log Levels

| Level   | Usage                                               |
| ------- | --------------------------------------------------- |
| `DEBUG` | Technical indicators, cache operations, API details |
| `INFO`  | Strategy execution, trade signals, API calls        |
| `WARN`  | Skipped symbols, missing configurations             |
| `ERROR` | API failures, exceptions                            |

### Configuration

Logs are configured in `src/main/resources/logback-spring.xml`:

- **Console**: Displays only `WARN` level logs or higher to declutter terminal output.
- **RollingFile**: Writes `INFO` level logs and above to `logs/trading-bot.log` with daily rotation (max 7 files, 10MB each).

To change log levels for local development, edit the `logback-spring.xml` file.

Check individual service coverage locally via:

```bash
mvn clean test
# Report: target/site/jacoco/index.html
```

## Technology Stack & Architecture

- **Core**: Java 21, Spring Boot 3.2.2
- **HTTP & Streaming**: Spring `RestClient` (`JdkClientHttpRequestFactory`) + Spring MVC `SseEmitter` (`/api/events/stream`)
- **Persistence**: Supabase (PostgreSQL)
- **Market Data**: Charles Schwab Market Data API
- **Architecture**: Domain-Driven Design (DDD) with Constructor-based Dependency Injection
- **Testing**: TestNG, Mockito, MockMvc, JaCoCo (90% Coverage Gate), Jest (90% Coverage Gate), Playwright
- **Configuration**: Standardized via `AppConfig.java`

## Dependencies

- **Spring Boot** 3.2.2 - Web framework (REST APIs, SSE streaming, `RestClient`, static file serving)
- **SpringDoc OpenAPI** - Swagger UI for API documentation
- **RestAssured** (`test` scope) - REST controller specification testing
- TestNG - Testing framework
- Lombok - Boilerplate reduction
- Jackson - JSON/YAML processing
- ta4j-core - Technical analysis library (RSI, Bollinger Bands, etc.)
- **Logback** - Logging framework (via `spring-boot-starter-logging`)

- **java-jwt** (Auth0) - JWT verification for Supabase Auth tokens
