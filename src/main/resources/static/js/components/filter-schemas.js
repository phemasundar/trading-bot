/**
 * @fileoverview Declarative Filter & Strategy Schemas.
 * Centralizes technical condition variable definitions, options strategy metadata,
 * leg configurations, scalar strategy fields, and earnings filter presets.
 */

import { registerModuleExports } from '../core/formatters.js';

/** Supported relational comparison operators in condition builder rows. */
const CONDITION_OPERATORS = ['>=', '<=', '>', '<', '=='];

/** Moving-average, EMA, and Bollinger comparison variables for condition rows. */
const MA_VARIABLES = [
    {
        value: 'PRICE',
        label: 'PRICE (Current Price)',
        placeholder: 'e.g. SMA50 or 150',
        allowCustom: true,
        predefinedValues: [
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' },
            { value: 'EMA9', label: 'EMA9 (9-day EMA)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' },
            { value: 'EMA50', label: 'EMA50 (50-day EMA)' },
            { value: 'BB_LOWER', label: 'BB_LOWER (Lower Bollinger Band)' },
            { value: 'BB_UPPER', label: 'BB_UPPER (Upper Bollinger Band)' }
        ]
    },
    {
        value: 'SMA20',
        label: 'SMA20 (20-day SMA)',
        placeholder: 'e.g. SMA50 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' }
        ]
    },
    {
        value: 'SMA50',
        label: 'SMA50 (50-day SMA)',
        placeholder: 'e.g. SMA200 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' }
        ]
    },
    {
        value: 'SMA100',
        label: 'SMA100 (100-day SMA)',
        placeholder: 'e.g. SMA200 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' }
        ]
    },
    {
        value: 'SMA200',
        label: 'SMA200 (200-day SMA)',
        placeholder: 'e.g. SMA50 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA100', label: 'SMA100 (100-day SMA)' }
        ]
    },
    {
        value: 'EMA9',
        label: 'EMA9 (9-day EMA)',
        placeholder: 'e.g. EMA21 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' },
            { value: 'EMA50', label: 'EMA50 (50-day EMA)' },
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' }
        ]
    },
    {
        value: 'EMA21',
        label: 'EMA21 (21-day EMA)',
        placeholder: 'e.g. EMA50 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'EMA9', label: 'EMA9 (9-day EMA)' },
            { value: 'EMA50', label: 'EMA50 (50-day EMA)' },
            { value: 'SMA20', label: 'SMA20 (20-day SMA)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' }
        ]
    },
    {
        value: 'EMA50',
        label: 'EMA50 (50-day EMA)',
        placeholder: 'e.g. SMA200 or PRICE',
        allowCustom: true,
        predefinedValues: [
            { value: 'PRICE', label: 'PRICE (Current Price)' },
            { value: 'EMA21', label: 'EMA21 (21-day EMA)' },
            { value: 'SMA50', label: 'SMA50 (50-day SMA)' },
            { value: 'SMA200', label: 'SMA200 (200-day SMA)' }
        ]
    }
];

/** Share and dollar volume condition variables. */
const VOLUME_VARIABLES = [
    {
        value: 'DOLLAR_VOLUME',
        label: 'DOLLAR_VOLUME (Current Dollar Volume)',
        placeholder: 'e.g. 50000000',
        allowCustom: true,
        predefinedValues: [
            { value: '50000000', label: '$50,000,000 (50M)' },
            { value: '25000000', label: '$25,000,000 (25M)' },
            { value: '100000000', label: '$100,000,000 (100M)' }
        ]
    },
    {
        value: 'VOLUME',
        label: 'VOLUME (Current Volume)',
        placeholder: 'e.g. 1000000 or VOLUME_SMA20',
        allowCustom: true,
        predefinedValues: [
            { value: '1000000', label: '1,000,000 (1M)' },
            { value: '500000', label: '500,000 (500K)' },
            { value: '2000000', label: '2,000,000 (2M)' },
            { value: 'VOLUME_SMA20', label: 'VOLUME_SMA20 (20-day Avg)' },
            { value: 'VOLUME_SMA50', label: 'VOLUME_SMA50 (50-day Avg)' }
        ]
    },
    {
        value: 'VOLUME_SMA20',
        label: 'VOLUME_SMA20 (20-day Avg Volume)',
        placeholder: 'e.g. VOLUME_SMA50 * 90% or 1000000',
        allowCustom: true,
        predefinedValues: [
            { value: 'VOLUME_SMA50', label: 'VOLUME_SMA50' },
            { value: 'VOLUME_SMA50 * 90%', label: 'VOLUME_SMA50 * 90%' },
            { value: 'VOLUME_SMA50 * 80%', label: 'VOLUME_SMA50 * 80%' },
            { value: '1000000', label: '1,000,000 (1M)' }
        ]
    },
    {
        value: 'VOLUME_SMA50',
        label: 'VOLUME_SMA50 (50-day Avg Volume)',
        placeholder: 'e.g. 1000000 or VOLUME_SMA20',
        allowCustom: true,
        predefinedValues: [
            { value: 'VOLUME_SMA20', label: 'VOLUME_SMA20' },
            { value: '1000000', label: '1,000,000 (1M)' }
        ]
    }
];

/** Historical volatility condition variables. */
const HV_VARIABLES = [
    {
        value: 'HV_RANK',
        label: 'HV_RANK (Historical Volatility Rank 0-100)',
        placeholder: 'e.g. 25',
        allowCustom: true,
        predefinedValues: [
            { value: '25', label: '25 (Moderate)' },
            { value: '50', label: '50 (Median)' },
            { value: '75', label: '75 (High)' }
        ]
    },
    {
        value: 'HISTORICAL_VOLATILITY',
        label: 'HISTORICAL_VOLATILITY (HV %)',
        placeholder: 'e.g. 30',
        allowCustom: true,
        predefinedValues: [
            { value: '20', label: '20%' },
            { value: '30', label: '30%' },
            { value: '40', label: '40%' },
            { value: '50', label: '50%' }
        ]
    }
];

/** Price-drop and ATR pullback condition variables. */
const PRICE_DROP_VARIABLES = [
    {
        value: 'DROP_PCT',
        label: 'DROP_PCT (Price Drop %)',
        placeholder: 'e.g. 3.0',
        allowCustom: true,
        predefinedValues: [
            { value: '2.0', label: '2.0%' },
            { value: '3.0', label: '3.0%' },
            { value: '5.0', label: '5.0%' },
            { value: '10.0', label: '10.0%' },
            { value: '20.0', label: '20.0%' }
        ]
    },
    {
        value: 'PRICE_DROP_FROM_HIGH_5D',
        label: 'PRICE_DROP_FROM_HIGH_5D ($ Drop from 5D High)',
        placeholder: 'e.g. 5.0'
    },
    {
        value: 'PRICE_DROP_FROM_HIGH_20D',
        label: 'PRICE_DROP_FROM_HIGH_20D ($ Drop from 20D High)',
        placeholder: 'e.g. 10.0'
    },
    {
        value: 'PRICE_DROP_FROM_HIGH_252D',
        label: 'PRICE_DROP_FROM_HIGH_252D ($ Drop from 52W High)',
        placeholder: 'e.g. 25.0'
    },
    {
        value: 'ATR_DROP_FROM_HIGH_5D',
        label: 'ATR_DROP_FROM_HIGH_5D (Drop from 5D High in ATR multiples)',
        placeholder: 'e.g. 2.0'
    },
    {
        value: 'ATR_DROP_FROM_HIGH_20D',
        label: 'ATR_DROP_FROM_HIGH_20D (Drop from 20D High in ATR multiples)',
        placeholder: 'e.g. 3.0'
    }
];

/** Supported options strategy types and their form layout group keys. */
const STRATEGY_TYPES = [
    { value: 'PUT_CREDIT_SPREAD', label: 'Put Credit Spread', group: 'credit_spread' },
    { value: 'CALL_CREDIT_SPREAD', label: 'Call Credit Spread', group: 'credit_spread' },
    { value: 'IRON_CONDOR', label: 'Iron Condor', group: 'iron_condor' },
    { value: 'LONG_CALL_LEAP', label: 'Long Call LEAP', group: 'leap' },
    { value: 'BULLISH_BROKEN_WING_BUTTERFLY', label: 'Bullish Broken Wing Butterfly', group: 'bwb' },
    { value: 'BULLISH_ZEBRA', label: 'Bullish ZEBRA', group: 'zebra' },
    { value: 'SHORT_PUT', label: 'Short Put', group: 'short_put' },
    { value: 'SHORT_STRANGLE', label: 'Short Strangle', group: 'short_strangle' }
];

/** Trade-level variables available in custom strategy condition rows. */
const TRADE_VARIABLES = [
    { value: 'DTE', label: 'DTE' },
    { value: 'MAX_LOSS', label: 'MAX_LOSS ($)' },
    { value: 'RETURN_ON_RISK', label: 'RETURN_ON_RISK (%)' },
    { value: 'CAGR', label: 'CAGR (%)' },
    { value: 'IV_PERCENTILE', label: 'IV_PERCENTILE' },
    { value: 'IV_RANK', label: 'IV_RANK' },
    { value: 'LOWER_BREAKEVEN_PRICE', label: 'LOWER_BREAKEVEN_PRICE ($)', placeholder: 'e.g. LOWER_EXPECTED_MOVE_PRICE' },
    { value: 'UPPER_BREAKEVEN_PRICE', label: 'UPPER_BREAKEVEN_PRICE ($)', placeholder: 'e.g. UPPER_EXPECTED_MOVE_PRICE' },
    { value: 'LOWER_EXPECTED_MOVE_PRICE', label: 'LOWER_EXPECTED_MOVE_PRICE ($)' },
    { value: 'UPPER_EXPECTED_MOVE_PRICE', label: 'UPPER_EXPECTED_MOVE_PRICE ($)' },
    { value: 'DOWNSIDE_EXPECTED_MOVE_DOLLARS', label: 'DOWNSIDE_EXPECTED_MOVE_DOLLARS ($)' },
    { value: 'UPSIDE_EXPECTED_MOVE_DOLLARS', label: 'UPSIDE_EXPECTED_MOVE_DOLLARS ($)' },
    { value: 'DOWNSIDE_EXPECTED_MOVE_PCT', label: 'DOWNSIDE_EXPECTED_MOVE_PCT (%)' },
    { value: 'UPSIDE_EXPECTED_MOVE_PCT', label: 'UPSIDE_EXPECTED_MOVE_PCT (%)' },
    { value: 'BREAK_EVEN_PCT', label: 'BREAK_EVEN_PCT (%)' },
    { value: 'UPPER_BREAK_EVEN_DELTA', label: 'UPPER_BREAK_EVEN_DELTA' },
    { value: 'TOTAL_DEBIT', label: 'TOTAL_DEBIT ($)' },
    { value: 'NET_CREDIT', label: 'NET_CREDIT ($)' },
    { value: 'OPTION_PRICE_PCT', label: 'OPTION_PRICE_PCT (%)' },
    { value: 'BREAKEVEN_CAGR', label: 'BREAKEVEN_CAGR (%)' },
    { value: 'COST_SAVINGS_PCT', label: 'COST_SAVINGS_PCT (%)' },
    { value: 'ANNUALIZED_EXTRINSIC_PCT', label: 'ANNUALIZED_EXTRINSIC_PCT (%)' },
    { value: 'MAX_LOSS_UPSIDE', label: 'MAX_LOSS_UPSIDE ($)' },
    { value: 'MAX_LOSS_DOWNSIDE', label: 'MAX_LOSS_DOWNSIDE ($)' },
    {
        value: 'BOLLINGER_BAND',
        label: 'Bollinger Band',
        operators: ['==', '<=', '>='],
        allowCustom: false,
        predefinedValues: [
            { value: 'LOWER_BAND', label: 'At/below lower band (LOWER_BAND)' },
            { value: 'UPPER_BAND', label: 'At/above upper band (UPPER_BAND)' }
        ]
    }
];

/** Option-leg condition variables for individual strategy legs. */
const LEG_VARIABLES = [
    { value: 'DELTA', label: 'DELTA' },
    { value: 'OPEN_INTEREST', label: 'OPEN_INTEREST' },
    { value: 'VOLUME', label: 'VOLUME' },
    { value: 'IV', label: 'IV' },
    { value: 'MARK', label: 'MARK (Premium)' },
    { value: 'BID', label: 'BID' },
    { value: 'ASK', label: 'ASK' },
    { value: 'STRIKE_PRICE', label: 'STRIKE_PRICE' }
];

/** Leg section metadata mapped by strategy layout group. */
const STRATEGY_LEG_CONFIG = {
    credit_spread: [
        { prefix: 'shortLeg', title: 'Short Leg' },
        { prefix: 'longLeg', title: 'Long Leg' }
    ],
    iron_condor: [
        { prefix: 'putShortLeg', title: 'Put Short Leg' },
        { prefix: 'putLongLeg', title: 'Put Long Leg' },
        { prefix: 'callShortLeg', title: 'Call Short Leg' },
        { prefix: 'callLongLeg', title: 'Call Long Leg' }
    ],
    leap: [
        { prefix: 'longCall', title: 'Long Call' }
    ],
    bwb: [
        { prefix: 'leg1Long', title: 'Lower Strike Long Leg' },
        { prefix: 'leg2Short', title: 'Middle Short Legs' },
        { prefix: 'leg3Long', title: 'Upper Strike Long Leg' }
    ],
    zebra: [
        { prefix: 'shortCall', title: 'Short Call' },
        { prefix: 'longCall', title: 'Long Call' }
    ],
    short_put: [
        { prefix: 'shortLeg', title: 'Short Put Leg' }
    ],
    short_strangle: [
        { prefix: 'putShortLeg', title: 'Short Put Leg' },
        { prefix: 'callShortLeg', title: 'Short Call Leg' }
    ]
};

/** Strategy-specific scalar input definitions rendered on the execute page. */
const STRATEGY_SCALAR_FIELDS = {
    credit_spread: [],
    iron_condor: [],
    leap: [
        { key: 'marginInterestRate', label: 'Margin Interest Rate', placeholder: '6.0', step: '0.1' },
        { key: 'savingsInterestRate', label: 'Savings Interest Rate', placeholder: '10.0', step: '0.1' },
        { key: 'relaxationPriority', label: 'Relaxation Priority (comma separated)', placeholder: 'BREAKEVEN_CAGR, OPTION_PRICE_PCT, COST_SAVINGS_PCT', type: 'text' },
        { key: 'sortPriority', label: 'Sort Priority (comma separated)', placeholder: 'daysToExpiration, costSavingsPercent', type: 'text' }
    ],
    bwb: [
        { key: 'priceVsMaxDebitRatio', label: 'Price/Debit Ratio', placeholder: '2.0', step: '0.1' }
    ],
    zebra: [],
    short_put: [],
    short_strangle: []
};

/** Predefined earnings-window filter presets mapping to mathematical rules. */
const EARNINGS_PRESETS = [
    { value: '', label: '— None (Ignore Earnings) —', conditions: [] },
    { value: 'DAYS_TO_NEXT_EARNINGS >= DTE', label: 'No Earnings Before Expiration', conditions: ['DAYS_TO_NEXT_EARNINGS >= DTE'] },
    { value: 'EARNINGS_NEAREST_TO_DTE <= DTE - 10', label: 'Safe Close (≤ DTE - 10)', conditions: ['EARNINGS_NEAREST_TO_DTE <= DTE - 10'] },
    { value: 'EARNINGS_NEAREST_TO_DTE <= DTE - 5', label: 'Safe Close (≤ DTE - 5)', conditions: ['EARNINGS_NEAREST_TO_DTE <= DTE - 5'] },
    { value: 'DAYS_TO_NEXT_EARNINGS >= DTE, EARNINGS_NEAREST_TO_DTE <= DTE - 10', label: 'No Earnings & Safe Close', conditions: ['DAYS_TO_NEXT_EARNINGS >= DTE', 'EARNINGS_NEAREST_TO_DTE <= DTE - 10'] },
    { value: 'DAYS_TO_NEXT_EARNINGS <= 14', label: 'Capture Earnings Premium (≤ 14d)', conditions: ['DAYS_TO_NEXT_EARNINGS <= 14'] },
    { value: 'CUSTOM', label: 'Custom Condition', conditions: null }
];

const FILTER_SCHEMA_EXPORTS = {
    CONDITION_OPERATORS, MA_VARIABLES, VOLUME_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES,
    STRATEGY_TYPES, TRADE_VARIABLES, LEG_VARIABLES, STRATEGY_LEG_CONFIG, STRATEGY_SCALAR_FIELDS,
    EARNINGS_PRESETS
};

registerModuleExports(FILTER_SCHEMA_EXPORTS);

export {
    CONDITION_OPERATORS, MA_VARIABLES, VOLUME_VARIABLES, HV_VARIABLES, PRICE_DROP_VARIABLES,
    STRATEGY_TYPES, TRADE_VARIABLES, LEG_VARIABLES, STRATEGY_LEG_CONFIG, STRATEGY_SCALAR_FIELDS,
    EARNINGS_PRESETS
};
