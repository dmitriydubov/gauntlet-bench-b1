# checkout

Учебный сервис оформления заказа: каталог товаров, корзина, заказы. Хранилище — в памяти процесса.

Стек: Java 21, Gradle 8.14 (`./gradlew`), Spring Boot 4.0.7, JUnit 6.

```bash
./gradlew test
./gradlew bootRun
```

## Устройство

Пакеты `com.example.checkout`:

| Пакет | Что | От кого зависит |
|---|---|---|
| `domain` | `Money`, `Product`, `Cart`, `CartLine`, `Order`, промокоды, правила применимости и расчёта скидки | ни от кого |
| `application` | сервисы (`CatalogService`, `CartService`, `CartPromoService`, `OrderService`, `PromoCodeService`, `PromoApplicabilityService`), порты хранилищ, `CheckoutException` | `domain` |
| `adapter.web` | HTTP API, JSON-представления, обработка ошибок | `application`, `domain` |
| `adapter.memory` | хранилища в памяти | `application`, `domain` |
| `config` | сборка приложения: бины сервисов, хранилищ, `Clock` | все остальные |

## Соглашения

- Деньги — `Money`: рубли с копейками, всегда два знака, округление HALF_EVEN. В JSON сумма — строка `"1234.50"`.
- Время — только из бина `Clock` (UTC). Тесты подставляют свой `Clock`.
- Отказ — `CheckoutException`. Клиент получает `{"error": "<КОД>", "detail": "<подробность>"}`:
  400 — `VALIDATION` (`detail` — имя поля), 404 — `NOT_FOUND`, 409 — конфликт, 422 — бизнес-правило.

## API

| Метод и путь | Тело запроса | Ответ |
|---|---|---|
| `POST /api/products` | `{"sku", "name", "price", "promotional"}` | 201, товар; 409 `DUPLICATE_SKU` |
| `GET /api/products/{sku}` | — | 200, товар |
| `POST /api/carts` | — | 201, корзина |
| `POST /api/carts/{cartId}/items` | `{"sku", "quantity"}` | 200, корзина |
| `GET /api/carts/{cartId}` | — | 200, корзина |
| `POST /api/carts/{cartId}/promo-code` | `{"code"}` | 200, корзина; 400 `VALIDATION`, 404 `NOT_FOUND`, 422 `PROMO_NOT_APPLICABLE` |
| `DELETE /api/carts/{cartId}/promo-code` | — | 200, корзина; 404 `NOT_FOUND` |
| `POST /api/orders` | `{"cartId", "idempotencyKey"?}` | 201, новый заказ; 200, повтор по `idempotencyKey`; 400 `VALIDATION`, 404 `NOT_FOUND`, 409 `IDEMPOTENCY_CONFLICT`, 422 `EMPTY_CART` / `PROMO_NOT_APPLICABLE` |
| `GET /api/orders/{orderId}` | — | 200, заказ; 404 `NOT_FOUND` |
| `POST /api/promo-codes` | `{"code", "type", "value", "validFrom", "validTo", "usageLimit", "minOrderAmount"?, "active"?}` | 201, промокод; 409 `DUPLICATE_CODE` |
| `GET /api/promo-codes/{code}` | — | 200, промокод; 404 `NOT_FOUND` |
| `GET /api/carts/{cartId}/promo-check?code={code}` | — | 200, `{"code", "applicable", "reason"}`; 400 `VALIDATION`, 404 `NOT_FOUND` |

Корзина: `{"id", "items": [{"sku", "name", "price", "quantity", "total", "promotional"}], "subtotal", "eligibleSubtotal", "promo": {"code", "applicable", "reason"} | null, "discount", "total"}`. Скидка по промокоду не превышает 30 % общей суммы корзины (`subtotal`, округление HALF_EVEN); при отказе `422 PROMO_NOT_APPLICABLE` прежний закреплённый промокод сохраняется.
Заказ: `{"id", "cartId", "items", "subtotal", "promoCode": "<КОД>" | null, "discount", "total", "createdAt"}`. При оформлении закреплённый промокод перепроверяется по `Clock`, его скидка фиксируется в заказе, `usedCount` увеличивается на 1 в пределах `usageLimit`, а корзина не меняется. Необязательный `idempotencyKey` (непустая строка длиной 1..64, сравнение без обрезки и смены регистра) при повторе для той же корзины возвращает 200 и исходный заказ без повторного списания, для другой корзины — 409 `IDEMPOTENCY_CONFLICT`, а при отказе 404/422 освобождается.
Промокод: `{"code", "type", "value", "validFrom", "validTo", "usageLimit", "usedCount", "minOrderAmount", "active"}`. Даты действия (`validFrom`, `validTo`) оцениваются по календарным суткам `Europe/Moscow` включительно; код хранится и возвращается в верхнем регистре без краевых пробелов.

Акционный товар (`promotional: true`) уже продаётся по специальной цене.
