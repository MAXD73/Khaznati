package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.domain.PortfolioMath
import com.example.model.SecuritySettings
import com.example.ui.theme.LocalKhaznatyColors
import com.example.ui.theme.monoNumStyle
import com.example.util.SecurityUtils

enum class KhaznatyTab(
    val titleAr: String,
    val shortTitleAr: String,
    val icon: ImageVector,
    val testTag: String,
) {
    DASHBOARD("نظرة عامة", "الرئيسية", Icons.Rounded.Dashboard, "nav_dashboard"),
    WALLETS("المحافظ والتحويلات", "المحافظ", Icons.Rounded.AccountBalanceWallet, "nav_wallets"),
    ASSETS("الذهب والعملات", "الأصول", Icons.Rounded.CurrencyExchange, "nav_assets"),
    ANALYTICS("التحليل الشهري", "التحليلات", Icons.Rounded.BarChart, "nav_analytics"),
    ALERTS("تنبيهات الأسعار", "التنبيهات", Icons.Rounded.Notifications, "nav_alerts"),
    SECURITY("الأمان والنسخ", "الأمان", Icons.Rounded.Shield, "nav_security"),
}

@Composable
fun KhaznatyCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor ?: ext.cardBorder),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            content = content,
        )
    }
}

@Composable
fun LtrMonoText(
    text: String,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            text = text,
            style = monoNumStyle(style),
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KhaznatyTopBar(
    currentTab: KhaznatyTab,
    lastUpdatedIso: String,
    isRefreshing: Boolean,
    isDarkTheme: Boolean,
    pinEnabled: Boolean,
    unreadAlertsCount: Int,
    onRefreshRates: () -> Unit,
    onToggleTheme: () -> Unit,
    onLockNow: () -> Unit,
    onOpenQuickTx: () -> Unit,
    onOpenTutorial: () -> Unit,
) {
    val ext = LocalKhaznatyColors.current
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
        title = {
            Column {
                Text(
                    text = currentTab.titleAr,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "آخر تحديث: ${PortfolioMath.formatTimeOnly(lastUpdatedIso)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.mutedText,
                    maxLines = 1,
                )
            }
        },
        actions = {
            IconButton(
                onClick = onOpenTutorial,
                modifier = Modifier
                    .tutorialTarget(TutorialTargetId.TUTORIAL_HELP_BUTTON)
                    .testTag("tutorial_topbar_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = stringResource(R.string.tutorial_help_action),
                )
            }

            IconButton(
                onClick = onRefreshRates,
                enabled = !isRefreshing,
                modifier = Modifier.testTag("refresh_rates_button"),
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "تحديث أسعار السوق",
                    )
                }
            }

            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.testTag("theme_toggle_button"),
            ) {
                Icon(
                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (isDarkTheme) "التبديل للوضع الفاتح" else "التبديل للوضع الداكن",
                )
            }

            if (pinEnabled) {
                IconButton(
                    onClick = onLockNow,
                    modifier = Modifier.testTag("quick_lock_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "قفل التطبيق الآن",
                    )
                }
            }

            FilledTonalButton(
                onClick = onOpenQuickTx,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .padding(end = 6.dp)
                    .tutorialTarget(TutorialTargetId.QUICK_TX_BUTTON)
                    .testTag("quick_tx_topbar_button"),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "معاملة",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
    )
}

@Composable
fun OfflineBanner(visible: Boolean) {
    if (!visible) return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("offline_banner"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "وضع عدم الاتصال — يتم استخدام آخر الأسعار المحفوظة، وسيتم التزامن تلقائياً فور عودة الإنترنت.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
fun ConfirmModal(
    open: Boolean,
    title: String,
    description: String,
    confirmLabel: String,
    destructive: Boolean = false,
    busy: Boolean = false,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    if (!open) return
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = LocalKhaznatyColors.current.mutedText,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !busy,
                colors = if (destructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier.testTag("confirm_modal_accept"),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                enabled = !busy,
                modifier = Modifier.testTag("confirm_modal_cancel"),
            ) {
                Text("إلغاء")
            }
        },
    )
}

@Composable
fun SecurityPromptModal(
    open: Boolean,
    security: SecuritySettings,
    actionTitle: String,
    onSuccess: () -> Unit,
    onCancel: () -> Unit,
) {
    if (!open) return
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricReady = remember(context, security.biometricEnabled) {
        security.biometricEnabled && SecurityUtils.isBiometricAvailable(context)
    }

    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = "تحقق أمني مطلوب",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = actionTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalKhaznatyColors.current.mutedText,
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it
                        errorMsg = ""
                    },
                    label = { Text("كلمة المرور / رمز PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("security_prompt_pin_input"),
                )
                if (errorMsg.isNotEmpty()) {
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (biometricReady && activity != null) {
                    OutlinedButton(
                        onClick = {
                            SecurityUtils.promptBiometric(
                                activity = activity,
                                title = "تأكيد العملية",
                                subtitle = actionTitle,
                                onSuccess = {
                                    pinInput = ""
                                    errorMsg = ""
                                    onSuccess()
                                },
                                onError = { msg -> errorMsg = msg },
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("security_prompt_biometric_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("التحقق ببصمة الإصبع")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (SecurityUtils.verifySecret(pinInput, security.pinSalt, security.pinHash)) {
                        pinInput = ""
                        errorMsg = ""
                        onSuccess()
                    } else {
                        errorMsg = "رمز الأمان غير صحيح"
                    }
                },
                modifier = Modifier.testTag("security_prompt_confirm"),
            ) {
                Text("تأكيد")
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text("إلغاء")
            }
        },
    )
}

@Composable
fun <T> KhaznatyDropdownField(
    label: String,
    selectedText: String,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val ext = LocalKhaznatyColors.current

    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ext.mutedText,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Box {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
                shape = RoundedCornerShape(12.dp),
                color = ext.subtleSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        tint = ext.mutedText,
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                options.forEach { (value, text) ->
                    DropdownMenuItem(
                        text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
                        onClick = {
                            onSelect(value)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun NavIconWithBadge(tab: KhaznatyTab, unreadAlerts: Int) {
    if (tab == KhaznatyTab.ALERTS && unreadAlerts > 0) {
        BadgedBox(
            badge = {
                Badge {
                    Text(if (unreadAlerts > 9) "9+" else unreadAlerts.toString())
                }
            },
        ) {
            Icon(imageVector = tab.icon, contentDescription = tab.shortTitleAr)
        }
    } else {
        Icon(imageVector = tab.icon, contentDescription = tab.shortTitleAr)
    }
}
