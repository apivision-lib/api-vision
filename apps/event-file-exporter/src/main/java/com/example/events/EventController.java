package com.example.events;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.stereotype.Controller;

/** Events and the export files made from them. Exports are kept in memory, not written to disk. */
@Controller
public class EventController {

    public record Event(long id, String name, String payload) {
    }

    public record ExportJob(long id, String format, String status, String content) {
    }

    private static final List<String> FORMATS = List.of("CSV", "JSON");

    private final Map<Long, Event> events = new ConcurrentHashMap<>();
    private final Map<Long, ExportJob> exports = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    EventController() {
        for (int i = 1; i <= 20; i++) {
            createEvent("event-" + i, "payload " + i);
        }
        createExport(List.of(1L, 2L, 3L), "CSV");
    }

    @QueryMapping
    public List<Event> events() {
        return events.values().stream().sorted(Comparator.comparingLong(Event::id)).limit(50).toList();
    }

    @QueryMapping
    public Event event(@Argument long id) {
        return events.get(id);
    }

    @QueryMapping
    public List<ExportJob> exports() {
        return exports.values().stream().sorted(Comparator.comparingLong(ExportJob::id)).limit(50).toList();
    }

    @QueryMapping
    public ExportJob export(@Argument long id) {
        return exports.get(id);
    }

    @QueryMapping
    public List<String> formats() {
        return FORMATS;
    }

    @MutationMapping
    public Event createEvent(@Argument String name, @Argument String payload) {
        long id = ids.incrementAndGet();
        Event event = new Event(id, name, payload);
        events.put(id, event);
        return event;
    }

    @MutationMapping
    public boolean deleteEvent(@Argument long id) {
        return events.remove(id) != null;
    }

    @MutationMapping
    public ExportJob createExport(@Argument List<Long> eventIds, @Argument String format) {
        if (!FORMATS.contains(format)) {
            throw new IllegalArgumentException("Unknown format");
        }
        List<Event> chosen = eventIds.stream().map(events::get).filter(e -> e != null).toList();
        String content = format.equals("CSV")
                ? chosen.stream().map(e -> e.id() + "," + quote(e.name()) + "," + quote(e.payload()))
                        .collect(Collectors.joining("\n", "id,name,payload\n", ""))
                : chosen.stream().map(e -> "{\"id\":" + e.id() + "}").collect(Collectors.joining(",", "[", "]"));
        long id = ids.incrementAndGet();
        ExportJob job = new ExportJob(id, format, "READY", content);
        exports.put(id, job);
        return job;
    }

    @MutationMapping
    public ExportJob cancelExport(@Argument long id) {
        ExportJob job = exports.computeIfPresent(id,
                (key, old) -> new ExportJob(id, old.format(), "CANCELLED", ""));
        if (job == null) {
            throw new IllegalArgumentException("Unknown export");
        }
        return job;
    }

    @MutationMapping
    public boolean deleteExport(@Argument long id) {
        return exports.remove(id) != null;
    }

    /** Quotes a CSV field and disarms spreadsheet formulas. */
    private static String quote(String value) {
        String safe = !value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
