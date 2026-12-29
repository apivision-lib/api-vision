package com.example.demo.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongFunction;

/** Tiny thread-safe store so that "Try it out" returns real data without a database. */
public class InMemoryStore<T> {

    private final Map<Long, T> items = new ConcurrentSkipListMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final String type;

    public InMemoryStore(String type) {
        this.type = type;
    }

    public T create(LongFunction<T> factory) {
        long id = sequence.incrementAndGet();
        T item = factory.apply(id);
        items.put(id, item);
        return item;
    }

    public T get(long id) {
        T item = items.get(id);
        if (item == null) {
            throw new NotFoundException(type + " " + id + " not found");
        }
        return item;
    }

    public T replace(long id, T item) {
        get(id);
        items.put(id, item);
        return item;
    }

    public void delete(long id) {
        get(id);
        items.remove(id);
    }

    public List<T> all() {
        return new ArrayList<>(items.values());
    }

    public static <T> List<T> page(List<T> source, int page, int size) {
        return source.stream().skip((long) page * size).limit(size).toList();
    }
}
