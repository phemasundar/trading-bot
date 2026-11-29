package com.hemasundar.utils;

import lombok.experimental.UtilityClass;

/**
 * Base REST endpoint constants for external market-data and earnings providers.
 */
@UtilityClass
public class BaseURLs {
    public static final String FINNHUB_BASE_URL = "https://finnhub.io/api/v1";
    public static final String SCHWAB_BASE_URL = "https://api.schwabapi.com/marketdata/v1";
}
