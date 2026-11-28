package com.glean.common.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;

/**
 * 图片流水线（backend-guide §5）：魔数校验 → 尺寸/字节上限 → 统一重编码 JPEG。
 */
class ImageUtilTest {

    private static byte[] jpegOf(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }

    @Test
    void rejectsUnknownMagicNumber() {
        byte[] gif = new byte[] {'G', 'I', 'F', '8', '9', 'a'};
        assertThatThrownBy(() -> ImageUtil.normalize(gif, 10_000_000L, 4000))
                .isInstanceOf(GleanException.class)
                .extracting(e -> ((GleanException) e).errorCode())
                .isEqualTo(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
    }

    @Test
    void rejectsTooManyBytes() throws Exception {
        byte[] jpeg = jpegOf(20, 20);
        assertThatThrownBy(() -> ImageUtil.normalize(jpeg, 10L, 4000))
                .isInstanceOf(GleanException.class)
                .extracting(e -> ((GleanException) e).errorCode())
                .isEqualTo(ErrorCode.IMAGE_TOO_LARGE);
    }

    @Test
    void downscalesLongEdgeAndReencodesAsJpeg() throws Exception {
        byte[] jpeg = jpegOf(800, 400);
        ImageUtil.Processed processed = ImageUtil.normalize(jpeg, 10_000_000L, 200);
        assertThat(Math.max(processed.width(), processed.height())).isLessThanOrEqualTo(200);
        assertThat(processed.hash()).hasSize(64);
        assertThat(processed.jpegBytes()).isNotEmpty();
        assertThat(processed.jpegBytes()[0] & 0xFF).isEqualTo(0xFF);
        assertThat(processed.jpegBytes()[1] & 0xFF).isEqualTo(0xD8);
    }

    @Test
    void keepsSmallImagesUnchangedInSize() throws Exception {
        byte[] jpeg = jpegOf(120, 80);
        ImageUtil.Processed processed = ImageUtil.normalize(jpeg, 10_000_000L, 4000);
        assertThat(processed.width()).isEqualTo(120);
        assertThat(processed.height()).isEqualTo(80);
    }

    @Test
    void cropProducesRequestedRegion() throws Exception {
        BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(jpegOf(200, 100)));
        ImageUtil.Processed cropped = ImageUtil.crop(image, 0.5, 0.0, 0.5, 1.0);
        assertThat(cropped.width()).isEqualTo(100);
        assertThat(cropped.height()).isEqualTo(100);
        assertThat(cropped.jpegBytes()).isNotEmpty();
    }

    @Test
    void cropClampsBoxInsideImage() throws Exception {
        BufferedImage image = ImageIO.read(new java.io.ByteArrayInputStream(jpegOf(100, 100)));
        ImageUtil.Processed cropped = ImageUtil.crop(image, 0.9, 0.9, 0.5, 0.5);
        assertThat(cropped.width()).isGreaterThan(0);
        assertThat(cropped.width()).isLessThanOrEqualTo(100);
        assertThat(cropped.height()).isGreaterThan(0);
        assertThat(cropped.height()).isLessThanOrEqualTo(100);
    }
}
