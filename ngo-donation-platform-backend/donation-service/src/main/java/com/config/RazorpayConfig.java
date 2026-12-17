package com.config;

import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class RazorpayConfig {

    @Value("${razorpay.key-id:}")
    private String keyId;

    @Value("${razorpay.key-secret:}")
    private String keySecret;

    public String getKeyId() {
        return keyId != null ? keyId.trim() : "";
    }

    public String getKeySecret() {
        return keySecret != null ? keySecret.trim() : "";
    }

    public boolean isConfigured() {
        String id = getKeyId();
        String secret = getKeySecret();
        return StringUtils.hasText(id)
                && StringUtils.hasText(secret)
                && !id.contains("replace")
                && !secret.contains("replace")
                && id.startsWith("rzp_");
    }

    public RazorpayClient createClient() throws RazorpayException {
        if (!isConfigured()) {
            throw new RazorpayException("Razorpay keys are not configured");
        }
        return new RazorpayClient(getKeyId(), getKeySecret());
    }
}
