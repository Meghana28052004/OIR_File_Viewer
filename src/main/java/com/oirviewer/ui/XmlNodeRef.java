package com.oirviewer.ui;

import com.oirviewer.model.XmlBlock;
import org.w3c.dom.Node;

final class XmlNodeRef {
    private final XmlBlock block;
    private final Node node;
    private final String label;

    XmlNodeRef(XmlBlock block, Node node, String label) {
        this.block = block;
        this.node = node;
        this.label = label;
    }

    XmlBlock block() {
        return block;
    }

    Node node() {
        return node;
    }

    @Override
    public String toString() {
        return label;
    }
}
