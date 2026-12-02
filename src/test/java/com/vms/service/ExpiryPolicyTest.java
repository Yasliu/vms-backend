package com.vms.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.vms.entity.ExpiryStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Expiry policy")
class ExpiryPolicyTest {

    // 2026-06-01 12:00 UTC
    private static final Clock NOON = Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    private final ExpiryPolicy policy = new ExpiryPolicy(NOON, 30, "UTC");

    @Test
    @DisplayName("yesterday is expired, today is the last valid day")
    void boundaryAtToday() {
        assertThat(policy.status(TODAY.minusDays(1))).isEqualTo(ExpiryStatus.EXPIRED);
        assertThat(policy.status(TODAY)).isEqualTo(ExpiryStatus.EXPIRING_SOON);
        assertThat(policy.daysRemaining(TODAY)).isZero();
    }

    @Test
    @DisplayName("the warning window includes its last day; one day later is valid")
    void boundaryAtWarningLimit() {
        assertThat(policy.status(TODAY.plusDays(30))).isEqualTo(ExpiryStatus.EXPIRING_SOON);
        assertThat(policy.status(TODAY.plusDays(31))).isEqualTo(ExpiryStatus.VALID);
    }

    @Test
    @DisplayName("an explicit window overrides the default")
    void customWindow() {
        assertThat(policy.status(TODAY.plusDays(60), 90)).isEqualTo(ExpiryStatus.EXPIRING_SOON);
        assertThat(policy.status(TODAY.plusDays(60), 30)).isEqualTo(ExpiryStatus.VALID);
    }

    @Test
    @DisplayName("no date means no expiry")
    void noDate() {
        assertThat(policy.status(null)).isEqualTo(ExpiryStatus.NO_EXPIRY);
        assertThat(policy.daysRemaining(null)).isNull();
    }

    @Test
    @DisplayName("days remaining is negative once expired")
    void daysRemaining() {
        assertThat(policy.daysRemaining(TODAY.plusDays(10))).isEqualTo(10);
        assertThat(policy.daysRemaining(TODAY.minusDays(3))).isEqualTo(-3);
    }

    @Test
    @DisplayName("'today' follows the fleet time zone, not UTC")
    void timeZone() {
        // 20:00 UTC on June 1st is already June 2nd in Dhaka (UTC+6).
        Clock evening = Clock.fixed(Instant.parse("2026-06-01T20:00:00Z"), ZoneOffset.UTC);

        assertThat(new ExpiryPolicy(evening, 30, "UTC").today()).isEqualTo(LocalDate.of(2026, 6, 1));
        assertThat(new ExpiryPolicy(evening, 30, "Asia/Dhaka").today()).isEqualTo(LocalDate.of(2026, 6, 2));
    }

    @Test
    @DisplayName("bad configuration stops startup with a clear message")
    void invalidConfiguration() {
        assertThatThrownBy(() -> new ExpiryPolicy(NOON, 0, "UTC")).hasMessageContaining("EXPIRY_WARNING_DAYS");
        assertThatThrownBy(() -> new ExpiryPolicy(NOON, 366, "UTC")).hasMessageContaining("EXPIRY_WARNING_DAYS");
        assertThatThrownBy(() -> new ExpiryPolicy(NOON, 30, "Mars/Olympus")).hasMessageContaining("FLEET_TIME_ZONE");
    }
}
