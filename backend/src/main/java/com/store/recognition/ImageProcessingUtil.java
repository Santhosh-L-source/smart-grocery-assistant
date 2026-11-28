package com.store.recognition;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class ImageProcessingUtil {

    public static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    public static final int MAX_THUMBNAIL_DIM = 256;

    private ImageProcessingUtil() {
    }

    public static String detectAndValidateImageContentType(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            throw new IllegalArgumentException("Image data is empty or corrupted.");
        }
        if (bytes.length > MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("Image exceeds maximum allowed size of 2 MB.");
        }

        String detectedType = null;

        // JPEG magic bytes: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            detectedType = "image/jpeg";
        }
        // PNG magic bytes: 89 50 4E 47 0D 0A 1A 0A
        else if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47
                && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A) {
            detectedType = "image/png";
        }
        // WebP magic bytes: RIFF....WEBP
        else if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            detectedType = "image/webp";
        }

        if (detectedType == null) {
            throw new IllegalArgumentException("Unsupported image format. Only JPEG, PNG, and WebP are accepted.");
        }

        // Verify actual decodable image content for JPEG and PNG using javax.imageio
        if ("image/jpeg".equals(detectedType) || "image/png".equals(detectedType)) {
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                if (img == null || img.getWidth() <= 0 || img.getHeight() <= 0) {
                    throw new IllegalArgumentException("Invalid or corrupted image content.");
                }
            } catch (IOException e) {
                throw new IllegalArgumentException("Failed to decode image content: " + e.getMessage());
            }
        }

        return detectedType;
    }

    public static byte[] generateThumbnail(byte[] originalBytes, String contentType) {
        try {
            BufferedImage original = ImageIO.read(new ByteArrayInputStream(originalBytes));
            if (original == null) {
                // Fallback if WebP plugin is unavailable in JVM ImageIO: return original bytes
                return originalBytes;
            }

            int width = original.getWidth();
            int height = original.getHeight();
            int targetWidth = width;
            int targetHeight = height;

            if (width > MAX_THUMBNAIL_DIM || height > MAX_THUMBNAIL_DIM) {
                if (width >= height) {
                    targetWidth = MAX_THUMBNAIL_DIM;
                    targetHeight = Math.max(1, (int) Math.round((double) height * MAX_THUMBNAIL_DIM / width));
                } else {
                    targetHeight = MAX_THUMBNAIL_DIM;
                    targetWidth = Math.max(1, (int) Math.round((double) width * MAX_THUMBNAIL_DIM / height));
                }
            }

            int imageType = "image/png".equals(contentType) ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
            BufferedImage resized = new BufferedImage(targetWidth, targetHeight, imageType);
            Graphics2D g2d = resized.createGraphics();
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2d.drawImage(original, 0, 0, targetWidth, targetHeight, null);
            g2d.dispose();

            String formatName = "image/png".equals(contentType) ? "png" : "jpg";
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(resized, formatName, baos);
            return baos.toByteArray();
        } catch (IOException e) {
            return originalBytes;
        }
    }

    public static String computeETag(Long imageId, String size, byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(String.valueOf(imageId).getBytes());
            md.update(size.getBytes());
            if (bytes != null) {
                md.update(bytes);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder("\"");
            for (int i = 0; i < 8 && i < digest.length; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            sb.append("\"");
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return "\"img-" + imageId + "-" + size + "\"";
        }
    }
}
