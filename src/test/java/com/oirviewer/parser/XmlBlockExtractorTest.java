package com.oirviewer.parser;

import com.oirviewer.model.XmlBlock;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XmlBlockExtractorTest {
    @Test
    void extractsUtf8XmlWithDeclarationCommentsAndCdata() {
        String xml = "<?xml version=\"1.0\"?><OIR><!--x--><name><![CDATA[test]]></name><empty/></OIR>";
        byte[] payload = ("abc" + xml + "tail").getBytes(StandardCharsets.UTF_8);

        List<XmlBlock> blocks = XmlBlockExtractor.extract(payload);

        assertEquals(1, blocks.size());
        assertEquals(3, blocks.get(0).offset());
        assertEquals("OIR", blocks.get(0).document().getDocumentElement().getNodeName());
        assertTrue(blocks.get(0).xmlText().contains("<empty/>"));
    }

    @Test
    void extractsUtf16LeXml() {
        String xml = "<Olympus><child>value</child></Olympus>";
        byte[] payload = xml.getBytes(StandardCharsets.UTF_16LE);

        List<XmlBlock> blocks = XmlBlockExtractor.extract(payload);

        assertEquals(1, blocks.size());
        assertEquals(StandardCharsets.UTF_16LE, blocks.get(0).charset());
        assertEquals("Olympus", blocks.get(0).document().getDocumentElement().getNodeName());
    }

    @Test
    void extractsUtf16BeXml() {
        String xml = "<OME><child>value</child></OME>";
        byte[] payload = xml.getBytes(StandardCharsets.UTF_16BE);

        List<XmlBlock> blocks = XmlBlockExtractor.extract(payload);

        assertEquals(1, blocks.size());
        assertEquals(StandardCharsets.UTF_16BE, blocks.get(0).charset());
        assertEquals("OME", blocks.get(0).document().getDocumentElement().getNodeName());
    }

    @Test
    void ignoresInvalidXmlAndOverlappingStarts() {
        byte[] payload = "<?xml version=\"1.0\"?><OIR><broken></OIR><OIR><ok/></OIR>"
                .getBytes(StandardCharsets.UTF_8);

        List<XmlBlock> blocks = XmlBlockExtractor.extract(payload);

        assertEquals(1, blocks.size());
        assertEquals("OIR", blocks.get(0).document().getDocumentElement().getNodeName());
        assertTrue(blocks.get(0).xmlText().contains("<ok/>"));
    }
}
