package com.oirviewer.model;

import javafx.scene.image.Image;

public class ImageBlock extends BinaryBlock {
    private final ImageFormat format;
    private final int width;
    private final int height;
    private final boolean thumbnailCandidate;
    private final byte[] bytes;

    public ImageBlock(String id, BlockType type, long offset, long length, String description,
                      ImageFormat format, int width, int height, boolean thumbnailCandidate, byte[] bytes) {
        super(id, type, offset, length, description);
        this.format = format;
        this.width = width;
        this.height = height;
        this.thumbnailCandidate = thumbnailCandidate;
        this.bytes = bytes;
    }

    public ImageFormat format() {
        return format;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public boolean thumbnailCandidate() {
        return thumbnailCandidate;
    }

    public byte[] bytes() {
        return bytes;
    }

    public Image toJavaFxImage() {
        return new Image(new java.io.ByteArrayInputStream(bytes));
    }

    @Override
    public String toString() {
        String size = width > 0 && height > 0 ? " %dx%d".formatted(width, height) : "";
        return "%s%s @ 0x%X".formatted(format, size, offset());
    }
}
