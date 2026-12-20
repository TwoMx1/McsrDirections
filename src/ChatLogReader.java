/*
 * Copyright (C) 2026 2Mx
 * SPDX-License-Identifier: GPL-3.0-only
 */
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.*;

/** Follows new lines of a Minecraft client log without replaying old chat. */
public final class ChatLogReader implements AutoCloseable {
    private static final Pattern CHAT = Pattern.compile("\\[CHAT\\]\\s*<([A-Za-z0-9_]{1,16})>\\s+[xX]([+-]?\\d+)\\s+[yY]([+-]?\\d+)\\s+[zZ]([+-]?\\d+)\\s*$");
    private static final Pattern ANNOUNCEMENT = Pattern.compile("(?i)\\[CHAT\\]\\s*<([A-Za-z0-9_]{1,16})>\\s+(lava|bastion|fortress)\\s+(?:north|south|east|west)(?:\\s+(?:north|south|east|west))?(?:\\s+\\([+\\-xz\\s]+\\))?\\s*$");
    public record Coordinates(String player, double x, double z) {}
    public record Announcement(String player, StructureTracker.Type type) {}
    public record Candidate(String instance, Path log) { public String toString() { return instance; } }
    private final Path path;
    private final Consumer<Coordinates> onCoordinates;
    private final Consumer<Announcement> onAnnouncement;
    private final Consumer<String> onStatus;
    private volatile boolean closed;
    private volatile Thread thread;
    private long offset;
    private Object fileKey;
    private final ByteArrayOutputStream partial = new ByteArrayOutputStream();
    private boolean discardLongLine;

    public ChatLogReader(Path path, Consumer<Coordinates> onCoordinates, Consumer<String> onStatus) {
        this(path, onCoordinates, announcement -> {}, onStatus);
    }
    public ChatLogReader(Path path, Consumer<Coordinates> onCoordinates, Consumer<Announcement> onAnnouncement, Consumer<String> onStatus) {
        this.path = path; this.onCoordinates = onCoordinates; this.onAnnouncement = onAnnouncement; this.onStatus = onStatus;
    }
    public static Announcement parseAnnouncement(String line) {
        Matcher match = ANNOUNCEMENT.matcher(line);
        if (!match.find()) return null;
        return new Announcement(match.group(1), StructureTracker.Type.valueOf(match.group(2).toUpperCase(Locale.ROOT)));
    }
    public static Coordinates parse(String line) {
        Matcher match = CHAT.matcher(line);
        if (!match.find()) return null;
        try {
            double x = Double.parseDouble(match.group(2)), y = Double.parseDouble(match.group(3)), z = Double.parseDouble(match.group(4));
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z) || Math.abs(x) > 30000000 || Math.abs(z) > 30000000) return null;
            return new Coordinates(match.group(1), x, z);
        } catch (NumberFormatException ex) { return null; }
    }
    public static java.util.List<Candidate> discover() {
        java.util.List<Path> roots = new ArrayList<>();
        String appData = System.getenv("APPDATA");
        if (appData != null) roots.add(Paths.get(appData, "PrismLauncher", "instances"));
        String home = System.getProperty("user.home");
        if (home != null) {
            roots.add(Paths.get(home, ".local", "share", "PrismLauncher", "instances"));
            roots.add(Paths.get(home, "Library", "Application Support", "PrismLauncher", "instances"));
        }
        java.util.List<Candidate> found = new ArrayList<>();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            try (DirectoryStream<Path> instances = Files.newDirectoryStream(root)) {
                for (Path instance : instances) if (Files.isDirectory(instance)) {
                    for (String gameDir : new String[]{"minecraft", ".minecraft"}) {
                        Path log = instance.resolve(gameDir).resolve("logs").resolve("latest.log");
                        if (Files.isRegularFile(log)) { found.add(new Candidate(instance.getFileName().toString(), log)); break; }
                    }
                }
            } catch (IOException | SecurityException ignored) { }
        }
        found.sort(Comparator.comparingLong((Candidate c) -> { try { return Files.getLastModifiedTime(c.log()).toMillis(); } catch (IOException e) { return 0L; } }).reversed());
        return found;
    }
    public void start() throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
        offset = attributes.size(); fileKey = attributes.fileKey();
        thread = new Thread(this::run, "minecraft-chat-log"); thread.setDaemon(true); thread.start();
    }
    private void run() {
        boolean missing = false;
        while (!closed) {
            try {
                BasicFileAttributes attr = Files.readAttributes(path, BasicFileAttributes.class);
                if (missing) { missing = false; onStatus.accept("Connected: " + instanceName()); }
                if (attr.size() < offset || (fileKey != null && attr.fileKey() != null && !fileKey.equals(attr.fileKey()))) {
                    offset = 0; partial.reset(); discardLongLine = false;
                }
                fileKey = attr.fileKey();
                try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
                    file.seek(offset); byte[] buffer = new byte[8192]; int count;
                    while (!closed && (count = file.read(buffer)) > 0) {
                        offset += count;
                        for (int i = 0; i < count; i++) {
                            int value = buffer[i] & 255;
                            if (value == '\n') {
                                if (!discardLongLine) {
                                    String line = new String(partial.toByteArray(), StandardCharsets.UTF_8).trim();
                                    Announcement announcement = parseAnnouncement(line);
                                    if (announcement != null) onAnnouncement.accept(announcement);
                                    else { Coordinates coordinates = parse(line); if (coordinates != null) onCoordinates.accept(coordinates); }
                                }
                                partial.reset(); discardLongLine = false;
                            } else if (!discardLongLine) {
                                if (partial.size() < 8192) partial.write(value); else { partial.reset(); discardLongLine = true; }
                            }
                        }
                    }
                }
            } catch (IOException | SecurityException ex) {
                if (!missing) { missing = true; onStatus.accept("Waiting for Minecraft log: " + instanceName()); }
            }
            try { Thread.sleep(100); } catch (InterruptedException ex) { break; }
        }
    }
    private String instanceName() {
        Path gameDir = path.getParent() == null ? null : path.getParent().getParent();
        Path instance = gameDir == null ? null : gameDir.getParent();
        return instance != null && instance.getFileName() != null ? instance.getFileName().toString() : path.getFileName().toString();
    }
    public void close() { closed = true; Thread t = thread; if (t != null) t.interrupt(); }
}
