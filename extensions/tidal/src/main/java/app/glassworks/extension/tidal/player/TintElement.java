package app.glassworks.extension.tidal.player;

import android.graphics.BlendMode;
import android.graphics.BlendModeColorFilter;
import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.compose.ui.Modifier;
import androidx.compose.ui.geometry.Rect;
import androidx.compose.ui.graphics.AndroidCanvas_androidKt;
import androidx.compose.ui.graphics.drawscope.ContentDrawScope;
import androidx.compose.ui.layout.LayoutCoordinates;
import androidx.compose.ui.node.DelegatableNodeKt;
import androidx.compose.ui.node.DrawModifierNode;
import androidx.compose.ui.node.ModifierNodeElement;

/**
 * Recolors the content it modifies (grey text or an icon) with {@link NowPlayingHook#tintArgb()},
 * a pale shade of the artwork color, keeping the content's own transparency. The tint is read from
 * snapshot state while drawing, so it follows TIDAL's color animation between tracks.
 */
final class TintElement extends ModifierNodeElement<TintElement.Node> {

    static final TintElement INSTANCE = new TintElement(1f);
    /** Tints only the top half of the content (the first of two equal lines). */
    static final TintElement TOP_HALF = new TintElement(0.5f);

    /** The share of the content's height, from the top, that is tinted. */
    private final float top;

    private TintElement(float top) {
        this.top = top;
    }

    @Override
    public Node create() {
        return new Node(top);
    }

    @Override
    public void update(Node node) {
        // Nothing to update.
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TintElement && ((TintElement) other).top == top;
    }

    @Override
    public int hashCode() {
        return 0x7_1E7 + Float.hashCode(top);
    }

    static final class Node extends Modifier.Node implements DrawModifierNode {

        private final Paint layerPaint = new Paint();
        private int filterColor;
        private final float top;

        Node(float top) {
            this.top = top;
        }

        @Override
        public void draw(ContentDrawScope scope) {
            int tint = NowPlayingHook.tintArgb();
            LayoutCoordinates coordinates = DelegatableNodeKt.requireLayoutCoordinates(this);
            Rect bounds = coordinates.localBoundingBoxOf(coordinates, false);
            if (bounds.getWidth() <= 0f || bounds.getHeight() <= 0f) {
                scope.drawContent();
                return;
            }
            if (tint != filterColor || layerPaint.getColorFilter() == null) {
                filterColor = tint;
                layerPaint.setColorFilter(new BlendModeColorFilter(tint, BlendMode.SRC_IN));
            }
            Canvas canvas = AndroidCanvas_androidKt.getNativeCanvas(scope.getDrawContext().getCanvas());
            float split = bounds.getHeight() * top;
            if (split < bounds.getHeight()) {
                int below = canvas.save();
                canvas.clipRect(0f, split, bounds.getWidth(), bounds.getHeight());
                scope.drawContent();
                canvas.restoreToCount(below);
            }
            int save = canvas.saveLayer(0f, 0f, bounds.getWidth(), split, layerPaint);
            scope.drawContent();
            canvas.restoreToCount(save);
        }
    }
}
