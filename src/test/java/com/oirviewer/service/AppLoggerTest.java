package com.oirviewer.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppLoggerTest {
    @TempDir
    Path tempDir;

    @Test
    void publishesMessagesToAllListenersAndCreatesLogDirectory() throws Exception {
        Path original = Path.of("").toAbsolutePath();
        System.setProperty("user.dir", tempDir.toString());
        try {
            AppLogger logger = new AppLogger();
            List<String> first = new ArrayList<>();
            List<String> second = new ArrayList<>();
            logger.addListener(first::add);
            logger.addListener(second::add);

            logger.info("hello");
            logger.warn("careful");
            logger.error("boom", new IllegalStateException("bad"));

            assertEquals(3, first.size());
            assertEquals(3, second.size());
            assertTrue(first.get(0).contains("INFO"));
            assertTrue(first.get(1).contains("WARNING"));
            assertTrue(first.get(2).contains("SEVERE"));
            assertTrue(Files.exists(Path.of("logs")));
        } finally {
            System.setProperty("user.dir", original.toString());
        }
    }
}
