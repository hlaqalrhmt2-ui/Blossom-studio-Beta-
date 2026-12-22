package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.FxPresetCatalog
import com.example.model.FxType
import com.example.model.MixerChannel
import com.example.model.StudioProject
import com.example.model.gainToDbLabel
import com.example.ui.components.LedVuMeter
import com.example.ui.components.RotaryKnob
import com.example.ui.components.VerticalStudioFader
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.TrackColors

@Composable
fun MixerAndFxScreen(
    project: StudioProject,
    selectedChannel: Int,
    channelMeters: FloatArray,
    isWideLayout: Boolean,
    onSelectChannel: (Int) -> Unit,
    onUpdateChannel: (Int, Float?, Float?, Boolean?, Boolean?, Float?, Float?, Float?) -> Unit,
    onToggleFx: (Int, FxType) -> Unit,
    onUpdateFx: (Int, FxType, Float?, Float?, Float?) -> Unit,
    onApplyFxPreset: (Int, String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val activeCh = project.mixerChannels.getOrNull(selectedChannel) ?: project.mixerChannels.first()

    val content: @Composable () -> Unit = {
        // Horizontal Mixer Console (Master + 16 channels)
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.panel)
                    .border(0.75.dp, palette.border)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("MIXER CONSOLE • 16 CH + MASTER", style = StudioModuleHeaderStyle, color = palette.accent)
                Text(
                    text = "${activeCh.label}  ${gainToDbLabel(activeCh.volume)}",
                    style = StudioMonoStyle.copy(fontSize = 11.sp),
                    color = palette.accentBright
                )
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(if (isWideLayout) 1f else 0.56f)
                    .background(palette.recessed)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(project.mixerChannels, key = { it.index }) { ch ->
                    val isMaster = ch.index == 0
                    val isSelected = ch.index == selectedChannel
                    val meterVal = channelMeters.getOrNull(ch.index) ?: 0f
                    val chColor = if (isMaster) palette.accent else TrackColors[(ch.index - 1) % TrackColors.size]
                    val linkedTrack = project.tracks.firstOrNull { it.mixerChannel == ch.index }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(82.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) palette.panelAlt else palette.panel)
                            .border(
                                width = if (isSelected || isMaster) 1.4.dp else 0.75.dp,
                                color = if (isSelected) chColor else if (isMaster) palette.accentDim else palette.border,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable { onSelectChannel(ch.index) }
                            .padding(vertical = 6.dp, horizontal = 4.dp)
                    ) {
                        // Channel badge
                        Text(
                            text = ch.label,
                            style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = chColor,
                            maxLines = 1
                        )
                        Text(
                            text = if (isMaster) "SUM" else (linkedTrack?.name?.take(10) ?: "—"),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = palette.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(4.dp))

                        // Pan knob
                        RotaryKnob(
                            value = (ch.pan + 1f) * 0.5f,
                            onValueChange = { onUpdateChannel(ch.index, null, it * 2f - 1f, null, null, null, null, null) },
                            label = "PAN",
                            size = 38.dp,
                            bipolar = true,
                            accentColor = chColor
                        )

                        // Fader + VU Meter side-by-side
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            VerticalStudioFader(
                                value = ch.volume,
                                onValueChange = { onUpdateChannel(ch.index, it, null, null, null, null, null, null) },
                                accentColor = chColor,
                                modifier = Modifier.fillMaxHeight()
                            )
                            Spacer(Modifier.width(2.dp))
                            LedVuMeter(
                                level = meterVal,
                                modifier = Modifier
                                    .width(10.dp)
                                    .fillMaxHeight()
                                    .padding(vertical = 8.dp)
                            )
                        }

                        // dB Readout
                        Text(
                            text = gainToDbLabel(ch.volume).removeSuffix(" dB"),
                            style = StudioMonoStyle.copy(fontSize = 9.sp),
                            color = palette.textPrimary,
                            maxLines = 1
                        )

                        Spacer(Modifier.height(4.dp))

                        // Mute / Solo buttons (48dp touch area preserved)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(width = 30.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(if (ch.muted) palette.ledRed.copy(alpha = 0.28f) else palette.recessed)
                                    .border(1.dp, if (ch.muted) palette.ledRed else palette.border, RoundedCornerShape(3.dp))
                                    .clickable { onUpdateChannel(ch.index, null, null, !ch.muted, null, null, null, null) }
                                    .testTag("mixer_mute_${ch.index}")
                            ) {
                                Text("M", style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = if (ch.muted) palette.ledRed else palette.textMuted)
                            }
                            if (!isMaster) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(width = 30.dp, height = 24.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (ch.solo) palette.ledAmber.copy(alpha = 0.28f) else palette.recessed)
                                        .border(1.dp, if (ch.solo) palette.ledAmber else palette.border, RoundedCornerShape(3.dp))
                                        .clickable { onUpdateChannel(ch.index, null, null, null, !ch.solo, null, null, null) }
                                        .testTag("mixer_solo_${ch.index}")
                                ) {
                                    Text("S", style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = if (ch.solo) palette.ledAmber else palette.textMuted)
                                }
                            }
                        }
                    }
                }
            }

            if (!isWideLayout) {
                FxRackPanel(
                    channel = activeCh,
                    onUpdateChannel = onUpdateChannel,
                    onToggleFx = onToggleFx,
                    onUpdateFx = onUpdateFx,
                    onApplyFxPreset = onApplyFxPreset,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.44f)
                )
            }
        }
    }

    if (isWideLayout) {
        Row(modifier = modifier.fillMaxSize().background(palette.bg)) {
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                content()
            }
            FxRackPanel(
                channel = activeCh,
                onUpdateChannel = onUpdateChannel,
                onToggleFx = onToggleFx,
                onUpdateFx = onUpdateFx,
                onApplyFxPreset = onApplyFxPreset,
                modifier = Modifier
                    .width(290.dp)
                    .fillMaxHeight()
            )
        }
    } else {
        Box(modifier = modifier.fillMaxSize().background(palette.bg)) {
            content()
        }
    }
}

@Composable
private fun FxRackPanel(
    channel: MixerChannel,
    onUpdateChannel: (Int, Float?, Float?, Boolean?, Boolean?, Float?, Float?, Float?) -> Unit,
    onToggleFx: (Int, FxType) -> Unit,
    onUpdateFx: (Int, FxType, Float?, Float?, Float?) -> Unit,
    onApplyFxPreset: (Int, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    Column(
        modifier = modifier
            .background(palette.panel)
            .border(0.75.dp, palette.border)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                Text("FX RACK • ${channel.label}", style = StudioModuleHeaderStyle, color = palette.accent)
            }
            Text("600 FX", style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.ledCyan)
        }

        // Quick curated FX Rack preset strip (from 600 FX Catalog)
        val quickFx = rememberCompatQuickFx()
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 5.dp)
        ) {
            items(quickFx, key = { it.id }) { fx ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(palette.recessed)
                        .border(0.75.dp, Color(fx.category.colorHex), RoundedCornerShape(4.dp))
                        .clickable { onApplyFxPreset(channel.index, fx.id) }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(
                        fx.nameAr,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }

        // 3-Band EQ Knobs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(palette.recessed)
                .border(0.75.dp, palette.border, RoundedCornerShape(6.dp))
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            RotaryKnob(
                value = (channel.eqLow + 1f) * 0.5f,
                onValueChange = { onUpdateChannel(channel.index, null, null, null, null, it * 2f - 1f, null, null) },
                label = "LOW EQ",
                size = 38.dp,
                bipolar = true,
                accentColor = palette.ledAmber
            )
            RotaryKnob(
                value = (channel.eqMid + 1f) * 0.5f,
                onValueChange = { onUpdateChannel(channel.index, null, null, null, null, null, it * 2f - 1f, null) },
                label = "MID EQ",
                size = 38.dp,
                bipolar = true,
                accentColor = palette.ledGreen
            )
            RotaryKnob(
                value = (channel.eqHigh + 1f) * 0.5f,
                onValueChange = { onUpdateChannel(channel.index, null, null, null, null, null, null, it * 2f - 1f) },
                label = "HIGH EQ",
                size = 38.dp,
                bipolar = true,
                accentColor = palette.ledBlue
            )
        }

        // 8 FX Insert Slots
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(channel.fxSlots, key = { it.id }) { slot ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (slot.enabled) palette.panelAlt else palette.recessed)
                        .border(
                            0.75.dp,
                            if (slot.enabled) palette.accent else palette.border,
                            RoundedCornerShape(5.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleFx(channel.index, slot.type) }
                            .padding(vertical = 2.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (slot.enabled) palette.ledGreen else palette.textMuted.copy(alpha = 0.35f))
                            )
                            Text(
                                text = "${slot.type.labelAr} • ${slot.type.labelEn}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (slot.enabled) palette.textPrimary else palette.textMuted
                            )
                        }
                        Text(
                            text = if (slot.enabled) "${(slot.wetMix * 100).toInt()}%" else "OFF",
                            style = StudioMonoStyle.copy(fontSize = 10.sp),
                            color = if (slot.enabled) palette.accentBright else palette.textMuted
                        )
                    }
                    if (slot.enabled) {
                        Slider(
                            value = slot.wetMix,
                            onValueChange = { onUpdateFx(channel.index, slot.type, it, null, null) },
                            colors = SliderDefaults.colors(
                                thumbColor = palette.accent,
                                activeTrackColor = palette.accent,
                                inactiveTrackColor = palette.border
                            ),
                            modifier = Modifier.height(28.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun rememberCompatQuickFx() = listOf(
    FxPresetCatalog.findById("fxmst_1"),
    FxPresetCatalog.findById("fxrev_1"),
    FxPresetCatalog.findById("fxdly_1"),
    FxPresetCatalog.findById("fxvox_1"),
    FxPresetCatalog.findById("fxbs_1"),
    FxPresetCatalog.findById("fxlofi_1"),
    FxPresetCatalog.findById("fxarab_1"),
    FxPresetCatalog.findById("fxdr_1"),
    FxPresetCatalog.findById("fxmod_1"),
    FxPresetCatalog.findById("fxglt_1")
)
