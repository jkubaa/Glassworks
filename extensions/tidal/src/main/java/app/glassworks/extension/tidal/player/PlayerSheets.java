package app.glassworks.extension.tidal.player;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import app.glassworks.extension.tidal.settings.GlassworksSettings;

/**
 * TIDAL's View-based bottom sheets around the player, in the Glassworks player's look: a rounded
 * sheet with a grabber that hugs its content, a gradient from the artwork's color to black, no
 * divider lines, icons and details in the artwork's tint.
 * <ul>
 * <li>The speaker sheet (where to play, and the volume): the current device on a faint tinted
 * pill instead of in TIDAL's cyan, and a thick rounded volume bar without a knob.</li>
 * <li>The context menu (the player's more button), only while the player is open: elsewhere in
 * the app it stays TIDAL's.</li>
 * </ul>
 */
@SuppressWarnings("unused")
public final class PlayerSheets {

    private static final float CORNER_DP = 28f;
    private static final float GRABBER_WIDTH_DP = 36f;
    private static final float GRABBER_HEIGHT_DP = 5f;
    private static final float ROW_INSET_DP = 12f;
    private static final float ROW_CORNER_DP = 14f;
    private static final float VOLUME_HEIGHT_DP = 8f;
    /** How bright the artwork's color is at the top of the sheet. */
    private static final float TOP_BRIGHTNESS = 0.55f;
    private static final int FALLBACK_TOP = 0xFF1C1C1E;
    static final int BOTTOM = 0xFF050505;
    private static final int SELECTED_ALPHA = 0x2E;
    private static final int TRACK_ALPHA = 0x33;

    private PlayerSheets() {
    }

    /**
     * Injected when any Material bottom sheet is shown (its views are in place): the speaker sheet
     * has a volume slider; the context menu, a header above a list and nothing else.
     */
    public static void attached(Dialog dialog) {
        if (!GlassworksSettings.isNowPlayingGlass()) {
            return;
        }
        try {
            boolean speakers = find(dialog, "volumeSlider") != null;
            if (speakers) {
                styleSheet(dialog, true);
            } else if (find(dialog, "headerContainer") != null && find(dialog, "shadowView") != null
                    && playerOpen()) {
                styleSheet(dialog, false);
            }
        } catch (RuntimeException e) {
            android.util.Log.e("Glassworks", "Failed to restyle a player sheet", e);
        }
    }

    /** Whether the now playing screen is open (expanded), rather than the mini player. */
    private static boolean playerOpen() {
        java.lang.ref.WeakReference<androidx.compose.ui.layout.LayoutCoordinates> reference = NowPlayingHook.screen;
        androidx.compose.ui.layout.LayoutCoordinates screen = reference == null ? null : reference.get();
        if (screen == null || !screen.isAttached()) {
            return false;
        }
        float height = screen.localBoundingBoxOf(screen, false).getHeight();
        return height > 0f && androidx.compose.ui.layout.LayoutCoordinatesKt.boundsInWindow(screen).getTop() < height * 0.25f;
    }

    private static void styleSheet(Dialog dialog, boolean speakers) {
        Context context = dialog.getContext();
        View found = find(dialog, "recyclerView");
        if (!(found instanceof ViewGroup) || !(found.getParent() instanceof RelativeLayout)) {
            return;
        }
        ViewGroup list = (ViewGroup) found;
        RelativeLayout sheet = (RelativeLayout) list.getParent();
        float density = context.getResources().getDisplayMetrics().density;
        int tint = NowPlayingHook.tintArgb() | 0xFF000000;

        // The sheet: rounded, the artwork's color fading to black, as tall as its content.
        float corner = CORNER_DP * density;
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {topColor(), BOTTOM});
        background.setCornerRadii(new float[] {corner, corner, corner, corner, 0f, 0f, 0f, 0f});
        sheet.setBackground(background);
        sheet.setClipToOutline(true);
        ViewGroup.LayoutParams sheetParams = sheet.getLayoutParams();
        if (sheetParams != null) {
            sheetParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            sheet.setLayoutParams(sheetParams);
        }
        View footer = find(dialog, "footer");
        RelativeLayout.LayoutParams listParams = (RelativeLayout.LayoutParams) list.getLayoutParams();
        listParams.removeRule(RelativeLayout.ABOVE);
        list.setLayoutParams(listParams);
        list.setBackground(null);
        if (footer != null) {
            RelativeLayout.LayoutParams footerParams = (RelativeLayout.LayoutParams) footer.getLayoutParams();
            footerParams.removeRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            footerParams.addRule(RelativeLayout.BELOW, list.getId());
            footer.setLayoutParams(footerParams);
            footer.setBackground(null);
            if (footer instanceof ViewGroup) {
                hideLines((ViewGroup) footer, density);
            }
        }

        // The shadow strip above the header becomes the grabber.
        View grabber = find(dialog, "shadowView");
        if (grabber != null) {
            RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) grabber.getLayoutParams();
            params.width = Math.round(GRABBER_WIDTH_DP * density);
            params.height = Math.round(GRABBER_HEIGHT_DP * density);
            params.topMargin = Math.round(8f * density);
            params.bottomMargin = Math.round(4f * density);
            params.addRule(RelativeLayout.CENTER_HORIZONTAL);
            grabber.setLayoutParams(params);
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(GRABBER_HEIGHT_DP * density / 2f);
            pill.setColor(0x4DFFFFFF);
            grabber.setBackground(pill);
        }

        // The track header: no fill, no divider, the artist in the tint.
        View header = find(dialog, "headerContainer");
        if (header instanceof ViewGroup) {
            clearBackgrounds((ViewGroup) header);
            hideLines((ViewGroup) header, density);
            TextView artist = findIn(header, "artistName");
            if (artist != null) {
                artist.setTextColor(tint);
            }
        }

        // The volume: a thick rounded bar, white over the faint tint, with no knob.
        SeekBar volume = find(dialog, "volumeSlider");
        if (volume != null) {
            float radius = VOLUME_HEIGHT_DP * density / 2f;
            GradientDrawable track = new GradientDrawable();
            track.setCornerRadius(radius);
            track.setColor((TRACK_ALPHA << 24) | (tint & 0xFFFFFF));
            GradientDrawable fill = new GradientDrawable();
            fill.setCornerRadius(radius);
            fill.setColor(Color.WHITE);
            LayerDrawable bar = new LayerDrawable(new Drawable[] {
                    track, new ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL)});
            bar.setId(0, android.R.id.background);
            bar.setId(1, android.R.id.progress);
            int progress = volume.getProgress();
            volume.setProgressDrawable(bar);
            volume.setThumb(new ColorDrawable(Color.TRANSPARENT));
            volume.setSplitTrack(false);
            volume.setMinHeight(Math.round(VOLUME_HEIGHT_DP * density));
            volume.setMaxHeight(Math.round(VOLUME_HEIGHT_DP * density));
            volume.setProgress(progress);
        }
        for (String name : new String[] {"volumeLow", "volumeHigh"}) {
            ImageView icon = find(dialog, name);
            if (icon != null) {
                icon.setImageTintList(ColorStateList.valueOf(tint));
            }
        }

        // The rows, restyled whenever TIDAL binds them: checked before each frame, changing a
        // row only when TIDAL has.
        if (list.getTag(TAG_HOOKED) == null) {
            list.setTag(TAG_HOOKED, Boolean.TRUE);
            list.getViewTreeObserver().addOnPreDrawListener(() -> {
                if (speakers) {
                    styleRows(list, density);
                } else {
                    styleMenuRows(list);
                }
                return true;
            });
        }
        if (speakers) {
            // Rows bound before this (a sheet shown again) take the current tint.
            for (int i = 0; i < list.getChildCount(); i++) {
                TextView title = child(list.getChildAt(i), TextView.class, 0);
                if (title != null && title.getCurrentTextColor() == MARKED) {
                    title.setTextColor(list.getChildAt(i).getBackground() != null ? 0xFF00FFFF : Color.WHITE);
                }
            }
            styleRows(list, density);
        } else {
            styleMenuRows(list);
        }
    }

    /** A view tag key: the tint a context menu row's icons were given. */
    private static final int TAG_TINT = 0x7F_6C5C_02;

    /** The context menu's rows: their icons in the artwork's tint, the labels staying white. */
    private static void styleMenuRows(ViewGroup list) {
        int tint = NowPlayingHook.tintArgb() | 0xFF000000;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (Integer.valueOf(tint).equals(row.getTag(TAG_TINT))) {
                continue;
            }
            row.setTag(TAG_TINT, tint);
            tintIcons(row, ColorStateList.valueOf(tint));
        }
    }

    private static void tintIcons(View view, ColorStateList tint) {
        if (view instanceof ImageView) {
            ((ImageView) view).setImageTintList(tint);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintIcons(group.getChildAt(i), tint);
            }
        }
    }

    /** White, all but invisibly different from TIDAL's, marking a row as restyled. */
    private static final int MARKED = 0xFFFFFFFE;

    /** A view tag key: whether the list's rows are already watched. */
    private static final int TAG_HOOKED = 0x7F_6C5C_01;

    private static void styleRows(ViewGroup list, float density) {
        for (int i = 0; i < list.getChildCount(); i++) {
            styleRow(list.getChildAt(i), density);
        }
    }

    /**
     * A device row's views by kind, in layout order (their ids are not looked up by name: they
     * are obfuscated): the title and subtitle, the device icon and the protocol icon.
     */
    private static <T extends View> T child(View row, Class<T> type, int index) {
        if (!(row instanceof ViewGroup)) {
            return null;
        }
        ViewGroup group = (ViewGroup) row;
        int seen = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (type.isInstance(child) && !(child instanceof android.widget.Button)) {
                if (seen++ == index) {
                    return type.cast(child);
                }
            }
        }
        return null;
    }

    private static void styleRow(View row, float density) {
        TextView title = child(row, TextView.class, 0);
        if (title == null) {
            return;
        }
        // TIDAL colors the current device's title cyan and the others white; once restyled, it
        // is MARKED, so a row is restyled only when TIDAL has bound it again.
        int color = title.getCurrentTextColor();
        if (color == MARKED) {
            return;
        }
        int tint = NowPlayingHook.tintArgb() | 0xFF000000;
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        boolean current = hsv[1] > 0.3f;
        title.setTextColor(MARKED);
        TextView subtitle = child(row, TextView.class, 1);
        if (subtitle != null) {
            subtitle.setTextColor(tint);
        }
        ImageView icon = child(row, ImageView.class, 0);
        if (icon != null) {
            icon.setColorFilter(current ? Color.WHITE : tint);
        }
        ImageView protocol = child(row, ImageView.class, 1);
        if (protocol != null) {
            protocol.setImageTintList(ColorStateList.valueOf(tint));
        }
        if (current) {
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(ROW_CORNER_DP * density);
            pill.setColor((SELECTED_ALPHA << 24) | (tint & 0xFFFFFF));
            int inset = Math.round(ROW_INSET_DP * density);
            row.setBackground(new InsetDrawable(pill, inset, Math.round(2f * density), inset, Math.round(2f * density)));
        } else {
            row.setBackground(null);
        }
    }

    /** The artwork's color, darkened, for the top of the sheet. */
    static int topColor() {
        long color = NowPlayingHook.BACKGROUND.getLongValue();
        if (color == 0L || ColorUtil.alpha(color) < 0.1f) {
            return FALLBACK_TOP;
        }
        float[] hsv = new float[3];
        Color.colorToHSV(ColorUtil.argb(color), hsv);
        hsv[2] = Math.min(hsv[2], 1f) * TOP_BRIGHTNESS;
        return Color.HSVToColor(hsv);
    }

    private static void clearBackgrounds(ViewGroup group) {
        group.setBackground(null);
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof ViewGroup) {
                clearBackgrounds((ViewGroup) child);
            }
        }
    }

    /** Hides the 1dp divider lines among a group's children. */
    private static void hideLines(ViewGroup group, float density) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            ViewGroup.LayoutParams params = child.getLayoutParams();
            if (child.getClass() == View.class && params != null && params.height > 0
                    && params.height <= Math.round(2f * density)) {
                child.setVisibility(View.GONE);
            } else if (child instanceof ViewGroup) {
                hideLines((ViewGroup) child, density);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T find(Dialog dialog, String name) {
        int id = id(dialog.getContext(), name);
        return id == 0 ? null : (T) dialog.findViewById(id);
    }

    @SuppressWarnings("unchecked")
    private static <T extends View> T findIn(View parent, String name) {
        int id = id(parent.getContext(), name);
        return id == 0 ? null : (T) parent.findViewById(id);
    }

    private static int id(Context context, String name) {
        return context.getResources().getIdentifier(name, "id", context.getPackageName());
    }
}
