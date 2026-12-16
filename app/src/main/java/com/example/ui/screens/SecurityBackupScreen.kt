package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.domain.PortfolioMath
import com.example.model.CloudBackupSummary
import com.example.model.PortfolioBackupJson
import com.example.model.PortfolioState
import com.example.model.SecuritySettings
import com.example.ui.AppUpdateUiState
import com.example.ui.components.ConfirmModal
import com.example.ui.components.DeveloperCreditsCard
import com.example.ui.components.KhaznatyCard
import com.example.ui.theme.LocalKhaznatyColors
import com.example.ui.theme.monoNumStyle
import com.example.util.SecurityUtils
import java.time.LocalDate

@Composable
fun SecurityBackupScreen(
    state: PortfolioState,
    cloudBackups: List<CloudBackupSummary>,
    isBackupBusy: Boolean,
    userEmail: String?,
    isGuestMode: Boolean,
    onUpdateSecurity: (SecuritySettings) -> Unit,
    onLockNow: () -> Unit,
    onExportBackupJson: () -> String?,
    onImportBackupJson: (rawJson: String, onParsed: (PortfolioBackupJson) -> Unit, onError: (String) -> Unit) -> Unit,
    onConfirmRestoreLocal: (PortfolioBackupJson, (Boolean) -> Unit) -> Unit,
    onCreateCloudBackup: ((Result<String>) -> Unit) -> Unit,
    onRestoreCloudBackup: (backupId: String, name: String, (Boolean) -> Unit) -> Unit,
    onDeleteCloudBackup: (backupId: String, name: String, (Boolean) -> Unit) -> Unit,
    onLinkGoogleAccount: () -> Unit,
    onExitGuestMode: () -> Unit,
    onSignOut: () -> Unit,
    onStartTutorial: () -> Unit,
    updateState: AppUpdateUiState,
    onCheckForUpdates: () -> Unit,
    onShowUpdateDialog: () -> Unit,
    onOpenDownloadsFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ext = LocalKhaznatyColors.current

    val biometricSupported = remember(context) { SecurityUtils.isBiometricAvailable(context) }

    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var secMessage by remember { mutableStateOf("") }
    var secError by remember { mutableStateOf("") }

    var localMsg by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf("") }
    var pendingLocalRestore by remember { mutableStateOf<PortfolioBackupJson?>(null) }

    var cloudMsg by remember { mutableStateOf("") }
    var cloudError by remember { mutableStateOf("") }
    var pendingCloudRestore by remember { mutableStateOf<CloudBackupSummary?>(null) }
    var pendingCloudDelete by remember { mutableStateOf<CloudBackupSummary?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        localError = ""
        localMsg = ""
        val json = onExportBackupJson()
        if (json == null) {
            localError = "البيانات قيد التحميل، حاول مرة أخرى"
            return@rememberLauncherForActivityResult
        }
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
            } ?: error("تعذر فتح الملف للكتابة")
        }.onSuccess {
            localMsg = "تم حفظ ملف النسخة الاحتياطية المحلي بنجاح."
        }.onFailure { err ->
            localError = err.message ?: "تعذر حفظ الملف"
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        localError = ""
        localMsg = ""
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("تعذر قراءة الملف")
        }.onSuccess { raw ->
            onImportBackupJson(
                raw,
                { parsed -> pendingLocalRestore = parsed },
                { errMsg -> localError = errMsg },
            )
        }.onFailure { err ->
            localError = err.message ?: "تعذر قراءة ملف النسخة الاحتياطية"
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Security Vault Card
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Column {
                            Text("الحماية بكلمة مرور وبصمة الإصبع", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (state.security.pinEnabled) "القفل الأمني مفعل" else "القفل الأمني غير مفعل",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                            )
                        }
                    }

                    if (state.security.pinEnabled) {
                        OutlinedButton(
                            onClick = onLockNow,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("قفل الآن", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it },
                        label = { Text(if (state.security.pinEnabled) "تغيير PIN" else "تعيين PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("security_new_pin_input"),
                    )
                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it },
                        label = { Text("تأكيد PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("security_confirm_pin_input"),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            secError = ""
                            secMessage = ""
                            if (newPin.trim().length < 4) {
                                secError = "يجب أن يتكون الرمز من 4 أحرف/أرقام على الأقل"
                                return@Button
                            }
                            if (newPin != confirmPin) {
                                secError = "كلمتا المرور غير متطابقتين"
                                return@Button
                            }
                            val salt = SecurityUtils.generateSalt()
                            val hash = SecurityUtils.hashSecret(newPin, salt)
                            onUpdateSecurity(
                                state.security.copy(
                                    pinEnabled = true,
                                    pinSalt = salt,
                                    pinHash = hash,
                                ),
                            )
                            newPin = ""
                            confirmPin = ""
                            secMessage = "تم تفعيل الحماية برمز الأمان وتشفيره بنجاح."
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_pin_button"),
                    ) {
                        Text(if (state.security.pinEnabled) "تحديث الرمز" else "تفعيل الرمز")
                    }

                    if (state.security.pinEnabled) {
                        OutlinedButton(
                            onClick = {
                                onUpdateSecurity(
                                    state.security.copy(
                                        pinEnabled = false,
                                        pinHash = null,
                                        pinSalt = null,
                                        biometricEnabled = false,
                                    ),
                                )
                                secMessage = "تم تعطيل قفل الأمان."
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("إلغاء القفل", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = ext.cardBorder)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("الدخول ببصمة الإصبع / الوجه", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = when {
                                    !biometricSupported -> "مستشعر البصمة غير مهيأ على هذا الجهاز"
                                    !state.security.pinEnabled -> "قم بتعيين رمز PIN احتياطي أولاً"
                                    state.security.biometricEnabled -> "البصمة مفعلة للفتح السريع"
                                    else -> "جهازك يدعم الفتح بالبصمة"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                            )
                        }
                    }
                    Switch(
                        checked = state.security.biometricEnabled,
                        enabled = biometricSupported && state.security.pinEnabled,
                        onCheckedChange = { checked ->
                            onUpdateSecurity(state.security.copy(biometricEnabled = checked))
                            secMessage = if (checked) "تم تفعيل فتح الخزنة بالبصمة" else "تم إيقاف الفتح بالبصمة"
                        },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "طلب التحقق الأمني قبل أي تحويل أو سحب نقدي",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = state.security.requireAuthOnTransfer,
                        onCheckedChange = { checked ->
                            onUpdateSecurity(state.security.copy(requireAuthOnTransfer = checked))
                        },
                    )
                }

                if (secError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(secError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (secMessage.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(secMessage, style = MaterialTheme.typography.bodySmall, color = ext.positive)
                }
            }
        }

        // Local JSON Backup Card
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Text("النسخ الاحتياطي المحلي (ملف JSON)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = state.lastBackupAt?.let {
                        "آخر نسخة احتياطية: ${PortfolioMath.formatArabicDateTime(it)}"
                    } ?: "احفظ نسخة كاملة من بياناتك على جهازك أو استعدها في أي وقت",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { exportLauncher.launch("khaznaty-backup-${LocalDate.now()}.json") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تصدير ملف", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("استيراد ملف", style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (localError.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(localError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                if (localMsg.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(localMsg, style = MaterialTheme.typography.bodySmall, color = ext.positive)
                }
            }
        }

        // Cloud Backup & Google Account Card (or Guest Mode Card)
        item {
            if (isGuestMode) {
                KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.PersonOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("الوضع المحلي (بدون حساب)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "بياناتك محفوظة على هذا الجهاز فقط. يمكنك تسجيل الدخول بحساب Google للمزامنة والنسخ السحابي في أي وقت.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = onLinkGoogleAccount,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("link_google_from_guest_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تسجيل الدخول بحساب Google")
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onExitGuestMode,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("exit_guest_mode_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("العودة لشاشة الدخول")
                    }
                }
            } else {
                KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("المزامنة والنسخ السحابية", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = userEmail?.let { "متصل بحساب: $it" } ?: "مزامنة فورية مؤمنة لحسابك",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("خروج", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = {
                            cloudError = ""
                            cloudMsg = ""
                            onCreateCloudBackup { res ->
                                res.onSuccess { name -> cloudMsg = "تم حفظ النسخة السحابية: $name" }
                                    .onFailure { cloudError = "تعذر رفع النسخة السحابية" }
                            }
                        },
                        enabled = !isBackupBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_cloud_backup_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    ) {
                        if (isBackupBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSecondary,
                            )
                        } else {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إنشاء نسخة احتياطية سحابية الآن")
                    }

                    if (cloudError.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(cloudError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (cloudMsg.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(cloudMsg, style = MaterialTheme.typography.bodySmall, color = ext.positive)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = ext.cardBorder)
                    Spacer(modifier = Modifier.height(8.dp))

                    if (cloudBackups.isEmpty()) {
                        Text(
                            text = "لا توجد نسخ احتياطية سحابية محفوظة حتى الآن.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                        )
                    } else {
                        cloudBackups.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = monoNumStyle(MaterialTheme.typography.labelLarge),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${PortfolioMath.formatArabicDateTime(item.modifiedTime)} · ${item.walletCount} محفظة · ${item.txCount} معاملة",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.mutedText,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(
                                        onClick = { pendingCloudRestore = item },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("استعادة", style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(onClick = { pendingCloudDelete = item }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "حذف ${item.name}", tint = ext.mutedText)
                                    }
                                }
                            }
                            if (idx < cloudBackups.lastIndex) HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }

        // Interactive Tutorial Replay Card
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tutorial_card_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.tutorial_card_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onStartTutorial,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("replay_tutorial_button"),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.tutorial_replay_button))
                }
            }
        }

        // App Updates Card (GitHub Releases)
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.update_card_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.update_current_version_format, BuildConfig.VERSION_NAME),
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                        )
                    }
                }

                if (!updateState.statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = updateState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (updateState.availableUpdate != null) ext.positive else MaterialTheme.colorScheme.primary,
                    )
                }
                if (!updateState.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = updateState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onCheckForUpdates,
                        enabled = !updateState.isChecking,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("check_updates_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (updateState.isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.SystemUpdate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (updateState.isChecking) {
                                stringResource(R.string.update_checking)
                            } else {
                                stringResource(R.string.update_check_button)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    if (updateState.availableUpdate != null) {
                        OutlinedButton(
                            onClick = onShowUpdateDialog,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("view_available_update_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "تنزيل v${updateState.availableUpdate.latestVersionName}",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                if (updateState.downloadStarted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenDownloadsFolder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_downloads_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.update_open_downloads_button))
                    }
                }
            }
        }

        // About & Developer Copyright Card
        item {
            DeveloperCreditsCard()
        }
    }

    ConfirmModal(
        open = pendingLocalRestore != null,
        title = "تأكيد استعادة النسخة المحلية",
        description = pendingLocalRestore?.let {
            "سيتم استبدال بياناتك الحالية بالنسخة المختارة (${it.wallets.size} محافظ، ${it.transactions.size} معاملة، ${it.goldHoldings.size} بند ذهب). هل تريد المتابعة؟"
        } ?: "",
        confirmLabel = "استعادة البيانات",
        destructive = true,
        busy = isBackupBusy,
        onConfirm = {
            val target = pendingLocalRestore ?: return@ConfirmModal
            onConfirmRestoreLocal(target) { ok ->
                if (ok) localMsg = "تمت استعادة البيانات من الملف المحلي بنجاح."
                pendingLocalRestore = null
            }
        },
        onCancel = { pendingLocalRestore = null },
    )

    ConfirmModal(
        open = pendingCloudRestore != null,
        title = "تأكيد استعادة النسخة السحابية",
        description = "سيتم استبدال البيانات الحالية بالنسخة \"${pendingCloudRestore?.name}\". هل تريد المتابعة؟",
        confirmLabel = "استعادة",
        destructive = true,
        busy = isBackupBusy,
        onConfirm = {
            val target = pendingCloudRestore ?: return@ConfirmModal
            onRestoreCloudBackup(target.id, target.name) { ok ->
                if (ok) cloudMsg = "تمت استعادة النسخة \"${target.name}\" بنجاح."
                pendingCloudRestore = null
            }
        },
        onCancel = { pendingCloudRestore = null },
    )

    ConfirmModal(
        open = pendingCloudDelete != null,
        title = "حذف النسخة السحابية",
        description = "هل أنت متأكد من حذف \"${pendingCloudDelete?.name}\" نهائياً من السحابة؟",
        confirmLabel = "حذف",
        destructive = true,
        busy = isBackupBusy,
        onConfirm = {
            val target = pendingCloudDelete ?: return@ConfirmModal
            onDeleteCloudBackup(target.id, target.name) { ok ->
                if (ok) cloudMsg = "تم حذف النسخة \"${target.name}\"."
                pendingCloudDelete = null
            }
        },
        onCancel = { pendingCloudDelete = null },
    )
}
