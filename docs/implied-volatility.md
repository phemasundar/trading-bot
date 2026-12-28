# Implied Volatility (IV) & Volatility Metrics Documentation

This document provides a detailed technical specification of how **IV Percentile**, **IV Rank**, **Constant-Maturity 30-Day ATM IV**, and realized volatility indicators (**HV Rank**, **ATR**) are gathered, computed, cached, and utilized across the trading bot.

For the complete specification of the **3-Tier Waterfall + LEAPS Expected Move ($1\sigma$) Engine**, how all IV sources feed Expected Move, and how strategy breakeven filters (`LOWER_BREAKEVEN_PRICE`, `UPPER_BREAKEVEN_PRICE`, `LOWER_EXPECTED_MOVE_PRICE`, `UPPER_EXPECTED_MOVE_PRICE`) work, see [docs/expected-move.md](file:///c:/Projects/trading-bot/docs/expected-move.md).

---

## 1. Architectural Overview & Ingestion Pipeline

To compute IV Rank and IV Percentile without incurring heavy real-time option chain overhead during strategy execution, the bot maintains a historical daily timeseries of 30-day At-The-Money (ATM) Implied Volatility in Supabase (`public.iv_data`).

### Data Ingestion Flow

```mermaid
flowchart TD
    Job[IVDataJobService<br>Daily Scheduled Run / Manual] --> Schwab[Schwab API<br>ThinkOrSwim Option Chain]
    Schwab --> Collector[IVDataCollector<br>Bracket 30 DTE & Variance Interpolate]
    Collector --> Repo[IVDataRepository<br>Upsert into public.iv_data]
    Repo --> Supabase[(Supabase DB<br>public.iv_data table)]
    
    Supabase --> Cache[IVDataRepository<br>In-Memory ivStatsCache]
    Cache --> Strategy[AbstractTradingStrategy<br>Parallel Track C Evaluation]
    Strategy --> Filters{Passes min/max<br>IV Rank & Percentile?}
    Filters -- Yes --> Trades[Execute Trade Setup]
    Filters -- No --> Skip[Skip Symbol]
```

### Collection Mechanics ([IVDataCollector.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/IVDataCollector.java))

1. **Option Chain Retrieval**: Calls [`ThinkOrSwimAPIs.getOptionChain(symbol)`](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/apis/ThinkOrSwimAPIs.java) to retrieve all expiries and strikes.
2. **Dual-Expiry Bracketing**: Finds the two expiration cycles bracketing 30 DTE:
   - **Near-term ($T_1$)**: Largest DTE $\le 30$ with DTE $\ge 7$ (relaxed to $\ge 1$ if no expiration exists in $[7, 30]$ to suppress near-expiry gamma/expiration noise).
   - **Next-term ($T_2$)**: Smallest DTE $> 30$.
   - **Exact Match**: If an expiry has exactly 30 DTE, it is used directly without interpolation.
3. **Per-Expiry ATM Strike & Liquidity Validation**:
   - Evaluates candidate ATM strikes closest to the underlying price ($\arg\min_{\text{strike}} |\text{strike} - \text{underlyingPrice}|$).
   - Validates quote liquidity: checks for $\text{bid} > 0$, $\text{ask} \ge \text{bid}$, and $\text{volatility} > 0$.
   - Averages valid Call and Put ATM IV: $\sigma = \frac{\sigma_{\text{call}} + \sigma_{\text{put}}}{2.0}$ (or falls back to single valid side if one side lacks bid liquidity).
   - Multi-tiered fallbacks: If the exact ATM strike lacks liquidity, evaluates adjacent strikes; if market quotes are closed or zero-bid, falls back to unvalidated IV ($\text{volatility} > 0$).
4. **Constant-Maturity Total Variance Interpolation & Fallbacks**:
   - Synthesizes constant 30-day IV using CBOE VIX variance additivity:
     $$w_1 = \frac{\text{DTE}_2 - 30}{\text{DTE}_2 - \text{DTE}_1}, \quad w_2 = \frac{30 - \text{DTE}_1}{\text{DTE}_2 - \text{DTE}_1}$$
     $$\sigma_{30} = \sqrt{\frac{\sigma_1^2 \cdot \text{DTE}_1 \cdot w_1 + \sigma_2^2 \cdot \text{DTE}_2 \cdot w_2}{30}}$$
   - Fallback: If only one bracketing expiry is available or valid, falls back gracefully to that expiry's ATM IV. If both bracketing cycles lack data, evaluates remaining cycle expiries nearest 30 DTE.
5. **Timestamping**: Converts the option quote millisecond timestamp into a `LocalDate` (market date) rather than local system date to preserve accurate trading session alignment.
6. **Supabase Upsert & Resilient Execution**: Saves records via [IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java) using PostgreSQL `ON CONFLICT (symbol, date) DO UPDATE`, setting `dte = 30` and `put_iv = call_iv = \sigma_{30}`. Scheduled runs automatically retry transient symbol failures and enforce a $\ge 90\%$ collection success threshold rather than aborting on isolated illiquid symbols.

### Constant-Maturity Variance Interpolation (Deep Dive)

Commercial derivatives platforms (CBOE VIX, ThinkorSwim, Market Chameleon) synthesize constant 30-day volatility using **total variance additivity** rather than simple linear volatility interpolation.

#### Why Linear IV Interpolation is Flawed
Implied volatility $\sigma$ does not scale linearly with time; **total variance** ($\sigma^2 \times T$) is the additive quantity under Brownian motion:
$$\text{Total Variance} = \sigma^2 \cdot T$$

Interpolating $\sigma$ linearly underestimates or overestimates cumulative option market risk whenever term structure exhibits curvature or contango/backwardation.

#### Variance Interpolation Derivation
To obtain a synthetic 30-day maturity ($T_{30} = 30 / 365$):
$$\sigma_{30}^2 \cdot T_{30} = w_1 \cdot (\sigma_1^2 \cdot T_1) + w_2 \cdot (\sigma_2^2 \cdot T_2)$$

Where the time weights are proportional to distance from 30 DTE:
$$w_1 = \frac{\text{DTE}_2 - 30}{\text{DTE}_2 - \text{DTE}_1}, \quad w_2 = \frac{30 - \text{DTE}_1}{\text{DTE}_2 - \text{DTE}_1}$$

Because the year fraction factor ($365$) cancels across numerator and denominator, the 30-day annualized volatility simplifies cleanly:
$$\sigma_{30} = \sqrt{\frac{\sigma_1^2 \cdot \text{DTE}_1 \cdot w_1 + \sigma_2^2 \cdot \text{DTE}_2 \cdot w_2}{30}}$$

#### Worked Comparison: Linear vs. Variance Interpolation
Consider an asset with:
- Near-term ($T_1$): $\text{DTE}_1 = 25$ days, $\sigma_1 = 30.0\%$
- Next-term ($T_2$): $\text{DTE}_2 = 35$ days, $\sigma_2 = 40.0\%$

1. **Linear Interpolation (Naive)**:
   $$\sigma_{\text{linear}} = 30.0 + (40.0 - 30.0) \times \frac{30 - 25}{35 - 25} = 35.00\%$$

2. **Total Variance Interpolation (Project Implementation)**:
   $$w_1 = \frac{35 - 30}{35 - 25} = 0.5, \quad w_2 = \frac{30 - 25}{35 - 25} = 0.5$$
   $$\text{Numerator} = (30.0^2 \times 25 \times 0.5) + (40.0^2 \times 35 \times 0.5) = 11{,}250 + 28{,}000 = 39{,}250$$
   $$\sigma_{30} = \sqrt{\frac{39{,}250}{30}} = \sqrt{1{,}308.33} \approx \mathbf{36.17\%}$$

The constant-maturity variance method accurately accounts for the greater total variance carried by the longer-dated options.

---

## 2. How IV Percentile Is Calculated

**IV Percentile** measures the percentage of historical trading days over the trailing 1-year baseline where the asset's implied volatility was **lower** than today's implied volatility.

### Implementation Details ([IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java))

#### High-Performance PostgreSQL RPC Architecture
IV metrics are calculated directly inside PostgreSQL via the stored procedure `public.get_iv_stats_bulk(p_symbols text[])`, backed by the covering unique index `iv_data_symbol_date_cov_uq (symbol, date) INCLUDE (put_iv, call_iv)`. This eliminates row serialization over HTTP and enables 100% Index-Only Scans with zero heap lookups.

At execution startup, the application bulk pre-warms IV statistics for all unique symbols across active strategies and screeners in a single HTTP POST request, caching them in-memory (`ivStatsCache`).

#### PostgreSQL Function Logic (`get_iv_stats_bulk`):
```sql
CREATE OR REPLACE FUNCTION public.get_iv_stats_bulk(p_symbols text[])
RETURNS TABLE(
    symbol text,
    current_iv numeric,
    min_iv numeric,
    max_iv numeric,
    iv_percentile numeric,
    iv_rank numeric,
    record_count integer
) LANGUAGE plpgsql STABLE AS $$
...
-- Daily average IV normalization:
avg_iv = (COALESCE(put_iv, call_iv) + COALESCE(call_iv, put_iv)) / 2.0
-- Historical baseline:
-- Excludes today's observation (rn > 1) and caps at 252 trading days (rn <= 253)
-- Requires >= 20 historical records to eliminate self-comparison bias
$$;
```

#### Step 1: Trailing Historical Baseline & Minimum Record Threshold
To eliminate self-comparison bias (today-bias) and adhere to commercial platform standards:
1. Row 1 (`rn = 1`) is today's current observation (`currentIV`).
2. The trailing historical baseline comprises up to **252 historical trading days** (1 standard market year), explicitly **excluding today**.
3. A minimum of **20 historical trading records** (~1 trading month, configurable via `supabase.iv-min-records` in `application.properties`) is required; symbols with insufficient records return `NULL` (fail-open semantics).

#### Step 2: Daily Average IV Normalization
$$\text{avgIV}(\text{row}) = \begin{cases} 
\frac{\text{put\_iv} + \text{call\_iv}}{2.0}, & \text{if both present} \\
\text{put\_iv}, & \text{if call\_iv is null} \\
\text{call\_iv}, & \text{if put\_iv is null} \\
0.0, & \text{if both are null}
\end{cases}$$

#### Step 3: Frequency Count & Percentile Calculation
$$\text{daysBelow} = \sum_{i=1}^{M} \mathbf{1}_{[\text{avgIV}(\text{historicalRows}[i-1]) < \text{currentIV}]}$$

$$\text{IV Percentile} = \left( \frac{\text{daysBelow}}{M} \right) \times 100.0$$

Where $M = \text{historicalRows.size()}$ ($20 \le M \le 252$).

Because today's row is excluded from the denominator:
- If current IV is higher than all trailing days, IV Percentile reaches a true **100.0%**.
- If current IV is lower than all trailing days, IV Percentile is **0.0%**.

### Numerical Example
Suppose an asset has $M = 250$ trailing historical trading days of IV data:
- Today's Average IV: `32.0%`
- Historical days where average IV was $< 32.0\%$: `175 days`
$$\text{IV Percentile} = \frac{175}{250} \times 100.0 = 70.0\%$$
*(Meaning today's IV is higher than 70% of days in the trailing baseline).*

---

## 3. Other IV & Volatility Indicators Calculated in the Project

The system calculates several complementary volatility metrics:

### 1. IV Rank (Implied Volatility Rank)
- **Purpose**: Measures where current IV sits relative to its absolute 52-week High and Low extremes across the trailing historical baseline.
- **Code**: [IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java)
- **Formula**:
  $$\text{IV Rank} = \frac{\text{currentIV} - \text{minIV}}{\text{maxIV} - \text{minIV}} \times 100.0$$
  - $\text{minIV} = \min_{i}(\text{avgIV}_i)$ over the trailing historical baseline (`historicalRows`, up to 252 trading days, excluding today).
  - $\text{maxIV} = \max_{i}(\text{avgIV}_i)$ over the trailing historical baseline (`historicalRows`, up to 252 trading days, excluding today).
  - Edge case: If $\text{maxIV} == \text{minIV}$, returns `0.0`.
  - Fail-open: Returns `null` if fewer than 20 historical records exist.

#### Comparison: IV Rank vs. IV Percentile
| Feature | IV Rank | IV Percentile |
| :--- | :--- | :--- |
| **Mathematical Basis** | Linear distance between extremes: $\frac{IV - Min}{Max - Min}$ | Cumulative frequency distribution: $\frac{\text{Count}(IV_i < IV)}{M}$ |
| **Outlier Sensitivity** | **High**: One single earnings spike skews the denominator for an entire year. | **Low / Robust**: A single spike only counts as 1 day out of 252. |
| **Typical Use Case** | Best when tracking cyclical mean-reverting ranges. | Preferred for buying options (LEAPs) or short premium where regime frequency matters. |

---

### 2. IV Statistics Package (`getIVStats`)
- **Purpose**: Used for the UI dashboard's "Volatility Context (1Y)" card/modal and API endpoint.
- **Code**: [IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java)
- **Endpoint**: `GET /api/iv-rank?symbol={symbol}` in [StrategyExecutionController.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/api/StrategyExecutionController.java#L447-L470)
- **Payload Fields**:
  - `symbol`: Stock ticker symbol
  - `currentIV`: Current ATM blended IV (rounded to 2 decimals)
  - `minIV`: 52-week lowest ATM IV over trailing historical baseline
  - `maxIV`: 52-week highest ATM IV over trailing historical baseline
  - `ivRank`: Calculated IV Rank ($0.0 - 100.0$)
  - `ivPercentile`: Calculated IV Percentile ($0.0 - 100.0$)
  - `recordCount`: Total historical daily baseline samples used ($20 \le M \le 252$)

---

### 3. Option Contract Leg Implied Volatility (`passesVolatility` / `leg.IV`)
- **Purpose**: Validates implied volatility on specific option contract legs within a strategy (e.g. Long Call, Short Put).
- **Code**: [LegFilter.java:L79-L84](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/models/LegFilter.java#L79-L84) and [OptionFilterValueResolver.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/models/OptionFilterValueResolver.java) (`IV`, `SHORT_LEG.IV`, `LONG_LEG.IV`, etc.)
- **Conditions**:
  - Math expression conditions: e.g. `SHORT_LEG.IV >= 25` or nested leg `IV <= 60`.
  - Legacy bounds: `minVolatility` (`leg.getVolatility() >= minVolatility`) and `maxVolatility` (`leg.getVolatility() <= maxVolatility`).
- **Source**: Directly obtained from the real-time Schwab option chain contract quote (`OptionChainResponse.OptionData.getVolatility()`).

---

### 4. Chain-Wide Smoothed Underlying Implied Volatility (`chain.getVolatility()`)
- **Purpose**: Provides a broker-smoothed theoretical implied volatility at the option chain root level when historical `public.iv_data` has fewer than 20 daily observations.
- **Code**: [OptionChainResponse.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/models/OptionChainResponse.java) (`getVolatility()`) and [ExpectedMoveCalculator.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/expectedmove/ExpectedMoveCalculator.java)
- **Usage**: Secondary IV source in **Tier 3 Expected Move** (`ExpectedMoveTier.TIER_3_IV_LINEAR`) after `IVDataRepository.getCurrentIV(symbol)`.

---

### 5. Historical Volatility (HV) & HV Rank
- **Purpose**: Measures actual underlying stock price volatility calculated from daily log returns, independent of option pricing.
- **Code**: [VolatilityCalculator.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/utils/VolatilityCalculator.java) and [TechnicalScreener.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/technical/TechnicalScreener.java#L450-L465)
- **Calculation Steps**:
  1. **Daily Log Returns**:
     $$r_t = \ln\left(\frac{P_t}{P_{t-1}}\right)$$
  2. **Rolling Sample Standard Deviation** ($N = 20$ trading days, configured via `securities-filters.yml`):
     $$s = \sqrt{\frac{1}{N - 1} \sum_{k=0}^{N-1} (r_{t-k} - \bar{r})^2}$$
  3. **Annualization** ($252$ trading days):
     $$\text{HV}_t = s \times \sqrt{252} \times 100\%$$
  4. **Min-Max HV Rank**:
     $$\text{HV Rank} = \frac{\text{currentHV} - \text{minHV}}{\text{maxHV} - \text{minHV}} \times 100.0$$
- **Usage**:
  - Displayed in Securities screen cards and Screener outputs.
  - Used in strategy rule expressions: e.g. `HV_RANK > 30.0`.

---

### 6. Average True Range (ATR 14)
- **Purpose**: Measures absolute price movement volatility in dollars per day.
- **Code**: Evaluated in [TechnicalScreener.java:L489-L491](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/technical/TechnicalScreener.java#L489-L491) using Ta4j's `ATRIndicator` (14-day default).
- **True Range formula**:
  $$\text{TR} = \max(\text{High} - \text{Low}, |\text{High} - \text{Close}_{\text{prev}}|, |\text{Low} - \text{Close}_{\text{prev}}|)$$
  $$\text{ATR}_{14} = \text{EMA}_{14}(\text{TR})$$

---

## 4. Strategy Filtering & Performance Optimization

During options strategy execution ([AbstractTradingStrategy.java:L49-L77](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/strategies/AbstractTradingStrategy.java#L49-L77)):

1. **Parallel Execution**: `resolveIVRank(symbol)` and `resolveIVPercentile(symbol)` execute concurrently in background worker threads via `CompletableFuture.supplyAsync()`.
2. **In-Memory Memoization**: Handled by [IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java) via `ivStatsCache`. Pre-loaded in bulk via `get_iv_stats_bulk` RPC, ensuring zero redundant network latency.
3. **Configurable Strategy Filters** (`strategies-config.yml`):
   ```yaml
   optionsStrategyFilter:
     minIVRank: 20.0
     maxIVRank: 80.0
     minIVPercentile: 25.0
     maxIVPercentile: 75.0
   ```
4. **Fail-Open Policy**: If a symbol has fewer than 20 days of IV history in Supabase, `resolveIVRank` and `resolveIVPercentile` return `null`, allowing candidate trades to proceed without false rejections.

---

## 5. Architectural Separation: Technical Indicators vs. Options IV vs. Expected Move

| Dimension | **Technical Indicators Pipeline** (SMA, EMA, RSI, BB, ATR, **HV**) | **Options IV Pipeline** (**`currentIV`, IV Rank, IV Percentile**) | **Expected Move ($1\sigma$) Pipeline** (**LEAPS, Tier 1, Tier 2, Tier 3**) |
| :--- | :--- | :--- | :--- |
| **Underlying Data Source** | Equity price history (daily OHLCV candles / bars) from Schwab Price History API | Option chains (~30 DTE bracketing expiries, ATM Call/Put IV) from Schwab Option Chain API | Live option chain strikes/quotes + `QuotesCache` spot + `IVDataRepository.getCurrentIV()` + FinnHub `DAYS_TO_NEXT_EARNINGS` |
| **Engine / Calculator** | [TechnicalScreener.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/technical/TechnicalScreener.java), [TechnicalIndicatorUtils.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/technical/TechnicalIndicatorUtils.java), and [VolatilityCalculator.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/utils/VolatilityCalculator.java) | [IVDataCollector.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/IVDataCollector.java) and [IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java) | [ExpectedMoveCalculator.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/expectedmove/ExpectedMoveCalculator.java) |
| **Pre-Calculation / Pre-Warm** | [TechnicalIndicatorPreCalculationService.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/TechnicalIndicatorPreCalculationService.java) | [IVDataJobService.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/jobs/IVDataJobService.java) (`IV_DATA` job) + `preloadIVStats()` per micro-batch | Computed on demand & memoized once per `(symbol, expiryDate)` during strategy execution |
| **Supabase Destination** | Table `latest_security_indicators` (JSONB columns: `moving_averages`, `rsi`, `bollinger`, `volatility.historicalVolatility`) | Table `public.iv_data` (1 row per symbol per day: `put_iv`, `call_iv`, `strike`, `dte`) | Persisted on resulting `Trade` JSON inside `latest_strategy_results`, `custom_execution_results`, and `historical_trades` |
| **In-Memory Cache** | [TechnicalIndicatorCache.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/cache/TechnicalIndicatorCache.java) | [IVDataRepository.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/services/supabase/IVDataRepository.java) (`ivStatsCache`) | [OptionChainResponse.java](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/models/OptionChainResponse.java) (`expectedMoveCache`) |

---

## 6. Unified Volatility Filtering (IV + HV Cross-Evaluation)

Both **IV** (Implied Volatility Rank / Percentile / Current 30-day IV) and **HV** (Historical Volatility Rank) represent stock-level volatility metrics. They are unified under the mathematical expression engine across both **Technical Screeners** and **Options Strategy Filters**:

### Supported Variables in Unified Math Expressions

| Variable | Description | Source |
|---|---|---|
| `IV_PERCENTILE` | 1-year IV Percentile (0–100) | Supabase `iv_data` |
| `IV_RANK` | 52-week IV Rank (0–100) | Supabase `iv_data` |
| `CURRENT_IV` | Current 30-day ATM implied volatility % | Supabase `iv_data` |
| `HISTORICAL_VOLATILITY` | 20-day annualized realized historical volatility % | Price history log-returns |
| `HV_RANK` | 20-day historical volatility rank (0–100) | Price history log-returns |

### Usage in Technical Screeners

```yaml
  - alias: "High IV over HV"
    enabled: true
    screenerType: "VOLATILITY"
    securitiesFile: "top100, portfolio, tracking"
    technicalFilters:
      VOLATILITY:
        config:
          period: 20
        conditions:
          - "IV_PERCENTILE > HV_RANK"
```

### Usage in Options Strategy Filters

```yaml
  - alias: "PCS"
    strategyType: "PUT_CREDIT_SPREAD"
    filter:
      conditions:
        - "IV_PERCENTILE >= HV_RANK * 1.5"
        - "RETURN_ON_RISK >= 12"
```

### Execution Flow & Fail-Open Semantics
- In technical screening, `ScreeningResult.getIndicatorValue()` dynamically resolves `IV_PERCENTILE`, `IV_RANK`, `CURRENT_IV`, `HISTORICAL_VOLATILITY`, and `HV_RANK`.
- In options strategy execution, `StrategyVolatilityResolver` injects `HISTORICAL_VOLATILITY`, `HV_RANK`, and `CURRENT_IV` from `TechnicalIndicatorCache` into the IV evaluation map (`ivVars`).
- `SecurityIndicatorsRepository` persists and reloads both `historicalVolatility.value` (`HISTORICAL_VOLATILITY` %) and `historicalVolatility.hvRank` (`HV_RANK`) in `latest_security_indicators`.
- If either IV or HV historical data is unavailable for a symbol, evaluation preserves fail-open behavior to prevent unwarranted trade candidate rejections.

---

## 7. 3-Tier Waterfall + LEAPS Expected Move Engine

> **Full Specification**: See [docs/expected-move.md](file:///c:/Projects/trading-bot/docs/expected-move.md) for complete phase-by-phase guardrails, worked dollar examples, polymorphic breakeven mappings across all 8 strategies, and caching architecture.

To compute reliable $\pm 1\sigma$ (~68.2% probability) price boundaries per `(symbol, expiryDate)`, [`ExpectedMoveCalculator.java`](file:///c:/Projects/trading-bot/src/main/java/com/hemasundar/options/expectedmove/ExpectedMoveCalculator.java) evaluates a strict priority waterfall memoized once per expiration on `OptionChainResponse`:

1. **LEAPS Regime (`DTE > 365`, `minutesToExp > 525,600`) — Geometric Lognormal Model**:
   - Uses saved 1Y 30-day ATM `currentIV` from `IVDataRepository` (`>= 20` historical records):
     $$\text{Upper Bound} = S \cdot e^{+\text{IV}\sqrt{T}}, \qquad \text{Lower Bound} = S \cdot e^{-\text{IV}\sqrt{T}}$$
   - Falls back directly to Tier 2 $\rightarrow$ Tier 3 if `currentIV` is unavailable (`< 20` historical rows).
2. **Tier 1 (`1` to `365` DTE) — Institutional 5-Strike Blend (`60% / 30% / 10%`)**:
   - Requires `DAYS_TO_NEXT_EARNINGS > 10`, equal strike spacing across `atmIdx - 2 .. atmIdx + 2`, all 6 contracts passing `bid >= $0.05`, relative spread `<= 15%`, intrinsic parity, and `blendedEm <= 1.05 * atmStraddle`:
     $$\text{EM} = 0.60 \times (\text{ATM Straddle}) + 0.30 \times (\text{1st OTM Strangle}) + 0.10 \times (\text{2nd OTM Strangle})$$
3. **Tier 2 (`0DTE` or Wing Fallback) — `0.85 × ATM Straddle`**:
   - Primary engine for `0DTE` (`minutesToExp < 1,440`) and automatic fallback whenever Tier 1 or LEAPS is skipped, provided ATM Call & Put pass `bid >= $0.01`, relative spread `<= 25%`, and intrinsic parity:
     $$\text{EM} = 0.85 \times (\text{ATM Call Mid} + \text{ATM Put Mid})$$
4. **Tier 3 (Quote-Degraded Fallback) — Annualized IV Linear Model**:
   - Uses `IVDataRepository` `currentIV` first (`>= 20` records), falling back to Schwab's chain-wide smoothed `chain.getVolatility()`:
     $$\text{EM} = S \times \text{IV} \times \sqrt{\frac{\max(\text{minutesToExp},\ 1.0)}{525,600}}$$
5. **Filter Integration & Trade Details**:
   - Exposes `LOWER_EXPECTED_MOVE_PRICE`, `UPPER_EXPECTED_MOVE_PRICE`, `DOWNSIDE_EXPECTED_MOVE_DOLLARS`, `UPSIDE_EXPECTED_MOVE_DOLLARS`, `DOWNSIDE_EXPECTED_MOVE_PCT`, `UPSIDE_EXPECTED_MOVE_PCT`, `LOWER_BREAKEVEN_PRICE`, and `UPPER_BREAKEVEN_PRICE` in `filter.conditions` and renders `EM (1σ, <Tier>)` in the row-click Trade Details view and Telegram alerts.



