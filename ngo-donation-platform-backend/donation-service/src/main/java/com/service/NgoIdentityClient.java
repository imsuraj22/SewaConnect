package com.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Resolves the authenticated user's NGO id from ngo-service (never trust client ngoId).
 */
@Component
public class NgoIdentityClient {

    private final RestTemplate restTemplate;

    @Value("${ngo.service.url:http://localhost:8082}")
    private String ngoServiceUrl;

    public NgoIdentityClient(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    public Long resolveNgoId(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            throw new IllegalArgumentException("Authorization required to resolve NGO identity");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.AUTHORIZATION, authorizationHeader);
        ResponseEntity<Map> response = restTemplate.exchange(
                ngoServiceUrl + "/api/ngos/workspace/me",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                Map.class
        );
        Map body = response.getBody();
        if (body == null || body.get("id") == null) {
            throw new IllegalArgumentException("Could not resolve NGO for this account");
        }
        Object id = body.get("id");
        if (id instanceof Number number) {
            return number.longValue();
        }
        return Long.valueOf(String.valueOf(id));
    }

    /** True when NGO is banned from new ITEM claims (Task 3). Fail-open if ngo-service unreachable. */
    public boolean isItemClaimBanned(long ngoId) {
        try {
            Boolean banned = restTemplate.getForObject(
                    ngoServiceUrl + "/api/ngos/" + ngoId + "/item-claim-banned",
                    Boolean.class
            );
            return Boolean.TRUE.equals(banned);
        } catch (Exception ex) {
            return false;
        }
    }
}
