package com.oirviewer.service;

import com.oirviewer.model.OirFile;
import com.oirviewer.model.XmlBlock;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;

public class OirExportService {
    private final XmlMetadataService xmlMetadataService;

    public OirExportService(XmlMetadataService xmlMetadataService) {
        this.xmlMetadataService = xmlMetadataService;
    }

    public void exportModified(OirFile file, Path outputPath) throws IOException {
        Files.copy(file.path(), outputPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        try (RandomAccessFile output = new RandomAccessFile(outputPath.toFile(), "rw")) {
        for (XmlBlock block : file.xmlBlocks()) {
            String xml = xmlMetadataService.serialize(block.document());
            byte[] encoded = xml.getBytes(block.charset());
            if (encoded.length > block.length()) {
                throw new IOException("XML block %s grew to %d bytes, but the original allocation is %d bytes. "
                        .formatted(block.id(), encoded.length, block.length())
                        + "Export stopped to preserve the original OIR binary layout.");
            }
            byte[] replacement = padding(block.charset(), Math.toIntExact(block.length()));
            System.arraycopy(encoded, 0, replacement, 0, encoded.length);
                output.seek(block.offset());
                output.write(replacement);
            block.setXmlText(xml);
        }
        }
    }

    private static byte[] padding(Charset charset, int length) {
        byte[] singleSpace = " ".getBytes(charset);
        byte[] bytes = new byte[length];
        if (singleSpace.length == 0) {
            Arrays.fill(bytes, (byte) ' ');
            return bytes;
        }
        for (int i = 0; i < bytes.length; i += singleSpace.length) {
            for (int j = 0; j < singleSpace.length && i + j < bytes.length; j++) {
                bytes[i + j] = singleSpace[j];
            }
        }
        return bytes;
    }
}
