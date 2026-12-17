package com.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:noreply@sewaconnect.local}")
    private String fromAddress;

    @Value("${spring.mail.host:}")
    private String mailHost;

    public EmailService(@Autowired(required = false) JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendOtpEmail(String toEmail, String otpCode) {
        String subject = "SewaConnect — your verification code";
        String body = """
                Hello,

                Your SewaConnect email verification code is: %s

                This code is valid for 5 minutes. Do not share it with anyone.

                If you did not request this, you can ignore this email.

                — SewaConnect
                """.formatted(otpCode);
        sendPlain(toEmail, subject, body, "OTP " + otpCode);
    }

    public void sendPickupDatesRequestEmail(
            String toEmail,
            long claimId,
            long donationId,
            String itemName,
            long ngoId,
            String scheduleUrl
    ) {
        String subject = "SewaConnect — pick 3 pickup dates for your donation";
        String item = (itemName == null || itemName.isBlank()) ? ("Donation #" + donationId) : itemName;
        String body = """
                Hello,

                NGO #%d has claimed your in-kind item: %s (claim #%d).

                Please open SewaConnect and choose 3 dates in the next 30 days when they can collect it:

                %s

                If you do not respond in time, the claim will be released so other NGOs can claim it.

                — SewaConnect
                """.formatted(ngoId, item, claimId, scheduleUrl);
        sendPlain(toEmail, subject, body, "pickup-dates claim=" + claimId);
    }

    public void sendPickupScheduledEmail(
            String toEmail,
            long claimId,
            String itemName,
            long ngoId,
            String scheduledDate
    ) {
        String subject = "SewaConnect — pickup scheduled";
        String item = (itemName == null || itemName.isBlank()) ? ("claim #" + claimId) : itemName;
        String body = """
                Hello,

                Pickup for %s (claim #%d) with NGO #%d is scheduled for %s.

                Please keep the item ready. When the NGO arrives, they will request a one-time
                collection code by email — tell them the code so they can confirm handover.

                — SewaConnect
                """.formatted(item, claimId, ngoId, scheduledDate);
        sendPlain(toEmail, subject, body, "pickup-scheduled claim=" + claimId);
    }

    public void sendPickupOtpEmail(
            String toEmail,
            long claimId,
            String itemName,
            long ngoId,
            String otpCode,
            String expiresAt
    ) {
        String subject = "SewaConnect — pickup collection code";
        String item = (itemName == null || itemName.isBlank()) ? ("claim #" + claimId) : itemName;
        String body = """
                Hello,

                NGO #%d is collecting your item: %s (claim #%d).

                Your one-time pickup code is: %s

                Tell this code only to the NGO volunteer at your door. It expires at %s
                and can be used once.

                If you did not expect a pickup, ignore this email.

                — SewaConnect
                """.formatted(ngoId, item, claimId, otpCode, expiresAt);
        boolean sent = sendPlain(toEmail, subject, body, "pickup-otp claim=" + claimId);
        if (!sent) {
            // Local/dev without SMTP: surface code in logs so door verification can still be tested
            log.warn("Mail not configured — pickup OTP for claim {} to {}: {}", claimId, toEmail, otpCode);
        }
    }

    public void sendItemClaimBanEmail(
            String toEmail,
            String ngoName,
            long ngoId,
            int consecutiveNoShows
    ) {
        String org = (ngoName == null || ngoName.isBlank()) ? ("NGO #" + ngoId) : ngoName;
        String subject = "SewaConnect — in-kind item claims temporarily blocked";
        String body = """
                Hello,

                Your organization (%s, id #%d) missed %d consecutive in-kind pickups
                (OTP not confirmed within the collection window).

                New in-kind item claims are blocked until an administrator clears the ban.
                You can still accept money donations and support bundles as usual.

                — SewaConnect
                """.formatted(org, ngoId, consecutiveNoShows);
        boolean sent = sendPlain(toEmail, subject, body, "item-claim-ban ngo=" + ngoId);
        if (!sent) {
            log.warn(
                    "Mail not configured — item-claim ban notice for NGO {} ({}) to={}",
                    ngoId,
                    org,
                    toEmail);
        }
    }

    public void sendPickupCollectedEmail(
            String toEmail,
            long claimId,
            String itemName,
            long ngoId
    ) {
        String subject = "SewaConnect — item collected";
        String item = (itemName == null || itemName.isBlank()) ? ("claim #" + claimId) : itemName;
        String body = """
                Hello,

                Pickup for %s (claim #%d) was confirmed with NGO #%d.
                The item is marked collected and is no longer available to other organizations.

                Thank you for donating through SewaConnect.

                — SewaConnect
                """.formatted(item, claimId, ngoId);
        sendPlain(toEmail, subject, body, "pickup-collected claim=" + claimId);
    }

    /** @return true if the message was handed to the mail transport */
    private boolean sendPlain(String toEmail, String subject, String body, String fallbackLabel) {
        if (mailSender == null || mailHost == null || mailHost.isBlank()) {
            log.warn("Mail not configured. {}: to={}", fallbackLabel, toEmail);
            return false;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(toEmail);
        message.setSubject(subject);
        message.setText(body);
        try {
            mailSender.send(message);
            log.info("Email sent to {} ({})", toEmail, fallbackLabel);
            return true;
        } catch (Exception ex) {
            log.error("Email failed for {} ({}): {}", toEmail, fallbackLabel, ex.getMessage());
            return false;
        }
    }
}
