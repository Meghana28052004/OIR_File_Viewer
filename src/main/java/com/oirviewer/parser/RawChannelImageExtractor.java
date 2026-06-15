package com.oirviewer.parser;

import com.oirviewer.model.ImageBlock;
import com.oirviewer.model.RawImageBlock;
import com.oirviewer.model.XmlBlock;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RawChannelImageExtractor {
    private static final int SCAN_CHUNK = 8 * 1024 * 1024;
    private static final int SCAN_OVERLAP = 128;
    private static final int RAW_PART_SIZE = 0x76800;
    private static final int RAW_HEADER_SIZE = 7;
    private static final Pattern RAW_NAME = Pattern.compile("([A-Za-z][A-Za-z0-9]*\\d+_\\d+_\\d+)_([0-9a-fA-F-]{36})_(\\d+)");

    private RawChannelImageExtractor() {
    }

    public static List<ImageBlock> extractForChannel(Path path, long size, XmlBlock frameBlock, String channelId) throws IOException {
        Map<String, FrameChannel> metadata = collectMetadata(List.of(frameBlock));
        FrameChannel frameChannel = metadata.get(key(frameBlock.document().getDocumentElement().getAttribute("id"), channelId));
        if (frameChannel == null) {
            return List.of();
        }
        List<Part> parts = scanPartsNearFrame(path, size, frameChannel);
        int expectedBytes = frameChannel.width() * frameChannel.height() * 2;
        int actualBytes = parts.stream().mapToInt(Part::length).sum();
        if (actualBytes < expectedBytes) {
            return List.of();
        }
        List<RawImageBlock.RawChunk> chunks = parts.stream()
                .sorted(Comparator.comparingInt(Part::partIndex))
                .map(part -> new RawImageBlock.RawChunk(part.offset(), part.length()))
                .toList();
        long firstOffset = chunks.isEmpty() ? 0 : chunks.get(0).offset();
        return List.of(new RawImageBlock(
                "RAW-%s-%s".formatted(frameChannel.frameId(), frameChannel.channelId()).replaceAll("[^A-Za-z0-9._-]", "_"),
                path,
                frameChannel.frameId(),
                frameChannel.channelId(),
                firstOffset,
                frameChannel.width(),
                frameChannel.height(),
                frameChannel.bitDepth(),
                chunks
        ));
    }

    static List<ImageBlock> extract(Path path, long size, List<XmlBlock> xmlBlocks) throws IOException {
        Map<String, FrameChannel> metadata = collectMetadata(xmlBlocks);
        if (metadata.isEmpty()) {
            return List.of();
        }
        Map<String, List<Part>> parts = scanParts(path, size, metadata);
        List<ImageBlock> result = new ArrayList<>();
        int index = 1;
        for (Map.Entry<String, List<Part>> entry : parts.entrySet()) {
            FrameChannel frameChannel = metadata.get(entry.getKey());
            if (frameChannel == null) {
                continue;
            }
            int expectedBytes = frameChannel.width() * frameChannel.height() * 2;
            int actualBytes = entry.getValue().stream().mapToInt(Part::length).sum();
            if (actualBytes < expectedBytes) {
                continue;
            }
            List<RawImageBlock.RawChunk> chunks = entry.getValue().stream()
                    .sorted(Comparator.comparingInt(Part::partIndex))
                    .map(part -> new RawImageBlock.RawChunk(part.offset(), part.length()))
                    .toList();
            long firstOffset = chunks.isEmpty() ? 0 : chunks.get(0).offset();
            result.add(new RawImageBlock(
                    "RAW-%04d".formatted(index++),
                    path,
                    frameChannel.frameId(),
                    frameChannel.channelId(),
                    firstOffset,
                    frameChannel.width(),
                    frameChannel.height(),
                    frameChannel.bitDepth(),
                    chunks
            ));
        }
        return result;
    }

    private static List<Part> scanPartsNearFrame(Path path, long size, FrameChannel frameChannel) throws IOException {
        int expectedBytes = frameChannel.width() * frameChannel.height() * 2;
        int expectedParts = Math.max(1, (expectedBytes + RAW_PART_SIZE - 1) / RAW_PART_SIZE);
        long windowStart = Math.max(0, firstFrameMarkerOffset(path, size, frameChannel.frameId()));
        long windowLength = Math.min(size - windowStart, Math.max(16L * 1024 * 1024, expectedBytes * 16L));
        if (windowLength <= 0 || windowLength > Integer.MAX_VALUE) {
            windowLength = Math.min(size - windowStart, 64L * 1024 * 1024);
        }
        byte[] window = new byte[(int) windowLength];
        try (RandomAccessFile input = new RandomAccessFile(path.toFile(), "r")) {
            input.seek(windowStart);
            input.readFully(window);
        }
        List<Part> parts = new ArrayList<>();
        for (int partIndex = 0; partIndex < expectedParts; partIndex++) {
            byte[] name = "%s_%s_%d".formatted(frameChannel.frameId(), frameChannel.channelId(), partIndex)
                    .getBytes(StandardCharsets.ISO_8859_1);
            int relative = indexOf(window, name, 0);
            if (relative < 0) {
                continue;
            }
            int remaining = expectedBytes - partIndex * RAW_PART_SIZE;
            int partLength = Math.min(RAW_PART_SIZE, remaining);
            long dataOffset = windowStart + relative + name.length + 1L + RAW_HEADER_SIZE;
            if (dataOffset + partLength <= size) {
                parts.add(new Part(partIndex, dataOffset, partLength));
            }
        }
        return parts;
    }

    private static long firstFrameMarkerOffset(Path path, long size, String frameId) throws IOException {
        byte[] marker = ("<lsmframe:frameProperties").getBytes(StandardCharsets.ISO_8859_1);
        byte[] idNeedle = ("id=\"" + frameId + "\"").getBytes(StandardCharsets.ISO_8859_1);
        byte[] carry = new byte[0];
        long position = 0;
        try (RandomAccessFile input = new RandomAccessFile(path.toFile(), "r")) {
            while (position < size) {
                int readLength = (int) Math.min(SCAN_CHUNK, size - position);
                byte[] bytes = new byte[carry.length + readLength];
                System.arraycopy(carry, 0, bytes, 0, carry.length);
                input.seek(position);
                input.readFully(bytes, carry.length, readLength);
                int idAt = indexOf(bytes, idNeedle, 0);
                if (idAt >= 0) {
                    int markerAt = lastIndexOf(bytes, marker, idAt);
                    if (markerAt >= 0) {
                        return position - carry.length + markerAt;
                    }
                    return Math.max(0, position - carry.length + idAt - 4096);
                }
                int carryLength = Math.min(4096, bytes.length);
                carry = new byte[carryLength];
                System.arraycopy(bytes, bytes.length - carryLength, carry, 0, carryLength);
                position += readLength;
            }
        }
        return 0;
    }

    private static int indexOf(byte[] data, byte[] needle, int start) {
        outer:
        for (int i = Math.max(0, start); i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static int lastIndexOf(byte[] data, byte[] needle, int before) {
        outer:
        for (int i = Math.min(before, data.length - needle.length); i >= 0; i--) {
            for (int j = 0; j < needle.length; j++) {
                if (data[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static Map<String, FrameChannel> collectMetadata(List<XmlBlock> xmlBlocks) {
        Map<String, FrameChannel> result = new LinkedHashMap<>();
        for (XmlBlock block : xmlBlocks) {
            Element root = block.document().getDocumentElement();
            if (!root.getNodeName().toLowerCase().contains("frameproperties")) {
                continue;
            }
            String frameId = root.getAttribute("id");
            if (frameId.isBlank()) {
                continue;
            }
            int width = firstIntByLocalName(root, "width").orElse(512);
            int height = firstIntByLocalName(root, "height").orElse(512);
            List<Element> channelDefinitions = new ArrayList<>();
            collectElementsContaining(root, "channelimagedefinition", channelDefinitions);
            for (Element channel : channelDefinitions) {
                String channelId = channel.getAttribute("channelId");
                if (channelId.isBlank()) {
                    continue;
                }
                int bitDepth = firstIntByLocalName(channel, "bitCounts")
                        .or(() -> firstIntByLocalName(root, "bitCounts"))
                        .orElse(16);
                result.put(key(frameId, channelId), new FrameChannel(frameId, channelId, width, height, bitDepth));
            }
        }
        return result;
    }

    private static Map<String, List<Part>> scanParts(Path path, long size, Map<String, FrameChannel> metadata) throws IOException {
        Map<String, List<Part>> parts = new HashMap<>();
        Set<Long> seenOffsets = new HashSet<>();
        byte[] carry = new byte[0];
        long position = 0;
        try (RandomAccessFile input = new RandomAccessFile(path.toFile(), "r")) {
            while (position < size) {
                int readLength = (int) Math.min(SCAN_CHUNK, size - position);
                byte[] bytes = new byte[carry.length + readLength];
                System.arraycopy(carry, 0, bytes, 0, carry.length);
                input.seek(position);
                input.readFully(bytes, carry.length, readLength);
                long baseOffset = position - carry.length;
                String text = new String(bytes, StandardCharsets.ISO_8859_1);
                Matcher matcher = RAW_NAME.matcher(text);
                while (matcher.find()) {
                    long nameOffset = baseOffset + matcher.start();
                    if (!seenOffsets.add(nameOffset)) {
                        continue;
                    }
                    String frameId = matcher.group(1);
                    String channelId = matcher.group(2);
                    int partIndex = Integer.parseInt(matcher.group(3));
                    FrameChannel frameChannel = metadata.get(key(frameId, channelId));
                    if (frameChannel == null) {
                        continue;
                    }
                    int expectedBytes = frameChannel.width() * frameChannel.height() * 2;
                    int remaining = expectedBytes - partIndex * RAW_PART_SIZE;
                    if (remaining <= 0) {
                        continue;
                    }
                    int partLength = Math.min(RAW_PART_SIZE, remaining);
                    long dataOffset = nameOffset + matcher.group().length() + 1L + RAW_HEADER_SIZE;
                    if (dataOffset + partLength <= size) {
                        parts.computeIfAbsent(key(frameId, channelId), ignored -> new ArrayList<>())
                                .add(new Part(partIndex, dataOffset, partLength));
                    }
                }
                int carryLength = Math.min(SCAN_OVERLAP, bytes.length);
                carry = new byte[carryLength];
                System.arraycopy(bytes, bytes.length - carryLength, carry, 0, carryLength);
                position += readLength;
            }
        }
        return parts;
    }

    private static Optional<Integer> firstIntByLocalName(Element root, String localName) {
        List<Element> elements = new ArrayList<>();
        collectElementsContaining(root, localName.toLowerCase(), elements);
        for (Element element : elements) {
            try {
                return Optional.of(Integer.parseInt(element.getTextContent().trim()));
            } catch (NumberFormatException ignored) {
                // Continue looking.
            }
        }
        return Optional.empty();
    }

    private static void collectElementsContaining(Node node, String name, List<Element> result) {
        if (node.getNodeType() == Node.ELEMENT_NODE
                && node.getNodeName().toLowerCase().contains(name.toLowerCase())) {
            result.add((Element) node);
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            collectElementsContaining(children.item(i), name, result);
        }
    }

    private static String key(String frameId, String channelId) {
        return frameId + "|" + channelId;
    }

    private record FrameChannel(String frameId, String channelId, int width, int height, int bitDepth) {
    }

    private record Part(int partIndex, long offset, int length) {
    }
}
