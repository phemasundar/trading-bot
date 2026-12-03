package com.hemasundar.pojos;

import java.util.List;

/**
 * Immutable YAML wrapper holding a list of stock ticker symbols loaded from {@code securities/} resources.
 *
 * @param securities ordered list of ticker symbols
 */
public record Securities(
        List<String> securities
) {
}
