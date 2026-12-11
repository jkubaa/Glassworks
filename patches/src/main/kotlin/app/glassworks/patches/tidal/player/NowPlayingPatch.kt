package app.glassworks.patches.tidal.player

import app.glassworks.patches.shared.argumentRegister
import app.glassworks.patches.shared.insertBeforeKeepingLabels
import app.glassworks.patches.shared.redirectStaticCall
import app.glassworks.patches.shared.returnEarly
import app.glassworks.patches.tidal.settings.settingsPatch
import app.glassworks.patches.tidal.shared.Constants.COMPATIBILITY_TIDAL
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val HOOK = "Lapp/glassworks/extension/tidal/player/NowPlayingHook;"
private const val MODIFIER = "Landroidx/compose/ui/Modifier;"
private const val BACKGROUND_KT = "Landroidx/compose/foundation/BackgroundKt;"
private const val MARKET_ICON_BUTTON_KT = "Lcom/squareup/ui/market/components/MarketIconButtonKt;"
private const val MARKET_LABEL_KT = "Lcom/squareup/ui/market/components/MarketLabelKt;"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val ALIGNMENT_HORIZONTAL = "Landroidx/compose/ui/Alignment\$Horizontal;"
private const val BROADCAST_BUTTON_KT = "Lcom/tidal/android/feature/playerscreen/ui/composables/BroadcastButtonKt;"
private const val MARKET_BUTTON_KT = "Lcom/squareup/ui/market/components/MarketButtonKt;"
private const val BUTTON_RANK = "Lcom/squareup/ui/market/core/components/properties/Button\$Rank;"
private const val ICON_BUTTON_RANK = "Lcom/squareup/ui/market/core/components/properties/IconButton\$Rank;"

@Suppress("unused")
val nowPlayingPatch = bytecodePatch(
    name = "Now playing",
    description = "Restyles the now playing screen: the artwork color glows from the top and fades into black, " +
        "the round buttons lose their fills, the artist, times and secondary icons take a pale shade of the " +
        "artwork color, the artwork fills the top of the screen, the bottom is one row of Lyrics, cast, queue and more, and the scrubber grows as you drag it. " +
        "Change it in Settings > Glassworks > Now playing.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_TIDAL)

    dependsOn(settingsPatch)

    extendWith("extensions/tidal.mpe")

    execute {
        NowPlayingFeatureFingerprint.method.returnEarly(true)

        // The play queue, in the player's look: given its root view on entry (the register is
        // reused later), it restyles once its views are set up.
        PlayQueueViewCreatedFingerprint.method.addInstructions(
            0,
            "invoke-static/range { p1 .. p1 }, Lapp/glassworks/extension/tidal/player/QueueScreen;->created(Landroid/view/View;)V",
        )

        // The synced lyrics: the lines other than the current one in the artwork's tint. The
        // Lyrics composable passes both colors, as longs, to the synced lines' composable.
        LyricsFingerprint.method.apply {
            val synced = invokeIndices { reference ->
                reference.definingClass == definingClass && reference.returnType == "V" &&
                    reference.parameterTypes.count { it.toString() == "J" } == 2
            }.map { (getInstruction(it) as ReferenceInstruction).reference as MethodReference }.distinct()
            if (synced.size != 1) throw PatchException("Expected 1 synced lyrics composable, found ${synced.size}")
            val target = synced.single()
            val method = LyricsFingerprint.classDef.methods.first {
                it.name == target.name && it.parameterTypes.map { type -> type.toString() } == target.parameterTypes.map { type -> type.toString() }
            }
            // The register of the second long parameter: parameters fill the last registers.
            val widths = target.parameterTypes.map { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }
            val second = target.parameterTypes.withIndex().filter { it.value.toString() == "J" }[1].index
            val register = method.implementation!!.registerCount - widths.sum() + widths.take(second).sum()
            method.addInstructions(
                0,
                """
                    invoke-static/range { v$register .. v${register + 1} }, $HOOK->lyricsOtherLines(J)J
                    move-result-wide v$register
                """,
            )

            // Its bottom fade, as tall as its bottom padding: taller, so the lines are gone
            // before they reach the bottom row. Only the fade reads it; the list keeps the padding.
            val bottoms = invokeIndices { it.name.startsWith("calculateBottomPadding") }
            if (bottoms.isEmpty()) throw PatchException("No bottom padding read in the lyrics")
            bottoms.asReversed().forEach { index ->
                val result = getInstruction<OneRegisterInstruction>(index + 1).registerA
                addInstructions(
                    index + 2,
                    """
                        invoke-static/range { v$result .. v$result }, $HOOK->lyricsFade(F)F
                        move-result v$result
                    """,
                )
            }
        }

        // The speaker sheet and the player's context menu, in the player's look, once their
        // views are in place.
        BottomSheetAttachedFingerprint.method.addInstructions(
            0,
            "invoke-static { p0 }, Lapp/glassworks/extension/tidal/player/PlayerSheets;->attached(Landroid/app/Dialog;)V",
        )

        // Background: its color (2nd parameter, a long) for the glass tint, and a glow over the
        // filled-color background. The rotating blurred artwork is left as TIDAL draws it.
        PlayerBackgroundFingerprint.method.apply {
            val fills = invokeIndices { it.definingClass == BACKGROUND_KT && it.name.startsWith("background-") }
            if (fills.isEmpty()) throw PatchException("No background fill in the PlayerBackground composable")
            fills.reversed().forEach { index -> wrapModifierResult(index, "backgroundModifier") }
            addInstructions(0, "invoke-static/range { p1 .. p2 }, $HOOK->background(J)V")
        }

        // Shuffle, repeat and block: TIDAL's 50% white (a static Color, read with sget-wide) becomes
        // the artwork's pale tint.
        PlaybackControlsRowFingerprint.method.apply {
            val colors = instructions.withIndex().filter { (_, instruction) ->
                instruction.opcode == Opcode.SGET_WIDE &&
                    ((instruction as ReferenceInstruction).reference as FieldReference).type == "J"
            }.map { it.index }
            if (colors.size != 1) throw PatchException("Expected 1 icon color in PlaybackControlsRow, found ${colors.size}")
            colors.reversed().forEach { index ->
                val register = (getInstruction(index) as OneRegisterInstruction).registerA
                addInstructions(
                    index + 1,
                    """
                        invoke-static/range { v$register .. v${register + 1} }, $HOOK->secondaryIconColor(J)J
                        move-result-wide v$register
                    """,
                )
            }
            // That color is a constant, so shuffle and repeat are called with it flagged as static,
            // and never compare it again: they would keep the first artwork's tint. Their changed
            // flags (the last argument) are passed as 0, unknown, so they compare every argument.
            val toggles = ToggleButtonFingerprints.map { it.method.definingClass to it.method.name }
            val toggleCalls = invokeIndices { (it.definingClass to it.name) in toggles }
            if (toggleCalls.size != 2) throw PatchException("Expected 2 shuffle and repeat calls in PlaybackControlsRow, found ${toggleCalls.size}")
            toggleCalls.reversed().forEach { index ->
                val flags = when (val call = getInstruction(index)) {
                    is RegisterRangeInstruction -> call.startRegister + call.registerCount - 1
                    is FiveRegisterInstruction -> listOf(call.registerC, call.registerD, call.registerE, call.registerF, call.registerG)[call.registerCount - 1]
                    else -> throw PatchException("Not a call at $index")
                }
                insertBeforeKeepingLabels(index, "const/16 v$flags, 0x0")
            }
        }

        // Shuffle and repeat while on: a white icon on a faint white chip, both in the artwork's
        // tint. The two colors are constants of the same class, read in that order.
        ToggleButtonFingerprints.forEach { fingerprint ->
            fingerprint.method.apply {
                val reads = instructions.withIndex().filter { (_, instruction) ->
                    instruction.opcode == Opcode.SGET_WIDE &&
                        ((instruction as ReferenceInstruction).reference as FieldReference).type == "J"
                }.map { it.index }
                val fields = reads.map { ((getInstruction(it) as ReferenceInstruction).reference as FieldReference).name }.distinct()
                if (fields.size != 2) throw PatchException("Expected 2 active colors in ${name}, found ${fields.size}")
                reads.reversed().forEach { index ->
                    val register = (getInstruction(index) as OneRegisterInstruction).registerA
                    val field = ((getInstruction(index) as ReferenceInstruction).reference as FieldReference).name
                    val hook = if (field == fields[0]) "activeIconColor" else "activeChipColor"
                    addInstructions(
                        index + 1,
                        """
                            invoke-static/range { v$register .. v${register + 1} }, $HOOK->$hook(J)J
                            move-result-wide v$register
                        """,
                    )
                }
            }
        }

        // "Playing from": its two lines are aligned to the end when it sits in the top right.
        SourceLabelFingerprint.method.apply {
            val starts = invokeIndices { it.name == "getStart" && it.returnType == ALIGNMENT_HORIZONTAL }
            if (starts.size != 1) throw PatchException("Expected 1 start alignment in SourceLabel, found ${starts.size}")
            starts.forEach { index ->
                val register = (getInstruction(index + 1) as OneRegisterInstruction).registerA
                addInstructions(
                    index + 2,
                    """
                        invoke-static/range { v$register .. v$register }, $HOOK->sourceAlignment($ALIGNMENT_HORIZONTAL)$ALIGNMENT_HORIZONTAL
                        move-result-object v$register
                    """,
                )
            }
        }

        // The artist and the two times: grey Market labels, drawn in the artwork's tint. The
        // label call takes the text first and the Modifier second.
        listOf(MediaInfoFingerprint, SeekbarAndTimeFingerprint).forEach { fingerprint ->
            fingerprint.method.apply {
                val labels = invokeIndices { reference ->
                    reference.definingClass == MARKET_LABEL_KT && reference.returnType == "V" &&
                        reference.parameterTypes.size > 2 &&
                        reference.parameterTypes[0].toString() == "Ljava/lang/String;" &&
                        reference.parameterTypes[1].toString() == MODIFIER
                }
                if (labels.isEmpty()) throw PatchException("No labels in $name")
                labels.reversed().forEach { index ->
                    val register = argumentRegister(index, argumentIndex = 1)
                    insertBeforeKeepingLabels(
                        index,
                        """
                            invoke-static/range { v$register .. v$register }, $HOOK->secondaryTextModifier($MODIFIER)$MODIFIER
                            move-result-object v$register
                        """,
                    )
                }
            }
        }

        // The cast button: a bare icon in the artwork's tint, without its idle fill.
        BroadcastButtonFingerprint.method.apply {
            val fills = invokeIndices { it.definingClass == BACKGROUND_KT && it.name.startsWith("background-") }
            // The first fill is the button's own; a later one is the pressed overlay.
            val fill = fills.firstOrNull() ?: throw PatchException("No fill in the BroadcastButton composable")
            val instruction = getInstruction(fill) as? RegisterRangeInstruction
                ?: throw PatchException("Unexpected fill call in the BroadcastButton composable")
            val color = instruction.startRegister + 1
            insertBeforeKeepingLabels(
                fill,
                """
                    invoke-static/range { v$color .. v${color + 1} }, $HOOK->castBackground(J)J
                    move-result-wide v$color
                """,
            )

            val clips = invokeIndices { it.definingClass == "Landroidx/compose/ui/draw/ClipKt;" && it.name == "clip" }
            if (clips.size != 1) throw PatchException("Expected 1 clip in the BroadcastButton composable, found ${clips.size}")
            clips.reversed().forEach { index -> wrapModifierResult(index, "castModifier") }
        }

        // The round icon buttons: bare icons in the artwork's tint, without their dark fill. The style comes from a
        // factory that takes the button's rank; the button call takes the Modifier 3rd.
        IconButtonFingerprints.forEach { fingerprint ->
            fingerprint.method.apply {
                val styles = invokeIndices { reference ->
                    reference.parameterTypes.any { it.toString() == ICON_BUTTON_RANK }
                }
                if (styles.size != 1) throw PatchException("Expected 1 icon button style in $name, found ${styles.size}")
                styles.reversed().forEach { index ->
                    val type = (getInstruction(index) as ReferenceInstruction).reference.let { it as MethodReference }.returnType
                    val result = getInstruction(index + 1)
                    if (result.opcode != Opcode.MOVE_RESULT_OBJECT) throw PatchException("No result for the icon button style")
                    val register = (result as OneRegisterInstruction).registerA
                    addInstructions(
                        index + 2,
                        """
                            invoke-static/range { v$register .. v$register }, $HOOK->iconButtonStyle(Ljava/lang/Object;)Ljava/lang/Object;
                            move-result-object v$register
                            check-cast v$register, $type
                        """,
                    )
                }

                val buttons = invokeIndices { reference ->
                    reference.definingClass == MARKET_ICON_BUTTON_KT && reference.returnType == "V" &&
                        reference.parameterTypes.size > 8 && reference.parameterTypes[2].toString() == MODIFIER
                }
                if (buttons.size != 1) throw PatchException("Expected 1 icon button in $name, found ${buttons.size}")
                buttons.forEach { index ->
                    val register = argumentRegister(index, argumentIndex = 2)
                    val click = argumentRegister(index, argumentIndex = 0)
                    val label = argumentRegister(index, argumentIndex = 1)
                    val icon = argumentRegister(index, argumentIndex = 9)
                    val iconType = ((getInstruction(index) as ReferenceInstruction).reference as MethodReference).parameterTypes[9]
                    insertBeforeKeepingLabels(
                        index,
                        """
                            invoke-static/range { v$register .. v$register }, $HOOK->iconButtonModifier($MODIFIER)$MODIFIER
                            move-result-object v$register
                        """,
                    )
                    // The queue button also draws the bottom row's Lyrics button: given the Lyrics
                    // click handler, its icon and label become the lyrics ones. Each insert goes
                    // before the last, so they run in turn: click, icon, label, then the Modifier.
                    if (fingerprint == IconButtonFingerprints[0]) {
                        insertBeforeKeepingLabels(
                            index,
                            """
                                invoke-static/range { v$label .. v$label }, $HOOK->queueLabel(Ljava/lang/String;)Ljava/lang/String;
                                move-result-object v$label
                            """,
                        )
                        insertBeforeKeepingLabels(
                            index,
                            """
                                invoke-static/range { v$icon .. v$icon }, $HOOK->queueIcon(Ljava/lang/Object;)Ljava/lang/Object;
                                move-result-object v$icon
                                check-cast v$icon, $iconType
                            """,
                        )
                        insertBeforeKeepingLabels(
                            index,
                            "invoke-static/range { v$click .. v$click }, $HOOK->queueButtonClick(Ljava/lang/Object;)V",
                        )
                    }
                }
            }
        }

        // The Lyrics button: plain text in the artwork's tint while not selected. Its 3rd
        // parameter says whether it is selected; its style comes from a factory taking the
        // button's rank, and the button call takes the Modifier 3rd.
        LyricsButtonFingerprint.method.apply {
            val styles = invokeIndices { reference ->
                reference.parameterTypes.any { it.toString() == BUTTON_RANK }
            }
            if (styles.size != 1) throw PatchException("Expected 1 Lyrics button style, found ${styles.size}")
            styles.reversed().forEach { index ->
                val type = ((getInstruction(index) as ReferenceInstruction).reference as MethodReference).returnType
                val result = getInstruction(index + 1)
                if (result.opcode != Opcode.MOVE_RESULT_OBJECT) throw PatchException("No result for the Lyrics button style")
                val register = (result as OneRegisterInstruction).registerA
                addInstructions(
                    index + 2,
                    """
                        invoke-static/range { v$register .. v$register }, $HOOK->lyricsButtonStyle(Ljava/lang/Object;)Ljava/lang/Object;
                        move-result-object v$register
                        check-cast v$register, $type
                    """,
                )
            }

            val buttons = invokeIndices { reference ->
                reference.definingClass == MARKET_BUTTON_KT && reference.returnType == "V" &&
                    reference.parameterTypes.size > 8 && reference.parameterTypes[2].toString() == MODIFIER
            }
            if (buttons.size != 1) throw PatchException("Expected 1 Lyrics button call, found ${buttons.size}")
            buttons.forEach { index ->
                val register = argumentRegister(index, argumentIndex = 2)
                insertBeforeKeepingLabels(
                    index,
                    """
                        invoke-static/range { v$register .. v$register }, $HOOK->lyricsButtonModifier($MODIFIER)$MODIFIER
                        move-result-object v$register
                    """,
                )
            }

            addInstructions(0, "invoke-static/range { p2 .. p2 }, $HOOK->lyricsButton(Z)V")
        }

        val lyricsButtonClass = LyricsButtonFingerprint.method.definingClass
        val lyricsButtonName = LyricsButtonFingerprint.method.name
        val shareButton = IconButtonFingerprints[1].method
        val shareButtonClass = shareButton.definingClass
        val shareButtonName = shareButton.name
        val sourceLabelClass = SourceLabelFingerprint.method.definingClass
        val sourceLabelName = SourceLabelFingerprint.method.name
        val queueButton = IconButtonFingerprints[0].method
        val queueButtonClass = queueButton.definingClass
        val queueButtonName = queueButton.name

        // Full-bleed artwork: the box around the cover is drawn behind the top row...
        PlayerScreenPortraitFingerprint.method.apply {
            val boxes = invokeIndices {
                it.definingClass == "Landroidx/compose/foundation/layout/BoxWithConstraintsKt;" &&
                    it.name == "BoxWithConstraints"
            }
            if (boxes.size != 1) throw PatchException("Expected 1 cover box in PlayerScreenPortrait, found ${boxes.size}")
            boxes.forEach { index ->
                val register = argumentRegister(index, argumentIndex = 0)
                insertBeforeKeepingLabels(
                    index,
                    """
                        invoke-static/range { v$register .. v$register }, $HOOK->coverBoxModifier($MODIFIER)$MODIFIER
                        move-result-object v$register
                    """,
                )
            }

            // One bottom row, spread evenly: Lyrics, cast, queue and more. The top row's Lyrics and
            // cast calls and the bottom row's queue and "Playing from" calls only record their
            // arguments, the share call draws Lyrics, cast and queue instead, and "Playing from"
            // is drawn in the top row, after the avatar.
            fun calls(owner: String, name: String) = invokeIndices { it.definingClass == owner && it.name == name }
            val lyrics = calls(lyricsButtonClass, lyricsButtonName)
            val casts = invokeIndices { it.definingClass == BROADCAST_BUTTON_KT && it.returnType == "V" && it.parameterTypes.size == 5 }
            val queues = calls(queueButtonClass, queueButtonName)
            val shares = calls(shareButtonClass, shareButtonName)
            val sources = calls(sourceLabelClass, sourceLabelName)
            if (listOf(lyrics, casts, queues, shares, sources).any { it.isEmpty() }) {
                throw PatchException(
                    "Expected Lyrics, cast, queue, share and source calls, found " +
                        "${lyrics.size}, ${casts.size}, ${queues.size}, ${shares.size}, ${sources.size}",
                )
            }

            fun MethodReference.target() = "$definingClass->$name"
            fun reference(index: Int) = (getInstruction(index) as ReferenceInstruction).reference as MethodReference
            fun isCall(index: Int, owner: String, name: String) = getInstruction(index).let { instruction ->
                instruction.opcode.name.startsWith("invoke-") &&
                    ((instruction as ReferenceInstruction).reference as MethodReference).let {
                        (owner.isEmpty() || it.definingClass == owner) && it.name == name
                    }
            }

            // Read before the calls are redirected.
            val targets = listOf(
                reference(lyrics.first()).target(),
                reference(casts.first()).target(),
                reference(queues.first()).target(),
                reference(shares.first()).target(),
                reference(sources.first()).target(),
            ).joinToString("|")

            // The bottom row's arrangement: the row measure policy nearest before each share call.
            val arrangements = shares.map { share ->
                (share downTo 0).firstOrNull { isCall(it, "Landroidx/compose/foundation/layout/RowKt;", "rowMeasurePolicy") }
                    ?: throw PatchException("No row measure policy before the share button")
            }
            // "Playing from" in the top row: after the weighted spacer after the avatar (the
            // nearest weight before each Lyrics call), so it sits in the right corner.
            val sourceSpots = lyrics.map { lyric ->
                val weight = (lyric downTo 0).firstOrNull { isCall(it, "", "weight\$default") }
                    ?: throw PatchException("No weighted spacer before the Lyrics button")
                (weight until lyric).firstOrNull { isCall(it, "Landroidx/compose/foundation/layout/SpacerKt;", "Spacer") }
                    ?: throw PatchException("No spacer after the top row's weight")
            }

            // Redirects keep the instruction count, so the indices above stay valid for them;
            // the inserts then go from the end.
            casts.forEach { redirectStaticCall(it, "$HOOK->topCast(Ljava/lang/Object;Ljava/lang/Object;$MODIFIER$COMPOSER" + "I)V") }
            lyrics.forEach { redirectStaticCall(it, "$HOOK->topLyrics(${MODIFIER}Ljava/lang/Object;Z$COMPOSER" + "I)V") }
            queues.forEach { redirectStaticCall(it, "$HOOK->rowQueue(ILjava/lang/Object;$COMPOSER$MODIFIER)V") }
            shares.forEach { redirectStaticCall(it, "$HOOK->rowShare(ILjava/lang/Object;$COMPOSER$MODIFIER)V") }
            sources.forEach { redirectStaticCall(it, "$HOOK->rowSource(ILjava/lang/Object;$COMPOSER${MODIFIER}Ljava/lang/String;)V") }

            (arrangements + sourceSpots).sortedDescending().forEach { index ->
                if (index in arrangements) {
                    val register = argumentRegister(index, argumentIndex = 0)
                    insertBeforeKeepingLabels(
                        index,
                        """
                            invoke-static/range { v$register .. v$register }, $HOOK->bottomRowArrangement(Ljava/lang/Object;)Ljava/lang/Object;
                            move-result-object v$register
                            check-cast v$register, ${reference(index).parameterTypes[0]}
                        """,
                    )
                } else {
                    val composer = argumentRegister(index, argumentIndex = 1)
                    // Right after the spacer (which returns nothing).
                    addInstructions(
                        index + 1,
                        "invoke-static/range { v$composer .. v$composer }, $HOOK->topSource($COMPOSER)V",
                    )
                }
            }

            val free = implementation!!.registerCount - parameters.size - 1
            if (free < 1) throw PatchException("No free register at the start of PlayerScreenPortrait")
            addInstructions(
                0,
                """
                    const-string v0, "$targets"
                    invoke-static { v0 }, $HOOK->buttonTargets(Ljava/lang/String;)V
                """,
            )
        }

        // ...and the cover pager is drawn full width from the top. CoverPager takes its padding
        // (dp) 3rd, its Modifier 4th, and whether it shows the big cover (not lyrics) 5th.
        PlayerScreenCoverBoxFingerprint.method.apply {
            val pagers = invokeIndices {
                it.definingClass == "Lcom/tidal/android/feature/playerscreen/ui/composables/CoverPagerKt;" &&
                    it.returnType == "V" && it.parameterTypes.size >= 5 &&
                    it.parameterTypes[2].toString() == "F" && it.parameterTypes[3].toString() == MODIFIER &&
                    it.parameterTypes[4].toString() == "Z"
            }
            if (pagers.size != 1) throw PatchException("Expected 1 CoverPager call, found ${pagers.size}")
            pagers.forEach { index ->
                val padding = argumentRegister(index, argumentIndex = 2)
                val modifier = argumentRegister(index, argumentIndex = 3)
                val lyrics = argumentRegister(index, argumentIndex = 4)
                insertBeforeKeepingLabels(
                    index,
                    """
                        invoke-static/range { v$padding .. v$padding }, $HOOK->coverPadding(F)F
                        move-result v$padding
                        invoke-static/range { v$lyrics .. v$lyrics }, $HOOK->coverMode(Z)Z
                        move-result v$lyrics
                        invoke-static/range { v$modifier .. v$modifier }, $HOOK->coverModifier($MODIFIER)$MODIFIER
                        move-result-object v$modifier
                    """,
                )
            }
        }

        // The seekbar's value (1st parameter, 0 to 1) for the glass track.
        PlaybackSliderFingerprint.method.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $HOOK->sliderValue(F)V",
        )

        // The thumb: hidden, its press passed on to the track.
        PlaybackSliderThumbFingerprint.method.apply {
            val scales = invokeIndices { it.definingClass == "Landroidx/compose/ui/draw/ScaleKt;" && it.name == "scale" }
            if (scales.size != 1) throw PatchException("Expected 1 thumb scale, found ${scales.size}")
            scales.forEach { index ->
                val register = argumentRegister(index, argumentIndex = 1)
                insertBeforeKeepingLabels(
                    index,
                    """
                        invoke-static/range { v$register .. v$register }, $HOOK->thumbScale(F)F
                        move-result v$register
                    """,
                )
            }
        }

        // The track: drawn by Glassworks.
        PlaybackSliderTrackFingerprint.method.apply {
            val heights = invokeIndices {
                it.definingClass == "Landroidx/compose/foundation/layout/SizeKt;" && it.name.startsWith("height-")
            }
            if (heights.size != 1) throw PatchException("Expected 1 track height, found ${heights.size}")
            heights.reversed().forEach { index -> wrapModifierResult(index, "trackModifier") }
        }
    }
}

/** Indices of invoke instructions whose method reference matches [predicate]. */
private fun MutableMethod.invokeIndices(predicate: (MethodReference) -> Boolean): List<Int> =
    instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode.name.startsWith("invoke-") &&
            ((instruction as ReferenceInstruction).reference as? MethodReference)?.let(predicate) == true
    }.map { (index, _) -> index }

/**
 * Passes the Modifier result of the call at [index] through [hook] (Modifier to Modifier). The call
 * must be followed by its move-result-object.
 */
private fun MutableMethod.wrapModifierResult(index: Int, hook: String) {
    val result = getInstruction(index + 1)
    if (result.opcode != Opcode.MOVE_RESULT_OBJECT) {
        throw PatchException("No result for the call at $index in ${this.name}")
    }
    val register = (result as OneRegisterInstruction).registerA
    addInstructions(
        index + 2,
        """
            invoke-static/range { v$register .. v$register }, $HOOK->$hook($MODIFIER)$MODIFIER
            move-result-object v$register
        """,
    )
}
