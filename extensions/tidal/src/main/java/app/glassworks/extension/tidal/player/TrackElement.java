package app.glassworks.extension.tidal.player;

import android.graphics.Canvas;
import android.graphics.Paint;

import androidx.compose.ui.Modifier;
import androidx.compose.ui.geometry.Rect;
import androidx.compose.ui.graphics.AndroidCanvas_androidKt;
import androidx.compose.ui.graphics.drawscope.ContentDrawScope;
import androidx.compose.ui.layout.LayoutCoordinates;
import androidx.compose.ui.node.DelegatableNodeKt;
import androidx.compose.ui.node.DelegatableNode_androidKt;
import androidx.compose.ui.node.DrawModifierNode;
import androidx.compose.ui.node.ModifierNodeElement;

/**
 * Draws the scrubber in place of TIDAL's track: a groove in the artwork's pale tint with TIDAL's
 * white fill, which grows from TIDAL's 4dp to {@link #PRESSED_HEIGHT_DP} while dragged (the thumb is
 * hidden). Reads the slider's value and press from snapshot state while drawing, so it redraws as
 * they change.
 */
final class TrackElement extends ModifierNodeElement<TrackElement.Node> {

    static final TrackElement INSTANCE = new TrackElement();

    private static final float REST_HEIGHT_DP = 4f;
    private static final float PRESSED_HEIGHT_DP = 10f;
    /** The groove: the tint at 25%, a little brighter while dragged. */
    private static final int GROOVE_ALPHA = 0x40;
    private static final int GROOVE_PRESSED_ALPHA = 0x59;

    private TrackElement() {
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
        return other instanceof TrackElement;
    }

    @Override
    public int hashCode() {
        return 0x7_2AC;
    }

    static final class Node extends Modifier.Node implements DrawModifierNode {

        private final Paint groovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float density = 1f;

        Node() {
            fillPaint.setColor(0xFFFFFFFF);
        }

        @Override
        public void onAttach() {
            density = DelegatableNode_androidKt.requireView(this).getResources().getDisplayMetrics().density;
        }

        @Override
        public void draw(ContentDrawScope scope) {
            // TIDAL's own track (drawContent) is not drawn.
            LayoutCoordinates coordinates = DelegatableNodeKt.requireLayoutCoordinates(this);
            Rect bounds = coordinates.localBoundingBoxOf(coordinates, false);
            float width = bounds.getWidth();
            float height = bounds.getHeight();
            if (width <= 0f || height <= 0f) {
                return;
            }
            float press = NowPlayingHook.PRESS.getFloatValue();
            float progress = Math.max(0f, Math.min(1f, NowPlayingHook.PROGRESS.getFloatValue()));

            float trackHeight = (REST_HEIGHT_DP + (PRESSED_HEIGHT_DP - REST_HEIGHT_DP) * press) * density;
            float top = height / 2f - trackHeight / 2f;
            float bottom = top + trackHeight;
            float radius = trackHeight / 2f;

            int grooveAlpha = Math.round(GROOVE_ALPHA + (GROOVE_PRESSED_ALPHA - GROOVE_ALPHA) * press);
            groovePaint.setColor(grooveAlpha << 24 | (NowPlayingHook.tintArgb() & 0xFFFFFF));

            Canvas canvas = AndroidCanvas_androidKt.getNativeCanvas(scope.getDrawContext().getCanvas());
            canvas.drawRoundRect(0f, top, width, bottom, radius, radius, groovePaint);

            float end = width * progress;
            if (end > 0f) {
                // At least a circle, so the start of a track shows as a dot rather than a sliver.
                float fillEnd = Math.max(end, Math.min(width, trackHeight));
                canvas.drawRoundRect(0f, top, fillEnd, bottom, radius, radius, fillPaint);
            }
        }
    }
}
