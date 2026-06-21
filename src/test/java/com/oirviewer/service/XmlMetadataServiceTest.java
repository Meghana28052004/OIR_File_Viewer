package com.oirviewer.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XmlMetadataServiceTest {
    private final XmlMetadataService service = new XmlMetadataService();

    @TempDir
    Path tempDir;

    @Test
    void addChildElementUpdatesDocumentAndGeneratedXsdListsNewTag() throws Exception {
        Document document = document("<root><metadata/></root>");
        Element metadata = (Element) document.getElementsByTagName("metadata").item(0);

        service.addChildElement(document, metadata, "newTag", "new value");
        Path schema = service.generatePermissiveSchema(document, tempDir.resolve("schema.xsd"));

        assertEquals("new value", document.getElementsByTagName("newTag").item(0).getTextContent());
        String xsd = Files.readString(schema);
        assertTrue(xsd.contains("name=\"newTag\""));
        assertTrue(xsd.contains("path=\"/root/metadata/newTag\""));
        assertTrue(service.validate(document, schema).startsWith("XML is valid"));
    }

    @Test
    void removeElementUpdatesDocumentAndRegeneratedXsdNoLongerListsTag() throws Exception {
        Document document = document("<root><metadata><oldTag>remove me</oldTag></metadata></root>");
        Element oldTag = (Element) document.getElementsByTagName("oldTag").item(0);

        service.removeElement(oldTag);
        Path schema = service.generatePermissiveSchema(document, tempDir.resolve("schema.xsd"));

        assertEquals(0, document.getElementsByTagName("oldTag").getLength());
        assertFalse(Files.readString(schema).contains("name=\"oldTag\""));
        assertTrue(service.validate(document, schema).startsWith("XML is valid"));
    }

    @Test
    void updateTextValueReplacesLeafText() throws Exception {
        Document document = document("<root><value>old</value></root>");
        Element value = (Element) document.getElementsByTagName("value").item(0);

        service.updateTextValue(value, "new");

        assertEquals("new", value.getTextContent());
    }

    @Test
    void removeDetachedElementThrowsBecauseItHasNoParent() throws Exception {
        Document document = document("<root/>");
        Element detached = document.createElement("detached");

        assertThrows(IllegalArgumentException.class,
                () -> service.removeElement(detached));
    }

    @Test
    void validateReportsInvalidSchemaPath() throws Exception {
        Document document = document("<root/>");

        String result = service.validate(document, tempDir.resolve("missing.xsd"));

        assertFalse(result.startsWith("XML is valid"));
    }

    private Document document(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setNamespaceAware(true);
        return factory.newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
    }
}
