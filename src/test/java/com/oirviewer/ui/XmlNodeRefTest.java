package com.oirviewer.ui;

import com.oirviewer.model.XmlBlock;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class XmlNodeRefTest {
    @Test
    void exposesBlockNodeAndLabel() throws Exception {
        Document document = document("<root><child>value</child></root>");
        XmlBlock block = new XmlBlock("XML-01", 7, 20, "xml",
                StandardCharsets.UTF_8, "<root/>", document);
        XmlNodeRef ref = new XmlNodeRef(block, document.getDocumentElement(), "Root Label");

        assertEquals(block, ref.block());
        assertEquals(document.getDocumentElement(), ref.node());
        assertEquals("Root Label", ref.toString());
    }

    private Document document(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        return factory.newDocumentBuilder()
                .parse(new org.xml.sax.InputSource(new java.io.StringReader(xml)));
    }
}
