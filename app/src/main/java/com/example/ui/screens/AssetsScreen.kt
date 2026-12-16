package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.EgyptianWallets
import com.example.domain.PortfolioMath
import com.example.domain.QuickTxAccountChannel
import com.example.model.CurrencyHolding
import com.example.model.ForeignCurrencyCode
import com.example.model.GoldHolding
import com.example.model.GoldKarat
import com.example.model.GoldPriceSource
import com.example.model.MarketRates
import com.example.model.WalletAccount
import com.example.model.WalletProviderId
import com.example.ui.GoldMarketUiState
import com.example.ui.components.ConfirmModal
import com.example.ui.components.KhaznatyCard
import com.example.ui.components.KhaznatyDropdownField
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.LocalKhaznatyColors
import com.example.ui.theme.monoNumStyle
import java.time.LocalDate
import java.util.Locale
import kotlin.math.round

private sealed interface AssetDeleteTarget {
    val name: String
    data class Gold(val id: String, override val name: String) : AssetDeleteTarget
    data class Fx(val id: String, override val name: String) : AssetDeleteTarget
}

private sealed interface AssetSellTarget {
    data class Gold(val holding: GoldHolding, val defaultUnitPriceEgp: Double) : AssetSellTarget
    data class Fx(val holding: CurrencyHolding, val defaultUnitPriceEgp: Double) : AssetSellTarget
}

@Composable
fun AssetsScreen(
    goldHoldings: List<GoldHolding>,
    currencyHoldings: List<CurrencyHolding>,
    wallets: List<WalletAccount>,
    rates: MarketRates,
    goldMarketState: GoldMarketUiState,
    onSelectGoldSource: (GoldPriceSource) -> Unit,
    onRefreshGoldNow: () -> Unit,
    onAdjustGoldPremium: (Double) -> Unit,
    onUpdateLocalGoldPremium: (Double) -> Unit,
    onResetGoldPremiumToAuto: () -> Unit,
    onAddGold: (label: String, karat: GoldKarat, qty: Double, avgBuyPrice: Double, purchasedAt: String) -> Unit,
    onSellGold: (holding: GoldHolding, soldQuantity: Double, totalProceedsEgp: Double, channel: QuickTxAccountChannel, walletId: String?) -> Unit,
    onDeleteGold: (String) -> Unit,
    onAddCurrency: (code: ForeignCurrencyCode, amount: Double, avgBuyRate: Double, note: String?) -> Unit,
    onSellCurrency: (holding: CurrencyHolding, soldAmount: Double, totalProceedsEgp: Double, channel: QuickTxAccountChannel, walletId: String?) -> Unit,
    onDeleteCurrency: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current

    var showAddGold by remember { mutableStateOf(false) }
    var goldLabel by remember { mutableStateOf("") }
    var goldKarat by remember { mutableStateOf(GoldKarat.KARAT_21) }
    var goldQty by remember { mutableStateOf("") }
    var goldBuyPrice by remember { mutableStateOf("") }
    var goldError by remember { mutableStateOf("") }

    var showAddFx by remember { mutableStateOf(false) }
    var fxCode by remember { mutableStateOf(ForeignCurrencyCode.USD) }
    var fxAmount by remember { mutableStateOf("") }
    var fxBuyRate by remember { mutableStateOf("") }
    var fxNote by remember { mutableStateOf("") }
    var fxError by remember { mutableStateOf("") }

    val premiumInfo = goldMarketState.premiumInfo
    var premiumDraft by remember(premiumInfo.appliedPremiumPercent, premiumInfo.isManualOverride) {
        mutableStateOf(String.format(Locale.US, "%.2f", premiumInfo.appliedPremiumPercent))
    }
    var deleteTarget by remember { mutableStateOf<AssetDeleteTarget?>(null) }
    var sellTarget by remember { mutableStateOf<AssetSellTarget?>(null) }

    val g24 = PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_24, rates)
    val g21 = PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_21, rates)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Live Multi-Source Gold Board + 4-Source Switcher + Countdown
        item {
            LiveGoldSourcesBoardCard(
                goldMarketState = goldMarketState,
                rates = rates,
                onSelectSource = onSelectGoldSource,
                onRefreshNow = onRefreshGoldNow,
                modifier = Modifier.widthIn(max = 840.dp),
            )
        }

        // 2. Local Premium Card (Auto Spread + Manual +/- Stepper & Reset)
        item {
            LocalGoldPremiumCard(
                goldMarketState = goldMarketState,
                premiumDraft = premiumDraft,
                onPremiumDraftChange = { next ->
                    premiumDraft = next
                    next.toDoubleOrNull()?.let { pct ->
                        onUpdateLocalGoldPremium(pct.coerceIn(-15.0, 30.0))
                    }
                },
                onAdjustPremium = onAdjustGoldPremium,
                onResetToAuto = onResetGoldPremiumToAuto,
                modifier = Modifier.widthIn(max = 840.dp),
            )
        }

        // 3. Gold Holdings Portfolio Section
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
                            color = ext.goldAccent.copy(alpha = 0.14f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.CurrencyExchange,
                                    contentDescription = null,
                                    tint = ext.goldAccent,
                                )
                            }
                        }
                        Column {
                            Text("مدخرات الذهب", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "عيار 24: ${PortfolioMath.formatEgp(g24)} · عيار 21: ${PortfolioMath.formatEgp(g21)} ج.م",
                                style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                color = ext.mutedText,
                            )
                        }
                    }

                    Button(
                        onClick = { showAddGold = !showAddGold },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("toggle_add_gold_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("إضافة ذهب", style = MaterialTheme.typography.labelSmall)
                    }
                }

                if (showAddGold) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = ext.subtleSurface,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = goldLabel,
                                onValueChange = { goldLabel = it },
                                label = { Text("الوصف") },
                                placeholder = { Text("مثال: سبيكة 10 جرام") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            KhaznatyDropdownField(
                                label = "العيار",
                                selectedText = goldKarat.labelAr,
                                options = GoldKarat.entries.map { it to it.labelAr },
                                onSelect = { goldKarat = it },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = goldQty,
                                    onValueChange = { goldQty = it },
                                    label = { Text(if (goldKarat == GoldKarat.POUND) "عدد الجنيهات" else "الوزن بالجرام") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = goldBuyPrice,
                                    onValueChange = { goldBuyPrice = it },
                                    label = { Text(if (goldKarat == GoldKarat.POUND) "سعر الجنيه (ج.م)" else "سعر الجرام (ج.م)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (goldError.isNotEmpty()) {
                                Text(goldError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { showAddGold = false }, modifier = Modifier.weight(1f)) {
                                    Text("إلغاء")
                                }
                                Button(
                                    onClick = {
                                        goldError = ""
                                        val qty = goldQty.toDoubleOrNull()
                                        val price = goldBuyPrice.toDoubleOrNull()
                                        if (goldLabel.isBlank()) {
                                            goldError = "يرجى كتابة وصف قطعة أو سبيكة الذهب"
                                            return@Button
                                        }
                                        if (qty == null || qty <= 0.0) {
                                            goldError = "يرجى إدخال الكمية / الوزن بشكل صحيح"
                                            return@Button
                                        }
                                        if (price == null || price <= 0.0) {
                                            goldError = "يرجى إدخال متوسط سعر الشراء بالجنيه"
                                            return@Button
                                        }
                                        onAddGold(goldLabel.trim(), goldKarat, qty, price, LocalDate.now().toString())
                                        goldLabel = ""
                                        goldQty = ""
                                        goldBuyPrice = ""
                                        showAddGold = false
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("حفظ الذهب")
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (goldHoldings.isEmpty()) {
                    Text(
                        text = "لم تقم بإضافة أي مدخرات ذهبية بعد.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    goldHoldings.forEachIndexed { idx, g ->
                        val m = PortfolioMath.getGoldHoldingMetrics(g, rates)
                        val isGain = m.profitLossEgp >= 0.0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(g.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${g.karatEnum.labelAr} · ${PortfolioMath.formatNumber(g.quantity)} ${if (g.karatEnum == GoldKarat.POUND) "جنيه" else "جم"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.mutedText,
                                )
                                Text(
                                    text = "تكلفة: ${PortfolioMath.formatEgp(m.costBasisEgp)} ج.م",
                                    style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                    color = ext.mutedText,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "${PortfolioMath.formatEgp(m.currentValueEgp)} ج.م",
                                            style = monoNumStyle(MaterialTheme.typography.titleSmall),
                                        )
                                        LtrMonoText(
                                            text = "${if (isGain) "+" else ""}${PortfolioMath.formatEgp(m.profitLossEgp)} (${String.format(Locale.US, "%.1f", m.profitLossPct)}%)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isGain) ext.positive else ext.negative,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = { sellTarget = AssetSellTarget.Gold(g, m.currentUnitPriceEgp) },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("sell_gold_${g.id}"),
                                    ) {
                                        Icon(Icons.Rounded.Sell, contentDescription = "بيع ${g.label}", modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("بيع", style = MaterialTheme.typography.labelMedium)
                                    }
                                    IconButton(onClick = { deleteTarget = AssetDeleteTarget.Gold(g.id, g.label) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "حذف ${g.label}", tint = ext.mutedText)
                                    }
                                }
                            }
                        }
                        if (idx < goldHoldings.lastIndex) HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
                    }
                }
            }
        }

        // 4. Foreign Currencies Section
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
                            color = ext.fxAccent.copy(alpha = 0.14f),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Public, contentDescription = null, tint = ext.fxAccent)
                            }
                        }
                        Column {
                            Text("العملات الأجنبية", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "تقييم تلقائي وفق أسعار الصرف الحية مقابل الجنيه",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText,
                            )
                        }
                    }

                    Button(
                        onClick = { showAddFx = !showAddFx },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("toggle_add_fx_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("إضافة عملة", style = MaterialTheme.typography.labelSmall)
                    }
                }

                if (showAddFx) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = ext.subtleSurface,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KhaznatyDropdownField(
                                label = "العملة",
                                selectedText = fxCode.labelAr,
                                options = ForeignCurrencyCode.entries.map { it to it.labelAr },
                                onSelect = { fxCode = it },
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = fxAmount,
                                    onValueChange = { fxAmount = it },
                                    label = { Text("المبلغ") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = fxBuyRate,
                                    onValueChange = { fxBuyRate = it },
                                    label = { Text("سعر الشراء (ج.م)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            OutlinedTextField(
                                value = fxNote,
                                onValueChange = { fxNote = it },
                                label = { Text("ملاحظة (اختياري)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (fxError.isNotEmpty()) {
                                Text(fxError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { showAddFx = false }, modifier = Modifier.weight(1f)) {
                                    Text("إلغاء")
                                }
                                Button(
                                    onClick = {
                                        fxError = ""
                                        val amt = fxAmount.toDoubleOrNull()
                                        val rate = fxBuyRate.toDoubleOrNull()
                                        if (amt == null || amt <= 0.0) {
                                            fxError = "يرجى إدخال المبلغ بالعملة الأجنبية"
                                            return@Button
                                        }
                                        if (rate == null || rate <= 0.0) {
                                            fxError = "يرجى إدخال متوسط سعر الشراء بالجنيه"
                                            return@Button
                                        }
                                        onAddCurrency(fxCode, amt, rate, fxNote.trim().takeIf { it.isNotEmpty() })
                                        fxAmount = ""
                                        fxBuyRate = ""
                                        fxNote = ""
                                        showAddFx = false
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("حفظ العملة")
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                if (currencyHoldings.isEmpty()) {
                    Text(
                        text = "لا توجد عملات أجنبية مسجلة حالياً.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    currencyHoldings.forEachIndexed { idx, fx ->
                        val m = PortfolioMath.getCurrencyHoldingMetrics(fx, rates)
                        val isGain = m.profitLossEgp >= 0.0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(fx.currencyEnum.labelAr, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${PortfolioMath.formatNumber(fx.amount, 2)} ${fx.currency}${fx.note?.let { " · $it" } ?: ""}",
                                    style = monoNumStyle(MaterialTheme.typography.bodySmall),
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "شراء ${PortfolioMath.formatNumber(fx.avgBuyRateEgp, 2)} → حالي ${PortfolioMath.formatNumber(m.currentRateEgp, 2)} ج.م",
                                    style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                    color = ext.mutedText,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${PortfolioMath.formatEgp(m.currentValueEgp)} ج.م",
                                        style = monoNumStyle(MaterialTheme.typography.titleSmall),
                                    )
                                    LtrMonoText(
                                        text = "${if (isGain) "+" else ""}${PortfolioMath.formatEgp(m.profitLossEgp)} (${String.format(Locale.US, "%.1f", m.profitLossPct)}%)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isGain) ext.positive else ext.negative,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { sellTarget = AssetSellTarget.Fx(fx, m.currentRateEgp) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("sell_fx_${fx.id}"),
                                ) {
                                    Icon(Icons.Rounded.Sell, contentDescription = "بيع ${fx.currency}", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("بيع", style = MaterialTheme.typography.labelMedium)
                                }
                                IconButton(
                                    onClick = {
                                        deleteTarget = AssetDeleteTarget.Fx(
                                            fx.id,
                                            "${PortfolioMath.formatNumber(fx.amount)} ${fx.currency}",
                                        )
                                    },
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "حذف ${fx.currency}", tint = ext.mutedText)
                                }
                            }
                        }
                        if (idx < currencyHoldings.lastIndex) HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }

    sellTarget?.let { target ->
        SellAssetDialog(
            target = target,
            wallets = wallets,
            onDismiss = { sellTarget = null },
            onConfirmSell = { qty, proceedsEgp, channel, walletId ->
                when (target) {
                    is AssetSellTarget.Gold -> onSellGold(target.holding, qty, proceedsEgp, channel, walletId)
                    is AssetSellTarget.Fx -> onSellCurrency(target.holding, qty, proceedsEgp, channel, walletId)
                }
                sellTarget = null
            },
        )
    }

    ConfirmModal(
        open = deleteTarget != null,
        title = "تأكيد الحذف",
        description = "هل تريد حذف \"${deleteTarget?.name}\" من محفظة الأصول؟",
        confirmLabel = "حذف",
        destructive = true,
        onConfirm = {
            when (val t = deleteTarget) {
                is AssetDeleteTarget.Gold -> onDeleteGold(t.id)
                is AssetDeleteTarget.Fx -> onDeleteCurrency(t.id)
                null -> Unit
            }
            deleteTarget = null
        },
        onCancel = { deleteTarget = null },
    )
}

@Composable
private fun SellAssetDialog(
    target: AssetSellTarget,
    wallets: List<WalletAccount>,
    onDismiss: () -> Unit,
    onConfirmSell: (soldQty: Double, totalProceedsEgp: Double, channel: QuickTxAccountChannel, walletId: String?) -> Unit,
) {
    val ext = LocalKhaznatyColors.current
    val maxQty = when (target) {
        is AssetSellTarget.Gold -> target.holding.quantity
        is AssetSellTarget.Fx -> target.holding.amount
    }
    val avgBuyUnitPrice = when (target) {
        is AssetSellTarget.Gold -> target.holding.avgBuyPriceEgp
        is AssetSellTarget.Fx -> target.holding.avgBuyRateEgp
    }
    val unitLabel = when (target) {
        is AssetSellTarget.Gold -> if (target.holding.karatEnum == GoldKarat.POUND) "جنيه" else "جم"
        is AssetSellTarget.Fx -> target.holding.currency
    }
    val assetTitle = when (target) {
        is AssetSellTarget.Gold -> "${target.holding.label} (${target.holding.karatEnum.labelAr})"
        is AssetSellTarget.Fx -> target.holding.currencyEnum.labelAr
    }
    val defaultUnitPrice = when (target) {
        is AssetSellTarget.Gold -> target.defaultUnitPriceEgp
        is AssetSellTarget.Fx -> target.defaultUnitPriceEgp
    }

    var qtyInput by remember(target) {
        mutableStateOf(String.format(Locale.US, "%.2f", maxQty).trimEnd('0').trimEnd('.'))
    }
    var proceedsInput by remember(target) {
        mutableStateOf(String.format(Locale.US, "%.2f", round(maxQty * defaultUnitPrice * 100.0) / 100.0))
    }
    var proceedsManuallyEdited by remember(target) { mutableStateOf(false) }
    var channel by remember { mutableStateOf(QuickTxAccountChannel.CASH) }
    var selectedWalletId by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    val cashAccount = wallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
    val bankAccounts = wallets.filter {
        it.providerEnum == WalletProviderId.BANK || it.providerEnum == WalletProviderId.INSTAPAY
    }
    val eWalletAccounts = wallets.filter { EgyptianWallets.isMobileWalletProvider(it.providerEnum) }

    val effectiveWalletId: String? = when (channel) {
        QuickTxAccountChannel.CASH -> cashAccount?.id
        QuickTxAccountChannel.BANK -> bankAccounts.firstOrNull { it.id == selectedWalletId }?.id ?: bankAccounts.firstOrNull()?.id
        QuickTxAccountChannel.EWALLET -> eWalletAccounts.firstOrNull { it.id == selectedWalletId }?.id ?: eWalletAccounts.firstOrNull()?.id
        QuickTxAccountChannel.NONE -> null
    }

    val parsedQty = qtyInput.toDoubleOrNull()
    val parsedProceeds = proceedsInput.toDoubleOrNull()
    val previewPnl = if (parsedQty != null && parsedProceeds != null && parsedQty > 0.0) {
        parsedProceeds - (parsedQty * avgBuyUnitPrice)
    } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "بيع: $assetTitle",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "المتاح في المحفظة: ${PortfolioMath.formatNumber(maxQty, 2)} $unitLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = parsedQty != null && kotlin.math.abs(parsedQty - maxQty) < 0.001,
                        onClick = {
                            qtyInput = String.format(Locale.US, "%.2f", maxQty).trimEnd('0').trimEnd('.')
                            if (!proceedsManuallyEdited) {
                                proceedsInput = String.format(Locale.US, "%.2f", round(maxQty * defaultUnitPrice * 100.0) / 100.0)
                            }
                        },
                        label = { Text("الكل (${PortfolioMath.formatNumber(maxQty, 2)})", style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = parsedQty != null && kotlin.math.abs(parsedQty - maxQty / 2.0) < 0.001,
                        onClick = {
                            val half = round((maxQty / 2.0) * 100.0) / 100.0
                            qtyInput = String.format(Locale.US, "%.2f", half).trimEnd('0').trimEnd('.')
                            if (!proceedsManuallyEdited) {
                                proceedsInput = String.format(Locale.US, "%.2f", round(half * defaultUnitPrice * 100.0) / 100.0)
                            }
                        },
                        label = { Text("النصف", style = MaterialTheme.typography.labelSmall) },
                    )
                }

                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = { next ->
                        qtyInput = next
                        val q = next.toDoubleOrNull()
                        if (!proceedsManuallyEdited && q != null && q > 0.0) {
                            proceedsInput = String.format(Locale.US, "%.2f", round(q * defaultUnitPrice * 100.0) / 100.0)
                        }
                    },
                    label = { Text("الكمية المباعة ($unitLabel)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sell_asset_qty_input"),
                )

                OutlinedTextField(
                    value = proceedsInput,
                    onValueChange = { next ->
                        proceedsManuallyEdited = true
                        proceedsInput = next
                    },
                    label = { Text("إجمالي المبلغ المستلم الفعلي (ج.م)") },
                    supportingText = { Text("يمكنك كتابة السعر الذي بعت به فعلياً", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sell_asset_proceeds_input"),
                )

                if (previewPnl != null) {
                    val gain = previewPnl >= 0.0
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = (if (gain) ext.positive else ext.negative).copy(alpha = 0.12f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (gain) "ربح محقق:" else "خسارة محققة:",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (gain) ext.positive else ext.negative,
                            )
                            LtrMonoText(
                                text = "${if (gain) "+" else ""}${PortfolioMath.formatEgp(previewPnl)} ج.م",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (gain) ext.positive else ext.negative,
                            )
                        }
                    }
                }

                Text(
                    text = "استلام الفلوس في:",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.mutedText,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SellChannelChip(
                        label = "كاش",
                        icon = Icons.Rounded.Payments,
                        selected = channel == QuickTxAccountChannel.CASH,
                        modifier = Modifier.weight(1f).testTag("sell_channel_cash"),
                        onClick = { channel = QuickTxAccountChannel.CASH; errorMsg = "" },
                    )
                    SellChannelChip(
                        label = "محفظة",
                        icon = Icons.Rounded.Smartphone,
                        selected = channel == QuickTxAccountChannel.EWALLET,
                        modifier = Modifier.weight(1f).testTag("sell_channel_ewallet"),
                        onClick = {
                            channel = QuickTxAccountChannel.EWALLET
                            selectedWalletId = eWalletAccounts.firstOrNull()?.id ?: ""
                            errorMsg = ""
                        },
                    )
                    SellChannelChip(
                        label = "بنك",
                        icon = Icons.Rounded.AccountBalance,
                        selected = channel == QuickTxAccountChannel.BANK,
                        modifier = Modifier.weight(1f).testTag("sell_channel_bank"),
                        onClick = {
                            channel = QuickTxAccountChannel.BANK
                            selectedWalletId = bankAccounts.firstOrNull()?.id ?: ""
                            errorMsg = ""
                        },
                    )
                    SellChannelChip(
                        label = "بدون",
                        icon = Icons.Rounded.Description,
                        selected = channel == QuickTxAccountChannel.NONE,
                        modifier = Modifier.weight(1f).testTag("sell_channel_none"),
                        onClick = { channel = QuickTxAccountChannel.NONE; errorMsg = "" },
                    )
                }

                when (channel) {
                    QuickTxAccountChannel.CASH -> {
                        Text(
                            text = if (cashAccount != null) {
                                "سيُضاف العائد إلى الكاش (الحالي: ${PortfolioMath.formatEgp(cashAccount.balanceEgp)} ج.م)"
                            } else {
                                "سيتم إنشاء رصيد كاش في اليد وإضافة المبلغ إليه."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText,
                        )
                    }
                    QuickTxAccountChannel.EWALLET -> {
                        if (eWalletAccounts.isNotEmpty()) {
                            val currentEw = eWalletAccounts.firstOrNull { it.id == effectiveWalletId } ?: eWalletAccounts.first()
                            KhaznatyDropdownField(
                                label = "اختر المحفظة المستلمة",
                                selectedText = "${currentEw.name} (${PortfolioMath.formatEgp(currentEw.balanceEgp)} ج.م)",
                                options = eWalletAccounts.map { it.id to "${it.name} (${PortfolioMath.formatEgp(it.balanceEgp)} ج.م)" },
                                onSelect = { selectedWalletId = it },
                            )
                        } else {
                            Text(
                                text = "لا توجد محافظ إلكترونية مضافة حالياً. اختر كاش أو بنك.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    QuickTxAccountChannel.BANK -> {
                        if (bankAccounts.isNotEmpty()) {
                            val currentBank = bankAccounts.firstOrNull { it.id == effectiveWalletId } ?: bankAccounts.first()
                            KhaznatyDropdownField(
                                label = "اختر الحساب البنكي / إنستاباي",
                                selectedText = "${currentBank.name} (${PortfolioMath.formatEgp(currentBank.balanceEgp)} ج.م)",
                                options = bankAccounts.map { it.id to "${it.name} (${PortfolioMath.formatEgp(it.balanceEgp)} ج.م)" },
                                onSelect = { selectedWalletId = it },
                            )
                        } else {
                            Text(
                                text = "سيتم إنشاء «حساب بنكي» تلقائياً وإضافة العائد إليه.",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText,
                            )
                        }
                    }
                    QuickTxAccountChannel.NONE -> {
                        Text(
                            text = "سيتم خصم الأصل وتسجيل عملية البيع في السجل بدون تعديل الأرصدة.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.mutedText,
                        )
                    }
                }

                if (errorMsg.isNotEmpty()) {
                    Text(errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val qty = qtyInput.toDoubleOrNull()
                    val proceeds = proceedsInput.toDoubleOrNull()
                    if (qty == null || qty <= 0.0) {
                        errorMsg = "يرجى إدخال كمية بيع صحيحة"
                        return@Button
                    }
                    if (qty > maxQty + 0.0001) {
                        errorMsg = "الكمية المطلوبة أكبر من المتاح (${PortfolioMath.formatNumber(maxQty, 2)})"
                        return@Button
                    }
                    if (proceeds == null || proceeds <= 0.0) {
                        errorMsg = "يرجى إدخال إجمالي المبلغ المستلم بالجنيه"
                        return@Button
                    }
                    if (channel == QuickTxAccountChannel.EWALLET && effectiveWalletId == null) {
                        errorMsg = "يرجى إضافة محفظة إلكترونية أولاً أو اختيار كاش/بنك"
                        return@Button
                    }
                    onConfirmSell(qty.coerceAtMost(maxQty), proceeds, channel, effectiveWalletId)
                },
                modifier = Modifier.testTag("confirm_sell_asset_button"),
            ) {
                Text("تأكيد البيع")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}

@Composable
private fun SellChannelChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else ext.subtleSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else ext.cardBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.primary else ext.mutedText,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LiveGoldSourcesBoardCard(
    goldMarketState: GoldMarketUiState,
    rates: MarketRates,
    onSelectSource: (GoldPriceSource) -> Unit,
    onRefreshNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current
    val selected = goldMarketState.selectedSource
    val snapshot = goldMarketState.snapshot
    val scraped = snapshot.sources[selected]
    val globalSpot = snapshot.globalSpot
    val appliedMultiplier = 1.0 + (goldMarketState.premiumInfo.appliedPremiumPercent / 100.0)

    val countdownMinutes = goldMarketState.secondsUntilRefresh / 60
    val countdownSeconds = goldMarketState.secondsUntilRefresh % 60
    val countdownFormatted = String.format(Locale.US, "%02d:%02d", countdownMinutes, countdownSeconds)

    KhaznatyCard(modifier = modifier) {
        // Header + Countdown + Manual Refresh Button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("أسعار الذهب في مصر", style = MaterialTheme.typography.titleMedium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "آخر تحديث: ${PortfolioMath.formatTimeOnly(rates.updatedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.mutedText,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (snapshot.fromCache) ext.subtleSurface else ext.positive.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = if (snapshot.fromCache) "كاش (10 د)" else "مباشر",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (snapshot.fromCache) ext.mutedText else ext.positive,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = "الوقت المتبقي للتحديث القادم",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        LtrMonoText(
                            text = countdownFormatted,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("gold_countdown_text"),
                        )
                    }
                }

                IconButton(
                    onClick = onRefreshNow,
                    enabled = !goldMarketState.isRefreshing,
                    modifier = Modifier.testTag("refresh_gold_now_button"),
                ) {
                    if (goldMarketState.isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "تحديث أسعار الذهب الآن",
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 4-Source Switcher Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GoldPriceSource.entries.forEach { src ->
                FilterChip(
                    selected = selected == src,
                    onClick = { onSelectSource(src) },
                    label = {
                        Text(
                            text = src.shortLabelAr,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    modifier = Modifier.testTag("gold_source_chip_${src.wireName}"),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (selected.isLocalEgyptianSource) {
            val k24Sell = scraped?.k24?.sellEgp
            val k24Buy = scraped?.k24?.buyEgp
            val k21Sell = scraped?.k21?.sellEgp
            val k21Buy = scraped?.k21?.buyEgp
            val k18Sell = scraped?.k18?.sellEgp
            val k18Buy = scraped?.k18?.buyEgp
            val ozSell = scraped?.ounceSellEgp
            val ozBuy = scraped?.ounceBuyEgp

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldKaratPriceTile(
                        title = "عيار 24",
                        sellEgp = k24Sell,
                        buyEgp = k24Buy,
                        modifier = Modifier.weight(1f),
                    )
                    GoldKaratPriceTile(
                        title = "عيار 21",
                        sellEgp = k21Sell,
                        buyEgp = k21Buy,
                        highlighted = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldKaratPriceTile(
                        title = "عيار 18",
                        sellEgp = k18Sell,
                        buyEgp = k18Buy,
                        modifier = Modifier.weight(1f),
                    )
                    GoldKaratPriceTile(
                        title = if (scraped?.ounceCalculatedFrom24k == false) "الأونصة (الجدول)" else "الأونصة (24×31.1035)",
                        sellEgp = ozSell,
                        buyEgp = ozBuy,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (scraped == null || !scraped.hasAnyPrice) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = scraped?.errorMessage
                        ?: "جاري سحب أسعار ${selected.labelAr} أو عرض التقدير العالمي مؤقتاً.",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.mutedText,
                )
            }
        } else {
            // Global + Applied Premium Mode
            val g24Est = (globalSpot?.k24Egp ?: rates.gold24kEgp) * appliedMultiplier
            val g21Est = (globalSpot?.k21Egp ?: rates.gold21kEgp) * appliedMultiplier
            val g18Est = (globalSpot?.k18Egp ?: rates.gold18kEgp) * appliedMultiplier
            val gOzEst = (globalSpot?.ounceEgp ?: (rates.gold24kEgp * 31.1035)) * appliedMultiplier

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldEstimatedPriceTile(
                        title = "عيار 24 (تقديري)",
                        estimatedEgp = g24Est,
                        globalSpotEgp = globalSpot?.k24Egp,
                        modifier = Modifier.weight(1f),
                    )
                    GoldEstimatedPriceTile(
                        title = "عيار 21 (تقديري)",
                        estimatedEgp = g21Est,
                        globalSpotEgp = globalSpot?.k21Egp,
                        highlighted = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GoldEstimatedPriceTile(
                        title = "عيار 18 (تقديري)",
                        estimatedEgp = g18Est,
                        globalSpotEgp = globalSpot?.k18Egp,
                        modifier = Modifier.weight(1f),
                    )
                    GoldEstimatedPriceTile(
                        title = "الأونصة (تقديري)",
                        estimatedEgp = gOzEst,
                        globalSpotEgp = globalSpot?.ounceEgp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (globalSpot?.fromGoldPriceDev == true) {
                    "مصدر عالمي: goldprice.dev (XAU-EGP-SPOT) + نسبة الفارق (${String.format(Locale.US, "%+.2f", goldMarketState.premiumInfo.appliedPremiumPercent)}%)"
                } else {
                    "مصدر عالمي فوري (XAU × USD/EGP) + نسبة الفارق (${String.format(Locale.US, "%+.2f", goldMarketState.premiumInfo.appliedPremiumPercent)}%)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = ext.mutedText,
            )
        }
    }
}

@Composable
private fun GoldKaratPriceTile(
    title: String,
    sellEgp: Double?,
    buyEgp: Double?,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) ext.goldAccent.copy(alpha = 0.12f) else ext.subtleSurface,
        border = if (highlighted) BorderStroke(1.dp, ext.goldAccent.copy(alpha = 0.45f)) else null,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlighted) ext.goldAccent else ext.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("بيع", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                Text(
                    text = sellEgp?.let { "${PortfolioMath.formatEgp(it)} ج.م" } ?: "—",
                    style = monoNumStyle(MaterialTheme.typography.titleSmall),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("شراء", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                Text(
                    text = buyEgp?.let { "${PortfolioMath.formatEgp(it)} ج.م" } ?: "—",
                    style = monoNumStyle(MaterialTheme.typography.labelLarge),
                    color = ext.mutedText,
                )
            }
        }
    }
}

@Composable
private fun GoldEstimatedPriceTile(
    title: String,
    estimatedEgp: Double,
    globalSpotEgp: Double?,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) ext.goldAccent.copy(alpha = 0.12f) else ext.subtleSurface,
        border = if (highlighted) BorderStroke(1.dp, ext.goldAccent.copy(alpha = 0.45f)) else null,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlighted) ext.goldAccent else ext.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${PortfolioMath.formatEgp(estimatedEgp)} ج.م",
                style = monoNumStyle(MaterialTheme.typography.titleSmall),
            )
            if (globalSpotEgp != null) {
                Text(
                    text = "عالمي خام: ${PortfolioMath.formatEgp(globalSpotEgp)} ج.م",
                    style = monoNumStyle(MaterialTheme.typography.labelSmall),
                    color = ext.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LocalGoldPremiumCard(
    goldMarketState: GoldMarketUiState,
    premiumDraft: String,
    onPremiumDraftChange: (String) -> Unit,
    onAdjustPremium: (Double) -> Unit,
    onResetToAuto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current
    val info = goldMarketState.premiumInfo
    val globalSpot = goldMarketState.snapshot.globalSpot
    val appliedMultiplier = 1.0 + (info.appliedPremiumPercent / 100.0)

    KhaznatyCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = ext.goldAccent,
                )
                Text("الفارق المحلي (Premium)", style = MaterialTheme.typography.titleMedium)
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (info.isManualOverride) {
                    MaterialTheme.colorScheme.tertiaryContainer
                } else {
                    ext.positive.copy(alpha = 0.14f)
                },
            ) {
                Text(
                    text = if (info.isManualOverride) "تعديل يدوي" else "تلقائي",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (info.isManualOverride) MaterialTheme.colorScheme.onTertiaryContainer else ext.positive,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Auto-computed Spread Summary (Local 21K vs Global 21K)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = ext.subtleSurface,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "عيار 21 (${info.referenceLocalSource.shortLabelAr})",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.mutedText,
                    )
                    Text(
                        text = info.local21kEgp?.let { "${PortfolioMath.formatEgp(it)} ج.م" } ?: "—",
                        style = monoNumStyle(MaterialTheme.typography.labelMedium),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "عيار 21 العالمي",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.mutedText,
                    )
                    Text(
                        text = info.global21kEgp?.let { "${PortfolioMath.formatEgp(it)} ج.م" } ?: "—",
                        style = monoNumStyle(MaterialTheme.typography.labelMedium),
                    )
                }
                HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "نسبة الفارق المحسوبة تلقائياً",
                        style = MaterialTheme.typography.labelMedium,
                    )
                    LtrMonoText(
                        text = "${String.format(Locale.US, "%+.2f", info.autoPremiumPercent)}% (${if (info.autoDiffEgp >= 0) "+" else ""}${PortfolioMath.formatEgp(info.autoDiffEgp)} ج.م)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (info.autoPremiumPercent >= 0) ext.goldAccent else ext.positive,
                        modifier = Modifier.testTag("auto_premium_summary_text"),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Manual Adjustment Row (-0.5% | Input | +0.5%)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(
                onClick = { onAdjustPremium(-0.5) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("premium_minus_button"),
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "إنقاص الفارق 0.5%")
            }

            OutlinedTextField(
                value = premiumDraft,
                onValueChange = onPremiumDraftChange,
                label = { Text("نسبة الفارق المطبقة (%)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("premium_manual_input"),
            )

            FilledTonalIconButton(
                onClick = { onAdjustPremium(0.5) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("premium_plus_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "زيادة الفارق 0.5%")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "السعر التقديري للعالمي + الفارق:",
                style = MaterialTheme.typography.labelSmall,
                color = ext.mutedText,
            )
            TextButton(
                onClick = onResetToAuto,
                enabled = info.isManualOverride,
                modifier = Modifier.testTag("premium_reset_auto_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("العودة للوضع التلقائي", style = MaterialTheme.typography.labelMedium)
            }
        }

        if (globalSpot != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = ext.goldAccent.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, ext.goldAccent.copy(alpha = 0.25f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("عيار 24", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        Text(
                            text = "${PortfolioMath.formatEgp(globalSpot.k24Egp * appliedMultiplier)}",
                            style = monoNumStyle(MaterialTheme.typography.labelLarge),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("عيار 21", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        Text(
                            text = "${PortfolioMath.formatEgp(globalSpot.k21Egp * appliedMultiplier)}",
                            style = monoNumStyle(MaterialTheme.typography.labelLarge),
                            color = ext.goldAccent,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("عيار 18", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        Text(
                            text = "${PortfolioMath.formatEgp(globalSpot.k18Egp * appliedMultiplier)}",
                            style = monoNumStyle(MaterialTheme.typography.labelLarge),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("الأونصة", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        Text(
                            text = "${PortfolioMath.formatEgp(globalSpot.ounceEgp * appliedMultiplier)}",
                            style = monoNumStyle(MaterialTheme.typography.labelLarge),
                        )
                    }
                }
            }
        }
    }
}
