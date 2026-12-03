package com.example.checkout.adapter.memory;

import com.example.checkout.application.ProductCatalog;
import com.example.checkout.domain.Product;

/**
 * Products in memory; they live as long as the process.
 */
public final class InMemoryProductCatalog extends UniqueInMemoryStore<Product> implements ProductCatalog {

    @Override
    protected String keyOf(Product product) {
        return product.sku();
    }
}
