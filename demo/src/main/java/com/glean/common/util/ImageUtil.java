package com.glean.common.util;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;

/**
 * 唯一的图片处理实现（backend-guide §5）：
 * 校验魔数（仅 JPEG/PNG/WebP）→ 大小校验 → EXIF 转正 → 长边超限等比缩放 → 统一重编码 JPEG q85 → sha256。
 * 先转正再缩放。
 */
public final class ImageUtil {

    private static final float JPEG_QUALITY = 0.85f;

    private ImageUtil() {
    }

    /** 处理结果：统一为 JPEG 的字节 + 尺寸 + 内容哈希。 */
    public record Processed(byte[] jpegBytes, int width, int height, String hash) {
    }

    public static Processed normalize(byte[] raw, long maxBytes, int maxEdgePx) {
        if (raw == null || raw.length == 0) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
        if (raw.length > maxBytes) {
            throw new GleanException(ErrorCode.IMAGE_TOO_LARGE);
        }
        int kind = detectKind(raw);
        if (kind == KIND_UNKNOWN) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(raw));
        } catch (IOException e) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
        if (image == null) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
        if (kind == KIND_JPEG) {
            image = applyExifOrientation(image, readJpegOrientation(raw));
        }
        image = downscale(image, maxEdgePx);
        byte[] jpeg = toJpeg(image);
        return new Processed(jpeg, image.getWidth(), image.getHeight(), sha256(jpeg));
    }

    /** 按相对比例（0–1）裁切，返回 JPEG 字节。 */
    public static Processed crop(BufferedImage source, double x, double y, double w, double h) {
        int sx = (int) Math.round(clamp01(x) * source.getWidth());
        int sy = (int) Math.round(clamp01(y) * source.getHeight());
        int sw = (int) Math.round(clamp01(w) * source.getWidth());
        int sh = (int) Math.round(clamp01(h) * source.getHeight());
        sw = Math.max(1, Math.min(sw, source.getWidth() - sx));
        sh = Math.max(1, Math.min(sh, source.getHeight() - sy));
        if (sx < 0 || sy < 0 || sw <= 0 || sh <= 0) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID);
        }
        BufferedImage sub = source.getSubimage(sx, sy, sw, sh);
        BufferedImage copy = new BufferedImage(sw, sh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, sw, sh);
        g.drawImage(sub, 0, 0, null);
        g.dispose();
        return new Processed(toJpeg(copy), sw, sh, null);
    }

    public static BufferedImage readJpeg(byte[] jpegBytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(jpegBytes));
            if (image == null) {
                throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
            }
            return image;
        } catch (IOException e) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
    }

    // ------------------------------------------------------------------ 内部

    private static final int KIND_UNKNOWN = 0;
    private static final int KIND_JPEG = 1;
    private static final int KIND_PNG = 2;
    private static final int KIND_WEBP = 3;

    private static int detectKind(byte[] raw) {
        if (raw.length >= 3 && (raw[0] & 0xFF) == 0xFF && (raw[1] & 0xFF) == 0xD8 && (raw[2] & 0xFF) == 0xFF) {
            return KIND_JPEG;
        }
        if (raw.length >= 8
                && (raw[0] & 0xFF) == 0x89 && raw[1] == 'P' && raw[2] == 'N' && raw[3] == 'G'
                && (raw[4] & 0xFF) == 0x0D && (raw[5] & 0xFF) == 0x0A && (raw[6] & 0xFF) == 0x1A
                && (raw[7] & 0xFF) == 0x0A) {
            return KIND_PNG;
        }
        if (raw.length >= 12 && raw[0] == 'R' && raw[1] == 'I' && raw[2] == 'F' && raw[3] == 'F'
                && raw[8] == 'W' && raw[9] == 'E' && raw[10] == 'B' && raw[11] == 'P') {
            return KIND_WEBP;
        }
        return KIND_UNKNOWN;
    }

    private static double clamp01(double value) {
        if (Double.isNaN(value)) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID);
        }
        return Math.max(0d, Math.min(1d, value));
    }

    private static BufferedImage downscale(BufferedImage image, int maxEdgePx) {
        int maxEdge = Math.max(image.getWidth(), image.getHeight());
        if (maxEdge <= maxEdgePx) {
            return image;
        }
        double ratio = (double) maxEdgePx / maxEdge;
        int w = Math.max(1, (int) Math.round(image.getWidth() * ratio));
        int h = Math.max(1, (int) Math.round(image.getHeight() * ratio));
        BufferedImage target = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.drawImage(image, 0, 0, w, h, null);
        g.dispose();
        return target;
    }

    private static byte[] toJpeg(BufferedImage image) {
        BufferedImage rgb = image;
        if (image.getType() != BufferedImage.TYPE_INT_RGB) {
            rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            g.drawImage(image, 0, 0, null);
            g.dispose();
        }
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new GleanException(ErrorCode.INTERNAL_ERROR, "缺少 JPEG 编码器", null);
        }
        ImageWriter writer = writers.next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(JPEG_QUALITY);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(ios);
            writer.write(null, new IIOImage(rgb, null, null), param);
        } catch (IOException e) {
            throw new GleanException(ErrorCode.INTERNAL_ERROR, "图片编码失败", null);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
    }

    /** EXIF Orientation（1–8），仅在 JPEG 的 APP1/Exif 段里查找；找不到返回 1。 */
    static int readJpegOrientation(byte[] raw) {
        int i = 2;
        while (i + 4 <= raw.length) {
            if ((raw[i] & 0xFF) != 0xFF) {
                return 1;
            }
            int marker = raw[i + 1] & 0xFF;
            if (marker == 0xDA || marker == 0xD9) {
                return 1;
            }
            int length = ((raw[i + 2] & 0xFF) << 8) | (raw[i + 3] & 0xFF);
            if (length < 2 || i + 2 + length > raw.length) {
                return 1;
            }
            if (marker == 0xE1 && length >= 8
                    && raw[i + 4] == 'E' && raw[i + 5] == 'x' && raw[i + 6] == 'i' && raw[i + 7] == 'f') {
                int tiff = i + 10;
                int orientation = readTiffOrientation(raw, tiff);
                if (orientation >= 1 && orientation <= 8) {
                    return orientation;
                }
                return 1;
            }
            i += 2 + length;
        }
        return 1;
    }

    private static int readTiffOrientation(byte[] d, int base) {
        if (base + 8 > d.length) {
            return 1;
        }
        boolean littleEndian = d[base] == 'I' && d[base + 1] == 'I';
        boolean bigEndian = d[base] == 'M' && d[base + 1] == 'M';
        if (!littleEndian && !bigEndian) {
            return 1;
        }
        long ifdOffset = readUInt32(d, base + 4, littleEndian);
        int ifd = (int) (base + ifdOffset);
        if (ifd + 2 > d.length) {
            return 1;
        }
        int count = readUInt16(d, ifd, littleEndian);
        for (int n = 0; n < count; n++) {
            int entry = ifd + 2 + n * 12;
            if (entry + 12 > d.length) {
                return 1;
            }
            int tag = readUInt16(d, entry, littleEndian);
            if (tag == 0x0112) {
                return readUInt16(d, entry + 8, littleEndian);
            }
        }
        return 1;
    }

    private static int readUInt16(byte[] d, int offset, boolean littleEndian) {
        int a = d[offset] & 0xFF;
        int b = d[offset + 1] & 0xFF;
        return littleEndian ? (b << 8) | a : (a << 8) | b;
    }

    private static long readUInt32(byte[] d, int offset, boolean littleEndian) {
        long a = d[offset] & 0xFF;
        long b = d[offset + 1] & 0xFF;
        long c = d[offset + 2] & 0xFF;
        long e = d[offset + 3] & 0xFF;
        return littleEndian
                ? (e << 24) | (c << 16) | (b << 8) | a
                : (a << 24) | (b << 16) | (c << 8) | e;
    }

    /** 按 EXIF Orientation 把图片转正。 */
    static BufferedImage applyExifOrientation(BufferedImage image, int orientation) {
        if (orientation <= 1 || orientation > 8) {
            return image;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        AffineTransform transform = new AffineTransform();
        int newW = w;
        int newH = h;
        switch (orientation) {
            case 2 -> { // 水平翻转
                transform.scale(-1, 1);
                transform.translate(-w, 0);
            }
            case 3 -> { // 旋转 180°
                transform.translate(w, h);
                transform.rotate(Math.PI);
            }
            case 4 -> { // 垂直翻转
                transform.scale(1, -1);
                transform.translate(0, -h);
            }
            case 5 -> { // 转置
                transform.rotate(Math.PI / 2);
                transform.scale(1, -1);
                newW = h;
                newH = w;
            }
            case 6 -> { // 顺时针 90°
                transform.translate(h, 0);
                transform.rotate(Math.PI / 2);
                newW = h;
                newH = w;
            }
            case 7 -> { // 反转置
                transform.scale(-1, 1);
                transform.translate(-h, 0);
                transform.translate(h, 0);
                transform.rotate(Math.PI / 2);
                newW = h;
                newH = w;
            }
            case 8 -> { // 逆时针 90°
                transform.translate(0, w);
                transform.rotate(-Math.PI / 2);
                newW = h;
                newH = w;
            }
            default -> {
                return image;
            }
        }
        BufferedImage rotated = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rotated.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, newW, newH);
        g.drawImage(image, transform, null);
        g.dispose();
        return rotated;
    }
}
