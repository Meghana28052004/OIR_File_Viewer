package com.oirviewer.parser;

import com.oirviewer.model.BlockType;
import com.oirviewer.model.ImageBlock;
import com.oirviewer.model.ImageFormat;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImageBlockExtractorTest {
    @Test
    void extractsPngAndMarksSmallImageAsThumbnail() throws Exception {
        byte[] png = imageBytes("png", 2, 2);
        byte[] payload = withPadding(png, 5, 7);

        List<ImageBlock> blocks = ImageBlockExtractor.extract(payload);

        assertEquals(1, blocks.size());
        ImageBlock block = blocks.get(0);
        assertEquals(ImageFormat.PNG, block.format());
        assertEquals(BlockType.THUMBNAIL, block.type());
        assertEquals(5, block.offset());
        assertEquals(2, block.width());
        assertEquals(2, block.height());
        assertTrue(block.thumbnailCandidate());
    }

    @Test
    void extractsJpegGifAndBmpCandidates() throws Exception {
        byte[] jpeg = imageBytes("jpg", 3, 2);
        byte[] gif = imageBytes("gif", 2, 3);
        byte[] bmp = bmpBytes(2, 2);
        byte[] payload = concatenate(new byte[]{0, 1}, jpeg, new byte[]{2, 3, 4}, gif, new byte[]{5}, bmp);

        List<ImageBlock> blocks = ImageBlockExtractor.extract(payload);

        assertEquals(3, blocks.size());
        assertEquals(ImageFormat.JPEG, blocks.get(0).format());
        assertEquals(ImageFormat.GIF, blocks.get(1).format());
        assertEquals(ImageFormat.BMP, blocks.get(2).format());
    }

    @Test
    void ignoresInvalidImageSignatures() {
        byte[] invalidBmp = {'B', 'M', 1, 0, 0, 0, 0, 0};
        assertTrue(ImageBlockExtractor.extract(invalidBmp).isEmpty());
    }

    private static byte[] imageBytes(String format, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, Color.WHITE.getRGB());
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private static byte[] bmpBytes(int width, int height) {
        int rowSize = ((width * 3 + 3) / 4) * 4;
        int pixelBytes = rowSize * height;
        int size = 14 + 40 + pixelBytes;
        ByteBuffer buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put((byte) 'B').put((byte) 'M');
        buffer.putInt(size);
        buffer.putInt(0);
        buffer.putInt(54);
        buffer.putInt(40);
        buffer.putInt(width);
        buffer.putInt(height);
        buffer.putShort((short) 1);
        buffer.putShort((short) 24);
        buffer.putInt(0);
        buffer.putInt(pixelBytes);
        buffer.putInt(2835);
        buffer.putInt(2835);
        buffer.putInt(0);
        buffer.putInt(0);
        buffer.put(new byte[pixelBytes]);
        return buffer.array();
    }

    private static byte[] withPadding(byte[] bytes, int before, int after) {
        byte[] result = new byte[before + bytes.length + after];
        System.arraycopy(bytes, 0, result, before, bytes.length);
        return result;
    }

    private static byte[] concatenate(byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length += part.length;
        }
        byte[] result = new byte[length];
        int cursor = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, cursor, part.length);
            cursor += part.length;
        }
        return result;
    }
}
