package com.campusconnect.common.storage;

import com.campusconnect.common.exception.ApiException;
import com.campusconnect.support.TestImages;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageSanitizerTest {

    private final ImageSanitizer sanitizer = new ImageSanitizer();

    private static BufferedImage decode(byte[] b) throws IOException { return ImageIO.read(new ByteArrayInputStream(b)); }

    private void assertRejected(byte[] input, HttpStatus status, String code) {
        assertThatThrownBy(() -> sanitizer.process(input, 1600)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getCode()).isEqualTo(code);
        });
    }

    @Test
    void png_staysPng() throws Exception {
        var out = sanitizer.process(TestImages.png(300, 200), 1600);
        assertThat(out.contentType()).isEqualTo("image/png");
        assertThat(out.extension()).isEqualTo("png");
        assertThat(decode(out.bytes()).getWidth()).isEqualTo(300);
    }

    @Test
    void jpeg_staysJpeg() throws Exception {
        var out = sanitizer.process(TestImages.jpeg(300, 200), 1600);
        assertThat(out.contentType()).isEqualTo("image/jpeg");
        assertThat(out.extension()).isEqualTo("jpg");
        assertThat(decode(out.bytes()).getHeight()).isEqualTo(200);
    }

    @Test
    void bigImage_isShrunk_keepingAspectRatio() throws Exception {
        BufferedImage img = decode(sanitizer.process(TestImages.png(3000, 2000), 1600).bytes());
        assertThat(img.getWidth()).isEqualTo(1600);
        assertThat(img.getHeight()).isBetween(1066, 1067);          // 2000 * 1600 / 3000
    }

    @Test
    void smallImage_isNeverUpscaled() throws Exception {
        BufferedImage img = decode(sanitizer.process(TestImages.png(200, 100), 1600).bytes());
        assertThat(img.getWidth()).isEqualTo(200);
        assertThat(img.getHeight()).isEqualTo(100);
    }

    @Test
    void metadata_isStripped_becauseWeWriteANewFile() {
        byte[] withSecret = TestImages.jpegWithComment(TestImages.jpeg(100, 100), "SECRET-GPS-12.34N-56.78E");
        assertThat(new String(withSecret, StandardCharsets.ISO_8859_1)).contains("SECRET-GPS");   // sanity: it IS in the input
        byte[] out = sanitizer.process(withSecret, 1600).bytes();
        assertThat(new String(out, StandardCharsets.ISO_8859_1)).doesNotContain("SECRET-GPS");
    }

    @Test
    void htmlDisguisedAsImage_is415() {
        assertRejected("<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void gif_is415() {
        assertRejected("GIF89a....".getBytes(StandardCharsets.US_ASCII), HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void emptyAndTinyInput_is415() {
        assertRejected(new byte[0], HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE");
        assertRejected(new byte[]{1, 2}, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE");
    }

    @Test
    void pngSignatureFollowedByGarbage_is400() {
        byte[] fake = new byte[200];
        Arrays.fill(fake, (byte) 7);
        System.arraycopy(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}, 0, fake, 0, 8);
        assertRejected(fake, HttpStatus.BAD_REQUEST, "INVALID_IMAGE");
    }

    @Test
    void tooManyPixels_isRefusedBeforeDecoding() {
        assertRejected(TestImages.grayPng(4100, 4100), HttpStatus.BAD_REQUEST, "IMAGE_DIMENSIONS_TOO_LARGE");
    }
}