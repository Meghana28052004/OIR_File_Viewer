package com.oirviewer.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RawImageBlockTest {
    @TempDir
    Path tempDir;

    @Test
    void rendersRawLittleEndianPixelsToPngAndCachesBytes() throws Exception {
        Path raw = tempDir.resolve("raw.bin");
        Files.write(raw, new byte[]{0, 0, 10, 0, 20, 0, 30, 0});
        RawImageBlock block = new RawImageBlock("RAW", raw, "frame", "channel", 0,
                2, 2, 8, List.of(new RawImageBlock.RawChunk(0, 8)));

        byte[] first = block.bytes();
        byte[] second = block.bytes();

        assertEquals("frame", block.frameId());
        assertEquals("channel", block.channelId());
        assertSame(first, second);
        assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G'}, new byte[]{first[0], first[1], first[2], first[3]});
    }

    @Test
    void missingSourceFileThrowsWhenRendering() {
        RawImageBlock block = new RawImageBlock("RAW", tempDir.resolve("missing.bin"), "frame", "channel", 0,
                1, 1, 8, List.of(new RawImageBlock.RawChunk(0, 2)));

        assertThrows(IllegalStateException.class, block::bytes);
    }
}
