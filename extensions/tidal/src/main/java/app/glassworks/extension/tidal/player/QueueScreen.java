package app.glassworks.extension.tidal.player;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import app.glassworks.extension.tidal.settings.GlassworksSettings;

/**
 * TIDAL's play queue screen (a View-based dialog over the player) in the Glassworks player's look:
 * the artwork's color fading to black behind it instead of the dimmed blurred artwork, the "Play
 * queue" and "Suggested tracks" tabs as a segmented control (a faint tinted track, the selected
 * tab a white pill), rounded artwork in the rows of both lists, and artists, handles, add buttons
 * and options in the tint.
 */
@SuppressWarnings("unused")
public final class QueueScreen {

    private static final float TABS_MARGIN_DP = 16f;
    private static final float TABS_HEIGHT_DP = 40f;
    private static final float TAB_INSET_DP = 3f;
    private static final float ARTWORK_CORNER_DP = 8f;
    private static final int TRACK_ALPHA = 0x26;

    /** A view tag key: the tint a row was last given. */
    private static final int TAG_TINT = 0x7F_6C5C_03;

    private QueueScreen() {
    }

    /**
     * Injected at the start of the queue's onViewCreated, with its root view: restyles it once
     * onViewCreated has set it up (its tabs and list).
     */
    public static void created(View root) {
        if (!GlassworksSettings.isNowPlayingGlass() || !(root instanceof ViewGroup)) {
            return;
        }
        root.post(() -> {
            try {
                style((ViewGroup) root);
            } catch (RuntimeException e) {
                android.util.Log.e("Glassworks", "Failed to restyle the play queue", e);
            }
        });
    }

    private static void style(ViewGroup root) {
        Context context = root.getContext();
        float density = context.getResources().getDisplayMetrics().density;

        // The background: the artwork's color fading to black, like the player. TIDAL's blurred
        // artwork stays in place (it sets it later) but is not shown.
        View artwork = find(root, "nowPlayingBackground");
        if (artwork != null) {
            artwork.setAlpha(0f);
        }
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {PlayerSheets.topColor(), PlayerSheets.BOTTOM});
        root.setBackground(background);

        ViewGroup tabs = find(root, "tabLayout");
        if (tabs != null) {
            styleTabs(tabs, density);
        }

        // The rows and the background follow the track: checked before each frame, changing a
        // row only when its tint is not the current one.
        ViewGroup list = find(root, "playQueue");
        int[] shownTop = {PlayerSheets.topColor()};
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            int top = PlayerSheets.topColor();
            if (top != shownTop[0]) {
                shownTop[0] = top;
                background.setColors(new int[] {top, PlayerSheets.BOTTOM});
                if (tabs != null) {
                    styleTabs(tabs, density);
                }
            }
            if (list != null) {
                styleRows(list, density);
            }
            // The suggested tracks: their own list, in a container shown by the second tab.
            View suggestions = find(root, "suggestionsContainer");
            if (suggestions != null && suggestions.getVisibility() == View.VISIBLE) {
                View suggested = find(suggestions, "recyclerView");
                if (suggested instanceof ViewGroup) {
                    styleRows((ViewGroup) suggested, density);
                }
            }
            return true;
        });
    }

    /** The tabs as a segmented control: a faint tinted track, the selected tab a white pill. */
    private static void styleTabs(ViewGroup tabs, float density) {
        int tint = NowPlayingHook.tintArgb() | 0xFF000000;
        ViewGroup.LayoutParams params = tabs.getLayoutParams();
        if (params instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
            int margin = Math.round(TABS_MARGIN_DP * density);
            margins.leftMargin = margin;
            margins.rightMargin = margin;
            margins.topMargin = Math.round(4f * density);
            margins.bottomMargin = Math.round(8f * density);
            margins.height = Math.round(TABS_HEIGHT_DP * density);
            tabs.setLayoutParams(margins);
        }
        float radius = TABS_HEIGHT_DP * density / 2f;
        GradientDrawable track = new GradientDrawable();
        track.setCornerRadius(radius);
        track.setColor((TRACK_ALPHA << 24) | (tint & 0xFFFFFF));
        tabs.setBackground(track);
        hideIndicator(tabs);

        ColorStateList text = new ColorStateList(
                new int[][] {{android.R.attr.state_selected}, {}},
                new int[] {Color.BLACK, tint});
        // TabLayout applies its own text colors whenever the selection changes: given ours.
        try {
            tabs.getClass().getMethod("setTabTextColors", ColorStateList.class).invoke(tabs, text);
        } catch (ReflectiveOperationException | RuntimeException e) {
            android.util.Log.w("Glassworks", "No tab text color setter", e);
        }
        View strip = tabs.getChildCount() > 0 ? tabs.getChildAt(0) : null;
        if (!(strip instanceof ViewGroup)) {
            return;
        }
        ViewGroup tabViews = (ViewGroup) strip;
        int inset = Math.round(TAB_INSET_DP * density);
        for (int i = 0; i < tabViews.getChildCount(); i++) {
            View tab = tabViews.getChildAt(i);
            GradientDrawable pill = new GradientDrawable();
            pill.setCornerRadius(radius - inset);
            pill.setColor(Color.WHITE);
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[] {android.R.attr.state_selected}, new InsetDrawable(pill, inset));
            states.addState(new int[] {}, new GradientDrawable());
            tab.setBackground(states);
            tintText(tab, text);
        }
    }

    /** TabLayout's underline: removed through its own setters (its height, and its color). */
    private static void hideIndicator(ViewGroup tabs) {
        for (String setter : new String[] {"setSelectedTabIndicatorHeight", "setSelectedTabIndicatorColor"}) {
            try {
                tabs.getClass().getMethod(setter, int.class).invoke(tabs, setter.endsWith("Height") ? 0 : Color.TRANSPARENT);
            } catch (ReflectiveOperationException | RuntimeException e) {
                android.util.Log.w("Glassworks", "No tab indicator setter " + setter, e);
            }
        }
    }

    private static void tintText(View view, ColorStateList colors) {
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(colors);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tintText(group.getChildAt(i), colors);
            }
        }
    }

    /** The rows: rounded artwork; artist, drag handle and options in the tint. */
    private static void styleRows(ViewGroup list, float density) {
        int tint = NowPlayingHook.tintArgb() | 0xFF000000;
        Integer tag = tint;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (tag.equals(row.getTag(TAG_TINT))) {
                continue;
            }
            row.setTag(TAG_TINT, tag);
            TextView artist = find(row, "artistName");
            if (artist != null) {
                artist.setTextColor(tint);
            }
            // A view-level filter: it stays whatever icon TIDAL sets (handle, or add to queue).
            for (String name : new String[] {"moveButton", "options"}) {
                ImageView icon = find(row, name);
                if (icon != null) {
                    icon.setColorFilter(tint, android.graphics.PorterDuff.Mode.SRC_IN);
                }
            }
            View artwork = find(row, "artwork");
            if (artwork != null && artwork.getOutlineProvider() != ROUNDED) {
                artwork.setTag(TAG_CORNER, ARTWORK_CORNER_DP * density);
                artwork.setOutlineProvider(ROUNDED);
                artwork.setClipToOutline(true);
            }
        }
    }

    /** A view tag key: the corner radius of a rounded artwork. */
    private static final int TAG_CORNER = 0x7F_6C5C_04;

    private static final ViewOutlineProvider ROUNDED = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            Object corner = view.getTag(TAG_CORNER);
            outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(),
                    corner instanceof Float ? (Float) corner : 0f);
        }
    };

    @SuppressWarnings("unchecked")
    private static <T extends View> T find(View parent, String name) {
        Context context = parent.getContext();
        int id = context.getResources().getIdentifier(name, "id", context.getPackageName());
        return id == 0 ? null : (T) parent.findViewById(id);
    }
}
