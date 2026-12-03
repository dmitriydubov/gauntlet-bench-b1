package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import java.math.BigDecimal;
import tools.jackson.databind.JsonNode;

/**
 * Проверки JSON-ответов корзины в приёмочных тестах промокодов.
 */
final class CartPromoAssertions {

    private CartPromoAssertions() {
    }

    static void assertCapReply(Reply reply, String expectedSubtotal, String expectedDiscount) {
        assertEquals(200, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(expectedSubtotal, json.get("subtotal").asString(), reply.body());
        assertEquals(expectedDiscount, json.get("discount").asString(), reply.body());
        String expectedTotal = new BigDecimal(expectedSubtotal)
                .subtract(new BigDecimal(expectedDiscount))
                .toPlainString();
        assertEquals(expectedTotal, json.get("total").asString(), reply.body());
    }

    static void assertCartWithoutPromo(
            Reply reply, int status, String subtotal, String eligibleSubtotal, String discount, String total) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(subtotal, json.get("subtotal").asString(), reply.body());
        assertEquals(eligibleSubtotal, json.get("eligibleSubtotal").asString(), reply.body());
        JsonNode promo = json.get("promo");
        assertTrue(json.has("promo") && promo != null && promo.isNull(), reply.body());
        assertEquals(discount, json.get("discount").asString(), reply.body());
        assertEquals(total, json.get("total").asString(), reply.body());
    }

    static void assertCartWithPromo(
            Reply reply, int status, String subtotal, String eligibleSubtotal, String code,
            boolean applicable, String reason, String discount, String total) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(subtotal, json.get("subtotal").asString(), reply.body());
        assertEquals(eligibleSubtotal, json.get("eligibleSubtotal").asString(), reply.body());
        assertPromoObject(json.get("promo"), code, applicable, reason, reply.body());
        assertEquals(discount, json.get("discount").asString(), reply.body());
        assertEquals(total, json.get("total").asString(), reply.body());
    }

    static void assertBoundaryCart(
            Reply reply, String code, boolean applicable, String reason,
            String discount, String subtotal, String total) {
        assertEquals(200, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertPromoObject(json.get("promo"), code, applicable, reason, reply.body());
        assertEquals(discount, json.get("discount").asString(), reply.body());
        assertEquals(subtotal, json.get("subtotal").asString(), reply.body());
        assertEquals(total, json.get("total").asString(), reply.body());
    }

    static void assertReplacedReply(
            Reply reply, int status, String expectedCode, boolean applicable, String discount, String total) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertPromoObject(json.get("promo"), expectedCode, applicable, "null", reply.body());
        assertEquals(discount, json.get("discount").asString(), reply.body());
        assertEquals(total, json.get("total").asString(), reply.body());
    }

    static void assertPromoObject(
            JsonNode promo, String code, boolean applicable, String reason, String body) {
        assertFalse(promo == null || promo.isNull(), body);
        assertEquals(code, promo.get("code").asString(), body);
        assertEquals(applicable, promo.get("applicable").asBoolean(), body);
        JsonNode reasonNode = promo.get("reason");
        if ("null".equals(reason)) {
            assertTrue(promo.has("reason") && reasonNode != null && reasonNode.isNull(), body);
            return;
        }
        assertFalse(reasonNode == null || reasonNode.isNull(), body);
        assertEquals(reason, reasonNode.asString(), body);
    }
}
