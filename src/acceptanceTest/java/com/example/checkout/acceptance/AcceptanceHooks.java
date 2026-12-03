package com.example.checkout.acceptance;

import io.cucumber.java.Before;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Сброс хранилищ и часов перед каждым сценарием приёмки.
 */
public class AcceptanceHooks {

    private final ResettableStores stores;
    private final MutableClock clock;
    private final AcceptanceCartState cartState;

    @Autowired
    public AcceptanceHooks(ResettableStores stores, MutableClock clock, AcceptanceCartState cartState) {
        this.stores = stores;
        this.clock = clock;
        this.cartState = cartState;
    }

    @Before
    public void resetState() {
        stores.reset();
        clock.reset();
        cartState.reset();
    }
}
