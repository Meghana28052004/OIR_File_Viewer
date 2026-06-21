package com.oirviewer.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelTest {
    @TempDir
    Path tempDir;

    @Test
    void binaryBlockAccessorsAndStringUseOffsets() {
        BinaryBlock block = new BinaryBlock("B1", BlockType.UNKNOWN, 16, 8, "Unknown");

        assertEquals("B1", block.id());
        assertEquals(BlockType.UNKNOWN, block.type());
        assertEquals(16, block.offset());
        assertEquals(8, block.length());
        assertEquals(24, block.endExclusive());
        assertEquals("Unknown", block.description());
        assertTrue(block.toString().contains("0x10"));
    }

    @Test
    void imageBlockReportsMetadataAndBytes() {
        byte[] bytes = {1, 2, 3};
        ImageBlock block = new ImageBlock("IMG", BlockType.THUMBNAIL, 32, bytes.length, "PNG",
                ImageFormat.PNG, 2, 3, true, bytes);

        assertEquals(ImageFormat.PNG, block.format());
        assertEquals(2, block.width());
        assertEquals(3, block.height());
        assertTrue(block.thumbnailCandidate());
        assertArrayEquals(bytes, block.bytes());
        assertEquals("PNG 2x3 @ 0x20", block.toString());
    }

    @Test
    void imageFormatAccessorsReturnExtensionAndContentType() {
        assertEquals("png", ImageFormat.PNG.extension());
        assertEquals("image/png", ImageFormat.PNG.contentType());
        assertEquals("application/octet-stream", ImageFormat.UNKNOWN.contentType());
    }

    @Test
    void oirFileReturnsSmallestThumbnailCandidate() {
        OirFile file = new OirFile(tempDir.resolve("a.oir"), 100);
        ImageBlock large = new ImageBlock("L", BlockType.THUMBNAIL, 10, 50, "large",
                ImageFormat.PNG, 10, 10, true, new byte[0]);
        ImageBlock small = new ImageBlock("S", BlockType.THUMBNAIL, 20, 10, "small",
                ImageFormat.PNG, 5, 5, true, new byte[0]);
        ImageBlock normal = new ImageBlock("N", BlockType.EMBEDDED_IMAGE, 30, 1, "normal",
                ImageFormat.PNG, 1000, 1000, false, new byte[0]);

        file.imageBlocks().addAll(List.of(large, small, normal));

        assertEquals(tempDir.resolve("a.oir"), file.path());
        assertEquals(100, file.size());
        assertEquals(small, file.thumbnail().orElseThrow());
        assertFalse(file.validationMessages().contains("missing"));
    }
}
