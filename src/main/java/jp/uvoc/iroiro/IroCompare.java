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

import static jp.uvoc.iroiro.IroMisc.*;


/**
 * Where one image differs from another: ink one of them has and the other lacks, as someone
 * comparing the two by eye would look for it. {@link IroMeasure} says instead how far the images
 * are apart as a whole. Both images must have the same size.
 *
 * @author takahashikzn
 */
public final class IroCompare {

    private IroCompare() { }

    /**
     * Ink found in one image with nothing like it near in the other, where it gathers most.
     *
     * @param appeared from the second image
     * @param vanished from the first image
     * @param x left of the square with the larger of the two
     * @param y top of the square with the larger of the two
     */
    public record Change(double appeared, double vanished, int x, int y) {

        /** Side of the squares the ink is summed over, at half-side steps. */
        public static final int CELL = 32;

        /** How far a pixel looks for its like in the other image. */
        public static final int REACH = 2;

        /** Gray levels within which two pixels are alike. */
        public static final int TOLERANCE = 32;

        public double score() { return Math.max(this.appeared, this.vanished); }
    }

    /**
     * What {@code b} adds to {@code a} and what it takes away, measured so that ink moved by a pixel
     * or two hardly counts. Both images are blurred twice with [1, 4, 6, 4, 1] / 16, which keeps a
     * thin stroke that splits over two pixels close to itself. A pixel counts when it is darker than
     * the other image at the same place and no pixel of the other within {@link Change#REACH} pixels
     * is within {@link Change#TOLERANCE} gray levels of it, by its excess over that divided by 255.
     * The counts are summed over squares of {@link Change#CELL} pixels and the largest square is
     * taken, so ink wider than a few pixels counts about 1 per black pixel, and ink that only moved
     * stays near 0. Alpha and chroma are not measured.
     */
    public static Change change(final BufferedImage a, final BufferedImage b) {

        IroMeasure.sameSize(a, b);
        final int w = a.getWidth();
        final int h = a.getHeight();
        final var x = blur(blur(IroMeasure.gray(a), w, h), w, h);
        final var y = blur(blur(IroMeasure.gray(b), w, h), w, h);

        final var appeared = densest(unmatched(y, x, w, h), w, h);
        final var vanished = densest(unmatched(x, y, w, h), w, h);
        final var at = vanished[0] < appeared[0] ? appeared : vanished;

        return new Change(appeared[0], vanished[0], (int) at[1], (int) at[2]);
    }

    /**
     * Each pixel of p darker than q at the same place, by how far it is from everything near it in q,
     * beyond the tolerance.
     */
    private static double[] unmatched(final int[] p, final int[] q, final int w, final int h) {

        final var ret = new double[p.length];
        bands(true, w, h, (from, to) -> {
            for (int y = from; y < to; y++)
                for (int x = 0; x < w; x++) {
                    final int at = y * w + x;
                    if (q[at] - p[at] <= Change.TOLERANCE) continue;

                    final int d = nearest(p[at], q, x, y, w, h);
                    if (Change.TOLERANCE < d) ret[at] = (d - Change.TOLERANCE) / 255.0;
                }
        });
        return ret;
    }

    /** The smallest gray difference between v and q within reach of (x, y), or one within the tolerance. */
    private static int nearest(final int v, final int[] q, final int x, final int y, final int w, final int h) {
        int ret = 255;
        for (int yy = Math.max(0, y - Change.REACH); yy <= Math.min(h - 1, y + Change.REACH); yy++)
            for (int xx = Math.max(0, x - Change.REACH); xx <= Math.min(w - 1, x + Change.REACH); xx++) {
                ret = Math.min(ret, Math.abs(v - q[yy * w + xx]));
                if (ret <= Change.TOLERANCE) return ret;
            }
        return ret;
    }

    /** The largest sum over the squares, those flush with the right and bottom edges included, and where it is. */
    private static double[] densest(final double[] v, final int w, final int h) {

        final int stride = w + 1;
        final var table = new double[stride * (h + 1)];
        for (int y = 0; y < h; y++) {
            double row = 0;
            for (int x = 0; x < w; x++) {
                row += v[y * w + x];
                table[(y + 1) * stride + x + 1] = table[y * stride + x + 1] + row;
            }
        }

        final int cw = Math.min(Change.CELL, w);
        final int ch = Math.min(Change.CELL, h);
        final int step = Change.CELL / 2;
        final var ret = new double[3];
        for (int iy = 0; iy <= (h - ch + step - 1) / step; iy++)
            for (int ix = 0; ix <= (w - cw + step - 1) / step; ix++) {
                final int x = Math.min(ix * step, w - cw);
                final int y = Math.min(iy * step, h - ch);
                final double sum = table[(y + ch) * stride + x + cw] - table[y * stride + x + cw] //
                    - table[(y + ch) * stride + x] + table[y * stride + x];
                if (ret[0] < sum) {
                    ret[0] = sum;
                    ret[1] = x;
                    ret[2] = y;
                }
            }
        return ret;
    }

    /** [1, 4, 6, 4, 1] / 16 across and then down. */
    private static int[] blur(final int[] g, final int w, final int h) {

        final var across = new int[g.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                across[y * w + x] = binomial(g, y * w, 1, x, w);

        final var ret = new int[g.length];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                ret[y * w + x] = binomial(across, x, w, y, h);
        return ret;
    }

    private static final int[] BINOMIAL = { 1, 4, 6, 4, 1 };

    /** The weighted mean around i of the n values v[from + k * step], repeating the end values. */
    private static int binomial(final int[] v, final int from, final int step, final int i, final int n) {
        int sum = 0;
        for (int k = 0; k < BINOMIAL.length; k++)
            sum += BINOMIAL[k] * v[from + Math.clamp(i + k - 2, 0, n - 1) * step];
        return sum / 16;
    }
}
