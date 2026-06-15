package com.oirviewer.parser;

import com.oirviewer.model.XmlBlock;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

final class XmlBlockExtractor {
    private static final int MAX_XML_SCAN_BYTES = 64 * 1024 * 1024;

    private XmlBlockExtractor() {
    }

    static List<XmlBlock> extract(byte[] data) {
        Set<Integer> starts = new TreeSet<>();
        addAsciiStarts(data, starts, "<?xml");
        addAsciiStarts(data, starts, "<OME");
        addAsciiStarts(data, starts, "<Olympus");
        addAsciiStarts(data, starts, "<OIR");
        addAsciiStarts(data, starts, "<oir");
        addUtf16LeStarts(data, starts, "<?xml");
        addUtf16LeStarts(data, starts, "<OME");
        addUtf16LeStarts(data, starts, "<Olympus");
        addUtf16BeStarts(data, starts, "<?xml");
        addUtf16BeStarts(data, starts, "<OME");
        addUtf16BeStarts(data, starts, "<Olympus");

        List<XmlBlock> blocks = new ArrayList<>();
        int index = 1;
        int lastEnd = -1;
        for (int start : starts) {
            if (start < lastEnd) {
                continue;
            }
            ExtractedXml extracted = tryExtract(data, start);
            if (extracted == null) {
                continue;
            }
            Document document = parseDocument(extracted.text());
            if (document == null) {
                continue;
            }
            XmlBlock block = new XmlBlock(
                    "XML-%02d".formatted(index++),
                    start,
                    extracted.byteLength(),
                    "XML metadata (%s root)".formatted(document.getDocumentElement().getNodeName()),
                    extracted.charset(),
                    extracted.text(),
                    document
            );
            blocks.add(block);
            lastEnd = start + extracted.byteLength();
        }
        return blocks;
    }

    private static ExtractedXml tryExtract(byte[] data, int start) {
        Charset charset = detectCharset(data, start);
        int available = Math.min(data.length - start, MAX_XML_SCAN_BYTES);
        if (available <= 0) {
            return null;
        }
        String text = new String(data, start, available, charset);
        int charStart = text.indexOf('<');
        if (charStart < 0) {
            return null;
        }
        int charEnd = findXmlDocumentEnd(text, charStart);
        if (charEnd <= charStart) {
            return null;
        }
        String xml = text.substring(charStart, charEnd);
        int byteLength = xml.getBytes(charset).length;
        return new ExtractedXml(charset, xml, byteLength);
    }

    private static Charset detectCharset(byte[] data, int start) {
        if (start + 3 < data.length) {
            if ((data[start] & 0xFF) == 0xFF && (data[start + 1] & 0xFF) == 0xFE) {
                return StandardCharsets.UTF_16LE;
            }
            if ((data[start] & 0xFF) == 0xFE && (data[start + 1] & 0xFF) == 0xFF) {
                return StandardCharsets.UTF_16BE;
            }
            if (data[start] == '<' && data[start + 1] == 0) {
                return StandardCharsets.UTF_16LE;
            }
            if (data[start] == 0 && data[start + 1] == '<') {
                return StandardCharsets.UTF_16BE;
            }
        }
        return StandardCharsets.UTF_8;
    }   
    private static int findXmlDocumentEnd(String text, int position) {
        int rootStart = findRootStart(text, position);
        if (rootStart < 0) {
            return -1;
        }

        int depth = 0;
        int cursor = rootStart;
        while (cursor >= 0 && cursor < text.length()) {
            int tagStart = text.indexOf('<', cursor);
            if (tagStart < 0) {
                return -1;
            }
            if (text.startsWith("<!--", tagStart)) {
                cursor = skipUntil(text, tagStart + 4, "-->");
                continue;
            }
            if (text.startsWith("<![CDATA[", tagStart)) {
                cursor = skipUntil(text, tagStart + 9, "]]>");
                continue;
            }
            if (text.startsWith("<?", tagStart)) {
                cursor = skipUntil(text, tagStart + 2, "?>");
                continue;
            }
            if (text.startsWith("<!", tagStart)) {
                cursor = skipDeclaration(text, tagStart + 2);
                continue;
            }

            int tagEnd = findTagEnd(text, tagStart + 1);
            if (tagEnd < 0) {
                return -1;
            }
            boolean closing = tagStart + 1 < text.length() && text.charAt(tagStart + 1) == '/';
            boolean selfClosing = tagEnd > tagStart && text.charAt(tagEnd - 1) == '/';
            if (closing) {
                depth--;
                if (depth == 0) {
                    return tagEnd + 1;
                }
            } else if (!selfClosing) {
                depth++;
            } else if (depth == 0) {
                return tagEnd + 1;
            }
            cursor = tagEnd + 1;
        }
        return -1;
    }

    private static int findRootStart(String text, int position) {
        int cursor = position;
        while (cursor < text.length()) {
            while (cursor < text.length() && Character.isWhitespace(text.charAt(cursor))) {
                cursor++;
            }
            if (text.startsWith("<?", cursor)) {
                cursor = skipUntil(text, cursor + 2, "?>");
            } else if (text.startsWith("<!--", cursor)) {
                cursor = skipUntil(text, cursor + 4, "-->");
            } else if (text.startsWith("<!DOCTYPE", cursor) || text.startsWith("<!doctype", cursor)) {
                cursor = skipDeclaration(text, cursor + 2);
            } else if (cursor + 1 < text.length() && text.charAt(cursor) == '<' && isNameStart(text.charAt(cursor + 1))) {
                return cursor;
            } else {
                cursor++;
            }
            if (cursor < 0) {
                return -1;
            }
        }
        return -1;
    }

    private static int skipUntil(String text, int start, String token) {
        int end = text.indexOf(token, start);
        return end < 0 ? -1 : end + token.length();
    }

    private static int skipDeclaration(String text, int start) {
        int depth = 0;
        boolean quoted = false;
        char quote = 0;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == quote) {
                    quoted = false;
                }
            } else if (ch == '"' || ch == '\'') {
                quoted = true;
                quote = ch;
            } else if (ch == '[') {
                depth++;
            } else if (ch == ']') {
                depth = Math.max(0, depth - 1);
            } else if (ch == '>' && depth == 0) {
                return i + 1;
            }
        }
        return -1;
    }

    private static int findTagEnd(String text, int start) {
        boolean quoted = false;
        char quote = 0;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == quote) {
                    quoted = false;
                }
            } else if (ch == '"' || ch == '\'') {
                quoted = true;
                quote = ch;
            } else if (ch == '>') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isNameStart(char ch) {
        return Character.isLetter(ch) || ch == '_' || ch == ':';
    }

    private static Document parseDocument(String text) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            return builder.parse(new InputSource(new StringReader(text)));
        } catch (Exception ex) {
            return null;
        }
    }

    private static void addAsciiStarts(byte[] data, Set<Integer> starts, String token) {
        byte[] pattern = token.getBytes(StandardCharsets.US_ASCII);
        addPatternStarts(data, starts, pattern);
    }

    private static void addUtf16LeStarts(byte[] data, Set<Integer> starts, String token) {
        byte[] pattern = token.getBytes(StandardCharsets.UTF_16LE);
        addPatternStarts(data, starts, pattern);
    }

    private static void addUtf16BeStarts(byte[] data, Set<Integer> starts, String token) {
        byte[] pattern = token.getBytes(StandardCharsets.UTF_16BE);
        addPatternStarts(data, starts, pattern);
    }

    private static void addPatternStarts(byte[] data, Set<Integer> starts, byte[] pattern) {
        outer:
        for (int i = 0; i <= data.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            starts.add(i);
        }
    }

    private record ExtractedXml(Charset charset, String text, int byteLength) {
    }
}

 