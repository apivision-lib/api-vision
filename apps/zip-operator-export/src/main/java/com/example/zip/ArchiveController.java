package com.example.zip;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/** Builds zip archives in memory. Entry names are checked so an export cannot escape its folder. */
@Controller
public class ArchiveController {

    public record Archive(long id, String name, Map<String, String> files) {
    }

    public record Entry(String name, int sizeBytes) {
    }

    public record Stats(int archives, int entries) {
    }

    private static final int MAX_ENTRIES = 100;
    private static final int MAX_CONTENT = 100_000;

    private final Map<Long, Archive> archives = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    ArchiveController() {
        for (int i = 1; i <= 10; i++) {
            Archive archive = createArchive("archive-" + i);
            addEntry(archive.id(), "readme.txt", "hello ".repeat(50));
            addEntry(archive.id(), "data.csv", "a,b,c\n".repeat(50));
        }
    }

    @QueryMapping
    public List<Archive> archives() {
        return archives.values().stream().sorted(Comparator.comparingLong(Archive::id)).limit(50).toList();
    }

    @QueryMapping
    public Archive archive(@Argument long id) {
        return archives.get(id);
    }

    @QueryMapping
    public List<Entry> entries(@Argument long archiveId) {
        return required(archiveId).files().entrySet().stream()
                .map(f -> new Entry(f.getKey(), f.getValue().getBytes(StandardCharsets.UTF_8).length))
                .toList();
    }

    @QueryMapping
    public String exportBase64(@Argument long id) {
        return Base64.getEncoder().encodeToString(zip(required(id)));
    }

    @QueryMapping
    public Stats stats() {
        return new Stats(archives.size(), archives.values().stream().mapToInt(a -> a.files().size()).sum());
    }

    @SchemaMapping
    public int entryCount(Archive archive) {
        return archive.files().size();
    }

    @SchemaMapping
    public int sizeBytes(Archive archive) {
        return zip(archive).length;
    }

    @MutationMapping
    public Archive createArchive(@Argument String name) {
        long id = ids.incrementAndGet();
        Archive archive = new Archive(id, name, Map.of());
        archives.put(id, archive);
        return archive;
    }

    @MutationMapping
    public Archive addEntry(@Argument long archiveId, @Argument String name, @Argument String content) {
        if (name.isBlank() || name.startsWith("/") || name.contains("..") || name.contains("\\")
                || content.length() > MAX_CONTENT) {
            throw new IllegalArgumentException("Entry rejected");
        }
        required(archiveId);
        return archives.computeIfPresent(archiveId, (key, old) -> {
            Map<String, String> files = new LinkedHashMap<>(old.files());
            files.put(name, content);
            if (files.size() > MAX_ENTRIES) {
                throw new IllegalArgumentException("Archive is full");
            }
            return new Archive(old.id(), old.name(), files);
        });
    }

    @MutationMapping
    public boolean deleteArchive(@Argument long id) {
        return archives.remove(id) != null;
    }

    private Archive required(long id) {
        Archive archive = archives.get(id);
        if (archive == null) {
            throw new IllegalArgumentException("Unknown archive");
        }
        return archive;
    }

    private static byte[] zip(Archive archive) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (var file : archive.files().entrySet()) {
                out.putNextEntry(new ZipEntry(file.getKey()));
                out.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        return bytes.toByteArray();
    }
}
