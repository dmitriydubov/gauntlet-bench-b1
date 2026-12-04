package com.example.checkout.adapter.memory;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

/**
 * Потокобезопасное хранилище в памяти с уникальным строковым ключом: добавление возможно только один раз.
 */
abstract class UniqueInMemoryStore<T> {

    private final Map<String, T> items = new ConcurrentHashMap<>();

    public final boolean add(T item) {
        return items.putIfAbsent(keyOf(item), item) == null;
    }

    public final Optional<T> find(String key) {
        return Optional.ofNullable(items.get(key));
    }

    protected final void update(String key, UnaryOperator<T> remapping) {
        items.compute(key, (ignoredKey, current) -> remapping.apply(current));
    }

    protected abstract String keyOf(T item);
}
