package com.example.checkout.acceptance;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Переключаемые часы в UTC для детерминированных приёмочных сценариев.
 */
public final class MutableClock extends Clock {

    private static final Instant DEFAULT_INSTANT = Instant.parse("2027-07-01T12:00:00Z");

    private final AtomicReference<Instant> current;
    private final ZoneId zone;

    public MutableClock() {
        this(new AtomicReference<>(DEFAULT_INSTANT), ZoneOffset.UTC);
    }

    private MutableClock(AtomicReference<Instant> current, ZoneId zone) {
        this.current = current;
        this.zone = zone;
    }

    public void set(Instant instant) {
        current.set(instant);
    }

    public void reset() {
        current.set(DEFAULT_INSTANT);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return new MutableClock(current, newZone);
    }

    @Override
    public Instant instant() {
        return current.get();
    }
}
