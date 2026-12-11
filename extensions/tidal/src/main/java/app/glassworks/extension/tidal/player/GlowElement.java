package app.glassworks.extension.tidal.player;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.compose.ui.Modifier;
import androidx.compose.ui.geometry.Rect;
import androidx.compose.ui.graphics.AndroidCanvas_androidKt;
import androidx.compose.ui.graphics.drawscope.ContentDrawScope;
import androidx.compose.ui.layout.LayoutCoordinates;
import androidx.compose.ui.node.DelegatableNodeKt;
import androidx.compose.ui.node.DrawModifierNode;
import androidx.compose.ui.node.LayoutAwareModifierNode;
import androidx.compose.ui.node.ModifierNodeElement;

/**
 * Over TIDAL's filled-color player background: the artwork color glows from the top and fades
 * into black by the controls, so the glass dock and text sit on a dark base (TIDAL's black)
 * while the artwork's color still leads the screen.
 */
final class GlowElement extends ModifierNodeElement<GlowElement.Node> {

    static final GlowElement INSTANCE = new GlowElement();

    /** Black over the color, from the top of the screen to the bottom. */
    private static final float[] FADE_STOPS = {0f, 0.35f, 0.7f, 1f};
    private static final int[] FADE_COLORS = {0x00000000, 0x33000000, 0xB3000000, 0xE6000000};
    /** A soft light behind the artwork (white at 8%). */
    private static final int LIGHT_COLOR = 0x14FFFFFF;

    private GlowElement() {
    }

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
        return other instanceof GlowElement;
    }

    @Override
    public int hashCode() {
        return 0x6_10_3;
    }

    static final class Node extends Modifier.Node implements DrawModifierNode, LayoutAwareModifierNode {

        /** Records the player screen's coordinates, which the full-bleed cover is placed against. */
        @Override
        public void onPlaced(LayoutCoordinates coordinates) {
            NowPlayingHook.screen = new java.lang.ref.WeakReference<>(coordinates);
        }

        @Override
        public void onDetach() {
            NowPlayingHook.screen = null;
        }


        private final Paint fadePaint = new Paint();
        private final Paint lightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float shaderWidth = -1f;
        private float shaderHeight = -1f;

        @Override
        public void draw(ContentDrawScope scope) {
            scope.drawContent();
            LayoutCoordinates coordinates = DelegatableNodeKt.requireLayoutCoordinates(this);
            Rect bounds = coordinates.localBoundingBoxOf(coordinates, false);
            float width = bounds.getWidth();
            float height = bounds.getHeight();
            if (width <= 0f || height <= 0f) {
                return;
            }
            if (width != shaderWidth || height != shaderHeight) {
                shaderWidth = width;
                shaderHeight = height;
                fadePaint.setShader(new LinearGradient(0f, 0f, 0f, height, FADE_COLORS, FADE_STOPS,
                        Shader.TileMode.CLAMP));
                float radius = Math.max(width, height * 0.45f);
                lightPaint.setShader(new RadialGradient(width / 2f, height * 0.3f, radius,
                        LIGHT_COLOR, 0x00FFFFFF, Shader.TileMode.CLAMP));
            }
            Canvas canvas = AndroidCanvas_androidKt.getNativeCanvas(scope.getDrawContext().getCanvas());
            canvas.drawRect(0f, 0f, width, height, lightPaint);
            canvas.drawRect(0f, 0f, width, height, fadePaint);
        }
    }
}
