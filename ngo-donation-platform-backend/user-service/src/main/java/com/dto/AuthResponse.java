package com.dto;

public class AuthResponse {

    private String accessToken;
    private String tokenType = "Bearer";
    private long expiresInMs;
    private UserDTO user;
    private boolean requiresVerification;
    private Long resendAvailableInSeconds;

    public AuthResponse() {
    }

    public AuthResponse(String accessToken, long expiresInMs, UserDTO user) {
        this.accessToken = accessToken;
        this.tokenType = "Bearer";
        this.expiresInMs = expiresInMs;
        this.user = user;
        this.requiresVerification = false;
    }

    public static AuthResponse verificationRequired(UserDTO user, long resendAvailableInSeconds) {
        AuthResponse response = new AuthResponse();
        response.setUser(user);
        response.setRequiresVerification(true);
        response.setResendAvailableInSeconds(resendAvailableInSeconds);
        return response;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getTokenType() {
        return tokenType;
    }

    public void setTokenType(String tokenType) {
        this.tokenType = tokenType;
    }

    public long getExpiresInMs() {
        return expiresInMs;
    }

    public void setExpiresInMs(long expiresInMs) {
        this.expiresInMs = expiresInMs;
    }

    public UserDTO getUser() {
        return user;
    }

    public void setUser(UserDTO user) {
        this.user = user;
    }

    public boolean isRequiresVerification() {
        return requiresVerification;
    }

    public void setRequiresVerification(boolean requiresVerification) {
        this.requiresVerification = requiresVerification;
    }

    public Long getResendAvailableInSeconds() {
        return resendAvailableInSeconds;
    }

    public void setResendAvailableInSeconds(Long resendAvailableInSeconds) {
        this.resendAvailableInSeconds = resendAvailableInSeconds;
    }
}
