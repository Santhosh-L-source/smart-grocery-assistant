package com.store.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

@Service
public class ImageEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(ImageEmbeddingService.class);
    private static final int EMBEDDING_DIMENSION = 512;

    public ImageEmbeddingService() {
    }

    public float[] generateEmbedding(Path imagePath) {
        if (imagePath == null || !Files.exists(imagePath)) {
            return new float[EMBEDDING_DIMENSION];
        }

        try {
            byte[] bytes = Files.readAllBytes(imagePath);
            return generateEmbedding(bytes);
        } catch (Exception e) {
            log.warn("Failed reading image file for embedding: {}", e.getMessage());
            return new float[EMBEDDING_DIMENSION];
        }
    }

    public float[] generateEmbedding(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) {
            return new float[EMBEDDING_DIMENSION];
        }
        return generateJavaVisionEmbedding(imageBytes);
    }

    /**
     * Multi-scale feature extractor combining:
     * 1. Global HSV 3D Color Histogram (192 bins)
     * 2. Center-region HSV 3D Color Histogram (96 bins)
     * 3. Spatial Gradient Orientation Histogram (64 bins)
     * 4. Local Binary Pattern texture histogram (64 bins)
     * 5. Multi-quadrant Perceptual Color Moments (64 bins)
     * 6. Edge density and contrast features (32 bins)
     * Produces a 512-dimensional L2-normalized vector.
     */
    public float[] generateJavaVisionEmbedding(byte[] imageBytes) {
        float[] vector = new float[EMBEDDING_DIMENSION];
        try {
            BufferedImage original = ImageIO.read(new ByteArrayInputStream(imageBytes));
            if (original == null) {
                return vector;
            }

            final int SIZE = 128;
            BufferedImage resized = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = resized.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(original, 0, 0, SIZE, SIZE, null);
            g.dispose();

            float[][] hsvH = new float[SIZE][SIZE];
            float[][] hsvS = new float[SIZE][SIZE];
            float[][] hsvV = new float[SIZE][SIZE];
            float[][] gray = new float[SIZE][SIZE];
            float[][][] rgb = new float[SIZE][SIZE][3];

            float[] hsvTemp = new float[3];
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int p = resized.getRGB(x, y);
                    int r = (p >> 16) & 0xFF;
                    int gVal = (p >> 8) & 0xFF;
                    int b = p & 0xFF;

                    rgb[y][x][0] = r / 255.0f;
                    rgb[y][x][1] = gVal / 255.0f;
                    rgb[y][x][2] = b / 255.0f;

                    gray[y][x] = 0.299f * r + 0.587f * gVal + 0.114f * b;

                    Color.RGBtoHSB(r, gVal, b, hsvTemp);
                    hsvH[y][x] = hsvTemp[0];
                    hsvS[y][x] = hsvTemp[1];
                    hsvV[y][x] = hsvTemp[2];
                }
            }

            int idx = 0;

            // 1. Global HSV 3D Histogram: 12 Hue x 4 Sat x 4 Val = 192 bins (0..191)
            float globalCount = 0.0f;
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    int hBin = Math.min(11, (int) (hsvH[y][x] * 12.0f));
                    int sBin = Math.min(3, (int) (hsvS[y][x] * 4.0f));
                    int vBin = Math.min(3, (int) (hsvV[y][x] * 4.0f));
                    int binIdx = hBin * 16 + sBin * 4 + vBin;
                    vector[binIdx] += 1.0f;
                    globalCount += 1.0f;
                }
            }
            if (globalCount > 0.0f) {
                for (int i = 0; i < 192; i++) {
                    vector[i] /= globalCount;
                }
            }
            idx = 192;

            // 2. Center-region HSV 3D Histogram: 6 Hue x 4 Sat x 4 Val = 96 bins (192..287)
            float centerCount = 0.0f;
            for (int y = 32; y < 96; y++) {
                for (int x = 32; x < 96; x++) {
                    int hBin = Math.min(5, (int) (hsvH[y][x] * 6.0f));
                    int sBin = Math.min(3, (int) (hsvS[y][x] * 4.0f));
                    int vBin = Math.min(3, (int) (hsvV[y][x] * 4.0f));
                    int binIdx = idx + hBin * 16 + sBin * 4 + vBin;
                    vector[binIdx] += 1.0f;
                    centerCount += 1.0f;
                }
            }
            if (centerCount > 0.0f) {
                for (int i = idx; i < idx + 96; i++) {
                    vector[i] /= centerCount;
                }
            }
            idx = 288;

            // 3. Edge Gradient Orientation Histogram: 8 blocks x 8 angle bins = 64 bins (288..351)
            float edgeSum = 0.0f;
            for (int by = 0; by < 2; by++) {
                for (int bx = 0; bx < 4; bx++) {
                    int blockIdx = (by * 4 + bx) * 8;
                    int yStart = by * 64;
                    int yEnd = yStart + 64;
                    int xStart = bx * 32;
                    int xEnd = xStart + 32;

                    for (int y = yStart + 1; y < yEnd - 1; y++) {
                        for (int x = xStart + 1; x < xEnd - 1; x++) {
                            float gx = gray[y][x + 1] - gray[y][x - 1];
                            float gy = gray[y + 1][x] - gray[y - 1][x];
                            float mag = (float) Math.sqrt(gx * gx + gy * gy);
                            if (mag > 10.0f) {
                                double angle = Math.atan2(gy, gx) + Math.PI;
                                int angleBin = Math.min(7, (int) (angle / (2.0 * Math.PI) * 8.0));
                                vector[idx + blockIdx + angleBin] += mag;
                                edgeSum += mag;
                            }
                        }
                    }
                }
            }
            if (edgeSum > 0.0f) {
                for (int i = idx; i < idx + 64; i++) {
                    vector[i] /= edgeSum;
                }
            }
            idx = 352;

            // 4. LBP (Local Binary Pattern) Texture Histogram: 4 regions x 16 bins = 64 bins (352..415)
            for (int qy = 0; qy < 2; qy++) {
                for (int qx = 0; qx < 2; qx++) {
                    int regionOffset = idx + (qy * 2 + qx) * 16;
                    int yStart = qy * 64;
                    int yEnd = yStart + 64;
                    int xStart = qx * 64;
                    int xEnd = xStart + 64;
                    float lbpCount = 0.0f;

                    for (int y = yStart + 1; y < yEnd - 1; y++) {
                        for (int x = xStart + 1; x < xEnd - 1; x++) {
                            float center = gray[y][x];
                            int lbp = 0;
                            if (gray[y - 1][x - 1] >= center) lbp |= 1;
                            if (gray[y - 1][x] >= center) lbp |= 2;
                            if (gray[y - 1][x + 1] >= center) lbp |= 4;
                            if (gray[y][x + 1] >= center) lbp |= 8;
                            if (gray[y + 1][x + 1] >= center) lbp |= 16;
                            if (gray[y + 1][x] >= center) lbp |= 32;
                            if (gray[y + 1][x - 1] >= center) lbp |= 64;
                            if (gray[y][x - 1] >= center) lbp |= 128;
                            // Map 256 LBP codes to 16 bins
                            int bin = lbp >> 4;
                            vector[regionOffset + bin] += 1.0f;
                            lbpCount += 1.0f;
                        }
                    }
                    if (lbpCount > 0.0f) {
                        for (int i = regionOffset; i < regionOffset + 16; i++) {
                            vector[i] /= lbpCount;
                        }
                    }
                }
            }
            idx = 416;

            // 5. Multi-quadrant Perceptual Color Moments: 4 quadrants x 16 stats = 64 bins (416..479)
            int momIdx = idx;
            for (int qy = 0; qy < 2; qy++) {
                for (int qx = 0; qx < 2; qx++) {
                    int yStart = qy * 64;
                    int yEnd = yStart + 64;
                    int xStart = qx * 64;
                    int xEnd = xStart + 64;
                    int qPixels = 64 * 64;

                    float sumR = 0.0f, sumG = 0.0f, sumB = 0.0f;
                    float sumH = 0.0f, sumS = 0.0f, sumV = 0.0f;
                    for (int y = yStart; y < yEnd; y++) {
                        for (int x = xStart; x < xEnd; x++) {
                            sumR += rgb[y][x][0];
                            sumG += rgb[y][x][1];
                            sumB += rgb[y][x][2];
                            sumH += hsvH[y][x];
                            sumS += hsvS[y][x];
                            sumV += hsvV[y][x];
                        }
                    }
                    float meanR = sumR / qPixels;
                    float meanG = sumG / qPixels;
                    float meanB = sumB / qPixels;
                    float meanH = sumH / qPixels;
                    float meanS = sumS / qPixels;
                    float meanV = sumV / qPixels;

                    float varR = 0.0f, varG = 0.0f, varB = 0.0f;
                    for (int y = yStart; y < yEnd; y++) {
                        for (int x = xStart; x < xEnd; x++) {
                            float dr = rgb[y][x][0] - meanR;
                            float dg = rgb[y][x][1] - meanG;
                            float db = rgb[y][x][2] - meanB;
                            varR += dr * dr;
                            varG += dg * dg;
                            varB += db * db;
                        }
                    }

                    if (momIdx < 512) vector[momIdx++] = meanR;
                    if (momIdx < 512) vector[momIdx++] = meanG;
                    if (momIdx < 512) vector[momIdx++] = meanB;
                    if (momIdx < 512) vector[momIdx++] = meanH;
                    if (momIdx < 512) vector[momIdx++] = meanS;
                    if (momIdx < 512) vector[momIdx++] = meanV;
                    if (momIdx < 512) vector[momIdx++] = (float) Math.sqrt(varR / qPixels);
                    if (momIdx < 512) vector[momIdx++] = (float) Math.sqrt(varG / qPixels);
                    if (momIdx < 512) vector[momIdx++] = (float) Math.sqrt(varB / qPixels);
                    if (momIdx < 512) vector[momIdx++] = meanV - (float) Math.sqrt(varR / qPixels);
                    if (momIdx < 512) vector[momIdx++] = meanH * meanS;
                    if (momIdx < 512) vector[momIdx++] = meanR / (meanG + 0.001f);
                    if (momIdx < 512) vector[momIdx++] = meanB / (meanR + 0.001f);
                    if (momIdx < 512) vector[momIdx++] = meanG / (meanB + 0.001f);
                    if (momIdx < 512) vector[momIdx++] = meanH;
                    if (momIdx < 512) vector[momIdx++] = meanS;
                }
            }
            idx = 480;

            // 6. Edge density and contrast features: 4 regions x 8 features = 32 bins (480..511)
            int edgeIdx = idx;
            for (int qy = 0; qy < 2; qy++) {
                for (int qx = 0; qx < 2; qx++) {
                    int regionOffset = edgeIdx + (qy * 2 + qx) * 8;
                    int yStart = qy * 64;
                    int yEnd = yStart + 64;
                    int xStart = qx * 64;
                    int xEnd = xStart + 64;

                    float edgeCount = 0.0f;
                    float totalMag = 0.0f;
                    float minGray = 255.0f;
                    float maxGray = 0.0f;
                    float graySum = 0.0f;
                    float graySqSum = 0.0f;
                    float horzEdge = 0.0f;
                    float vertEdge = 0.0f;
                    int pixels = 0;

                    for (int y = yStart + 1; y < yEnd - 1; y++) {
                        for (int x = xStart + 1; x < xEnd - 1; x++) {
                            float gx = gray[y][x + 1] - gray[y][x - 1];
                            float gy = gray[y + 1][x] - gray[y - 1][x];
                            float mag = (float) Math.sqrt(gx * gx + gy * gy);
                            if (mag > 15.0f) edgeCount += 1.0f;
                            totalMag += mag;
                            if (Math.abs(gx) > Math.abs(gy)) vertEdge += 1.0f;
                            else horzEdge += 1.0f;

                            float gv = gray[y][x];
                            if (gv < minGray) minGray = gv;
                            if (gv > maxGray) maxGray = gv;
                            graySum += gv;
                            graySqSum += gv * gv;
                            pixels++;
                        }
                    }

                    float meanGrayVal = pixels > 0 ? graySum / pixels : 0.0f;
                    float stdGray = pixels > 0 ? (float) Math.sqrt(graySqSum / pixels - meanGrayVal * meanGrayVal) : 0.0f;
                    float edgeDensity = pixels > 0 ? edgeCount / pixels : 0.0f;
                    float avgMag = pixels > 0 ? totalMag / pixels / 255.0f : 0.0f;
                    float contrast = (maxGray - minGray) / 255.0f;
                    float edgeOrientation = (horzEdge + vertEdge) > 0 ? horzEdge / (horzEdge + vertEdge) : 0.5f;

                    if (regionOffset < 512) vector[regionOffset] = edgeDensity;
                    if (regionOffset + 1 < 512) vector[regionOffset + 1] = avgMag;
                    if (regionOffset + 2 < 512) vector[regionOffset + 2] = contrast;
                    if (regionOffset + 3 < 512) vector[regionOffset + 3] = meanGrayVal / 255.0f;
                    if (regionOffset + 4 < 512) vector[regionOffset + 4] = stdGray / 128.0f;
                    if (regionOffset + 5 < 512) vector[regionOffset + 5] = edgeOrientation;
                    if (regionOffset + 6 < 512) vector[regionOffset + 6] = minGray / 255.0f;
                    if (regionOffset + 7 < 512) vector[regionOffset + 7] = maxGray / 255.0f;
                }
            }

            // Global L2 Normalization
            float sumSq = 0.0f;
            for (int i = 0; i < EMBEDDING_DIMENSION; i++) {
                sumSq += vector[i] * vector[i];
            }
            float norm = (float) Math.sqrt(sumSq);
            if (norm > 1e-6f) {
                for (int i = 0; i < EMBEDDING_DIMENSION; i++) {
                    vector[i] /= norm;
                }
            }

        } catch (Exception e) {
            log.warn("Java visual embedding generation error: {}", e.getMessage());
        }
        return vector;
    }

    public double calculateCosineSimilarity(float[] vecA, float[] vecB) {
        if (vecA == null || vecB == null || vecA.length != vecB.length) {
            return 0.0;
        }

        float dotProduct = 0.0f;
        for (int i = 0; i < vecA.length; i++) {
            dotProduct += vecA[i] * vecB[i];
        }

        double similarity = Math.max(0.0, Math.min(1.0, (double) dotProduct));
        return Math.round(similarity * 10000.0) / 10000.0;
    }

    public String serializeEmbedding(float[] embedding) {
        if (embedding == null) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            sb.append(embedding[i]);
            if (i < embedding.length - 1) {
                sb.append(",");
            }
        }
        sb.append("]");
        return sb.toString();
    }

    public float[] deserializeEmbedding(String jsonOrCsv) {
        if (jsonOrCsv == null || jsonOrCsv.trim().isEmpty()) {
            return new float[EMBEDDING_DIMENSION];
        }

        String cleaned = jsonOrCsv.replace("[", "").replace("]", "").trim();
        if (cleaned.isEmpty()) {
            return new float[EMBEDDING_DIMENSION];
        }

        String[] parts = cleaned.split(",");
        float[] result = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                result[i] = Float.parseFloat(parts[i].trim());
            } catch (NumberFormatException e) {
                result[i] = 0.0f;
            }
        }
        return result;
    }
}
