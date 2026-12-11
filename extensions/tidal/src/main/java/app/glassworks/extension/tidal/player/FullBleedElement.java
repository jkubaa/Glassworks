package app.glassworks.extension.tidal.player;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.view.WindowInsets;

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
 * Draws TIDAL's cover pager full-bleed: scaled so the cover spans the screen's width, starting
 * below the status bar (the top row draws over it), and faded out at its bottom into the
 * background. Behind the status bar, a blurred copy of the cover carries it up to the top edge, so
 * the cover has no seam there, with a light scrim keeping the status bar readable. Only drawing
 * changes: the pager keeps TIDAL's layout, so swiping between tracks works as before.
 * <p>
 * The effect eases out while lyrics are shown ({@link NowPlayingHook#LYRICS}), so TIDAL's own
 * animation to the small cover beside the lyrics plays as usual.
 */
final class FullBleedElement extends ModifierNodeElement<FullBleedElement.Node> {

    static final FullBleedElement INSTANCE = new FullBleedElement();

    /** Where the cover starts fading, as a share of its height, and where it is gone. */
    private static final float FADE_START = 0.55f;

    /** How far the blurred copy reaches below the cover before it is gone. */
    private static final float BOTTOM_BLUR_DP = 150f;

    /** How tall the sharp cover's fade into the blurred copy is, at its bottom (eased). */
    private static final float BOTTOM_FADE_DP = 120f;

    /** How far above TIDAL's cover center the cover is drawn. */
    private static final float LIFT_DP = 12f;

    /** A smoothstep fade from opaque to clear, for the blurred copy below the cover. */
    private static final float[] EASE_OUT_STOPS = new float[9];
    private static final int[] EASE_OUT_ALPHAS = new int[9];

    static {
        for (int i = 0; i < EASE_OUT_STOPS.length; i++) {
            float t = i / (float) (EASE_OUT_STOPS.length - 1);
            float alpha = 1f - t * t * (3f - 2f * t);
            EASE_OUT_STOPS[i] = t;
            EASE_OUT_ALPHAS[i] = Math.round(255 * alpha) << 24;
        }
    }

    /** How tall the fade between the sharp cover and the blurred copy is, at its edges. */
    private static final float TOP_FADE_DP = 56f;

    /** How tall the sharp cover's fade into the blurred copy is, at its top (eased). */
    private static final float SHARP_TOP_FADE_DP = 96f;

    /** The blur of the copy behind the status bar. */
    private static final float BLUR_DP = 24f;

    /** How much larger the blurred copy is drawn than the cover. */
    private static final float BLUR_SCALE = 1.2f;

    /**
     * The scrim at the top, under the status bar and the top row (avatar, Playing from): its
     * height, as a multiple of the status bar's, and its alpha.
     */
    private static final float SCRIM_HEIGHT = 4.5f;
    private static final int SCRIM_ALPHA = 0x66;

    /**
     * The sharp cover's mask: a smoothstep from edge to opaque over the top fade, opaque, then a
     * smoothstep back to edge over the bottom fade. {@link #edgeStops} gives the matching positions.
     */
    private static int[] edgeMask(int edgeAlpha) {
        int n = EASE_OUT_STOPS.length;
        int[] colors = new int[2 * n];
        for (int i = 0; i < n; i++) {
            float t = EASE_OUT_STOPS[i];
            float a = 1f - t * t * (3f - 2f * t);
            int fading = Math.round(edgeAlpha + (255 - edgeAlpha) * a) << 24;
            colors[n - 1 - i] = fading;
            colors[n + i] = fading;
        }
        return colors;
    }

    private static float[] edgeStops(float topFade, float bottomFade) {
        int n = EASE_OUT_STOPS.length;
        float[] stops = new float[2 * n];
        float start = 1f - bottomFade;
        for (int i = 0; i < n; i++) {
            stops[n - 1 - i] = topFade * (1f - EASE_OUT_STOPS[i]);
            stops[n + i] = start + bottomFade * EASE_OUT_STOPS[i];
        }
        return stops;
    }

    private FullBleedElement() {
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
        return other instanceof FullBleedElement;
    }

    @Override
    public int hashCode() {
        return 0x7_B1EED;
    }

    static final class Node extends Modifier.Node implements DrawModifierNode {

        private final Paint maskPaint = new Paint();
        private final Paint scrimPaint = new Paint();
        private final RenderNode art = new RenderNode("GlassworksArt");
        private final RenderNode blurred = new RenderNode("GlassworksArtBlur");
        private float blurRadius = -1f;
        private float density = 1f;

        Node() {
            maskPaint.setBlendMode(BlendMode.DST_IN);
            // The pager draws its neighbouring pages outside its bounds while swiping.
            art.setClipToBounds(false);
            blurred.setClipToBounds(false);
        }

        @Override
        public void onAttach() {
            density = DelegatableNode_androidKt.requireView(this).getResources().getDisplayMetrics().density;
        }

        /** The status bar's height (px), which the cover starts below. */
        private float statusBarTop() {
            WindowInsets insets = DelegatableNode_androidKt.requireView(this).getRootWindowInsets();
            if (insets == null) {
                return 0f;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return insets.getInsets(WindowInsets.Type.statusBars()).top;
            }
            return insets.getSystemWindowInsetTop();
        }

        @Override
        public void draw(ContentDrawScope scope) {
            float q = 1f - NowPlayingHook.LYRICS.getFloatValue();
            LayoutCoordinates coordinates = DelegatableNodeKt.requireLayoutCoordinates(this);
            Rect bounds = coordinates.localBoundingBoxOf(coordinates, false);
            float width = bounds.getWidth();
            float height = bounds.getHeight();
            java.lang.ref.WeakReference<LayoutCoordinates> screenRef = NowPlayingHook.screen;
            LayoutCoordinates screen = screenRef == null ? null : screenRef.get();
            float padding = NowPlayingHook.coverPaddingDp() * density;
            float cover = width - 2f * padding;
            if (q <= 0f || screen == null || !screen.isAttached() || !coordinates.isAttached()
                    || width <= 0f || height <= 0f || cover <= 0f) {
                scope.drawContent();
                return;
            }

            // The cover's offset in the player screen (not the window: TIDAL's sheet is moved by
            // translation, so window positions shift while it opens).
            Rect inScreen = screen.localBoundingBoxOf(coordinates, false);
            float left = inScreen.getLeft();
            float top = inScreen.getTop();
            Rect screenBounds = screen.localBoundingBoxOf(screen, false);
            float screenWidth = screenBounds.getWidth();
            float screenHeight = screenBounds.getHeight();
            if (screenWidth <= 0f) {
                scope.drawContent();
                return;
            }

            // Scales the cover (inset by the padding) to the full width, so none of it is cut off
            // at the sides, and centers it where TIDAL centers its cover: between the top row and
            // the title, lifted a little. It never goes above the status bar.
            float scale = screenWidth / cover;
            float tx = -left - scale * padding;
            float ty = height / 2f - scale * (padding + cover / 2f) - LIFT_DP * density;
            float artTop = top + ty + scale * padding;
            float statusBar = statusBarTop();
            if (artTop < statusBar) {
                ty += statusBar - artTop;
            }

            Canvas canvas = AndroidCanvas_androidKt.getNativeCanvas(scope.getDrawContext().getCanvas());
            if (!canvas.isHardwareAccelerated()) {
                drawFlat(scope, canvas, tx, ty, scale, q, padding, cover, width, height);
                return;
            }

            // Records the cover once, to draw it sharp and blurred.
            art.setPosition(0, 0, Math.round(width), Math.round(height));
            RecordingCanvas recording = art.beginRecording();
            androidx.compose.ui.graphics.drawscope.DrawContext context = scope.getDrawContext();
            androidx.compose.ui.graphics.Canvas previous = context.getCanvas();
            context.setCanvas(AndroidCanvas_androidKt.Canvas(recording));
            try {
                scope.drawContent();
            } finally {
                context.setCanvas(previous);
                art.endRecording();
            }
            float radius = BLUR_DP * density;
            if (radius != blurRadius) {
                blurRadius = radius;
                blurred.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            }
            // The blur's source is the cover with the clear space around it filled by the cover
            // mirrored across each edge and corner: blurred, its edges keep the cover's own colors
            // instead of darkening into that space, and its mirrored copies meet it seamlessly.
            blurred.setPosition(0, 0, Math.round(width), Math.round(height));
            RecordingCanvas blurRecording = blurred.beginRecording();
            float[] cellsX = {0f, padding, padding + cover, width};
            float[] cellsY = {0f, padding, padding + cover, height};
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 3; column++) {
                    blurRecording.save();
                    blurRecording.clipRect(cellsX[column], cellsY[row], cellsX[column + 1], cellsY[row + 1]);
                    float pivotX = column == 2 ? padding + cover : padding;
                    float pivotY = row == 2 ? padding + cover : padding;
                    blurRecording.scale(column == 1 ? 1f : -1f, row == 1 ? 1f : -1f, pivotX, pivotY);
                    blurRecording.drawRenderNode(art);
                    blurRecording.restore();
                }
            }
            blurred.endRecording();

            float s = 1f + (scale - 1f) * q;
            int save = canvas.save();
            canvas.translate(tx * q, ty * q);
            canvas.scale(s, s);
            float edgeFade = Math.min(TOP_FADE_DP * density / s, cover * 0.25f);
            float bottomBlur = BOTTOM_BLUR_DP * density / s;
            float coverBottom = padding + cover;

            // The blurred copy: in place under the sharp cover, and mirrored outward from just
            // inside its top edge (up to the top of the screen) and its bottom edge (fading into
            // the background before the title), so the colors carry on across both seams whatever
            // the cover. The blur darkens within a radius of the cover's edges (it takes in the
            // clear padding around it): the mirrors start that far inside and are drawn over it,
            // and the copies are wider than the cover, pushing the side edges off screen.
            // The layers' bounds are the screen, in the cover's (translated and scaled)
            // coordinates: with none, they would be limited to the pager's own bounds.
            float boundsLeft = (-left - tx * q) / s;
            float boundsRight = (screenWidth - left - tx * q) / s;
            float boundsTop = (-top - ty * q) / s;
            float boundsBottom = (screenHeight - top - ty * q) / s;
            int blurLayer = canvas.saveLayerAlpha(boundsLeft, boundsTop, boundsRight, boundsBottom, Math.round(255 * q));
            float centerX = padding + cover / 2f;
            float topPivot = padding;
            float bottomPivot = coverBottom;
            canvas.save();
            canvas.scale(BLUR_SCALE, 1f, centerX, topPivot);
            canvas.clipRect(boundsLeft, topPivot, boundsRight, bottomPivot);
            canvas.drawRenderNode(blurred);
            canvas.restore();
            canvas.save();
            canvas.clipRect(boundsLeft, boundsTop, boundsRight, topPivot);
            canvas.scale(BLUR_SCALE, -1f, centerX, topPivot);
            canvas.drawRenderNode(blurred);
            canvas.restore();
            canvas.save();
            canvas.clipRect(boundsLeft, bottomPivot, boundsRight, boundsBottom);
            canvas.scale(BLUR_SCALE, -1f, centerX, bottomPivot);
            canvas.drawRenderNode(blurred);
            canvas.restore();
            // Eased out (smoothstep), so it dissolves with no visible end.
            maskPaint.setShader(new LinearGradient(0f, coverBottom - edgeFade, 0f, coverBottom + bottomBlur,
                    EASE_OUT_ALPHAS, EASE_OUT_STOPS, Shader.TileMode.CLAMP));
            canvas.drawRect(boundsLeft, boundsTop, boundsRight, boundsBottom, maskPaint);
            canvas.restoreToCount(blurLayer);

            // The sharp cover, fading into the blurred copy at its top and bottom edges.
            int layer = canvas.saveLayer(boundsLeft, boundsTop, boundsRight, boundsBottom, null);
            canvas.drawRenderNode(art);
            int edgeAlpha = Math.round(255 * (1f - q));
            float bottomFade = Math.min(BOTTOM_FADE_DP * density / s, cover * 0.4f);
            float topFade = Math.min(SHARP_TOP_FADE_DP * density / s, cover * 0.3f);
            maskPaint.setShader(new LinearGradient(0f, padding, 0f, coverBottom,
                    edgeMask(edgeAlpha), edgeStops(topFade / cover, bottomFade / cover),
                    Shader.TileMode.CLAMP));
            canvas.drawRect(boundsLeft, boundsTop, boundsRight, boundsBottom, maskPaint);
            canvas.restoreToCount(layer);
            canvas.restoreToCount(save);

            // A light scrim under the status bar, in screen coordinates (local origin at the
            // cover's position in the screen).
            float scrimTop = -top;
            float scrimBottom = scrimTop + statusBar * SCRIM_HEIGHT;
            scrimPaint.setShader(new LinearGradient(0f, scrimTop, 0f, scrimBottom,
                    Math.round(SCRIM_ALPHA * q) << 24, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawRect(-left, scrimTop, -left + screenWidth, scrimBottom, scrimPaint);
        }

        /** Without hardware acceleration (no blur): the sharp cover with both fades. */
        private void drawFlat(ContentDrawScope scope, Canvas canvas, float tx, float ty, float scale,
                float q, float padding, float cover, float width, float height) {
            int save = canvas.save();
            canvas.translate(tx * q, ty * q);
            float s = 1f + (scale - 1f) * q;
            canvas.scale(s, s);
            int layer = canvas.saveLayer(-width, -height * 2f, 2f * width, 2f * height, null);
            scope.drawContent();
            float topFade = Math.min(TOP_FADE_DP * density / s, cover * 0.25f);
            int edgeAlpha = Math.round(255 * (1f - q));
            maskPaint.setShader(new LinearGradient(0f, padding, 0f, padding + cover,
                    new int[] {edgeAlpha << 24, 0xFF000000, 0xFF000000, edgeAlpha << 24},
                    new float[] {0f, topFade / cover, FADE_START, 1f},
                    Shader.TileMode.CLAMP));
            canvas.drawRect(-width, -height * 2f, 2f * width, 2f * height, maskPaint);
            canvas.restoreToCount(layer);
            canvas.restoreToCount(save);
        }
    }
}
