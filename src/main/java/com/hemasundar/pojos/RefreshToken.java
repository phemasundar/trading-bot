package com.hemasundar.pojos;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/**
 * OAuth2 token refresh response payload returned by the Charles Schwab authentication API.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown=true)
public class RefreshToken {
    private Integer expires_in;
    private String token_type;
    private String scope;
    private String refresh_token;
    private String access_token;
    private String id_token;
}
