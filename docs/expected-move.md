# Expected Move ($1\sigma$) & Implied Volatility Engine

The canonical technical specification for the 3-Tier Waterfall + LEAPS Expected Move engine is maintained directly in [static/descriptions/expected-move.md](file:///c:/Projects/trading-bot/src/main/resources/static/descriptions/expected-move.md) so the Web UI guide (`/expected-move.html`) and repository documentation share a single source of truth.

## Pre-Calculated Expected Move Snapshots & Securities Modal

In addition to evaluating Expected Move inline during options strategy filters and displaying it on Trade Details rows, the backend persists multi-expiry Expected Move term-structure snapshots into Supabase (`public.latest_expected_moves`) during **Option Strategy executions** (`StrategyExecutionService` Phase 2 micro-batches via `ExpectedMoveSnapshotService` and `ExpectedMoveRepository`):

- **Zero Extra Schwab Calls**: Snapshots reuse the already-fetched `OptionChainResponse`, `QuotesCache`, preloaded 1Y IV statistics, and cached earnings before each micro-batch is evicted.
- **Zero On-Demand Calculation**: Security cards on `/securities.html` receive a lightweight `expectedMoveUpdatedAt` availability indicator via `POST /api/securities/data`. Cards with snapshots display an active **🎯 Expected Move** button (with freshness/stale dot), while uncalculated symbols show a muted `EM: Not Calculated` badge.
- **Interactive Term-Structure Modal**: Clicking **🎯 Expected Move** queries `GET /api/securities/{symbol}/expected-moves` and opens a native `<dialog>` modal (`expected-move-modal.js`) featuring:
  - Header with ticker, spot price at calculation, and `America/Chicago` timestamp (flagged `Stale (>24h)` when older than 24 hours).
  - 1Y IV (`Current IV`, `IV Rank`, `IV Percentile`) and `Next Earnings` context strip.
  - Selected Expiry Spotlight card with a proportional $1\sigma / 2\sigma$ probability spectrum bar, KPI tiles (`1σ Expected Move`, `1σ Range`, `ATM Strike / Straddle`, `Expiry ATM IV`), earnings crossing indicator, and waterfall tier audit notes.
  - Filterable All-Expirations Term Structure Table (`All`, `Weekly`, `Monthly`, `LEAPS`) that automatically hides expired dates from older snapshots.

For daily 30-day constant-maturity IV collection, 1-year IV Rank / Percentile SQL computation, and Historical Volatility (`HV_RANK`) details, see [docs/implied-volatility.md](file:///c:/Projects/trading-bot/docs/implied-volatility.md).
