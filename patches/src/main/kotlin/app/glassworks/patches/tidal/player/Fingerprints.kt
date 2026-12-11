package app.glassworks.patches.tidal.player

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.StringComparisonType
import app.morphe.patcher.methodCall
import app.morphe.patcher.string

private const val COMPOSABLES = "com.tidal.android.feature.playerscreen.ui.composables"

/**
 * A composable of TIDAL's Compose now playing screen, found by its Compose trace name (without the
 * line number, so it keeps matching when TIDAL edits the file). Lambdas inside it have their own
 * trace names ("Name.<anonymous>"), so they do not match.
 */
private fun playerComposable(name: String, file: String) = Fingerprint(
    returnType = "V",
    filters = listOf(string("$COMPOSABLES.$name ($file.kt:", StringComparisonType.STARTS_WITH)),
)

/** The player's background: TIDAL's artwork color fill, or its rotating blurred artwork. */
internal val PlayerBackgroundFingerprint = playerComposable("PlayerBackground", "PlayerBackground")

/** The Row of playback buttons: shuffle, previous, play, next, repeat; shuffle and repeat in 50% white. */
internal val PlaybackControlsRowFingerprint = playerComposable("PlaybackControlsRow", "PlaybackControlsRow")

/** The cast button in the top row: a circle clipped and filled with a Market color. */
internal val BroadcastButtonFingerprint = playerComposable("BroadcastButton", "BroadcastButton")

/**
 * The round icon buttons: Square Market icon buttons with TIDAL's dark secondary fill. Queue, share
 * and more sit under the controls; minimize and maximize show with videos and lyrics; favorite
 * (the + by the title, which becomes a heart) is tertiary, without a fill.
 */
internal val IconButtonFingerprints = listOf(
    playerComposable("QueueButton", "QueueButton"),
    playerComposable("ShareButton", "ShareButton"),
    playerComposable("ContextMenuButton", "ContextMenuButton"),
    playerComposable("MinimizeButton", "MinimizeButton"),
    playerComposable("MaximizeButton", "MaximizeButton"),
    playerComposable("FavoriteButton", "FavoriteButton"),
)

/** Shuffle and repeat: white icons on a faint white chip while on, 50% white icons while off. */
internal val ToggleButtonFingerprints = listOf(
    playerComposable("ShuffleButton", "PlaybackControlsRow"),
    playerComposable("RepeatButton", "PlaybackControlsRow"),
)

/** The "Playing from" label in the bottom icon row. */
internal val SourceLabelFingerprint = playerComposable("SourceLabel", "SourceLabel")

/** The lyrics: synced lines (the current one white, the others in a grey passed as a long) or plain text. */
internal val LyricsFingerprint = playerComposable("Lyrics", "Lyrics")

/** The Lyrics button in the top row: a Market text button, secondary, or primary while selected. */
internal val LyricsButtonFingerprint = playerComposable("LyricsButton", "LyricsButton")

/** The seekbar: Material 3's Slider with TIDAL's thumb and track. Its first parameter is the value. */
internal val PlaybackSliderFingerprint = playerComposable("PlaybackSlider", "SeekbarAndTime")

/** The seekbar with the elapsed and remaining times as grey labels on either side. */
internal val SeekbarAndTimeFingerprint = playerComposable("SeekbarAndTime", "SeekbarAndTime")

/** The title (white) and artist (a grey label) under the artwork. */
internal val MediaInfoFingerprint = playerComposable("MediaInfo", "MediaInfo")

/** The slider's thumb: a white rounded bar, scaled up while pressed. */
internal val PlaybackSliderThumbFingerprint = Fingerprint(
    filters = listOf(
        string("$COMPOSABLES.PlaybackSlider.<anonymous> (SeekbarAndTime.kt:", StringComparisonType.STARTS_WITH),
        methodCall(definingClass = "Landroidx/compose/ui/draw/ScaleKt;", name = "scale"),
    ),
)

/** The slider's track: Material 3's SliderDefaults.Track, in a lambda of the SeekbarAndTime file. */
internal val PlaybackSliderTrackFingerprint = Fingerprint(
    filters = listOf(
        string(
            "$COMPOSABLES.ComposableSingletons\$SeekbarAndTimeKt.lambda$",
            StringComparisonType.STARTS_WITH,
        ),
        methodCall(definingClass = "Landroidx/compose/material3/SliderDefaults;", name = "Track-4EFweAY"),
    ),
)

/** The portrait player screen: its cover sits in a BoxWithConstraints below the top row. */
internal val PlayerScreenPortraitFingerprint = Fingerprint(
    returnType = "V",
    filters = listOf(
        string("com.tidal.android.feature.playerscreen.ui.PlayerScreenPortrait (PlayerScreen.kt:", StringComparisonType.STARTS_WITH),
    ),
)

/** The content of the portrait screen's cover box: it sizes the cover and calls CoverPager. */
internal val PlayerScreenCoverBoxFingerprint = Fingerprint(
    filters = listOf(
        string(
            "com.tidal.android.feature.playerscreen.ui.PlayerScreenPortrait.<anonymous>.<anonymous>.<anonymous> (PlayerScreen.kt:",
            StringComparisonType.STARTS_WITH,
        ),
        methodCall(definingClass = "Lcom/tidal/android/feature/playerscreen/ui/composables/CoverPagerKt;"),
    ),
)

/** Marks the now playing feature as present for the settings page. */
internal object NowPlayingFeatureFingerprint : Fingerprint(
    definingClass = "Lapp/glassworks/extension/tidal/settings/Features;",
    name = "nowPlaying",
    returnType = "Z",
    parameters = listOf(),
)

/** Material's bottom sheet dialog being shown: TIDAL's speaker sheet and context menu are ones. */
internal val BottomSheetAttachedFingerprint = Fingerprint(
    definingClass = "Lcom/google/android/material/bottomsheet/BottomSheetDialog;",
    name = "onAttachedToWindow",
    returnType = "V",
)

/**
 * The play queue's onViewCreated: the only one that names its feature flags client, listens to its
 * tabs and attaches an item touch helper (to drag tracks) to its list. (The playlist editor's does
 * all but the tabs.)
 */
internal val PlayQueueViewCreatedFingerprint = Fingerprint(
    name = "onViewCreated",
    returnType = "V",
    filters = listOf(
        methodCall(name = "addOnTabSelectedListener"),
        methodCall(name = "attachToRecyclerView"),
        // Its null check throws, so it sits at the end of the method.
        string("featureFlagsClient"),
    ),
)
