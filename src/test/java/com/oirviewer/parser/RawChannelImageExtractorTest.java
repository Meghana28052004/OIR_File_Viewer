package com.oirviewer.parser;

import com.oirviewer.model.ImageBlock;
import com.oirviewer.model.RawImageBlock;
import com.oirviewer.model.XmlBlock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RawChannelImageExtractorTest {
    private static final String CHANNEL_ID = "12345678-1234-1234-1234-123456789abc";

    @TempDir
    Path tempDir;

    @Test
    void extractsRawImageForMatchingFrameAndChannel() throws Exception {
        String xml = frameXml("t001_0_1", CHANNEL_ID, 2, 2, 8);
        byte[] name = ("t001_0_1_" + CHANNEL_ID + "_0").getBytes(StandardCharsets.ISO_8859_1);
        byte[] payload = concatenate(
                xml.getBytes(StandardCharsets.ISO_8859_1),
                new byte[]{9, 9, 9},
                name,
                new byte[8],
                new byte[]{0, 0, 10, 0, 20, 0, 30, 0}
        );
        Path path = tempDir.resolve("raw.oir");
        Files.write(path, payload);
        XmlBlock block = xmlBlock(xml, 0);

        List<ImageBlock> images = RawChannelImageExtractor.extractForChannel(path, payload.length, block, CHANNEL_ID);

        assertEquals(1, images.size());
        RawImageBlock raw = (RawImageBlock) images.get(0);
        assertEquals("t001_0_1", raw.frameId());
        assertEquals(CHANNEL_ID, raw.channelId());
        assertEquals(2, raw.width());
        assertEquals(2, raw.height());
    }

    @Test
    void returnsEmptyForWrongChannelOrIncompleteData() throws Exception {
        String xml = frameXml("t001_0_1", CHANNEL_ID, 2, 2, 8);
        Path path = tempDir.resolve("raw.oir");
        Files.writeString(path, xml, StandardCharsets.ISO_8859_1);
        XmlBlock block = xmlBlock(xml, 0);

        assertTrue(RawChannelImageExtractor.extractForChannel(path, Files.size(path), block,
                "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa").isEmpty());
        assertTrue(RawChannelImageExtractor.extractForChannel(path, Files.size(path), block, CHANNEL_ID).isEmpty());
    }

    private static String frameXml(String frameId, String channelId, int width, int height, int bitDepth) {
        return "<lsmframe:frameProperties xmlns:lsmframe=\"urn:f\" id=\"" + frameId + "\">"
                + "<base:width xmlns:base=\"urn:b\">" + width + "</base:width>"
                + "<base:height xmlns:base=\"urn:b\">" + height + "</base:height>"
                + "<commonframe:channelImageDefinition xmlns:commonframe=\"urn:c\" channelId=\"" + channelId + "\">"
                + "<base:bitCounts xmlns:base=\"urn:b\">" + bitDepth + "</base:bitCounts>"
                + "</commonframe:channelImageDefinition>"
                + "</lsmframe:frameProperties>";
    }

    private static XmlBlock xmlBlock(String xml, long offset) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setNamespaceAware(true);
        Document document = factory.newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
        return new XmlBlock("XML-01", offset, xml.length(), "frame", StandardCharsets.UTF_8, xml, document);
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
