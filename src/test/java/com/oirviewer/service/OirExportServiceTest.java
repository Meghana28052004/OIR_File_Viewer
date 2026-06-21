package com.oirviewer.service;

import com.oirviewer.model.OirFile;
import com.oirviewer.model.XmlBlock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OirExportServiceTest {
    @TempDir
    Path tempDir;

    @Test
    void exportModifiedPatchesOnlyXmlBlockAllocation() throws Exception {
        Path original = tempDir.resolve("sample.oir");
        byte[] bytes = new byte[300];
        Arrays.fill(bytes, (byte) '#');
        Files.write(original, bytes);

        Document document = document("<root><value>old</value></root>");
        Element value = (Element) document.getElementsByTagName("value").item(0);
        value.setTextContent("new");

        OirFile file = new OirFile(original, bytes.length);
        file.xmlBlocks().add(new XmlBlock("XML-01", 64, 180, "XML metadata",
                StandardCharsets.UTF_8, "<root><value>old</value></root>", document));

        Path exported = tempDir.resolve("exported.oir");
        new OirExportService(new XmlMetadataService()).exportModified(file, exported);

        byte[] result = Files.readAllBytes(exported);
        assertArrayEquals(Arrays.copyOfRange(bytes, 0, 64), Arrays.copyOfRange(result, 0, 64));
        assertArrayEquals(Arrays.copyOfRange(bytes, 244, 300), Arrays.copyOfRange(result, 244, 300));
        String patchedXmlArea = new String(result, 64, 180, StandardCharsets.UTF_8);
        assertTrue(patchedXmlArea.contains("<value>new</value>"));
    }

    @Test
    void exportModifiedRejectsXmlThatOutgrowsOriginalAllocation() throws Exception {
        Path original = tempDir.resolve("small.oir");
        Files.write(original, new byte[50]);
        Document document = document("<root><value>this text is much longer than the allocation</value></root>");
        OirFile file = new OirFile(original, 50);
        file.xmlBlocks().add(new XmlBlock("XML-01", 0, 10, "XML metadata",
                StandardCharsets.UTF_8, "<root/>", document));

        assertThrows(java.io.IOException.class,
                () -> new OirExportService(new XmlMetadataService()).exportModified(file, tempDir.resolve("out.oir")));
    }

    private Document document(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return factory.newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
    }
}
