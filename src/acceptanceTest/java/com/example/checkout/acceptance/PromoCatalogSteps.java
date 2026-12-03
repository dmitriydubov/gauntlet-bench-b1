package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import com.example.checkout.acceptance.PromoCatalogFixtures.BoundaryPair;
import io.cucumber.java.ru.Дано;
import io.cucumber.java.ru.И;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.JsonNode;

/**
 * Шаги приёмки для справочника промокодов (POST/GET /api/promo-codes).
 */
public class PromoCatalogSteps {

    private final AcceptanceClient client;
    private Reply lastReply;
    private Reply boundaryReply;
    private Reply beyondReply;
    private JsonNode createdPromo;

    public PromoCatalogSteps(@Value("${local.server.port}") int port) {
        this.client = new AcceptanceClient(port);
    }

    @Когда("клиент создаёт промокод с кодом {string}, типом {string}, значением {string}, сроком с {string} по {string}, лимитом {int}, минимальной суммой {string} и активностью {word}")
    public void createFullPromoCode(
            String code, String type, String value, String validFrom, String validTo,
            int usageLimit, String minOrderAmount, String active) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("type", type);
        body.put("value", value);
        body.put("validFrom", validFrom);
        body.put("validTo", validTo);
        body.put("usageLimit", usageLimit);
        body.put("minOrderAmount", minOrderAmount);
        body.put("active", AcceptanceClient.parseStrictBoolean(active));
        lastReply = client.postJson("/api/promo-codes", body);
    }

    @Тогда("ответ создания имеет статус 201 и промокод с кодом {string}, типом {string}, значением {string}, сроком с {string} по {string}, лимитом {int}, использований 0, минимальной суммой {string} и активностью {word}")
    public void assertCreatedPromo(
            String code, String type, String value, String validFrom, String validTo,
            int usageLimit, String minOrderAmount, String active) {
        assertEquals(201, lastReply.status(), lastReply.body());
        JsonNode json = lastReply.json();
        assertEquals(code, json.get("code").asString());
        assertEquals(type, json.get("type").asString());
        assertEquals(value, json.get("value").asString());
        assertEquals(validFrom, json.get("validFrom").asString());
        assertEquals(validTo, json.get("validTo").asString());
        assertEquals(usageLimit, json.get("usageLimit").asInt());
        assertEquals(0, json.get("usedCount").asInt());
        assertEquals(minOrderAmount, json.get("minOrderAmount").asString());
        assertEquals(AcceptanceClient.parseStrictBoolean(active), json.get("active").asBoolean());
        createdPromo = json;
    }

    @И("чтение промокода {string} возвращает статус 200 с тем же промокодом")
    public void readReturnsSamePromo(String code) {
        Reply read = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment(code));
        assertEquals(200, read.status(), read.body());
        assertEquals(createdPromo, read.json());
    }

    @Когда("клиент создаёт промокод с пробелами по краям вокруг кода {string}")
    public void createWithSurroundingSpaces(String code) {
        lastReply = client.postJson("/api/promo-codes", PromoCatalogFixtures.validPromo("  " + code + "  "));
    }

    @Тогда("ответ создания имеет статус 201 и содержит код {string}")
    public void assertCreatedCode(String expectedCode) {
        assertEquals(201, lastReply.status(), lastReply.body());
        assertEquals(expectedCode, lastReply.json().get("code").asString());
    }

    @И("чтение промокода с пробелами по краям вокруг кода {string} возвращает статус 200 и содержит код {string}")
    public void readWithSurroundingSpaces(String code, String expectedCode) {
        Reply read = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment("  " + code + "  "));
        assertEquals(200, read.status(), read.body());
        assertEquals(expectedCode, read.json().get("code").asString());
    }

    @Когда("клиент создаёт промокод {string} с необязательными полями minOrderAmount {string} и active {string}")
    public void createWithOptionalFields(String code, String minOrderAmount, String active) {
        Map<String, Object> body = PromoCatalogFixtures.validPromo(code);
        body.remove("minOrderAmount");
        body.remove("active");
        if (!"отсутствует".equals(minOrderAmount)) {
            body.put("minOrderAmount", minOrderAmount);
        }
        if (!"отсутствует".equals(active)) {
            body.put("active", AcceptanceClient.parseStrictBoolean(active));
        }
        lastReply = client.postJson("/api/promo-codes", body);
    }

    @Тогда("ответ создания имеет статус 201 с минимальной суммой {string} и активностью {word}")
    public void assertOptionalFields(String expectedMinOrder, String expectedActive) {
        assertEquals(201, lastReply.status(), lastReply.body());
        JsonNode json = lastReply.json();
        assertEquals(expectedMinOrder, json.get("minOrderAmount").asString());
        assertEquals(AcceptanceClient.parseStrictBoolean(expectedActive), json.get("active").asBoolean());
    }

    @Когда("клиент проверяет границу {string} со значением {string}")
    public void checkNumericOrLengthBoundary(String constraint, String boundary) {
        BoundaryPair pair = PromoCatalogFixtures.boundaryPair(constraint, boundary);
        boundaryReply = client.postJson("/api/promo-codes", pair.atBoundary());
        beyondReply = client.postJson("/api/promo-codes", pair.beyondBoundary());
    }

    @Тогда("запрос на границе возвращает статус 201")
    public void assertBoundaryCreated() {
        assertEquals(201, boundaryReply.status(), boundaryReply.body());
    }

    @И("запрос за границей на один шаг \\(1 символ, 1 или 0.01) возвращает статус 400 с ошибкой {string} и подробностью {string}")
    public void assertBeyondBoundaryRefused(String error, String field) {
        assertError(beyondReply, 400, error, field);
    }

    @Когда("клиент проверяет границу даты окончания для даты начала {string} и даты окончания {string}")
    public void checkDateBoundary(String validFrom, String validTo) {
        LocalDate from = LocalDate.parse(validFrom);
        LocalDate to = LocalDate.parse(validTo);
        Map<String, Object> at = PromoCatalogFixtures.validPromo("DATE1");
        at.put("validFrom", from.toString());
        at.put("validTo", to.toString());
        Map<String, Object> beyond = PromoCatalogFixtures.validPromo("DATE2");
        beyond.put("validFrom", from.toString());
        beyond.put("validTo", to.minusDays(1).toString());
        boundaryReply = client.postJson("/api/promo-codes", at);
        beyondReply = client.postJson("/api/promo-codes", beyond);
    }

    @Тогда("запрос с указанной датой окончания возвращает статус 201")
    public void assertDateBoundaryCreated() {
        assertEquals(201, boundaryReply.status(), boundaryReply.body());
    }

    @И("запрос с датой окончания на 1 день раньше возвращает статус 400 с ошибкой {string} и подробностью {string}")
    public void assertEarlierDateRefused(String error, String field) {
        assertError(beyondReply, 400, error, field);
    }

    @Когда("клиент отправляет запрос создания промокода со случаем {string}")
    public void sendInvalidPromoCase(String caseName) {
        if ("некорректный JSON в теле запроса".equals(caseName)) {
            lastReply = client.postRaw("/api/promo-codes", "{broken json");
            return;
        }
        lastReply = client.postJson("/api/promo-codes", PromoInvalidCases.invalidPayload(caseName));
    }

    @Тогда("ответ создания имеет статус {int} с ошибкой {string} и подробностью {string}")
    public void assertCreateError(int status, String error, String detail) {
        assertError(lastReply, status, error, detail);
    }

    @Дано("существует активный промокод {string} со скидкой PERCENT {string}")
    public void givenActivePercentPromo(String code, String value) {
        Map<String, Object> body = PromoCatalogFixtures.withField(code, "value", value);
        Reply reply = client.postJson("/api/promo-codes", body);
        assertEquals(201, reply.status(), reply.body());
    }

    @Когда("клиент повторно создаёт промокод с кодом {string} и другой валидной скидкой {string}")
    public void createDuplicatePromo(String code, String otherValue) {
        lastReply = client.postJson("/api/promo-codes", PromoCatalogFixtures.withField(code, "value", otherValue));
    }

    @И("чтение промокода {string} возвращает скидку {string}")
    public void assertReadPromoValue(String code, String expectedValue) {
        Reply read = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment(code));
        assertEquals(200, read.status(), read.body());
        assertEquals(expectedValue, read.json().get("value").asString());
    }

    @Когда("клиент повторно создаёт промокод {string} со случаем {string}")
    public void createDuplicateWithCase(String code, String caseName) {
        Map<String, Object> body = switch (caseName) {
            case "валидные поля с пробелами вокруг кода" -> PromoCatalogFixtures.validPromo("  " + code + "  ");
            case "нулевое значение для PERCENT" -> PromoCatalogFixtures.withField(code, "value", "0");
            case "нулевой usageLimit" -> PromoCatalogFixtures.withField(code, "usageLimit", 0);
            default -> throw new IllegalArgumentException("Unknown duplicate case: " + caseName);
        };
        lastReply = client.postJson("/api/promo-codes", body);
    }

    @Когда("клиент запрашивает чтение промокода со случаем {string}")
    public void readPromoByCase(String caseName) {
        String rawCode = switch (caseName) {
            case "существующий код в нижнем регистре (active10)" -> "active10";
            case "существующий код с пробелами по краям" -> "  ACTIVE10  ";
            case "отсутствующий валидный код (MISSING10)" -> "MISSING10";
            case "отсутствующий код короче 4 символов (AB)" -> "AB";
            case "отсутствующий код с дефисом (AB-1)" -> "AB-1";
            case "код из одних пробелов" -> "   ";
            default -> throw new IllegalArgumentException("Unknown read case: " + caseName);
        };
        lastReply = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment(rawCode));
    }

    @Тогда("ответ чтения имеет статус {int} и результат {string}")
    public void assertReadStatusAndResult(int status, String expected) {
        assertEquals(status, lastReply.status(), lastReply.body());
        JsonNode json = lastReply.json();
        if (status == 200) {
            assertEquals(expected, json.get("code").asString());
            return;
        }
        assertEquals(expected, json.get("error").asString());
    }

    private static void assertError(Reply reply, int status, String error, String detail) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(error, json.get("error").asString(), reply.body());
        assertEquals(detail, json.get("detail").asString(), reply.body());
    }
}
