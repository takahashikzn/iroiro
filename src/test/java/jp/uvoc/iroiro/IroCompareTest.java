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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static jp.uvoc.iroiro.IroCompare.*;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;


public class IroCompareTest {

    @Test
    public void changeIgnoresInkThatOnlyMoved() {
        final var base = strokes(0, false);
        for (final double dx: new double[] { 0.3, 0.5, 1, 1.4 })
            assertThat(change(base, strokes(dx, false)).score()).as("moved by %s", dx).isLessThan(1);
    }

    @Test
    public void changeFindsInkAddedOrTaken() {
        final var base = strokes(0, false);
        final var added = strokes(0, true);
        final var c = change(base, added);
        assertThat(c.appeared()).isGreaterThan(50);
        assertThat(c.vanished()).isZero();
        assertThat(c.x()).isBetween(180 + 12 - Change.CELL, 180);
        assertThat(c.y()).isBetween(110 + 12 - Change.CELL, 110);
        assertThat(change(added, base)).isEqualTo(new Change(c.vanished(), c.appeared(), c.x(), c.y()));

        final var dot = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        assertThat(change(dot, dot).score()).isZero();
    }

    @Test
    public void changeRejectsMismatchedDimensions() {
        final var a = new BufferedImage(5, 4, BufferedImage.TYPE_INT_RGB);
        final var b = new BufferedImage(4, 5, BufferedImage.TYPE_INT_RGB);
        assertThatIllegalArgumentException().isThrownBy(() -> change(a, b));
    }

    /** Antialiased bars of a few widths, a hairline and a circle moved right by dx; a 12px square at (180, 110) if asked. */
    private static BufferedImage strokes(final double dx, final boolean square) {
        final var img = new BufferedImage(240, 160, BufferedImage.TYPE_INT_RGB);
        final var g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 240, 160);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(Color.BLACK);
            if (square) g.fill(new Rectangle2D.Double(180, 110, 12, 12));
            g.translate(dx, 0);
            for (int i = 0; i < 8; i++) g.fill(new Rectangle2D.Double(20 + i * 12.3, 30, 1.5 + i % 3, 40));
            g.setStroke(new BasicStroke(1));
            g.draw(new Line2D.Double(20, 90, 200, 90));
            g.draw(new Ellipse2D.Double(130, 25, 30, 30));
        } finally { g.dispose(); }
        return img;
    }
}
