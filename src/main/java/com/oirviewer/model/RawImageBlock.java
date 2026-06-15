package com.oirviewer.model;

import javafx.scene.image.Image;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.List;

public class RawImageBlock extends ImageBlock {
    private final Path sourcePath;
    private final String frameId;
    private final String channelId;
    private final int bitDepth;
    private final List<RawChunk> chunks;
    private byte[] cachedPng;

    public RawImageBlock(String id, Path sourcePath, String frameId, String channelId, long offset,
                         int width, int height, int bitDepth, List<RawChunk> chunks) {
        super(id, BlockType.EMBEDDED_IMAGE, offset, chunks.stream().mapToLong(RawChunk::length).sum(),
                "Raw OIR channel image frameId=%s channelId=%s".formatted(frameId, channelId),
                ImageFormat.PNG, width, height, false, new byte[0]);
        this.sourcePath = sourcePath;
        this.frameId = frameId;
        this.channelId = channelId;
        this.bitDepth = bitDepth;
        this.chunks = List.copyOf(chunks);
    }

    public String frameId() {
        return frameId;
    }

    public String channelId() {
        return channelId;
    }

    @Override
    public byte[] bytes() {
        if (cachedPng == null) {
            cachedPng = renderPng();
        }
        return cachedPng;
    }

    @Override
    public Image toJavaFxImage() {
        return new Image(new ByteArrayInputStream(bytes()));
    }

    private byte[] renderPng() {
        int pixelCount = width() * height();
        byte[] raw = new byte[pixelCount * 2];
        int cursor = 0;
        try (RandomAccessFile input = new RandomAccessFile(sourcePath.toFile(), "r")) {
            for (RawChunk chunk : chunks) {
                input.seek(chunk.offset());
                int length = Math.min(chunk.length(), raw.length - cursor);
                input.readFully(raw, cursor, length);
                cursor += length;
                if (cursor >= raw.length) {
                    break;
                }
            }
            BufferedImage image = new BufferedImage(width(), height(), BufferedImage.TYPE_BYTE_GRAY);
            WritableRaster raster = image.getRaster();
            int maxValue = Math.max(1, (1 << Math.min(bitDepth, 15)) - 1);
            for (int i = 0; i < pixelCount; i++) {
                int lo = raw[i * 2] & 0xFF;
                int hi = raw[i * 2 + 1] & 0xFF;
                int value = (hi << 8) | lo;
                int gray = Math.max(0, Math.min(255, value * 255 / maxValue));
                raster.setSample(i % width(), i / width(), 0, gray);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to render raw OIR channel image " + id(), ex);
        }
    }

    public record RawChunk(long offset, int length) {
    }
}
