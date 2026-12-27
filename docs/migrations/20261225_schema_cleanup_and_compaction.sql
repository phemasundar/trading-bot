-- =============================================================================
-- Migration: 20261225 Schema Cleanup & JSONB Compaction Storage Reclamation
-- Target: Supabase PostgreSQL (run in Dashboard SQL Editor)
-- Notes:
--   - All statements are idempotent and preserve 100% of active (non-expired) rows in historical_trades.
--   - Application code is already compatible before and after running this script.
--   - VACUUM FULL ANALYZE reclaims ~61 MB of TOAST dead tuples created by the
--     in-place compaction of public.historical_trades.trade_data (17,993 rows).
-- =============================================================================

-- 1. Drop unused `securities` columns from custom execution tables
ALTER TABLE public.custom_execution_results DROP COLUMN IF EXISTS securities;
ALTER TABLE public.custom_screener_results DROP COLUMN IF EXISTS securities;

-- 2. Drop legacy 1-arg get_iv_stats_bulk(text[]) wrapper overload
-- (The live 2-arg public.get_iv_stats_bulk(text[], integer) RPC is already deployed and unchanged.)
DROP FUNCTION IF EXISTS public.get_iv_stats_bulk(text[]);

-- 3. Promote public.historical_trades.trade_hash to PRIMARY KEY and drop unused UUID `id`
DO $$
DECLARE
    pk_name text;
    pk_cols text[];
BEGIN
    SELECT c.conname, array_agg(a.attname::text ORDER BY u.ord)
    INTO pk_name, pk_cols
    FROM pg_constraint c
    JOIN pg_class t ON t.oid = c.conrelid
    JOIN pg_namespace n ON n.oid = t.relnamespace
    CROSS JOIN unnest(c.conkey) WITH ORDINALITY AS u(attnum, ord)
    JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = u.attnum
    WHERE n.nspname = 'public'
      AND t.relname = 'historical_trades'
      AND c.contype = 'p'
    GROUP BY c.conname;

    IF pk_name IS NOT NULL AND pk_cols IS DISTINCT FROM ARRAY['trade_hash'] THEN
        EXECUTE format('ALTER TABLE public.historical_trades DROP CONSTRAINT %I', pk_name);
        ALTER TABLE public.historical_trades ADD CONSTRAINT historical_trades_pkey PRIMARY KEY (trade_hash);
    ELSIF pk_name IS NULL THEN
        ALTER TABLE public.historical_trades ADD CONSTRAINT historical_trades_pkey PRIMARY KEY (trade_hash);
    END IF;

    ALTER TABLE public.historical_trades DROP CONSTRAINT IF EXISTS historical_trades_trade_hash_key;
    ALTER TABLE public.historical_trades DROP COLUMN IF EXISTS id;
END $$;

-- 4. Backfill missing `strategyType` on legacy historical_trades rows (already applied live)
UPDATE public.historical_trades
SET trade_data = jsonb_set(
    trade_data,
    '{strategyType}',
    to_jsonb(
        CASE
            WHEN strategy_id IN ('PCS - Medium Term', 'PCS - Short Term', 'Tech RSI/BB PCS - Short Term')
              OR strategy_name IN ('PCS', 'Tech RSI/BB PCS') THEN 'PUT_CREDIT_SPREAD'
            WHEN strategy_id IN ('0 DTE Iron Condor - Daily', 'Iron Condor - Medium Term')
              OR strategy_name IN ('0 DTE Iron Condor', 'Iron Condor') THEN 'IRON_CONDOR'
            WHEN strategy_id = 'Bullish ZEBRA - Short Term'
              OR strategy_name = 'Bullish ZEBRA' THEN 'BULLISH_ZEBRA'
            WHEN strategy_id = 'Standard CCS - Short Term'
              OR strategy_name = 'Standard CCS' THEN 'CALL_CREDIT_SPREAD'
            WHEN strategy_id IN ('Short Put - Extra Long Term', 'Short Put - Medium Term')
              OR strategy_name = 'Short Put' THEN 'SHORT_PUT'
            WHEN strategy_id IN ('BWB Conservative - Short Term', 'BWB Active - Short Term')
              OR strategy_name IN ('BWB Conservative', 'BWB Active') THEN 'BULLISH_BROKEN_WING_BUTTERFLY'
            WHEN strategy_id IN (
                'Tech Moderate LEAP - Extra Long Term',
                'Aggressive LEAP - Extra Long Term',
                'Moderate LEAP - Extra Long Term',
                'LEAP Top 5 - Extra Long Term'
            ) OR strategy_name IN ('Tech Moderate LEAP', 'Aggressive LEAP', 'Moderate LEAP', 'LEAP Top 5') THEN 'LONG_CALL_LEAP'
            WHEN strategy_id = 'Short Strangle - Up To Medium Term'
              OR strategy_name = 'Short Strangle' THEN 'SHORT_STRANGLE'
        END
    ),
    true
)
WHERE NOT (trade_data ? 'strategyType') OR trade_data->>'strategyType' IS NULL;

-- 5. Prune expired historical_trades rows using America/Chicago trading calendar date
DELETE FROM public.historical_trades
WHERE expiry_date < (CURRENT_TIMESTAMP AT TIME ZONE 'America/Chicago')::date;

-- 6. Automated daily expired historical_trades cleanup via pg_cron (already applied live)
CREATE EXTENSION IF NOT EXISTS pg_cron WITH SCHEMA pg_catalog;

GRANT USAGE ON SCHEMA cron TO postgres;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA cron TO postgres;

CREATE INDEX IF NOT EXISTS idx_hist_trades_expiry_date
    ON public.historical_trades (expiry_date);

SELECT cron.schedule(
    'prune-expired-historical-trades',
    '0 7 * * *',
    $$DELETE FROM public.historical_trades
      WHERE expiry_date < (CURRENT_TIMESTAMP AT TIME ZONE 'America/Chicago')::date;$$
);

-- 7. Standalone Post-Migration Command (run separately after Steps 1-6 succeed)
-- PostgreSQL forbids VACUUM inside a multi-statement transaction block (ERROR: 25001),
-- so execute the statement below by itself in a new SQL Editor query to reclaim dead heap/TOAST space:
-- VACUUM FULL ANALYZE public.historical_trades;
