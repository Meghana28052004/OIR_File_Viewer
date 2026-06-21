package com.oirviewer.model;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public class OirFile {
    private final Path path;
    private final long size;
    private final List<BinaryBlock> sections = new ArrayList<>();
    private final List<XmlBlock> xmlBlocks = new ArrayList<>();
    private final List<ImageBlock> imageBlocks = new ArrayList<>();
    private final List<String> validationMessages = new ArrayList<>();

    public OirFile(Path path, long size) {
        this.path = path;
        this.size = size;
    }

    public Path path() {
        return path;
    }

    public long size() {
        return size;
    }

    public List<BinaryBlock> sections() {
        return sections;
    }

    public List<XmlBlock> xmlBlocks() {
        return xmlBlocks;
    }

    public List<ImageBlock> imageBlocks() {
        return imageBlocks;
    }

    public List<String> validationMessages() {
        return validationMessages;
    }

    public Optional<ImageBlock> thumbnail() {
        return imageBlocks.stream()
                .filter(ImageBlock::thumbnailCandidate)
                .min(Comparator.comparingLong(ImageBlock::length));
    }
}
