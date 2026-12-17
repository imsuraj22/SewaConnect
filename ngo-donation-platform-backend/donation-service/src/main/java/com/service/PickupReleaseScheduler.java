package com.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PickupReleaseScheduler {

    private static final Logger log = LoggerFactory.getLogger(PickupReleaseScheduler.class);

    private final ClaimRequestService claimRequestService;

    public PickupReleaseScheduler(ClaimRequestService claimRequestService) {
        this.claimRequestService = claimRequestService;
    }

    /** Release item claims when donor/NGO miss pickup scheduling deadlines. */
    @Scheduled(fixedDelayString = "${app.pickup.release-scan-ms:60000}")
    public void releaseExpired() {
        int n = claimRequestService.releaseExpiredPickups();
        if (n > 0) {
            log.info("Released {} expired item pickup claim(s)", n);
        }
    }
}
