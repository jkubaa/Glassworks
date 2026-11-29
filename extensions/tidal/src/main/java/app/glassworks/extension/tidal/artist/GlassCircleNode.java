package app.glassworks.extension.tidal.artist;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import androidx.compose.ui.Modifier;
import androidx.compose.ui.geometry.Rect;
import androidx.compose.ui.graphics.AndroidCanvas_androidKt;
import androidx.compose.ui.graphics.drawscope.ContentDrawScope;
import androidx.compose.ui.layout.LayoutCoordinates;
import androidx.compose.ui.node.DelegatableNodeKt;
import androidx.compose.ui.node.DelegatableNode_androidKt;
import androidx.compose.ui.node.DrawModifierNode;

/**
 * Draws a light glass circle behind the content it modifies: a faint white fill, a sheen across
 * the top and a rim that is brighter at the top and bottom, in the same style as the liquid glass
 * pills. Monochrome, so it suits TIDAL's black and white buttons. It does not blur what is behind
 * it, since these buttons sit on the artist photo inside the page being drawn.
 */
final class GlassCircleNode extends Modifier.Node implements DrawModifierNode {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float density = 1f;
    private float gradientSize = -1f;

    GlassCircleNode() {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x24FFFFFF);
        sheen.setStyle(Paint.Style.FILL);
        rim.setStyle(Paint.Style.STROKE);
    }

    @Override
    public void onAttach() {
        density = DelegatableNode_androidKt.requireView(this).getResources().getDisplayMetrics().density;
    }

    @Override
    public void draw(ContentDrawScope scope) {
        LayoutCoordinates coordinates = DelegatableNodeKt.requireLayoutCoordinates(this);
        Rect bounds = coordinates.localBoundingBoxOf(coordinates, false);
        float size = Math.min(bounds.getWidth(), bounds.getHeight());
        if (size > 0f) {
            Canvas canvas = AndroidCanvas_androidKt.getNativeCanvas(scope.getDrawContext().getCanvas());
            float cx = bounds.getWidth() / 2f;
            float cy = bounds.getHeight() / 2f;
            float radius = size / 2f;
            float top = cy - radius;
            if (size != gradientSize) {
                gradientSize = size;
                sheen.setShader(new LinearGradient(0f, top, 0f, top + size * 0.55f,
                        0x2EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                rim.setShader(new LinearGradient(0f, top, 0f, top + size,
                        new int[]{0xA6FFFFFF, 0x1FFFFFFF, 0x1AFFFFFF, 0x59FFFFFF},
                        new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                rim.setStrokeWidth(1.2f * density);
            }
            canvas.drawCircle(cx, cy, radius, fill);
            canvas.drawCircle(cx, cy, radius, sheen);
            canvas.drawCircle(cx, cy, radius - rim.getStrokeWidth() / 2f, rim);
        }
        scope.drawContent();
    }
}
