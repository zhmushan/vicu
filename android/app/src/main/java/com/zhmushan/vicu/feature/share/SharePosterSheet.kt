package com.zhmushan.vicu.feature.share

import android.content.res.Resources
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.designsystem.share.AndroidBitmapPosterCanvas
import com.zhmushan.vicu.core.model.AssetPositionShareScope
import com.zhmushan.vicu.core.model.ThemeSharePayloadModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface SharePosterRequest {
    data class Asset(val payload: AssetSharePayload) : SharePosterRequest
    data class AssetPosition(
        val payload: AssetPositionSharePayload,
        val initialScope: AssetPositionShareScope = AssetPositionShareScope.defaultScope(payload.position),
    ) : SharePosterRequest
    data class Theme(val payload: ThemeSharePayloadModel) : SharePosterRequest
    data class Positions(val payload: PositionsSharePayload) : SharePosterRequest
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharePosterSheet(
    request: SharePosterRequest,
    initialIsDark: Boolean,
    initialHideAmounts: Boolean,
    isChineseLocale: Boolean,
    resources: Resources,
    onHideAmountsChanged: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var posterDark by remember(request) { mutableStateOf(initialIsDark) }
    var hideAmounts by remember(request) { mutableStateOf(initialHideAmounts) }
    var selectedPositionScope by remember(request) {
        mutableStateOf(
            when (request) {
                is SharePosterRequest.AssetPosition -> request.initialScope
                else -> AssetPositionShareScope.INTRADAY
            },
        )
    }

    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderedPng by remember { mutableStateOf<ByteArray?>(null) }
    var isRendering by remember { mutableStateOf(true) }
    var renderError by remember { mutableStateOf(false) }

    var isSaving by remember { mutableStateOf(false) }
    var saveFeedback by remember { mutableStateOf<Pair<String, VicuBannerTone>?>(null) }

    val strings = remember(resources, isChineseLocale) {
        SharePosterStrings.fromResources(resources, isChineseLocale)
    }

    val sheetTitle = when (request) {
        is SharePosterRequest.Asset -> resources.getString(R.string.asset_share_title)
        is SharePosterRequest.AssetPosition -> resources.getString(R.string.asset_position_share_title)
        is SharePosterRequest.Theme -> resources.getString(R.string.theme_share_title)
        is SharePosterRequest.Positions -> resources.getString(R.string.positions_share_title)
    }

    val aspectRatio = when (request) {
        is SharePosterRequest.Theme -> 3f / 4f
        else -> 4f / 5f
    }

    val filePrefix = when (request) {
        is SharePosterRequest.Asset -> "vicu_${request.payload.symbol}_${request.payload.range.title}"
        is SharePosterRequest.AssetPosition -> "vicu_${request.payload.symbol}_position"
        is SharePosterRequest.Theme -> "vicu_theme_${request.payload.theme.id}"
        is SharePosterRequest.Positions -> "vicu_portfolio_${request.payload.positions.size}"
    }

    val sharePreviewTitle = when (request) {
        is SharePosterRequest.Asset ->
            resources.getString(R.string.asset_share_preview_title_format, request.payload.symbol)
        is SharePosterRequest.AssetPosition ->
            resources.getString(R.string.asset_position_share_preview_title_format, request.payload.symbol)
        is SharePosterRequest.Theme ->
            resources.getString(R.string.theme_share_preview_title_format, request.payload.theme.title)
        is SharePosterRequest.Positions ->
            resources.getString(R.string.positions_share_preview_title_format, request.payload.positions.size)
    }

    LaunchedEffect(request, posterDark, hideAmounts, selectedPositionScope, isChineseLocale) {
        isRendering = true
        renderError = false
        saveFeedback = null
        val result = withContext(Dispatchers.Default) {
            runCatching {
                val (w, h) = when (request) {
                    is SharePosterRequest.Theme -> SharePosterRenderer.THEME_WIDTH to SharePosterRenderer.THEME_HEIGHT
                    else -> SharePosterRenderer.STANDARD_WIDTH to SharePosterRenderer.STANDARD_HEIGHT
                }
                val canvas = AndroidBitmapPosterCanvas(w, h)
                when (request) {
                    is SharePosterRequest.Asset ->
                        SharePosterRenderer.renderAssetShare(canvas, request.payload, strings, posterDark)
                    is SharePosterRequest.AssetPosition ->
                        SharePosterRenderer.renderAssetPositionShare(
                            canvas,
                            request.payload,
                            selectedPositionScope,
                            hideAmounts,
                            strings,
                            posterDark,
                        )
                    is SharePosterRequest.Theme ->
                        SharePosterRenderer.renderThemeShare(canvas, request.payload, strings, posterDark)
                    is SharePosterRequest.Positions ->
                        SharePosterRenderer.renderPositionsShare(
                            canvas,
                            request.payload,
                            hideAmounts,
                            strings,
                            posterDark,
                        )
                }
                canvas.bitmap to canvas.toPngByteArray()
            }
        }
        result.onSuccess { (bmp, png) ->
            renderedBitmap = bmp
            renderedPng = png
            isRendering = false
        }.onFailure {
            renderError = true
            isRendering = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.pageBackground,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = sheetTitle,
                    style = typography.sectionHeader.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.Close,
                        contentDescription = resources.getString(R.string.common_close),
                        tint = colors.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Position Scope Segmented Picker
            if (request is SharePosterRequest.AssetPosition) {
                VicuSegmentedControl(
                    items = AssetPositionShareScope.entries,
                    selected = selectedPositionScope,
                    enabled = !isSaving,
                    labelProvider = { scopeOption ->
                        when (scopeOption) {
                            AssetPositionShareScope.INTRADAY ->
                                resources.getString(R.string.asset_position_share_intraday_pl)
                            AssetPositionShareScope.POSITION ->
                                resources.getString(R.string.asset_position_share_position_pl)
                        }
                    },
                    onSelect = { selectedPositionScope = it },
                )
            }

            // Preview card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.groupedSurface),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = renderedBitmap
                when {
                    renderError -> {
                        Text(
                            text = resources.getString(R.string.share_poster_render_failed),
                            style = typography.rowMeta,
                            color = colors.negative,
                        )
                    }
                    bmp != null -> {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = sharePreviewTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (isRendering) {
                    CircularProgressIndicator(
                        color = colors.brandText,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            // Style & Privacy Controls
            VicuSegmentedControl(
                items = listOf(false, true),
                selected = posterDark,
                enabled = !isSaving,
                labelProvider = { dark ->
                    if (dark) {
                        resources.getString(R.string.settings_theme_dark)
                    } else {
                        resources.getString(R.string.settings_theme_light)
                    }
                },
                onSelect = { posterDark = it },
            )

            if (request is SharePosterRequest.AssetPosition || request is SharePosterRequest.Positions) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.groupedSurface)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (hideAmounts) VicuIcons.Action.EyeOff else VicuIcons.Action.Eye,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = resources.getString(R.string.android_settings_hide_amounts_title),
                            style = typography.rowTitle,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = resources.getString(R.string.android_share_hide_amounts_subtitle),
                            style = typography.caption,
                            color = colors.textSecondary,
                        )
                    }
                    Switch(
                        checked = hideAmounts,
                        onCheckedChange = { checked ->
                            hideAmounts = checked
                            onHideAmountsChanged(checked)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.brandForeground,
                            checkedTrackColor = colors.brand,
                        ),
                    )
                }
            }

            saveFeedback?.let { (message, tone) ->
                VicuInlineBanner(
                    message = message,
                    tone = tone,
                    icon = if (tone == VicuBannerTone.Info) VicuIcons.State.Success else VicuIcons.State.Warning,
                )
            }

            // Save & Share Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VicuSecondaryButton(
                    text = when {
                        isSaving -> resources.getString(R.string.asset_position_share_saving)
                        saveFeedback?.second == VicuBannerTone.Info ->
                            resources.getString(R.string.asset_position_share_saved)
                        else -> resources.getString(R.string.asset_position_share_save)
                    },
                    enabled = renderedPng != null && !isRendering && !isSaving,
                    onClick = {
                        val png = renderedPng ?: return@VicuSecondaryButton
                        scope.launch {
                            isSaving = true
                            val res = withContext(Dispatchers.IO) {
                                SharePosterExporter.savePngToGallery(
                                    context = context,
                                    pngBytes = png,
                                    displayName = "${filePrefix}_${System.currentTimeMillis()}",
                                )
                            }
                            isSaving = false
                            saveFeedback = res.fold(
                                onSuccess = {
                                    resources.getString(R.string.asset_position_share_saved) to VicuBannerTone.Info
                                },
                                onFailure = {
                                    resources.getString(R.string.asset_position_share_save_failed) to VicuBannerTone.Warning
                                },
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                )

                VicuPrimaryButton(
                    text = resources.getString(R.string.asset_position_share_share),
                    leadingIcon = VicuIcons.Action.Share,
                    enabled = renderedPng != null && !isRendering && !isSaving,
                    onClick = {
                        val png = renderedPng ?: return@VicuPrimaryButton
                        SharePosterExporter.sharePng(
                            context = context,
                            pngBytes = png,
                            fileNamePrefix = filePrefix,
                            shareTitle = sharePreviewTitle,
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
