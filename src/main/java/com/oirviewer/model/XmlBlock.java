package com.oirviewer.model;

import org.w3c.dom.Document;

import java.nio.charset.Charset;

public class XmlBlock extends BinaryBlock {
    private final Charset charset;
    private final Document document;
    private String xmlText;

    public XmlBlock(String id, long offset, long length, String description, Charset charset, String xmlText, Document document) {
        super(id, BlockType.XML_METADATA, offset, length, description);
        this.charset = charset;
        this.xmlText = xmlText;
        this.document = document;
    }

    public Charset charset() {
        return charset;
    }

    public String xmlText() {
        return xmlText;
    }

    public void setXmlText(String xmlText) {
        this.xmlText = xmlText;
    }

    public Document document() {
        return document;
    }
}
