package com.hemasundar.serializers;

import com.hemasundar.options.models.OptionChainResponse;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.KeyDeserializer;

/**
 * Jackson map-key deserializer converting {@code YYYY-MM-DD:DTE} option chain keys into
 * {@link OptionChainResponse.ExpirationDateKey} instances.
 */
public class ExpirationKeyDeserializer extends KeyDeserializer {
    /**
     * Parses a map key formatted as {@code date:dte} (or bare date) into an expiration key.
     *
     * @param key  serialized map key string
     * @param ctxt active Jackson deserialization context
     * @return parsed {@link OptionChainResponse.ExpirationDateKey}
     */
    @Override
    public OptionChainResponse.ExpirationDateKey deserializeKey(String key, DeserializationContext ctxt) {
        if (key == null || !key.contains(":")) {
            return new OptionChainResponse.ExpirationDateKey(key, 0);
        }
        String[] parts = key.split(":");
        return new OptionChainResponse.ExpirationDateKey(parts[0], Integer.parseInt(parts[1]));
    }
}
