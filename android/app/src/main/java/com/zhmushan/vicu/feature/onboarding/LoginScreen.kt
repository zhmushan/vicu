package com.zhmushan.vicu.feature.onboarding

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zhmushan.vicu.R
import com.zhmushan.vicu.VicuAppUiState
import com.zhmushan.vicu.core.designsystem.VicuBannerTone
import com.zhmushan.vicu.core.designsystem.VicuBrandMark
import com.zhmushan.vicu.core.designsystem.VicuCard
import com.zhmushan.vicu.core.designsystem.VicuCardDivider
import com.zhmushan.vicu.core.designsystem.VicuIcons
import com.zhmushan.vicu.core.designsystem.VicuInlineBanner
import com.zhmushan.vicu.core.designsystem.VicuMetricRow
import com.zhmushan.vicu.core.designsystem.VicuPrimaryButton
import com.zhmushan.vicu.core.designsystem.VicuSecondaryButton
import com.zhmushan.vicu.core.designsystem.VicuSegmentedControl
import com.zhmushan.vicu.core.designsystem.VicuStatusBarScrim
import com.zhmushan.vicu.core.designsystem.VicuTheme
import com.zhmushan.vicu.core.model.TradeEnvironment

private enum class LoginMethodTab {
    OAUTH,
    DIRECT_KEY,
}

@Composable
fun LoginScreen(
    uiState: VicuAppUiState,
    resources: Resources,
    canNavigateBack: Boolean,
    onBack: () -> Unit,
    onEnvironmentSelected: (TradeEnvironment) -> Unit,
    onContinueOAuth: () -> Unit,
    onConnectDirectKey: (String, String) -> Unit,
    onEnterDemo: () -> Unit,
    onClearError: () -> Unit,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography
    val spacing = VicuTheme.spacing
    val focusManager = LocalFocusManager.current

    var selectedMethod by rememberSaveable { mutableStateOf(LoginMethodTab.OAUTH) }
    var keyId by rememberSaveable { mutableStateOf("") }
    var secretKey by rememberSaveable { mutableStateOf("") }
    var isSecretVisible by rememberSaveable { mutableStateOf(false) }
    var isKeyIdFocused by remember { mutableStateOf(false) }
    var isSecretFocused by remember { mutableStateOf(false) }
    var localFormatError by remember { mutableStateOf<String?>(null) }
    val secretFocusRequester = remember { FocusRequester() }

    val isBusy = uiState.isOAuthAuthorizing || uiState.isConnectingDirect

    fun submitDirectCredentials() {
        focusManager.clearFocus()
        val trimmedKey = keyId.trim()
        val trimmedSecret = secretKey.trim()
        when {
            trimmedKey.length < 8 || trimmedKey.any { it.isWhitespace() } -> {
                localFormatError = resources.getString(R.string.android_auth_key_id_invalid)
            }
            trimmedSecret.length < 16 || trimmedSecret.any { it.isWhitespace() } -> {
                localFormatError = resources.getString(R.string.android_auth_secret_key_invalid)
            }
            else -> {
                localFormatError = null
                onConnectDirectKey(trimmedKey, trimmedSecret)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.pageHorizontal, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        if (canNavigateBack) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.chipMutedFill)
                        .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = VicuIcons.Action.ChevronLeft,
                        contentDescription = resources.getString(R.string.common_back),
                        tint = colors.textPrimary,
                    )
                }
            }
        } else {
            Spacer(modifier = Modifier.height(12.dp))
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VicuBrandMark(modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = resources.getString(R.string.alpaca_onboarding_title),
                style = typography.pageTitle,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = resources.getString(R.string.alpaca_onboarding_subtitle).replace("\\n", "\n"),
                style = typography.rowMeta,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }

        VicuSegmentedControl(
            items = listOf(TradeEnvironment.LIVE, TradeEnvironment.PAPER),
            selected = uiState.environment,
            enabled = !isBusy,
            labelProvider = { env ->
                when (env) {
                    TradeEnvironment.LIVE -> resources.getString(R.string.environment_live)
                    TradeEnvironment.PAPER -> resources.getString(R.string.environment_paper)
                }
            },
            onSelect = { env ->
                localFormatError = null
                onClearError()
                onEnvironmentSelected(env)
            },
        )

        VicuSegmentedControl(
            items = LoginMethodTab.entries,
            selected = selectedMethod,
            enabled = !isBusy,
            labelProvider = { tab ->
                when (tab) {
                    LoginMethodTab.OAUTH -> resources.getString(R.string.android_auth_oauth_method_tab)
                    LoginMethodTab.DIRECT_KEY -> resources.getString(R.string.android_auth_direct_method_tab)
                }
            },
            onSelect = { tab ->
                localFormatError = null
                onClearError()
                selectedMethod = tab
            },
        )

        val displayedError = localFormatError ?: uiState.authErrorMessage
        if (displayedError != null) {
            VicuInlineBanner(
                message = displayedError,
                tone = VicuBannerTone.Error,
                actionLabel = resources.getString(R.string.common_retry),
                onAction = {
                    localFormatError = null
                    onClearError()
                    if (selectedMethod == LoginMethodTab.OAUTH) {
                        onContinueOAuth()
                    } else {
                        submitDirectCredentials()
                    }
                },
            )
        }

        if (selectedMethod == LoginMethodTab.OAUTH) {
            VicuCard {
                VicuMetricRow(
                    label = resources.getString(R.string.alpaca_connection_method),
                    value = resources.getString(R.string.android_auth_oauth_method_tab),
                )
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.android_auth_security_label),
                    value = resources.getString(
                        R.string.android_auth_security_value,
                        uiState.hardwareBacking.name,
                    ),
                )
                VicuCardDivider()
                VicuMetricRow(
                    label = resources.getString(R.string.alpaca_endpoint),
                    value = uiState.environment.alpacaHost,
                    isMonospaced = true,
                    valueColor = colors.textSecondary,
                )
            }

            if (uiState.showOAuthRetryHint) {
                VicuInlineBanner(
                    message = resources.getString(R.string.vicu_oauth_onboarding_dashboard_retry_hint),
                    tone = VicuBannerTone.Neutral,
                )
            }

            VicuPrimaryButton(
                text = if (uiState.isOAuthAuthorizing) {
                    resources.getString(R.string.vicu_oauth_onboarding_authorizing)
                } else {
                    resources.getString(R.string.alpaca_oauth_continue)
                },
                loading = uiState.isOAuthAuthorizing,
                leadingIcon = VicuIcons.Action.ExternalLink,
                onClick = onContinueOAuth,
            )

            Text(
                text = resources.getString(R.string.vicu_oauth_onboarding_dashboard_redirect_hint),
                style = typography.caption,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            )
        } else {
            val anyFocused = isKeyIdFocused || isSecretFocused
            VicuCard(
                focusedBorderColor = if (anyFocused) colors.brand else null,
            ) {
                VicuMetricRow(
                    label = resources.getString(R.string.alpaca_endpoint),
                    value = uiState.environment.alpacaHost,
                    isMonospaced = true,
                    valueColor = colors.textSecondary,
                )
                VicuCardDivider()

                CredentialInputField(
                    value = keyId,
                    onValueChange = {
                        keyId = it
                        localFormatError = null
                        onClearError()
                    },
                    placeholder = resources.getString(R.string.alpaca_api_key_id),
                    enabled = !isBusy,
                    isPassword = false,
                    isPasswordVisible = true,
                    imeAction = ImeAction.Next,
                    onImeAction = { secretFocusRequester.requestFocus() },
                    onFocusChanged = { isKeyIdFocused = it },
                )

                VicuCardDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        CredentialInputField(
                            value = secretKey,
                            onValueChange = {
                                secretKey = it
                                localFormatError = null
                                onClearError()
                            },
                            placeholder = resources.getString(R.string.alpaca_api_secret_key),
                            enabled = !isBusy,
                            isPassword = true,
                            isPasswordVisible = isSecretVisible,
                            imeAction = ImeAction.Go,
                            onImeAction = { submitDirectCredentials() },
                            onFocusChanged = { isSecretFocused = it },
                            modifier = Modifier.focusRequester(secretFocusRequester),
                        )
                    }
                    if (secretKey.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(enabled = !isBusy, role = Role.Button) {
                                    isSecretVisible = !isSecretVisible
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isSecretVisible) VicuIcons.Action.EyeOff else VicuIcons.Action.Eye,
                                contentDescription = resources.getString(R.string.alpaca_toggle_secret_visibility),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            VicuPrimaryButton(
                text = resources.getString(R.string.alpaca_connect_submit),
                enabled = keyId.isNotBlank() && secretKey.isNotBlank() && !isBusy,
                loading = uiState.isConnectingDirect,
                leadingIcon = VicuIcons.Account.Key,
                onClick = { submitDirectCredentials() },
            )

            Text(
                text = resources.getString(R.string.android_auth_keystore_note),
                style = typography.caption,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        VicuSecondaryButton(
            text = resources.getString(R.string.android_demo_preview_action),
            enabled = !isBusy,
            leadingIcon = VicuIcons.State.TrendingUp,
            onClick = onEnterDemo,
        )
        Spacer(modifier = Modifier.height(12.dp))
        }
        VicuStatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun CredentialInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    isPassword: Boolean,
    isPasswordVisible: Boolean,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = VicuTheme.colors
    val typography = VicuTheme.typography

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = typography.rowTitle,
                color = colors.textSecondary,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = typography.rowTitle.copy(
                color = colors.textPrimary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            ),
            cursorBrush = SolidColor(colors.brandText),
            visualTransformation = if (isPassword && !isPasswordVisible) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Ascii,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(
                onNext = { onImeAction() },
                onGo = { onImeAction() },
                onDone = { onImeAction() },
            ),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { onFocusChanged(it.isFocused) },
        )
    }
}
