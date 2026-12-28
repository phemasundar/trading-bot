# Strategy Configuration Documentation

This document describes the structure and available configurations for `strategies-config.yml`.

## Ticker Universe Filtering (`includeOnly` & `excludeIf`)

Inside an options strategy's `filter:` block (both in `strategies-config.yml` and custom executions on `/execute.html`), you can narrow or blacklist symbols resolved from `securitiesFile` / `securities` using `SecuritiesResolver.applySymbolFilters`:

- **`includeOnly`**: Optional whitelist of ticker symbols (comma-separated string or list). When a base watchlist is selected, only matching symbols are kept; when no `securitiesFile` / `securities` is supplied, `includeOnly` acts as the symbol list.
- **`excludeIf`**: Optional blacklist of ticker symbols (comma-separated string or list). Always takes precedence and removes matching symbols even if they appear in `securitiesFile`, `securities`, or `includeOnly`.

Entries are case-insensitive and normalized (`BRK/B` → `BRK.B`).

```yaml
filter:
  excludeIf:
    - "TSLA"
    - "NVDA"
```

---

## `earningsFilters`

Replaces the legacy `ignoreEarnings` boolean flag. This section uses the common `MathExpressionEvaluator` to allow flexible, math-based rules for filtering options chains based on upcoming earnings events.

### JSON Structure

```json
"earningsFilters": {
    "conditions": [
        "EXPRESSION_1",
        "EXPRESSION_2"
    ]
}
```

### Available Variables

| Variable | Description | Value if no matching earnings found |
|---|---|---|
| `DAYS_TO_NEXT_EARNINGS` | Calendar days from **today** to the **soonest** upcoming earnings date. Used for "IV pump" scenarios where you want to trade *into* earnings. | `999999` (A very large number ensures filters requiring nearby earnings will fail). |
| `EARNINGS_NEAREST_TO_DTE` | Calendar days from **today** to the earnings event **closest to DTE**. Critically, this only considers earnings events that fall *on or before* the DTE. If a stock has multiple earnings before expiration, it picks the latest one (the one closest to DTE). Earnings after the DTE are strictly ignored. Used for "safe close" scenarios where you want to avoid volatility spikes just before position expiration. | `0` (Filters checking proximity to DTE will pass safely). |
| `DTE` | Days to expiration for the current option chain being evaluated. | Computed from the current chain's expiry date. |

### Configuration Examples

#### 1. Avoid Earnings Risk Near Expiration (Safe Close)
Ensure no earnings event falls within 5 days before expiration. This prevents holding a position through high volatility just before it expires.
```json
"earningsFilters": {
    "conditions": ["EARNINGS_NEAREST_TO_DTE <= DTE - 5"]
}
```

#### 2. Capture Earnings Premium (IV Pump)
Trade only if there is an earnings event within the next 14 days. Ideal for SELL strategies aiming to collect elevated IV premium.
```json
"earningsFilters": {
    "conditions": ["DAYS_TO_NEXT_EARNINGS <= 14"]
}
```

#### 3. No Earnings Before Expiration
Ensure there are absolutely no earnings events before the option expires (Equivalent to the legacy `"ignoreEarnings": false`).
```json
"earningsFilters": {
    "conditions": ["DAYS_TO_NEXT_EARNINGS >= DTE"]
}
```

#### 4. Ignore Earnings Entirely
Do not filter based on earnings at all (Equivalent to the legacy `"ignoreEarnings": true`).
**How to configure:** Simply omit the `"earningsFilters"` block from the strategy configuration entirely.

---

## Options Strategy Math Filters (`conditions`)

Options strategies and option legs exclusively use declarative mathematical filter conditions inside the `filter:` block (and leg blocks) under `conditions: [...]` — legacy scalar filter properties (`minDTE`, `maxDTE`, `maxLossLimit`, `minDelta`, `minReturnOnRisk`, etc.) have been retired. Two-leg vertical/back-ratio spreads (`PutCreditSpreadStrategy`, `CallCreditSpreadStrategy`, `ZebraStrategy`) share `AbstractTwoLegSpreadStrategy`, unifying options filtering with Technical Indicators and screeners via `MathExpression`, `MathExpressionParser`, `FilterPipeline`, and Spring-managed `FilterLogStore`.

### Syntax

```text
<LEFT_VARIABLE> <OPERATOR> <RIGHT_VALUE_OR_VARIABLE> [ARITHMETIC]
```

- **Relational Operators**: `>=`, `<=`, `>`, `<`, `==`
- **Right-Hand Arithmetic**:
  - Offset additions/subtractions: `VAR + offset` or `VAR - offset` (e.g. `DTE - 10`)
  - Scaling: `VAR * multiplier` or `VAR * percentage%` (e.g. `SMA50 * 90%`)
  - Scaled offsets: `VAR * scale% +/- offset`
  - Literal percentages: `12%`, `25%` (equivalent to numbers `12`, `25`)
- **Dotted Leg Identifiers**:
  - Dotted property lookups route conditions to specific strategy legs: e.g. `SHORT_LEG.DELTA <= 0.2`, `LONG_LEG.OPEN_INTEREST >= 500`.

### Variable Reference Table

| Scope | Variable | Description                                                   |
|---|---|---------------------------------------------------------------|
| **Chain / Expiry** | `DTE` | Days to expiration for the chain                              |
| **Symbol IV** | `IV_RANK` | Implied Volatility Rank (0 - 100) from historical cache       |
| **Symbol IV** | `IV_PERCENTILE` | Implied Volatility Percentile (0 - 100) from historical cache |
| **Earnings** | `DAYS_TO_NEXT_EARNINGS` | Calendar days to upcoming earnings                            |
| **Earnings** | `EARNINGS_NEAREST_TO_DTE` | Calendar days to earnings closest to (on or before) DTE       |
| **Trade Level** | `MAX_LOSS` | Maximum loss of the trade setup in dollars                    |
| **Trade Level** | `NET_CREDIT` | Net credit collected for credit strategies                    |
| **Trade Level** | `TOTAL_DEBIT` | Total debit paid for debit strategies                         |
| **Trade Level** | `RETURN_ON_RISK` | Return on risk percentage                                     |
| **Trade Level** | `CAGR` | Annualized Return on Risk percentage                          |
| **Trade Level** | `BREAK_EVEN_PRICE` | Trade breakeven stock price                                   |
| **Trade Level** | `BREAK_EVEN_PCT` | Breakeven distance as a percentage of current stock price     |
| **Trade Level** | `UPPER_BREAK_EVEN_PRICE` | Upper breakeven price for 2-sided strategies (IC, Strangle)   |
| **Trade Level** | `UPPER_BREAK_EVEN_PCT` | Upper breakeven distance percentage                           |
| **Trade Level** | `UPPER_BREAK_EVEN_DELTA` | Upper breakeven delta                                         |
| **Trade Level** | `LOWER_BREAKEVEN_PRICE` | Strategy lower breakeven price (`$` — PCS, Short Put, IC, Strangle, BWB) |
| **Trade Level** | `UPPER_BREAKEVEN_PRICE` | Strategy upper breakeven price (`$` — CCS, IC, Strangle, BWB, LEAP, ZEBRA) |
| **Expected Move** | `LOWER_EXPECTED_MOVE_PRICE` | Lower $1\sigma$ Expected Move price boundary (`$`) — see [docs/expected-move.md](file:///c:/Projects/trading-bot/docs/expected-move.md) |
| **Expected Move** | `UPPER_EXPECTED_MOVE_PRICE` | Upper $1\sigma$ Expected Move price boundary (`$`)            |
| **Expected Move** | `DOWNSIDE_EXPECTED_MOVE_DOLLARS` | Downside $1\sigma$ Expected Move distance (`$`)               |
| **Expected Move** | `UPSIDE_EXPECTED_MOVE_DOLLARS` | Upside $1\sigma$ Expected Move distance (`$`)                 |
| **Expected Move** | `DOWNSIDE_EXPECTED_MOVE_PCT` | Downside $1\sigma$ Expected Move percentage of spot (`%`)     |
| **Expected Move** | `UPSIDE_EXPECTED_MOVE_PCT` | Upside $1\sigma$ Expected Move percentage of spot (`%`)       |
| **Trade Level** | `ANNUALIZED_EXTRINSIC_PCT` | Annualized net extrinsic value percentage relative to capital |
| **Trade Level** | `CURRENT_PRICE` | Current underlying stock price                                |
| **Trade Level** | `OPTION_PRICE_PCT` | Option price percentage relative to stock price (LEAP)        |
| **Trade Level** | `COST_SAVINGS_PCT` | Cost savings percentage relative to stock purchase (LEAP)     |
| **Leg Level** | `DELTA` | Absolute delta of the leg (e.g. `0.20`)                       |
| **Leg Level** | `SIGNED_DELTA` | Signed delta of the leg (e.g. `-0.20` for puts)               |
| **Leg Level** | `OPEN_INTEREST` | Open interest contracts                                       |
| **Leg Level** | `VOLUME` | Total trading volume                                          |
| **Leg Level** | `MARK` | Contract mid/mark price                                       |
| **Leg Level** | `BID` | Bid price                                                     |
| **Leg Level** | `ASK` | Ask price                                                     |
| **Leg Level** | `LAST` | Last traded price                                             |
| **Leg Level** | `STRIKE_PRICE` | Strike price                                                  |
| **Leg Level** | `IV` | Implied volatility of the leg                                 |
| **Leg Level** | `GAMMA`, `THETA`, `VEGA`, `RHO` | Option Greeks                                                 |

### Leg Prefix Routing

Dotted conditions in `filter.conditions` automatically attach to the corresponding `LegFilter` for candidate pre-filtering and evaluate during trade setup validation:

| Strategy | Leg Prefixes | Target Leg |
|---|---|---|
| **Credit Spreads (PCS, CCS)** | `SHORT_LEG.` | Short leg |
| **Credit Spreads (PCS, CCS)** | `LONG_LEG.` | Long leg |
| **Short Put** | `SHORT_LEG.` | Short put leg |
| **Short Strangle** | `PUT_SHORT.` | Short put leg |
| **Short Strangle** | `CALL_SHORT.` | Short call leg |
| **Iron Condor** | `PUT_SHORT.` | Put spread short leg |
| **Iron Condor** | `CALL_SHORT.` | Call spread short leg |
| **Iron Condor** | `PUT_LONG.` | Put spread long leg |
| **Iron Condor** | `CALL_LONG.` | Call spread long leg |
| **ZEBRA** | `SHORT_LEG.` | Short call |
| **ZEBRA** | `LONG_LEG.` | Long call |
| **Broken Wing Butterfly** | `LEG1.` | Wing 1 (Lower Long) |
| **Broken Wing Butterfly** | `LEG2.` | Body (2x Short) |
| **Broken Wing Butterfly** | `LEG3.` | Wing 2 (Upper Long) |

### Configuration Styles

You can define leg conditions using either **Nested Leg Objects** (recommended standard practice) or **Dotted Notation** in the root conditions list. Both are fully supported and evaluated identically.

#### Style 1: Nested Leg & Filter Objects (Recommended Standard)
Clean, modular, and directly reflects the domain model hierarchy. Leg-level metrics (`DELTA`, `OPEN_INTEREST`, `VOLUME`, etc.) and event-specific filters (`earningsFilters`) are defined inside their respective objects without redundant prefixes:

```yaml
  - alias: "PCS"
    enabled: true
    termType: "Short Term"
    strategyType: "PUT_CREDIT_SPREAD"
    filter:
      conditions:
        - "DTE >= 25"
        - "DTE <= 50"
        - "MAX_LOSS <= 1000"
        - "RETURN_ON_RISK >= 12"
      shortLeg:
        conditions:
          - "DELTA <= 0.2"
          - "OPEN_INTEREST >= 500"
      earningsFilters:
        conditions:
          - "DAYS_TO_NEXT_EARNINGS >= DTE"

  - alias: "Iron Condor"
    enabled: true
    termType: "Medium Term"
    strategyType: "IRON_CONDOR"
    filter:
      conditions:
        - "DTE >= 40"
        - "DTE <= 65"
        - "MAX_LOSS <= 1000" # Strongly recommended / practically mandatory for Iron Condors to pre-prune 4-leg wing combinations
        - "RETURN_ON_RISK >= 24"
      putShortLeg:
        conditions:
          - "DELTA <= 0.15"
          - "OPEN_INTEREST >= 100"
      callShortLeg:
        conditions:
          - "DELTA <= 0.15"
          - "OPEN_INTEREST >= 100"
      earningsFilters:
        conditions:
          - "DAYS_TO_NEXT_EARNINGS >= DTE"

> **Note (`IRON_CONDOR` & `MAX_LOSS` Pre-Pruning):** An Iron Condor pairs every valid Put Credit Spread ($O(S^2)$) with every valid Call Credit Spread ($O(S^2)$), resulting in an $O(S^4)$ 4-leg search space across strikes $S$. On deep option chains (`SPY`, `QQQ`, `NVDA` with 200+ strikes per expiration), configuring `MAX_LOSS <= <limit>` (e.g., `MAX_LOSS <= 1000` or `MAX_LOSS <= 2000`) in `filter.conditions` is **practically mandatory**. `IronCondorStrategy` uses `OptionsStrategyFilter.getEffectiveMaxLossLimit()` to mathematically pre-prune single-wing spreads (`putSpread.maxLoss <= MAX_LOSS + maxCallCredit` and `callSpread.maxLoss <= MAX_LOSS + maxPutCredit`) before running the Cartesian product loop.

  - alias: "Short Strangle"
    enabled: true
    termType: "Up To Medium Term"
    strategyType: "SHORT_STRANGLE"
    filter:
      conditions:
        - "DTE >= 0"
        - "DTE <= 100"
        - "MAX_LOSS <= 20000"
        - "RETURN_ON_RISK >= 12"
        - "IV_PERCENTILE >= 30"
      putShortLeg:
        conditions:
          - "DELTA <= 0.2"
      callShortLeg:
        conditions:
          - "DELTA <= 0.2"
      earningsFilters:
        conditions:
          - "DAYS_TO_NEXT_EARNINGS >= DTE"
          - "EARNINGS_NEAREST_TO_DTE <= DTE - 10"
```

#### Style 2: Dotted Notation (Flat Syntax)
Convenient for quick inline configurations, flat interfaces, or cross-leg expressions:
```yaml
  - alias: "PCS"
    enabled: true
    termType: "Short Term"
    strategyType: "PUT_CREDIT_SPREAD"
    filter:
      conditions:
        - "DTE >= 25"
        - "DTE <= 50"
        - "MAX_LOSS <= 1000"
        - "RETURN_ON_RISK >= 12"
        - "SHORT_LEG.DELTA <= 0.2"
        - "SHORT_LEG.OPEN_INTEREST >= 500"
        - "DAYS_TO_NEXT_EARNINGS >= DTE"
```

---

## Execution Logs (`/logs.html`)

When strategies execute, each filter step in the execution pipeline records entry and exit counts to `FilterLogStore`. Rather than generic aliases (e.g. `Leg Conditions Filter`, `Delta Filter`), the pipeline displays the exact mathematical expression configured in the YAML file:
- **Leg Filters**: Prefixed by leg identifier, e.g. `shortLeg.DELTA <= 0.2`, `shortLeg.OPEN_INTEREST >= 500`, `putShortLeg.DELTA <= 0.2`.
- **Chain / Expiry Filters**: Logged with exact criteria, e.g. `DTE >= 25`, `DTE <= 50`, or `targetDTE = 30`.
- **Earnings & IV Filters**: Logged as evaluated, e.g. `DAYS_TO_NEXT_EARNINGS >= DTE`, `IV_RANK >= 50`.
- **Trade Economics Filters**: Evaluated on candidate setups, e.g. `MAX_LOSS <= 1000`, `RETURN_ON_RISK >= 12%`, `NET_CREDIT > 0`.
- **Clean Pipelines**: Unconfigured filter steps are pruned from the execution pipeline so only active rules appear in logs.

---

## Technical Liquidity Filters (`DOLLAR_VOLUME`)

Technical filter presets and stock screeners enforce liquidity using dollar volume:
- **Variable**: `DOLLAR_VOLUME`
- **Formula**: `Current stock price * Volume`
- **Configuration**:
  ```yaml
  technicalFilters:
    DOLLAR_VOLUME:
      conditions:
        - "DOLLAR_VOLUME >= 50000000"
  ```
- **Dollar Liquidity**: Replaces raw share volume filters (`VOLUME >= 1000000`), scaling by 50x ($50,000,000 threshold) to evaluate true market liquidity across all share price ranges.
- **Volume SMAs**: Supported via the `VOLUME_SMA` block using `VOLUME_SMA20` / `VOLUME_SMA50` expressions (e.g., `VOLUME_SMA20 >= VOLUME_SMA50 * 90%`).

## Fail-Fast Filter Validation

- Unknown technical filter keys, unsupported fundamental filter keys (e.g., `MARKET_CAP` is supported on screeners only, not options strategies), unwhitelisted/unknown indicator variables, malformed rule blocks, and unrecognized options/earnings/leg filter parameters throw `IllegalArgumentException` during startup YAML validation and synchronously on `/api/execute/custom*` requests.
- `GlobalApiExceptionHandler` maps these failures directly to HTTP `400 Bad Request` (`{"error": "..."}`), which the shared frontend `API.request` / `showToast` pipeline surfaces to users on both `/execute.html` and `/execute-screener.html`.
- `/execute-screener.html` supports all `ScreenerType` values including `ATR` (`NATR`, `ATR`, `PRICE_DROP_FROM_HIGH_*`, `ATR_DROP_FROM_HIGH_*`) and `VOLATILITY` (`IV_PERCENTILE`, `IV_RANK`, `CURRENT_IV`, `HV_RANK`, `HISTORICAL_VOLATILITY`).

