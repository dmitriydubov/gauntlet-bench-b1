package com.example.checkout.acceptance;

import io.cucumber.java.Before;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Сброс хранилищ и часов перед каждым сценарием приёмки.
 */
public class AcceptanceHooks {

    private final ResettableStores stores;
    private final MutableClock clock;

    @Autowired
    public AcceptanceHooks(ResettableStores stores, MutableClock clock) {
        this.stores = stores;
        this.clock = clock;
    }

    @Before
    public void resetState() {
        stores.reset();
        clock.reset();
    }
}
