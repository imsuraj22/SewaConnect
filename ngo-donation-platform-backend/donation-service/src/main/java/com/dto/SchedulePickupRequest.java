package com.dto;

import java.time.LocalDate;

public class SchedulePickupRequest {
    private LocalDate scheduledDate;

    public LocalDate getScheduledDate() {
        return scheduledDate;
    }

    public void setScheduledDate(LocalDate scheduledDate) {
        this.scheduledDate = scheduledDate;
    }
}
