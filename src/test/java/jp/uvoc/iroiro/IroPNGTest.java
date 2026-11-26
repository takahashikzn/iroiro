// Copyright 2026 takahashikzn
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
// http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
package jp.uvoc.iroiro;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.CRC32;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;


/**
 * {@link IroPNG#fast} and {@link IroPNG#wholeRows}.
 *
 * @author takahashikzn
 */
public class IroPNGTest {

    /**
     * The pixels come back exactly, with and without alpha, from the int rasters read directly and
     * from the other types read through the color model, in sizes from a single pixel to more rows
     * than one deflate segment holds.
     */
    @ParameterizedTest
    @CsvSource({ //
        "1, 1, 2", // TYPE_INT_ARGB
        "1, 1, 1", // TYPE_INT_RGB
        "300, 7, 2", //
        "1300, 1100, 2", // several bands and deflate segments
        "1300, 1100, 1", //
        "1300, 1100, 3", // TYPE_INT_ARGB_PRE
        "640, 480, 5", // TYPE_3BYTE_BGR
        "640, 480, 10", // TYPE_BYTE_GRAY
    })
    public void fastRoundTrips(final int width, final int height, final int type) throws Exception {

        final var img = new BufferedImage(width, height, type);
        final var rand = new Random(width * 31L + height + type);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                // gradients with noise, plus a transparent margin where the image has alpha
                final int a = (x < width / 8) ? 0 : 0xFF;
                final int c = ((x * 255 / width) << 16) | ((y * 255 / height) << 8) | rand.nextInt(256);
                img.setRGB(x, y, (a << 24) | c);
            }

        final var png = IroPNG.fast(img);
        final var back = ImageIO.read(new ByteArrayInputStream(png));

        assertThat(back.getColorModel().hasAlpha()).isEqualTo(img.getColorModel().hasAlpha());
        assertThat(back.getRGB(0, 0, width, height, null, 0, width)).isEqualTo(img.getRGB(0, 0, width, height, null, 0, width));
    }

    /** Only the PNGs whose rows ImageIO copies whole; a palette, gray or 16 bit file is read a pixel at a time anyway. */
    @ParameterizedTest
    @CsvSource({ "1, true", "2, true", "5, true", "6, true", "10, false", "11, false", "12, false", "13, false" })
    public void wholeRowsByForm(final int type, final boolean expected) throws Exception {

        final var bo = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 30, type), "png", bo);

        assertThat(IroPNG.wholeRows(bo.toByteArray())).isEqualTo(expected);
    }

    /** An interlaced file and a tRNS color key both go a pixel at a time, and so does anything that is not a whole PNG. */
    @Test
    public void wholeRowsRefusesWhatImageIOReadsPerPixel() throws Exception {

        final var img = new BufferedImage(40, 30, BufferedImage.TYPE_3BYTE_BGR);

        final var bo = new ByteArrayOutputStream();
        ImageIO.write(img, "png", bo);
        final var png = bo.toByteArray();
        assertThat(IroPNG.wholeRows(png)).isTrue();

        // tRNS right after IHDR: the RGB color key (1, 2, 3)
        final var trns = new byte[] { 0, 0, 0, 6, 't', 'R', 'N', 'S', 0, 1, 0, 2, 0, 3, 0, 0, 0, 0 };
        final var crc = new CRC32();
        crc.update(trns, 4, 10);
        final int c = (int) crc.getValue();
        trns[14] = (byte) (c >>> 24);
        trns[15] = (byte) (c >>> 16);
        trns[16] = (byte) (c >>> 8);
        trns[17] = (byte) c;
        final var keyed = new ByteArrayOutputStream();
        keyed.write(png, 0, 33);
        keyed.write(trns);
        keyed.write(png, 33, png.length - 33);
        assertThat(ImageIO.read(new ByteArrayInputStream(keyed.toByteArray())).getColorModel().hasAlpha()).as("the key is honored").isTrue();
        assertThat(IroPNG.wholeRows(keyed.toByteArray())).isFalse();

        final var writer = ImageIO.getImageWritersByFormatName("png").next();
        final var param = writer.getDefaultWriteParam();
        param.setProgressiveMode(ImageWriteParam.MODE_DEFAULT); // Adam7
        final var interlaced = new ByteArrayOutputStream();
        try (var out = ImageIO.createImageOutputStream(interlaced)) {
            writer.setOutput(out);
            writer.write(null, new IIOImage(img, null, null), param);
        }
        writer.dispose();
        assertThat(interlaced.toByteArray()[28]).as("interlace method").isEqualTo((byte) 1);
        assertThat(IroPNG.wholeRows(interlaced.toByteArray())).isFalse();

        assertThat(IroPNG.wholeRows(Arrays.copyOf(png, 40))).as("cut before IDAT").isFalse();
        assertThat(IroPNG.wholeRows(new byte[64])).isFalse();
    }

    /** Any level gives the same pixels back, here for flat artwork across several deflate segments. */
    @ParameterizedTest
    @CsvSource({ "1", "4", "9" })
    public void fastRoundTripsAtLevel(final int level) throws Exception {

        final int width = 1300;
        final int height = 1100;
        final var img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        final var rand = new Random(level);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) img.setRGB(x, y, ((x / 50 + y / 40) % 7 == 0) ? 0x203080 : 0xFFFFFF);
        for (int i = 0; i < 500; i++) img.setRGB(rand.nextInt(width), rand.nextInt(height), 0);

        final var back = ImageIO.read(new ByteArrayInputStream(IroPNG.fast(img, level)));

        assertThat(back.getRGB(0, 0, width, height, null, 0, width)).isEqualTo(img.getRGB(0, 0, width, height, null, 0, width));
    }
}
