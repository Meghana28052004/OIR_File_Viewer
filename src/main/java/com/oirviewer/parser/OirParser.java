package com.oirviewer.parser;

import com.oirviewer.model.BinaryBlock;
import com.oirviewer.model.BlockType;
import com.oirviewer.model.ImageBlock;
import com.oirviewer.model.ImageFormat;
import com.oirviewer.model.OirFile;
import com.oirviewer.model.XmlBlock;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

public class OirParser {
    private static final int HEADER_SCAN_SIZE = 1024 * 1024;
    private static final int CHUNK_SIZE = 32 * 1024 * 1024;
    private static final int CHUNK_OVERLAP = 2 * 1024 * 1024;

    public OirFile parse(Path path, Consumer<String> log) throws ParseException {
        try {
            if (!Files.isRegularFile(path)) {
                throw new ParseException("Selected path is not a file.");
            }
            long size = Files.size(path);
            if (size <= 0) {
                throw new ParseException("File is empty.");
            }

            log.accept("Scanning %s (%d bytes) in bounded chunks.".formatted(path.getFileName(), size));
            OirFile oirFile = new OirFile(path, size);
            byte[] header = readHeader(path, size);
            validate(path, header, oirFile);

            List<XmlBlock> xmlBlocks = extractXmlBlocks(path, size, log);
            oirFile.xmlBlocks().addAll(xmlBlocks);
            xmlBlocks.forEach(block -> log.accept("XML block found: %s.".formatted(block)));

            List<ImageBlock> imageBlocks = extractImageBlocks(path, size, log);
            oirFile.imageBlocks().addAll(imageBlocks);
            imageBlocks.forEach(block -> log.accept("Image block found: %s.".formatted(block)));
            if (xmlBlocks.isEmpty()) {
                oirFile.validationMessages().add("No XML metadata blocks were discovered.");
            }
            if (imageBlocks.isEmpty()) {
                oirFile.validationMessages().add("No standard embedded PNG/JPEG/GIF/BMP/TIFF image streams were discovered.");
            }

            mapSections(size, header, oirFile);
            log.accept("Mapped %d file sections/blocks.".formatted(oirFile.sections().size()));
            return oirFile;
        } catch (IOException ex) {
            throw new ParseException("Unable to read OIR file.", ex);
        }
    }

    private static byte[] readHeader(Path path, long size) throws IOException {
        int length = (int) Math.min(size, HEADER_SCAN_SIZE);
        byte[] header = new byte[length];
        try (RandomAccessFile input = new RandomAccessFile(path.toFile(), "r")) {
            input.readFully(header);
        }
        return header;
    }

    private static List<XmlBlock> extractXmlBlocks(Path path, long size, Consumer<String> log) throws IOException {
        List<XmlBlock> result = new ArrayList<>();
        Set<Long> offsets = new HashSet<>();
        long position = 0;
        int index = 1;
        try (FileChannel channel = FileChannel.open(path)) {
            while (position < size) {
                byte[] chunk = readChunk(channel, position, size);
                long primaryEnd = Math.min(size, position + CHUNK_SIZE);
                for (XmlBlock block : XmlBlockExtractor.extract(chunk)) {
                    long absoluteOffset = position + block.offset();
                    if (absoluteOffset >= primaryEnd && primaryEnd < size) {
                        continue;
                    }
                    if (offsets.add(absoluteOffset)) {
                        result.add(new XmlBlock(
                                "XML-%02d".formatted(index++),
                                absoluteOffset,
                                block.length(),
                                block.description(),
                                block.charset(),
                                block.xmlText(),
                                block.document()
                        ));
                    }
                }
                log.accept("Scanned XML chunk at 0x%X.".formatted(position));
                position += CHUNK_SIZE;
            }
        }
        result.sort(Comparator.comparingLong(XmlBlock::offset));
        return result;
    }

    private static List<ImageBlock> extractImageBlocks(Path path, long size, Consumer<String> log) throws IOException {
        List<ImageBlock> result = new ArrayList<>();
        Set<Long> offsets = new HashSet<>();
        long position = 0;
        int index = 1;
        try (FileChannel channel = FileChannel.open(path)) {
            while (position < size) {
                byte[] chunk = readChunk(channel, position, size);
                long primaryEnd = Math.min(size, position + CHUNK_SIZE);
                for (ImageBlock block : ImageBlockExtractor.extract(chunk)) {
                    long absoluteOffset = position + block.offset();
                    if (absoluteOffset >= primaryEnd && primaryEnd < size) {
                        continue;
                    }
                    if (offsets.add(absoluteOffset)) {
                        result.add(copyImageBlock(block, "IMG-%02d".formatted(index++), absoluteOffset));
                    }
                }
                log.accept("Scanned image chunk at 0x%X.".formatted(position));
                position += CHUNK_SIZE;
            }
        }
        result.sort(Comparator.comparingLong(ImageBlock::offset));
        return result;
    }

    private static byte[] readChunk(FileChannel channel, long position, long size) throws IOException {
        int length = (int) Math.min((long) CHUNK_SIZE + CHUNK_OVERLAP, size - position);
        byte[] chunk = new byte[length];
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(chunk);
        channel.position(position);
        while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
            // Keep reading until this bounded chunk is full or EOF is reached.
        }
        return buffer.position() == chunk.length ? chunk : java.util.Arrays.copyOf(chunk, buffer.position());
    }

    private static ImageBlock copyImageBlock(ImageBlock block, String id, long absoluteOffset) {
        ImageFormat format = block.format();
        return new ImageBlock(
                id,
                block.type(),
                absoluteOffset,
                block.length(),
                block.description(),
                format,
                block.width(),
                block.height(),
                block.thumbnailCandidate(),
                block.bytes()
        );
    }

    private static void validate(Path path, byte[] data, OirFile file) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".oir")) {
            file.validationMessages().add("Warning: file extension is not .oir.");
        }
        boolean headerEvidence = containsAscii(data, "OIR", 0, Math.min(data.length, 1024 * 1024))
                || containsAscii(data, "OLYMPUS", 0, Math.min(data.length, 1024 * 1024))
                || containsAscii(data, "Olympus", 0, Math.min(data.length, 1024 * 1024));
        if (headerEvidence) {
            file.validationMessages().add("OIR/Olympus signature evidence found in binary header region.");
        } else {
            file.validationMessages().add("No OIR/Olympus signature found in the first 1 MB; continuing with manual block discovery.");
        }
    }

    private static void mapSections(long fileSize, byte[] header, OirFile file) {
        List<BinaryBlock> discovered = new ArrayList<>();
        discovered.add(new BinaryBlock("HDR-01", BlockType.FILE_HEADER, 0, Math.min(512, fileSize), "File header / preamble"));
        discovered.addAll(file.xmlBlocks());
        discovered.addAll(file.imageBlocks());
        addMarkers(header, discovered);

        discovered.sort(Comparator.comparingLong(BinaryBlock::offset).thenComparingLong(BinaryBlock::length));
        List<BinaryBlock> coveringBlocks = new ArrayList<>();
        for (BinaryBlock block : discovered) {
            if (block.length() <= 0) {
                continue;
            }
            if (block.type() == BlockType.OIR_MARKER) {
                continue;
            }
            if (coveringBlocks.isEmpty() || block.offset() >= coveringBlocks.get(coveringBlocks.size() - 1).endExclusive()) {
                coveringBlocks.add(block);
            }
        }

        List<BinaryBlock> mapped = new ArrayList<>(discovered);
        long cursor = 0;
        int unknownIndex = 1;
        for (BinaryBlock block : coveringBlocks) {
            if (block.offset() > cursor) {
                mapped.add(new BinaryBlock(
                        "UNK-%02d".formatted(unknownIndex++),
                        BlockType.UNKNOWN,
                        cursor,
                        block.offset() - cursor,
                        "Unclassified binary region"
                ));
            }
            cursor = Math.max(cursor, block.endExclusive());
        }
        if (cursor < fileSize) {
            mapped.add(new BinaryBlock(
                    "UNK-%02d".formatted(unknownIndex),
                    BlockType.UNKNOWN,
                    cursor,
                    fileSize - cursor,
                    "Unclassified binary region"
            ));
        }
        mapped.sort(Comparator.comparingLong(BinaryBlock::offset).thenComparingLong(BinaryBlock::length));
        file.sections().addAll(mapped);
    }

    private static void addMarkers(byte[] data, List<BinaryBlock> blocks) {
        addMarker(data, blocks, "OIR");
        addMarker(data, blocks, "OLYMPUS");
        addMarker(data, blocks, "Olympus");
    }

    private static void addMarker(byte[] data, List<BinaryBlock> blocks, String marker) {
        byte[] pattern = marker.getBytes(StandardCharsets.US_ASCII);
        int limit = Math.min(data.length - pattern.length, 1024 * 1024);
        for (int i = 0; i <= limit; i++) {
            boolean found = true;
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    found = false;
                    break;
                }
            }
            if (found) {
                blocks.add(new BinaryBlock(
                        "MRK-%s-%X".formatted(marker.toUpperCase(Locale.ROOT), i),
                        BlockType.OIR_MARKER,
                        i,
                        pattern.length,
                        "Binary marker: " + marker
                ));
            }
        }
    }

    private static boolean containsAscii(byte[] data, String token, int start, int end) {
        byte[] pattern = token.getBytes(StandardCharsets.US_ASCII);
        for (int i = start; i <= end - pattern.length; i++) {
            boolean found = true;
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    found = false;
                    break;
                }
            }
            if (found) {
                return true;
            }
        }
        return false;
    }
}
