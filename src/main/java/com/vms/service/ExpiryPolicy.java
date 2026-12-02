package com.vms.service;

import com.vms.entity.ExpiryStatus;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The single definition of "expired" and "expiring soon", shared by documents, driver licences, filters,
 * the expiry list and the dashboard.
 *
 * <p>A date is valid through the end of that day: on its expiry date an item is EXPIRING_SOON (0 days left);
 * the day after, it is EXPIRED. "Today" is read in the configured fleet time zone, so a fleet in another
 * zone does not see items expire hours early or late.
 */
@Component
public class ExpiryPolicy {

    public static final int MAX_DAYS = 365;

    private final Clock clock;
    private final int warningDays;
    private final ZoneId zone;

    public ExpiryPolicy(Clock clock,
            @Value("${app.fleet.expiry-warning-days:30}") int warningDays,
            @Value("${app.fleet.time-zone:UTC}") String zone) {
        if (warningDays < 1 || warningDays > MAX_DAYS) {
            throw new IllegalStateException("EXPIRY_WARNING_DAYS must be between 1 and " + MAX_DAYS + ".");
        }
        try {
            this.zone = ZoneId.of(zone);
        } catch (DateTimeException ex) {
            throw new IllegalStateException("FLEET_TIME_ZONE is not a valid time zone id (for example Asia/Dhaka).");
        }
        this.clock = clock;
        this.warningDays = warningDays;
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    public int warningDays() {
        return warningDays;
    }

    /** The last date that still counts as "expiring soon" for a warning window of {@code days}. */
    public LocalDate limit(int days) {
        return today().plusDays(days);
    }

    public ExpiryStatus status(LocalDate expiry) {
        return status(expiry, warningDays);
    }

    public ExpiryStatus status(LocalDate expiry, int days) {
        if (expiry == null) {
            return ExpiryStatus.NO_EXPIRY;
        }
        LocalDate today = today();
        if (expiry.isBefore(today)) {
            return ExpiryStatus.EXPIRED;
        }
        return expiry.isAfter(today.plusDays(days)) ? ExpiryStatus.VALID : ExpiryStatus.EXPIRING_SOON;
    }

    /** Days from today until the date; negative once expired; null when there is no date. */
    public Long daysRemaining(LocalDate expiry) {
        return expiry == null ? null : ChronoUnit.DAYS.between(today(), expiry);
    }
}
