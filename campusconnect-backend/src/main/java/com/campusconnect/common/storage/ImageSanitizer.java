package com.campusconnect.common.storage;

import com.campusconnect.common.exception.ApiException;
import org.springframework.stereotype.Component;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Never trust the upload. We do NOT store the client's bytes: we decode the image and write a NEW file.
 * That (1) proves it is a real image, (2) drops EXIF/GPS and any appended junk (polyglot files),
 * (3) bounds the size. The client's filename and Content-Type header are never used.
 * JPEG stays JPEG, PNG stays PNG. SVG is refused on purpose: it can carry scripts (XSS).
 */
@Component
public class ImageSanitizer {

    static final long MAX_PIXELS = 16_000_000L;          // 4096 x 4096: protects memory from "decompression bombs"
    private static final float JPEG_QUALITY = 0.85f;

    static { ImageIO.setUseCache(false); }                // no temp files on disk

    public record ProcessedImage(byte[] bytes, String contentType, String extension) {}

    private enum Format { JPEG, PNG }

    public ProcessedImage process(byte[] in, int maxSide) {
        Format format = sniff(in);
        BufferedImage decoded = decode(in);
        return encode(shrink(decoded, maxSide), format);
    }

    /** Magic bytes decide, not the filename or the declared type. */
    private static Format sniff(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return Format.JPEG;
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
        if (b.length >= 8) {
            boolean ok = true;
            for (int i = 0; i < 8; i++) if (b[i] != png[i]) { ok = false; break; }
            if (ok) return Format.PNG;
        }
        throw ApiException.unsupportedMediaType("UNSUPPORTED_MEDIA_TYPE", "Only JPEG and PNG images are accepted");
    }

    private static BufferedImage decode(byte[] in) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(in))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) throw invalid();
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                // Dimensions come from the HEADER, so a 50000x50000 image is refused BEFORE we allocate memory for it.
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) {
                    throw ApiException.badRequest("IMAGE_DIMENSIONS_TOO_LARGE", "Image is too large (max 4096 x 4096 pixels)");
                }
                BufferedImage img = reader.read(0);
                if (img == null) throw invalid();
                return img;
            } finally {
                reader.dispose();
            }
        } catch (ApiException e) {
            throw e;
        } catch (IOException | RuntimeException e) {       // corrupt data, CMYK JPEG, unsupported variants...
            throw invalid();
        }
    }

    private static BufferedImage shrink(BufferedImage img, int maxSide) {
        int w = img.getWidth(), h = img.getHeight(), longest = Math.max(w, h);
        if (longest <= maxSide) return img;                 // never upscale
        double scale = (double) maxSide / longest;
        int nw = Math.max(1, (int) Math.round(w * scale)), nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage out = new BufferedImage(nw, nh,
                img.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, nw, nh, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static ProcessedImage encode(BufferedImage img, Format format) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (format == Format.PNG) {
                if (!ImageIO.write(img, "png", out)) throw invalid();
                return new ProcessedImage(out.toByteArray(), "image/png", "png");
            }
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(out)) {
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
                writer.setOutput(ios);
                writer.write(null, new IIOImage(toRgb(img), null, null), param);   // null metadata = nothing carried over
            } finally {
                writer.dispose();
            }
            return new ProcessedImage(out.toByteArray(), "image/jpeg", "jpg");
        } catch (IOException e) {
            throw invalid();
        }
    }

    /** The JPEG writer cannot write alpha. Anything transparent is flattened onto white. */
    private static BufferedImage toRgb(BufferedImage img) {
        if (img.getType() == BufferedImage.TYPE_INT_RGB || img.getType() == BufferedImage.TYPE_3BYTE_BGR) return img;
        BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            g.drawImage(img, 0, 0, null);
        } finally {
            g.dispose();
        }
        return rgb;
    }

    private static ApiException invalid() {
        return ApiException.badRequest("INVALID_IMAGE", "The file is not a valid image");
    }
}