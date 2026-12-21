package com.campusconnect.support;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class TestImages {
    private TestImages() {}

    public static byte[] png(int w, int h)     { return write(w, h, BufferedImage.TYPE_INT_RGB, "png"); }
    public static byte[] jpeg(int w, int h)    { return write(w, h, BufferedImage.TYPE_INT_RGB, "jpg"); }
    public static byte[] grayPng(int w, int h) { return write(w, h, BufferedImage.TYPE_BYTE_GRAY, "png"); }   // compresses tiny

    /** Inserts a JPEG COM (comment) segment right after SOI: a stand-in for EXIF/GPS data. Still a valid JPEG. */
    public static byte[] jpegWithComment(byte[] jpeg, String comment) {
        byte[] c = comment.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(jpeg, 0, 2);
        o.write(0xFF); o.write(0xFE);
        int len = c.length + 2;
        o.write(len >> 8); o.write(len & 0xFF);
        o.write(c, 0, c.length);
        o.write(jpeg, 2, jpeg.length - 2);
        return o.toByteArray();
    }

    private static byte[] write(int w, int h, int type, String format) {
        try {
            BufferedImage img = new BufferedImage(w, h, type);
            Graphics2D g = img.createGraphics();
            g.setColor(Color.ORANGE);
            g.fillRect(0, 0, w, h);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, format, out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}