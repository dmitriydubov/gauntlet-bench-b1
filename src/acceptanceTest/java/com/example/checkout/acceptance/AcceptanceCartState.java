package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Общее состояние текущей корзины и счётчика SKU между классами шагов одного сценария приёмки.
 */
public final class AcceptanceCartState {

    private String cartId;
    private int skuCounter;

    public void reset() {
        this.cartId = null;
        this.skuCounter = 0;
    }

    public String cartId() {
        return cartId;
    }

    public String ensureCart(AcceptanceClient client) {
        if (cartId == null) {
            cartId = createCart(client).json().get("id").asString();
        }
        return cartId;
    }

    public Reply createCart(AcceptanceClient client) {
        Reply reply = client.postRaw("/api/carts", "");
        assertEquals(201, reply.status(), reply.body());
        this.cartId = reply.json().get("id").asString();
        return reply;
    }

    public Reply addProduct(
            AcceptanceClient client, String targetCartId, String price, boolean promotional, int quantity) {
        String sku = "SKU-" + (++skuCounter);
        Map<String, Object> product = Map.of("sku", sku, "name", "Item " + skuCounter, "price", price,
                "promotional", promotional);
        assertEquals(201, client.postJson("/api/products", product).status());
        Map<String, Object> item = Map.of("sku", sku, "quantity", quantity);
        Reply reply = client.postJson("/api/carts/" + targetCartId + "/items", item);
        assertEquals(200, reply.status(), reply.body());
        return reply;
    }

    public void createPromo(
            AcceptanceClient client, String code, String type, String value,
            boolean active, String validFrom, String validTo, String minOrder) {
        createPromoWithLimit(client, code, type, value, active, validFrom, validTo, 100, minOrder);
    }

    public void createPromoWithLimit(
            AcceptanceClient client, String code, String type, String value,
            boolean active, String validFrom, String validTo, int usageLimit, String minOrder) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("type", type);
        body.put("value", value);
        body.put("validFrom", validFrom);
        body.put("validTo", validTo);
        body.put("usageLimit", usageLimit);
        body.put("minOrderAmount", minOrder);
        body.put("active", active);
        Reply reply = client.postJson("/api/promo-codes", body);
        assertEquals(201, reply.status(), reply.body());
    }
}
