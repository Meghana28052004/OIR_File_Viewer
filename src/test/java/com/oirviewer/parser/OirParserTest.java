package com.oirviewer.parser;

import com.oirviewer.model.BlockType;
import com.oirviewer.model.OirFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OirParserTest {
    @TempDir
    Path tempDir;

    @Test
    void rejectsMissingAndEmptyFiles() throws Exception {
        OirParser parser = new OirParser();
        assertThrows(ParseException.class, () -> parser.parse(tempDir.resolve("missing.oir"), ignored -> { }));

        Path empty = tempDir.resolve("empty.oir");
        Files.write(empty, new byte[0]);
        assertThrows(ParseException.class, () -> parser.parse(empty, ignored -> { }));
    }

    @Test
    void parsesSmallSyntheticOirFile() throws Exception {
        String xml = "<?xml version=\"1.0\"?><OIR><name>fixture</name></OIR>";
        byte[] data = concatenate(
                "OLYMPUS OIR HEADER".getBytes(StandardCharsets.US_ASCII),
                new byte[]{0, 0, 0, 0},
                xml.getBytes(StandardCharsets.UTF_8),
                new byte[]{1, 2, 3},
                pngBytes()
        );
        Path path = tempDir.resolve("fixture.oir");
        Files.write(path, data);
        List<String> logs = new ArrayList<>();

        OirFile file = new OirParser().parse(path, logs::add);

        assertEquals(path, file.path());
        assertEquals(data.length, file.size());
        assertEquals(1, file.xmlBlocks().size());
        assertEquals(1, file.imageBlocks().size());
        assertTrue(file.sections().stream().anyMatch(section -> section.type() == BlockType.FILE_HEADER));
        assertTrue(file.validationMessages().stream().anyMatch(message -> message.contains("signature")));
        assertTrue(logs.stream().anyMatch(line -> line.contains("Scanned XML chunk")));
    }

    @Test
    void warnsForNonOirExtensionAndMissingHeaderEvidence() throws Exception {
        Path path = tempDir.resolve("fixture.bin");
        Files.write(path, "<OME><name>x</name></OME>".getBytes(StandardCharsets.UTF_8));

        OirFile file = new OirParser().parse(path, ignored -> { });

        assertTrue(file.validationMessages().stream().anyMatch(message -> message.contains("extension")));
        assertTrue(file.validationMessages().stream().anyMatch(message -> message.contains("No OIR/Olympus signature")));
        assertFalse(file.xmlBlocks().isEmpty());
    }

    private static byte[] pngBytes() throws Exception {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, Color.WHITE.getRGB());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static byte[] concatenate(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] result = new byte[length];
        int cursor = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, cursor, part.length);
            cursor += part.length;
        }
        return result;
    }
}
