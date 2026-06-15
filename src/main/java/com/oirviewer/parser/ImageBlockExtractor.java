package com.oirviewer.parser;

import com.oirviewer.model.BlockType;
import com.oirviewer.model.ImageBlock;
import com.oirviewer.model.ImageFormat;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class ImageBlockExtractor {
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private ImageBlockExtractor() {
    }

    static List<ImageBlock> extract(byte[] data) {
        List<ImageBlock> candidates = new ArrayList<>();
        for (int i = 0; i < data.length - 12; i++) {
            ImageCandidate candidate = null;
            if (matches(data, i, PNG)) {
                candidate = readPng(data, i);
            } else if (isJpegStart(data, i)) {
                candidate = readJpeg(data, i);
            } else if (isGifStart(data, i)) {
                candidate = readGif(data, i);
            } else if (isBmpStart(data, i)) {
                candidate = readBmp(data, i);
            } else if (isTiffStart(data, i)) {
                candidate = readTiff(data, i);
            }

            if (candidate != null && candidate.length() > 8 && i + candidate.length() <= data.length) {
                byte[] imageBytes = new byte[candidate.length()];
                System.arraycopy(data, i, imageBytes, 0, candidate.length());
                Dimensions dimensions = readDimensions(imageBytes);
                boolean thumbnail = dimensions.width() > 0
                        && dimensions.height() > 0
                        && dimensions.width() <= 512
                        && dimensions.height() <= 512;
                candidates.add(new ImageBlock(
                        "IMG-%02d".formatted(candidates.size() + 1),
                        thumbnail ? BlockType.THUMBNAIL : BlockType.EMBEDDED_IMAGE,
                        i,
                        candidate.length(),
                        "%s image".formatted(candidate.format()),
                        candidate.format(),
                        dimensions.width(),
                        dimensions.height(),
                        thumbnail,
                        imageBytes
                ));
                i += Math.max(0, candidate.length() - 1);
            }
        }
        return removeOverlaps(candidates);
    }

    private static List<ImageBlock> removeOverlaps(List<ImageBlock> candidates) {
        candidates.sort(Comparator.comparingLong(ImageBlock::offset).thenComparing(Comparator.comparingLong(ImageBlock::length).reversed()));
        List<ImageBlock> result = new ArrayList<>();
        long occupiedEnd = -1;
        for (ImageBlock candidate : candidates) {
            if (candidate.offset() >= occupiedEnd) {
                result.add(candidate);
                occupiedEnd = candidate.endExclusive();
            }
        }
        return result;
    }

    private static ImageCandidate readPng(byte[] data, int offset) {
        int cursor = offset + PNG.length;
        while (cursor + 12 <= data.length) {
            long chunkLength = readUInt32BE(data, cursor);
            if (chunkLength < 0 || chunkLength > Integer.MAX_VALUE - 12) {
                return null;
            }
            String type = new String(data, cursor + 4, 4, java.nio.charset.StandardCharsets.US_ASCII);
            cursor += 12 + (int) chunkLength;
            if ("IEND".equals(type)) {
                return new ImageCandidate(ImageFormat.PNG, cursor - offset);
            }
        }
        return null;
    }

    private static ImageCandidate readJpeg(byte[] data, int offset) {
        for (int i = offset + 2; i < data.length - 1; i++) {
            if ((data[i] & 0xFF) == 0xFF && (data[i + 1] & 0xFF) == 0xD9) {
                return new ImageCandidate(ImageFormat.JPEG, i + 2 - offset);
            }
        }
        return null;
    }

    private static ImageCandidate readGif(byte[] data, int offset) {
        for (int i = offset + 13; i < data.length; i++) {
            if ((data[i] & 0xFF) == 0x3B) {
                return new ImageCandidate(ImageFormat.GIF, i + 1 - offset);
            }
        }
        return null;
    }

    private static ImageCandidate readBmp(byte[] data, int offset) {
        if (offset + 6 > data.length) {
            return null;
        }
        long size = readUInt32LE(data, offset + 2);
        if (size >= 14 && size <= data.length - offset) {
            return new ImageCandidate(ImageFormat.BMP, (int) size);
        }
        return null;
    }

    private static ImageCandidate readTiff(byte[] data, int offset) {
        boolean little = data[offset] == 'I';
        long firstIfd = readUInt32(data, offset + 4, little);
        if (firstIfd <= 0 || firstIfd > data.length - offset - 2) {
            return null;
        }
        long maxEnd = offset + 8;
        long ifdOffset = firstIfd;
        int ifdCount = 0;
        while (ifdOffset > 0 && ifdOffset < data.length - offset - 2 && ifdCount++ < 64) {
            int absolute = offset + (int) ifdOffset;
            int entries = readUInt16(data, absolute, little);
            long tableEnd = absolute + 2L + entries * 12L + 4L;
            if (entries < 0 || tableEnd > data.length) {
                return null;
            }
            maxEnd = Math.max(maxEnd, tableEnd);
            for (int e = 0; e < entries; e++) {
                int entry = absolute + 2 + e * 12;
                int tag = readUInt16(data, entry, little);
                long count = readUInt32(data, entry + 4, little);
                long value = readUInt32(data, entry + 8, little);
                if ((tag == 273 || tag == 279 || tag == 324 || tag == 325) && count > 0) {
                    maxEnd = Math.max(maxEnd, offset + value + count * 8);
                }
            }
            ifdOffset = readUInt32(data, absolute + 2 + entries * 12, little);
        }
        long length = Math.min(maxEnd - offset, data.length - offset);
        if (length >= 8 && length <= Integer.MAX_VALUE) {
            return new ImageCandidate(ImageFormat.TIFF, (int) length);
        }
        return null;
    }
    
    private static Dimensions readDimensions(byte[] imageBytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(imageBytes));
            if (image != null) {
                return new Dimensions(image.getWidth(), image.getHeight());
            }
        } catch (Exception ignored) {
            // Unsupported embedded image formats are still extracted as binary image blocks.
        }
        return new Dimensions(-1, -1);
    }

    private static boolean matches(byte[] data, int offset, byte[] pattern) {
        if (offset + pattern.length > data.length) {
            return false;
        }
        for (int i = 0; i < pattern.length; i++) {
            if (data[offset + i] != pattern[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isJpegStart(byte[] data, int offset) {
        return offset + 2 < data.length
                && (data[offset] & 0xFF) == 0xFF
                && (data[offset + 1] & 0xFF) == 0xD8
                && (data[offset + 2] & 0xFF) == 0xFF;
    }

    private static boolean isGifStart(byte[] data, int offset) {
        return offset + 6 < data.length
                && data[offset] == 'G'
                && data[offset + 1] == 'I'
                && data[offset + 2] == 'F'
                && data[offset + 3] == '8';
    }

    private static boolean isBmpStart(byte[] data, int offset) {
        return offset + 14 < data.length && data[offset] == 'B' && data[offset + 1] == 'M';
    }

    private static boolean isTiffStart(byte[] data, int offset) {
        return offset + 8 < data.length
                && ((data[offset] == 'I' && data[offset + 1] == 'I' && data[offset + 2] == 42 && data[offset + 3] == 0)
                || (data[offset] == 'M' && data[offset + 1] == 'M' && data[offset + 2] == 0 && data[offset + 3] == 42));
    }

    private static int readUInt16(byte[] data, int offset, boolean little) {
        if (little) {
            return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
        }
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static long readUInt32(byte[] data, int offset, boolean little) {
        return little ? readUInt32LE(data, offset) : readUInt32BE(data, offset);
    }

    private static long readUInt32LE(byte[] data, int offset) {
        return ((long) data[offset] & 0xFF)
                | (((long) data[offset + 1] & 0xFF) << 8)
                | (((long) data[offset + 2] & 0xFF) << 16)
                | (((long) data[offset + 3] & 0xFF) << 24);
    }

    private static long readUInt32BE(byte[] data, int offset) {
        return (((long) data[offset] & 0xFF) << 24)
                | (((long) data[offset + 1] & 0xFF) << 16)
                | (((long) data[offset + 2] & 0xFF) << 8)
                | ((long) data[offset + 3] & 0xFF);
    }

    private record ImageCandidate(ImageFormat format, int length) {
    }

    private record Dimensions(int width, int height) {
    }
}
