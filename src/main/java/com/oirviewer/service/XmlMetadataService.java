package com.oirviewer.service;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

public class XmlMetadataService {
    public String serialize(Document document) {
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = factory.newTransformer();
            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
            transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
            StringWriter writer = new StringWriter();
            transformer.transform(new DOMSource(document), new StreamResult(writer));
            return writer.toString();
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to serialize XML metadata.", ex);
        }
    }

    public void updateTextValue(Node node, String value) {
        node.setTextContent(value);
    }

    public Element addChildElement(Document document, Element parent, String name, String value) {
        Element child = document.createElement(name);
        child.setTextContent(value == null ? "" : value);
        parent.appendChild(child);
        return child;
    }

    public void removeElement(Element element) {
        Node parent = element.getParentNode();
        if (parent == null) {
            throw new IllegalArgumentException("Cannot remove an XML element without a parent.");
        }
        parent.removeChild(element);
    }

    public String validate(Document document, Path xsdPath) {
        try {
            SchemaFactory schemaFactory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            Schema schema = schemaFactory.newSchema(xsdPath.toFile());
            Validator validator = schema.newValidator();
            String xml = serialize(document);
            validator.validate(new javax.xml.transform.sax.SAXSource(new InputSource(new StringReader(xml))));
            return "XML is valid against " + xsdPath.getFileName();
        } catch (SAXException ex) {
            return "XSD validation failed: " + ex.getMessage();
        } catch (Exception ex) {
            return "Unable to validate XML: " + ex.getMessage();
        }
    }

    public Path generatePermissiveSchema(Document document, Path outputPath) throws java.io.IOException {
        Element root = document.getDocumentElement();
        String namespace = root.getNamespaceURI();
        String localName = root.getLocalName() == null ? root.getNodeName() : root.getLocalName();
        StringBuilder schema = new StringBuilder();
        schema.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>").append(System.lineSeparator());
        schema.append("<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\"");
        schema.append(" xmlns:oirapp=\"urn:oirviewer:schema-info\"");
        if (namespace != null && !namespace.isBlank()) {
            schema.append(" targetNamespace=\"").append(escapeXml(namespace)).append("\"");
            schema.append(" xmlns:tns=\"").append(escapeXml(namespace)).append("\"");
            schema.append(" elementFormDefault=\"qualified\"");
            schema.append(" attributeFormDefault=\"unqualified\"");
        }
        schema.append(">").append(System.lineSeparator());
        appendKnownElementAnnotation(root, schema);
        schema.append("  <xs:element name=\"").append(escapeXml(localName)).append("\">").append(System.lineSeparator());
        schema.append("    <xs:complexType mixed=\"true\">").append(System.lineSeparator());
        schema.append("      <xs:sequence>").append(System.lineSeparator());
        schema.append("        <xs:any namespace=\"##any\" minOccurs=\"0\" maxOccurs=\"unbounded\" processContents=\"skip\"/>").append(System.lineSeparator());
        schema.append("      </xs:sequence>").append(System.lineSeparator());
        schema.append("      <xs:anyAttribute namespace=\"##any\" processContents=\"skip\"/>").append(System.lineSeparator());
        schema.append("    </xs:complexType>").append(System.lineSeparator());
        schema.append("  </xs:element>").append(System.lineSeparator());
        schema.append("</xs:schema>").append(System.lineSeparator());

        Files.createDirectories(outputPath.getParent());
        Files.writeString(outputPath, schema.toString(), StandardCharsets.UTF_8);
        return outputPath;
    }

    private void appendKnownElementAnnotation(Element root, StringBuilder schema) {
        Set<String> elementPaths = new LinkedHashSet<>();
        collectElementPaths(root, "/" + root.getNodeName(), elementPaths);
        schema.append("  <xs:annotation>").append(System.lineSeparator());
        schema.append("    <xs:documentation>")
                .append("Generated from the current OIR XML metadata. ")
                .append("The oirapp:metadataElement entries mirror tags currently present in the edited OIR XML.")
                .append("</xs:documentation>").append(System.lineSeparator());
        schema.append("    <xs:appinfo>").append(System.lineSeparator());
        for (String path : elementPaths) {
            String name = path.substring(path.lastIndexOf('/') + 1);
            schema.append("      <oirapp:metadataElement name=\"")
                    .append(escapeXml(name))
                    .append("\" path=\"")
                    .append(escapeXml(path))
                    .append("\"/>")
                    .append(System.lineSeparator());
        }
        schema.append("    </xs:appinfo>").append(System.lineSeparator());
        schema.append("  </xs:annotation>").append(System.lineSeparator());
    }

    private void collectElementPaths(Node node, String path, Set<String> elementPaths) {
        if (node.getNodeType() == Node.ELEMENT_NODE) {
            elementPaths.add(path);
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                collectElementPaths(child, path + "/" + child.getNodeName(), elementPaths);
            }
        }
    }

    private String escapeXml(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }
}
