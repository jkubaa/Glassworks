package app.glassworks.extension.tidal.player;

import android.graphics.Canvas;

import androidx.compose.ui.Modifier;
import androidx.compose.ui.geometry.Rect;
import androidx.compose.ui.graphics.AndroidCanvas_androidKt;
import androidx.compose.ui.graphics.drawscope.ContentDrawScope;
import androidx.compose.ui.layout.LayoutCoordinates;
import androidx.compose.ui.node.DelegatableNodeKt;
import androidx.compose.ui.node.DrawModifierNode;
import androidx.compose.ui.node.ModifierNodeElement;

/**
 * Fades its content out as the lyrics are shown ({@link NowPlayingHook#LYRICS}), read at draw
 * time, so the fade follows TIDAL's lyrics animation without recomposing.
 */
final class FadeElement extends ModifierNodeElement<FadeElement.Node> {

    @Override
    public Node create() {
        return new Node();
    }

    @Override
    public void update(Node node) {
        // Nothing to update.
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FadeElement;
    }

    @Override
    public int hashCode() {
        return 0x7_FADE;
    }

    static final class Node extends Modifier.Node implements DrawModifierNode {

        @Override
        public void draw(ContentDrawScope scope) {
            float alpha = 1f - NowPlayingHook.LYRICS.getFloatValue();
            if (alpha >= 1f) {
                scope.drawContent();
                return;
            }
            if (alpha <= 0f) {
                return;
            }
            LayoutCoordinates coordinates = DelegatableNodeKt.requireLayoutCoordinates(this);
            Rect bounds = coordinates.localBoundingBoxOf(coordinates, false);
            Canvas canvas = AndroidCanvas_androidKt.getNativeCanvas(scope.getDrawContext().getCanvas());
            int layer = canvas.saveLayerAlpha(0f, 0f, bounds.getWidth(), bounds.getHeight(), Math.round(255 * alpha));
            scope.drawContent();
            canvas.restoreToCount(layer);
        }
    }
}
