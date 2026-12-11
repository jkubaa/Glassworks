package app.glassworks.extension.tidal.player;

import android.animation.ValueAnimator;
import android.graphics.Color;

import androidx.compose.runtime.Composer;
import androidx.compose.runtime.MutableFloatState;
import androidx.compose.runtime.MutableLongState;
import androidx.compose.runtime.PrimitiveSnapshotStateKt;
import androidx.compose.runtime.SnapshotLongStateKt;
import androidx.compose.ui.Alignment;
import androidx.compose.ui.Modifier;
import androidx.compose.ui.ZIndexModifierKt;

import app.glassworks.extension.tidal.pill.ComposeCompat;
import app.glassworks.extension.tidal.settings.GlassworksSettings;

import java.lang.reflect.Method;

/**
 * Hooks for TIDAL's Compose now playing screen ({@code com.tidal.android.feature.playerscreen}),
 * called from the "Now playing" patch.
 * <p>
 * A quieter player: the artwork color glows from the top and fades into black, nothing sits in a
 * container (no fills behind the round buttons), and the secondary parts (artist, times, shuffle
 * and repeat, the round icons) take a pale shade of the artwork color instead of grey. TIDAL's own
 * pieces stay: its white title and play button, and the audio quality in its tier color.
 * <p>
 * The colors are read from snapshot state, while drawing or composing, so they follow TIDAL's
 * color animation between tracks.
 */
@SuppressWarnings("unused")
public final class NowPlayingHook {

    /** TIDAL's thumb grows to this scale while pressed. */
    private static final float THUMB_PRESSED_SCALE = 1.2f;
    /** The tint's saturation: a share of the artwork color's, capped, so it stays pale. */
    private static final float TINT_SATURATION_SHARE = 0.55f;
    private static final float TINT_MAX_SATURATION = 0.35f;
    /** Opacity of the tint on text, and on TIDAL's secondary icons (shuffle, repeat). */
    private static final int TEXT_TINT_ALPHA = 0xD9;
    private static final int ICON_TINT_ALPHA = 0xB3;

    /** The player's background color (packed Compose Color), as TIDAL animates it. */
    static final MutableLongState BACKGROUND = SnapshotLongStateKt.mutableLongStateOf(0L);
    /** The slider's value, 0 to 1. */
    static final MutableFloatState PROGRESS = PrimitiveSnapshotStateKt.mutableFloatStateOf(0f);
    /** How far the scrubber is pressed: 0 at rest, 1 while dragging. */
    static final MutableFloatState PRESS = PrimitiveSnapshotStateKt.mutableFloatStateOf(0f);

    private NowPlayingHook() {
    }

    private static boolean styled() {
        return GlassworksSettings.isNowPlayingGlass();
    }

    /**
     * The tint for secondary text and icons: the artwork color's hue, pale and bright, at
     * {@link #TEXT_TINT_ALPHA}. White when there is no artwork color.
     */
    static int tintArgb() {
        return (TEXT_TINT_ALPHA << 24) | (paleRgb() & 0xFFFFFF);
    }

    private static int paleRgb() {
        long color = BACKGROUND.getLongValue();
        if (color == 0L || ColorUtil.alpha(color) < 0.1f) {
            return 0xFFFFFF;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(ColorUtil.argb(color), hsv);
        hsv[1] = Math.min(hsv[1] * TINT_SATURATION_SHARE, TINT_MAX_SATURATION);
        hsv[2] = 1f;
        return Color.HSVToColor(hsv);
    }

    // region Background

    /** Injected at the start of PlayerBackground, with its color (TIDAL's animated artwork color). */
    public static void background(long color) {
        if (BACKGROUND.getLongValue() != color) {
            BACKGROUND.setLongValue(color);
        }
    }

    /** Wraps the filled-color background's modifier: a glow that fades it into black. */
    public static Modifier backgroundModifier(Modifier modifier) {
        if (!styled() || modifier == null) {
            return modifier;
        }
        return modifier.then(GlowElement.INSTANCE);
    }

    // endregion

    // region Secondary text and icons

    /** A grey label (the artist, the times): drawn in the artwork's pale tint. */
    public static Modifier secondaryTextModifier(Modifier modifier) {
        if (!styled() || modifier == null) {
            return modifier;
        }
        return modifier.then(TintElement.INSTANCE);
    }

    /**
     * The color of TIDAL's secondary playback icons (shuffle, repeat, block), white at 50%: the
     * artwork's pale tint instead. Read during composition, so the row recomposes with the color.
     */
    public static long secondaryIconColor(long color) {
        if (!styled()) {
            return color;
        }
        int argb = (ICON_TINT_ALPHA << 24) | (paleRgb() & 0xFFFFFF);
        return ((long) argb & 0xFFFFFFFFL) << 32;
    }

    /** The chip behind shuffle and repeat while on, white at 10%: the artwork's pale tint. */
    private static final int ACTIVE_CHIP_ALPHA = 0x33;

    /** Shuffle's and repeat's icon while on (white): the artwork's pale tint, opaque. */
    public static long activeIconColor(long color) {
        if (!styled()) {
            return color;
        }
        int argb = 0xFF000000 | (paleRgb() & 0xFFFFFF);
        return ((long) argb & 0xFFFFFFFFL) << 32;
    }

    /** The chip behind shuffle and repeat while on: the artwork's pale tint, faint. */
    public static long activeChipColor(long color) {
        if (!styled()) {
            return color;
        }
        int argb = (ACTIVE_CHIP_ALPHA << 24) | (paleRgb() & 0xFFFFFF);
        return ((long) argb & 0xFFFFFFFFL) << 32;
    }

    /** The synced lyrics other than the current line (TIDAL's 30% grey): the artwork's pale tint. */
    private static final int LYRICS_OTHER_ALPHA = 0x73;

    public static long lyricsOtherLines(long color) {
        if (!styled()) {
            return color;
        }
        int argb = (LYRICS_OTHER_ALPHA << 24) | (paleRgb() & 0xFFFFFF);
        return ((long) argb & 0xFFFFFFFFL) << 32;
    }

    /** How much taller the lyrics' bottom fade is, in dp. */
    private static final float LYRICS_FADE_EXTRA_DP = 180f;

    /** The height of the lyrics' bottom fade (their bottom padding, in dp): taller. */
    public static float lyricsFade(float bottom) {
        return styled() ? bottom + LYRICS_FADE_EXTRA_DP : bottom;
    }

    // endregion

    // region Round buttons

    /** The cast button: a bare icon in the artwork's tint. */
    public static Modifier castModifier(Modifier modifier) {
        if (!styled() || modifier == null) {
            return modifier;
        }
        return modifier.then(TintElement.INSTANCE);
    }

    /**
     * The cast button's fill. TIDAL fills it with a translucent grey when idle, and an opaque color
     * while casting: the idle fill goes, the casting one stays.
     */
    public static long castBackground(long color) {
        if (!styled()) {
            return color;
        }
        return ColorUtil.alpha(color) < 0.5f ? 0L : color;
    }

    /**
     * The round icon buttons (queue, share, more, minimize, maximize), on their Modifier: bare
     * icons in the artwork's tint. Their fill is removed by {@link #iconButtonStyle}.
     */
    public static Modifier iconButtonModifier(Modifier modifier) {
        boolean lyrics = lyricsIcon;
        lyricsIcon = false;
        if (!styled() || modifier == null || (lyrics && shownLyricsSelected)) {
            return modifier;
        }
        return modifier.then(TintElement.INSTANCE);
    }

    /**
     * The style of a round icon button (Square Market's icon button style, a Kotlin data class),
     * copied without its background. Its constructor takes the fields in their declared (name)
     * order; the background is the 2nd and may be null. If the class does not look like that, the
     * style is returned unchanged.
     */
    public static Object iconButtonStyle(Object style) {
        if (!styled() || style == null) {
            return style;
        }
        try {
            return IconButtonStyles.withoutBackground(style, IconButtonStyles.ICON_BUTTON);
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.e("Glassworks", "Failed to remove the icon button background", e);
            return style;
        }
    }

    /** Whether the Lyrics button being composed is selected (lyrics open). */
    private static boolean lyricsSelected;

    /** Injected at the start of LyricsButton, with whether it is selected. */
    public static void lyricsButton(boolean selected) {
        lyricsSelected = selected;
    }

    /**
     * The Lyrics button's style (Square Market's text button style): without its fill while not
     * selected, so it reads as plain text. Selected, it keeps TIDAL's filled look.
     */
    public static Object lyricsButtonStyle(Object style) {
        if (!styled() || style == null || lyricsSelected) {
            return style;
        }
        try {
            return IconButtonStyles.withoutBackground(style, IconButtonStyles.TEXT_BUTTON);
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.e("Glassworks", "Failed to remove the Lyrics button background", e);
            return style;
        }
    }

    /** The Lyrics button's Modifier: its label in the artwork's tint while not selected. */
    public static Modifier lyricsButtonModifier(Modifier modifier) {
        if (!styled() || modifier == null || lyricsSelected) {
            return modifier;
        }
        return modifier.then(TintElement.INSTANCE);
    }

    // endregion

    // region Full-bleed artwork

    /** How far the lyrics are shown: 0 hidden, 1 shown; animated like TIDAL's cover (300ms). */
    static final MutableFloatState LYRICS = PrimitiveSnapshotStateKt.mutableFloatStateOf(0f);
    private static final long LYRICS_ANIMATION_MS = 300L;

    private static float coverPaddingDp;

    /** The player screen's coordinates (its background), set by the glow while it is placed. */
    static volatile java.lang.ref.WeakReference<androidx.compose.ui.layout.LayoutCoordinates> screen;
    private static Boolean lyricsShown;
    private static ValueAnimator lyricsAnimator;

    private static boolean fullBleed() {
        return styled() && GlassworksSettings.isNowPlayingFullBleed();
    }

    static float coverPaddingDp() {
        return coverPaddingDp;
    }

    /** The cover pager's padding (dp) around the cover, recorded to scale the cover to full width. */
    public static float coverPadding(float paddingDp) {
        coverPaddingDp = paddingDp;
        return paddingDp;
    }

    /**
     * CoverPager's 5th argument: true while it shows the big cover, false while lyrics are shown
     * (the small cover). Eases the full-bleed effect in and out with TIDAL's cover animation.
     */
    public static boolean coverMode(boolean bigCover) {
        boolean shown = !bigCover;
        Boolean previous = lyricsShown;
        if (previous != null && previous == shown) {
            return bigCover;
        }
        lyricsShown = shown;
        float target = shown ? 1f : 0f;
        if (lyricsAnimator != null) {
            lyricsAnimator.cancel();
        }
        if (previous == null) {
            LYRICS.setFloatValue(target);
            return bigCover;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(LYRICS.getFloatValue(), target);
        animator.setDuration(LYRICS_ANIMATION_MS);
        animator.addUpdateListener(a -> LYRICS.setFloatValue((Float) a.getAnimatedValue()));
        lyricsAnimator = animator;
        animator.start();
        return bigCover;
    }

    /** The cover pager's Modifier: drawn full-bleed. */
    public static Modifier coverModifier(Modifier modifier) {
        if (!fullBleed() || modifier == null) {
            return modifier;
        }
        return modifier.then(FullBleedElement.INSTANCE);
    }

    /**
     * The box around the cover pager: drawn behind its siblings, so the top row (avatar, Lyrics,
     * cast) stays over the full-bleed artwork.
     */
    public static Modifier coverBoxModifier(Modifier modifier) {
        if (!fullBleed() || modifier == null) {
            return modifier;
        }
        return ZIndexModifierKt.zIndex(modifier, -1f);
    }

    // endregion

    // region One bottom row, and Playing from by the avatar

    /*
     * With the full-bleed artwork, the bottom of the screen is one row, spread evenly: Lyrics,
     * cast, queue and more. Share leaves it (it is in the more menu), and "Playing from" moves to
     * the top row, next to the artist's avatar.
     *
     * The top row's Lyrics and cast calls, and the bottom row's queue and "Playing from" calls, are
     * redirected here: they record their arguments and draw nothing. The share call draws Lyrics,
     * cast and queue in its place. One function composes both rows, the top row first, so the
     * recorded arguments are those of the same pass.
     *
     * "Playing from" is drawn in the top row, before the bottom row records it, so it is kept in
     * fields that the top row reads through a snapshot state, bumped when they change.
     */

    private static final int BOTTOM_ROW_GROUP = 0x6C5C_A570;
    private static final int SOURCE_GROUP = 0x6C5C_A571;
    private static final int LYRICS_ON_GROUP = 0x6C5C_A572;
    private static final int LYRICS_OFF_GROUP = 0x6C5C_A573;
    private static final int LYRICS_ICON_GROUP = 0x6C5C_A574;
    private static final float SOURCE_GAP_DP = 12f;

    private static Method lyricsButton;
    private static Method castButton;
    private static Method queueButton;
    private static Method shareButton;
    private static Method sourceLabel;

    private static boolean lyricsPending;
    private static Object lyricsClick;
    private static boolean lyricsSelectedArg;

    private static boolean castPending;
    private static Object castState;
    private static Object castClick;

    private static boolean queuePending;
    private static Object queueClick;

    /** "Playing from", as last seen in the bottom row; read by the top row. */
    private static Object sourceClick;
    private static String sourceText;
    private static final MutableLongState SOURCE_VERSION = SnapshotLongStateKt.mutableLongStateOf(0L);
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private static boolean moveButtons() {
        return fullBleed() && lyricsButton != null && castButton != null && queueButton != null
                && shareButton != null && sourceLabel != null;
    }

    /**
     * The composables, as "Lclass;->name" separated by '|' (resolved once, by reflection):
     * Lyrics, cast, queue, share and "Playing from".
     */
    public static void buttonTargets(String targets) {
        if (lyricsButton != null) {
            return;
        }
        String[] parts = targets.split("\\|");
        if (parts.length != 5) {
            return;
        }
        lyricsButton = staticMethod(parts[0], 5);
        castButton = staticMethod(parts[1], 5);
        queueButton = staticMethod(parts[2], 4);
        shareButton = staticMethod(parts[3], 4);
        sourceLabel = staticMethod(parts[4], 5);
    }

    private static Method staticMethod(String target, int parameters) {
        try {
            int arrow = target.indexOf(";->");
            String className = target.substring(1, arrow).replace('/', '.');
            String name = target.substring(arrow + 3);
            Class<?> type = Class.forName(className, false, NowPlayingHook.class.getClassLoader());
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().equals(name)
                        && java.lang.reflect.Modifier.isStatic(method.getModifiers())
                        && method.getParameterTypes().length == parameters) {
                    method.setAccessible(true);
                    return method;
                }
            }
        } catch (Throwable ignored) {
            // Falls back to TIDAL's rows.
        }
        return null;
    }

    private static void call(Method method, Object... arguments) {
        try {
            method.invoke(null, arguments);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new RuntimeException(cause);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    /** The top row's Lyrics button (Modifier, onClick, selected, Composer, changed). */
    public static void topLyrics(Modifier modifier, Object onClick, boolean selected, Composer composer, int changed) {
        if (moveButtons()) {
            lyricsPending = true;
            lyricsClick = onClick;
            lyricsSelectedArg = selected;
            return;
        }
        call(lyricsButton, modifier, onClick, selected, composer, changed);
    }

    /** The top row's cast button (state, onClick, Modifier, Composer, changed). */
    public static void topCast(Object state, Object onClick, Modifier modifier, Composer composer, int changed) {
        if (moveButtons()) {
            castPending = true;
            castState = state;
            castClick = onClick;
            return;
        }
        call(castButton, state, onClick, modifier, composer, changed);
    }

    /** The bottom row's queue button (changed, onClick, Composer, Modifier). */
    public static void rowQueue(int changed, Object onClick, Composer composer, Modifier modifier) {
        if (moveButtons()) {
            queuePending = true;
            queueClick = onClick;
            return;
        }
        call(queueButton, changed, onClick, composer, modifier);
    }

    /** The bottom row's "Playing from" label (changed, onClick, Composer, Modifier, text). */
    public static void rowSource(int changed, Object onClick, Composer composer, Modifier modifier, String text) {
        if (moveButtons()) {
            if (onClick != sourceClick || !java.util.Objects.equals(text, sourceText)) {
                // Outside composition: the top row, already composed, picks it up next frame.
                MAIN.post(() -> {
                    sourceClick = onClick;
                    sourceText = text;
                    SOURCE_VERSION.setLongValue(SOURCE_VERSION.getLongValue() + 1);
                });
            }
            return;
        }
        call(sourceLabel, changed, onClick, composer, modifier, text);
    }

    /** The bottom row's share button (changed, onClick, Composer, Modifier): Lyrics, cast and queue instead. */
    public static void rowShare(int changed, Object onClick, Composer composer, Modifier modifier) {
        if (!moveButtons()) {
            call(shareButton, changed, onClick, composer, modifier);
            return;
        }
        composer.startReplaceGroup(BOTTOM_ROW_GROUP);
        if (lyricsPending) {
            // Drawn as the queue button with the lyrics icon and label (see queueIcon), white
            // while the lyrics are shown. A group per state, so the button is drawn anew when it
            // changes (its arguments alone do not).
            shownLyricsClick = lyricsClick;
            shownLyricsSelected = lyricsSelectedArg;
            composer.startReplaceGroup(lyricsSelectedArg ? LYRICS_ON_GROUP : LYRICS_OFF_GROUP);
            call(queueButton, 0, lyricsClick, composer, null);
            composer.endReplaceGroup();
        }
        if (castPending) {
            call(castButton, castState, castClick, null, composer, 0);
        }
        if (queuePending) {
            call(queueButton, 0, queueClick, composer, null);
        }
        composer.endReplaceGroup();
        lyricsPending = false;
        lyricsClick = null;
        castPending = false;
        castState = null;
        castClick = null;
        queuePending = false;
        queueClick = null;
    }

    /** The Lyrics click handler last drawn in the bottom row, and whether the lyrics were shown. */
    private static Object shownLyricsClick;
    private static boolean shownLyricsSelected;

    /**
     * Whether the queue button being composed is the Lyrics one: set by {@link #queueButtonClick}
     * just before its icon, label and Modifier are read, and cleared by {@link #iconButtonModifier}.
     */
    private static boolean lyricsIcon;

    /** Injected in the queue button, with its click handler, before its icon and label. */
    public static void queueButtonClick(Object onClick) {
        lyricsIcon = moveButtons() && onClick != null && onClick == shownLyricsClick;
    }

    private static Object lyricsPainter;
    private static int lyricsDrawable;

    /**
     * The queue button's icon (a composable lambda returning a Painter): TIDAL's lyrics icon for
     * the Lyrics button. The same lambda each time, so the button does not see it change.
     */
    public static Object queueIcon(Object icon) {
        if (!lyricsIcon || icon == null) {
            return icon;
        }
        if (lyricsDrawable == 0) {
            lyricsDrawable = resource("ic_media_lyrics_large", "drawable");
            if (lyricsDrawable == 0) {
                lyricsIcon = false;
                return icon;
            }
        }
        if (lyricsPainter == null || !icon.getClass().getInterfaces()[0].isInstance(lyricsPainter)) {
            Class<?>[] types = icon.getClass().getInterfaces();
            lyricsPainter = java.lang.reflect.Proxy.newProxyInstance(icon.getClass().getClassLoader(), types,
                    (proxy, method, arguments) -> {
                        switch (method.getName()) {
                            case "equals":
                                return proxy == arguments[0];
                            case "hashCode":
                                return System.identityHashCode(proxy);
                            case "toString":
                                return "GlassworksLyricsIcon";
                            default:
                                Composer composer = (Composer) arguments[0];
                                composer.startReplaceGroup(LYRICS_ICON_GROUP);
                                Object painter = androidx.compose.ui.res.PainterResources_androidKt
                                        .painterResource(lyricsDrawable, composer, 0);
                                composer.endReplaceGroup();
                                return painter;
                        }
                    });
        }
        return lyricsPainter;
    }

    /** The queue button's label (its content description): "Lyrics" for the Lyrics button. */
    public static String queueLabel(String label) {
        if (!lyricsIcon) {
            return label;
        }
        int id = resource("lyrics", "string");
        return id != 0 ? application().getString(id) : "Lyrics";
    }

    private static android.app.Application application() {
        try {
            return (android.app.Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static int resource(String name, String type) {
        android.app.Application application = application();
        return application.getResources().getIdentifier(name, type, application.getPackageName());
    }

    /** The bottom row's arrangement: spread evenly, once "Playing from" leaves it. */
    public static Object bottomRowArrangement(Object arrangement) {
        if (!moveButtons()) {
            return arrangement;
        }
        try {
            Class<?> type = Class.forName("androidx.compose.foundation.layout.Arrangement");
            Object instance = type.getField("INSTANCE").get(null);
            return type.getMethod("getSpaceBetween").invoke(instance);
        } catch (Throwable ignored) {
            return arrangement;
        }
    }

    /**
     * Called in the top row after the weighted spacer, in its right corner: draws "Playing from". It fades out while the
     * lyrics are shown, when the small cover takes the avatar's place.
     */
    public static void topSource(Composer composer) {
        composer.startReplaceGroup(SOURCE_GROUP);
        SOURCE_VERSION.getLongValue();
        if (moveButtons() && sourceText != null && sourceClick != null) {
            Modifier modifier = ComposeCompat.padding(Modifier.Companion, SOURCE_GAP_DP, 0f, 0f, 0f)
                    .then(new FadeElement());
            if (styled()) {
                // "Playing from", the top of its two equal lines, in the tint like the artist.
                modifier = modifier.then(TintElement.TOP_HALF);
            }
            sourceInTop = true;
            try {
                call(sourceLabel, 0, sourceClick, composer, modifier, sourceText);
            } finally {
                sourceInTop = false;
            }
        }
        composer.endReplaceGroup();
    }

    /** Whether "Playing from" is being composed in the top row. */
    private static boolean sourceInTop;

    /**
     * The horizontal alignment of "Playing from"'s two lines (start): at the end in the top row,
     * where the label sits in the right corner.
     */
    public static Alignment.Horizontal sourceAlignment(Alignment.Horizontal alignment) {
        return sourceInTop ? Alignment.Companion.getEnd() : alignment;
    }

    // region Seekbar

    /** Injected at the start of PlaybackSlider, with its value (0 to 1). */
    public static void sliderValue(float value) {
        if (PROGRESS.getFloatValue() != value) {
            PROGRESS.setFloatValue(value);
        }
    }

    /**
     * The thumb's scale: TIDAL animates it from 1 to 1.2 while the slider is pressed. The track
     * grows with it instead, and the thumb is hidden.
     */
    public static float thumbScale(float scale) {
        if (!styled()) {
            return scale;
        }
        float press = Math.max(0f, Math.min(1f, (scale - 1f) / (THUMB_PRESSED_SCALE - 1f)));
        if (PRESS.getFloatValue() != press) {
            PRESS.setFloatValue(press);
        }
        return 0f;
    }

    /** The track's modifier: Glassworks draws the track instead of TIDAL. */
    public static Modifier trackModifier(Modifier modifier) {
        if (!styled() || modifier == null) {
            return modifier;
        }
        return modifier.then(TrackElement.INSTANCE);
    }

    // endregion
}
