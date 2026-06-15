
package com.oirviewer.model;

public class BinaryBlock {
    private final String id;
    private final BlockType type;
    private final long offset;
    private final long length;
    private final String description;

    public BinaryBlock(String id, BlockType type, long offset, long length, String description) {
        this.id = id;
        this.type = type;
        this.offset = offset;
        this.length = length;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public BlockType type() {
        return type;
    }

    public long offset() {
        return offset;
    }

    public long length() {
        return length;
    }

    public long endExclusive() {
        return offset + length;
    }

    public String description() {
        return description;
    }

    @Override
    public String toString() {
        return "%s @ 0x%X (%d bytes)".formatted(description, offset, length);
    }
}