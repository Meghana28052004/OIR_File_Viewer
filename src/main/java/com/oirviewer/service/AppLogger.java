package com.oirviewer.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

public class AppLogger {
    private final Logger logger = Logger.getLogger("com.oirviewer");
    private final List<Consumer<String>> listeners = new ArrayList<>();
    private final DateTimeFormatter timestamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public AppLogger() {
        try {
            Files.createDirectories(Path.of("logs"));
            FileHandler handler = new FileHandler("logs/oir-explorer.log", true);
            handler.setFormatter(new SimpleFormatter());
            logger.addHandler(handler);
            logger.setUseParentHandlers(false);
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Unable to initialize file logger.", ex);
        }
    }

    public void addListener(Consumer<String> listener) {
        listeners.add(listener);
    }

    public void info(String message) {
        publish(Level.INFO, message, null);
    }

    public void warn(String message) {
        publish(Level.WARNING, message, null);
    }

    public void error(String message, Throwable throwable) {
        publish(Level.SEVERE, message, throwable);
    }

    private void publish(Level level, String message, Throwable throwable) {
        String line = "[%s] %-7s %s".formatted(LocalDateTime.now().format(timestamp), level.getName(), message);
        if (throwable == null) {
            logger.log(level, message);
        } else {
            logger.log(level, message, throwable);
        }
        listeners.forEach(listener -> listener.accept(line));
    }
}
