package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.EgyptianWallets
import com.example.domain.PortfolioMath
import com.example.model.GoldKarat
import com.example.model.GoldPriceSource
import com.example.model.MarketRates
import com.example.model.PortfolioState
import com.example.model.TransactionType
import com.example.ui.GoldMarketUiState
import com.example.ui.components.KhaznatyCard
import com.example.ui.components.KhaznatyTab
import com.example.ui.components.LtrMonoText
import com.example.ui.components.TutorialTargetId
import com.example.ui.components.tutorialTarget
import com.example.ui.theme.LocalKhaznatyColors
import com.example.ui.theme.monoNumStyle
import java.util.Locale

@Composable
fun DashboardScreen(
    state: PortfolioState,
    rates: MarketRates,
    goldMarketState: GoldMarketUiState,
    onSelectGoldSource: (GoldPriceSource) -> Unit,
    onNavigate: (KhaznatyTab) -> Unit,
    onUpdateCashBalance: (Double) -> Unit,
    activeTutorialTarget: com.example.ui.components.TutorialTargetId? = null,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current
    val summary = remember(state, rates) { PortfolioMath.calculatePortfolioSummary(state, rates) }
    val currentMonthKey = remember { PortfolioMath.currentMonthKey() }
    val monthly = remember(state.transactions, currentMonthKey) {
        PortfolioMath.calculateMonthlySummary(state.transactions, currentMonthKey)
    }

    var editingCash by remember { mutableStateOf(false) }
    var cashDraft by remember { mutableStateOf("") }

    var ratesExpanded by rememberSaveable { mutableStateOf(false) }
    var monthlyExpanded by rememberSaveable { mutableStateOf(false) }
    var recentTxExpanded by rememberSaveable { mutableStateOf(false) }

    val unreadAlerts = remember(state.triggeredAlerts) { state.triggeredAlerts.filter { !it.read } }
    val recentTx = remember(state.transactions) {
        state.transactions.sortedByDescending { it.date }.take(5)
    }

    val denom = if (summary.totalNetWorthEgp > 0.0) summary.totalNetWorthEgp else 1.0
    val cashShare = (summary.cashInHandEgp / denom) * 100.0
    val walletsShare = (summary.eWalletsAndBankEgp / denom) * 100.0
    val goldShare = (summary.goldValueEgp / denom) * 100.0
    val fxShare = (summary.fxValueEgp / denom) * 100.0

    val g24 = PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_24, rates)
    val g21 = PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_21, rates)
    val g18 = PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_18, rates)
    val gPound = PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.POUND, rates)
    val usdRate = rates.currencies["USD"] ?: rates.usdToEgp

    val listState = rememberLazyListState()
    val marketRatesItemIndex = if (unreadAlerts.isNotEmpty()) 2 else 1
    LaunchedEffect(activeTutorialTarget, marketRatesItemIndex) {
        when (activeTutorialTarget) {
            TutorialTargetId.NET_WORTH_CARD -> listState.animateScrollToItem(0)
            TutorialTargetId.MARKET_RATES_SECTION -> listState.animateScrollToItem(marketRatesItemIndex)
            else -> Unit
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (unreadAlerts.isNotEmpty()) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = ext.goldAccent,
                            modifier = Modifier.size(28.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = unreadAlerts.first().title,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = unreadAlerts.first().message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                        Button(
                            onClick = { onNavigate(KhaznatyTab.ALERTS) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("عرض (${unreadAlerts.size})", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // 1. Primary Focal Anchor: Spacious Net Worth + Large Asset Class Tiles + Stacked Bar
        item {
            KhaznatyCard(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .tutorialTarget(TutorialTargetId.NET_WORTH_CARD),
            ) {
                Text(
                    text = "إجمالي صافي الثروة المقدرة",
                    style = MaterialTheme.typography.titleSmall,
                    color = ext.mutedText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = PortfolioMath.formatEgp(summary.totalNetWorthEgp),
                        style = monoNumStyle(
                            MaterialTheme.typography.displaySmall.copy(
                                fontSize = 36.sp,
                                lineHeight = 42.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                        ),
                        modifier = Modifier.testTag("net_worth_value"),
                    )
                    Text(
                        text = "ج.م",
                        style = MaterialTheme.typography.titleLarge,
                        color = ext.mutedText,
                        modifier = Modifier.padding(bottom = 5.dp),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                val pnlPositive = summary.totalAssetPnlEgp >= 0.0
                val pnlColor = if (pnlPositive) ext.positive else ext.negative
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = pnlColor.copy(alpha = 0.12f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (pnlPositive) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                            contentDescription = null,
                            tint = pnlColor,
                            modifier = Modifier.size(22.dp),
                        )
                        LtrMonoText(
                            text = "${if (pnlPositive) "+" else ""}${PortfolioMath.formatEgp(summary.totalAssetPnlEgp)} (${if (pnlPositive) "+" else ""}${String.format(Locale.US, "%.1f", summary.totalAssetPnlPct)}%)",
                            style = MaterialTheme.typography.titleSmall,
                            color = pnlColor,
                        )
                        Text(
                            text = "ج.م · أرباح الأصول",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.mutedText,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { onNavigate(KhaznatyTab.WALLETS) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تحويل أو سحب", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onNavigate(KhaznatyTab.ASSETS) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Rounded.CurrencyExchange, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("الذهب والعملات", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                HorizontalDivider(color = ext.cardBorder)
                Spacer(modifier = Modifier.height(18.dp))

                // 2x2 Asset Class Grid with Larger Icons & Larger Numbers
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Cash in Hand with inline edit
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            color = ext.subtleSurface,
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(36.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.Payments,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        Text("كاش في اليد", style = MaterialTheme.typography.titleSmall)
                                    }
                                    LtrMonoText(
                                        text = "${String.format(Locale.US, "%.0f", cashShare)}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ext.mutedText,
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                if (editingCash) {
                                    OutlinedTextField(
                                        value = cashDraft,
                                        onValueChange = { cashDraft = it },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("cash_input"),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TextButton(
                                            onClick = {
                                                val v = cashDraft.toDoubleOrNull()
                                                if (v != null && v >= 0.0) {
                                                    onUpdateCashBalance(v)
                                                    editingCash = false
                                                }
                                            },
                                            modifier = Modifier.testTag("save_cash_button"),
                                        ) {
                                            Text("حفظ", style = MaterialTheme.typography.labelLarge)
                                        }
                                        TextButton(onClick = { editingCash = false }) {
                                            Text("إلغاء", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "${PortfolioMath.formatEgp(summary.cashInHandEgp)} ج.م",
                                        style = monoNumStyle(MaterialTheme.typography.titleLarge),
                                        modifier = Modifier.testTag("cash_in_hand_value"),
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    TextButton(
                                        onClick = {
                                            cashDraft = summary.cashInHandEgp.toInt().toString()
                                            editingCash = true
                                        },
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("edit_cash_button"),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تعديل الكاش", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                        }

                        AssetBreakdownMiniCard(
                            title = "المحافظ والبنوك",
                            sharePct = walletsShare,
                            amountEgp = summary.eWalletsAndBankEgp,
                            subtitle = "فودافون · إنستاباي · بنوك",
                            subtitleColor = ext.mutedText,
                            icon = Icons.Rounded.Smartphone,
                            iconTint = ext.walletAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AssetBreakdownMiniCard(
                            title = "محفظة الذهب",
                            sharePct = goldShare,
                            amountEgp = summary.goldValueEgp,
                            subtitle = "${if (summary.goldPnlEgp >= 0) "ربح +" else "خسارة "}${PortfolioMath.formatEgp(summary.goldPnlEgp)} ج.م",
                            subtitleColor = if (summary.goldPnlEgp >= 0) ext.positive else ext.negative,
                            icon = Icons.Rounded.CurrencyExchange,
                            iconTint = ext.goldAccent,
                            modifier = Modifier.weight(1f),
                        )
                        AssetBreakdownMiniCard(
                            title = "العملات الأجنبية",
                            sharePct = fxShare,
                            amountEgp = summary.fxValueEgp,
                            subtitle = "${if (summary.fxPnlEgp >= 0) "ربح +" else "خسارة "}${PortfolioMath.formatEgp(summary.fxPnlEgp)} ج.م",
                            subtitleColor = if (summary.fxPnlEgp >= 0) ext.positive else ext.negative,
                            icon = Icons.Rounded.AccountBalance,
                            iconTint = ext.fxAccent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Stacked Allocation Bar
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(ext.subtleSurface),
                ) {
                    val shares = listOf(
                        cashShare.coerceAtLeast(0.0) to MaterialTheme.colorScheme.primary,
                        walletsShare.coerceAtLeast(0.0) to ext.walletAccent,
                        goldShare.coerceAtLeast(0.0) to ext.goldAccent,
                        fxShare.coerceAtLeast(0.0) to ext.fxAccent,
                    ).filter { it.first > 0.2 }

                    shares.forEach { (w, color) ->
                        Box(
                            modifier = Modifier
                                .weight(w.toFloat())
                                .fillMaxHeight()
                                .background(color),
                        )
                    }
                }
            }
        }

        // 2. Foldable Live Market Rates Section
        item {
            val countdownText = String.format(
                Locale.US,
                "%02d:%02d",
                goldMarketState.secondsUntilRefresh / 60,
                goldMarketState.secondsUntilRefresh % 60,
            )
            FoldableDashboardSectionCard(
                title = "أسعار الذهب والعملات الحية",
                summary = "عيار 21: ${PortfolioMath.formatEgp(g21)} ج.م · الدولار: ${PortfolioMath.formatNumber(usdRate, 2)} ج.م",
                icon = Icons.Rounded.CurrencyExchange,
                iconTint = ext.goldAccent,
                expanded = ratesExpanded,
                onToggle = { ratesExpanded = !ratesExpanded },
                headerTestTag = "foldable_rates_header",
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .tutorialTarget(TutorialTargetId.MARKET_RATES_SECTION),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${rates.source} · التحديث القادم $countdownText",
                        style = MaterialTheme.typography.bodySmall,
                        color = ext.mutedText,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onNavigate(KhaznatyTab.ASSETS) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("التفاصيل", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GoldPriceSource.entries.forEach { src ->
                        FilterChip(
                            selected = goldMarketState.selectedSource == src,
                            onClick = { onSelectGoldSource(src) },
                            label = {
                                Text(
                                    text = src.shortLabelAr,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RateTile("الدولار (USD)", "${PortfolioMath.formatNumber(usdRate, 2)} ج.م", Modifier.weight(1f))
                        RateTile("اليورو (EUR)", "${PortfolioMath.formatNumber(rates.currencies["EUR"] ?: 0.0, 2)} ج.م", Modifier.weight(1f))
                        RateTile("الريال (SAR)", "${PortfolioMath.formatNumber(rates.currencies["SAR"] ?: 0.0, 2)} ج.م", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RateTile("ذهب عيار 24", "${PortfolioMath.formatEgp(g24)} ج.م", Modifier.weight(1f), ext.goldAccent)
                        RateTile("ذهب عيار 21", "${PortfolioMath.formatEgp(g21)} ج.م", Modifier.weight(1f), ext.goldAccent)
                        RateTile("جنيه / 18", "${PortfolioMath.formatEgp(gPound)} · ${PortfolioMath.formatEgp(g18)}", Modifier.weight(1f))
                    }
                }
            }
        }

        // 3. Foldable Monthly Summary & Quick Wallets Section
        item {
            FoldableDashboardSectionCard(
                title = "ملخص الشهر والمحافظ",
                summary = "الدخل +${PortfolioMath.formatEgp(monthly.totalIncomeEgp)} · المصروفات -${PortfolioMath.formatEgp(monthly.totalExpensesEgp)} ج.م",
                icon = Icons.Rounded.BarChart,
                iconTint = ext.walletAccent,
                expanded = monthlyExpanded,
                onToggle = { monthlyExpanded = !monthlyExpanded },
                headerTestTag = "foldable_monthly_header",
                modifier = Modifier.widthIn(max = 840.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = PortfolioMath.formatArabicMonth(currentMonthKey),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                    TextButton(
                        onClick = { onNavigate(KhaznatyTab.ANALYTICS) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("التفاصيل الكاملة", style = MaterialTheme.typography.labelLarge)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("الدخل والأرباح", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                        LtrMonoText(
                            text = "+${PortfolioMath.formatEgp(monthly.totalIncomeEgp)}",
                            style = MaterialTheme.typography.titleLarge,
                            color = ext.positive,
                        )
                    }
                    Column {
                        Text("المصروفات", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                        LtrMonoText(
                            text = "-${PortfolioMath.formatEgp(monthly.totalExpensesEgp)}",
                            style = MaterialTheme.typography.titleLarge,
                            color = ext.negative,
                        )
                    }
                    Column {
                        Text("صافي التدفق", style = MaterialTheme.typography.labelMedium, color = ext.mutedText)
                        LtrMonoText(
                            text = "${if (monthly.netCashflowEgp >= 0) "+" else ""}${PortfolioMath.formatEgp(monthly.netCashflowEgp)}",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (monthly.netCashflowEgp >= 0) MaterialTheme.colorScheme.onSurface else ext.negative,
                        )
                    }
                }

                if (monthly.expensesByCategory.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    monthly.expensesByCategory.take(4).forEach { cat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(cat.category, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${PortfolioMath.formatEgp(cat.amountEgp)} ج.م · ${cat.pct.toInt()}%",
                                style = monoNumStyle(MaterialTheme.typography.labelMedium),
                                color = ext.mutedText,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (cat.pct / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = ext.cardBorder)
                Spacer(modifier = Modifier.height(12.dp))
                Text("أرصدة المحافظ السريعة", style = MaterialTheme.typography.titleSmall, color = ext.mutedText)
                Spacer(modifier = Modifier.height(8.dp))
                state.wallets.take(4).chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { w ->
                            val meta = EgyptianWallets.metaFor(w.providerEnum)
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                color = ext.subtleSurface,
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = meta.shortNameAr,
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = w.phoneNumber ?: w.accountHint ?: "سيولة",
                                            style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                            color = ext.mutedText,
                                            maxLines = 1,
                                        )
                                    }
                                    Text(
                                        text = PortfolioMath.formatEgp(w.balanceEgp),
                                        style = monoNumStyle(MaterialTheme.typography.titleSmall),
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // 4. Foldable Recent Transactions Section
        item {
            val txSummary = if (recentTx.isEmpty()) {
                "لا توجد معاملات مسجلة بعد"
            } else {
                val latest = recentTx.first()
                "آخرها: ${latest.title} (${PortfolioMath.formatEgp(latest.amountEgp)} ج.م)"
            }
            FoldableDashboardSectionCard(
                title = "أحدث المعاملات (${recentTx.size})",
                summary = txSummary,
                icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                iconTint = MaterialTheme.colorScheme.primary,
                expanded = recentTxExpanded,
                onToggle = { recentTxExpanded = !recentTxExpanded },
                headerTestTag = "foldable_recent_tx_header",
                modifier = Modifier.widthIn(max = 840.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { onNavigate(KhaznatyTab.ANALYTICS) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("عرض السجل الكامل", style = MaterialTheme.typography.labelLarge)
                    }
                }

                if (recentTx.isEmpty()) {
                    Text(
                        text = "لا توجد معاملات مسجلة بعد.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ext.mutedText,
                        modifier = Modifier.padding(vertical = 14.dp),
                    )
                } else {
                    recentTx.forEachIndexed { idx, tx ->
                        val isCredit = tx.typeEnum == TransactionType.INCOME || tx.typeEnum == TransactionType.ASSET_SELL
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    modifier = Modifier.size(44.dp),
                                    shape = CircleShape,
                                    color = (if (isCredit) ext.positive else ext.negative).copy(alpha = 0.14f),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isCredit) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                                            contentDescription = null,
                                            tint = if (isCredit) ext.positive else ext.negative,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${tx.category} · ${PortfolioMath.formatArabicDate(tx.date)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                LtrMonoText(
                                    text = "${if (isCredit) "+" else "-"}${PortfolioMath.formatEgp(tx.amountEgp + (tx.feeEgp ?: 0.0))} ج.م",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isCredit) ext.positive else MaterialTheme.colorScheme.onSurface,
                                )
                                if ((tx.feeEgp ?: 0.0) > 0.0) {
                                    Text(
                                        text = "رسوم ${PortfolioMath.formatEgp(tx.feeEgp!!)} ج.م",
                                        style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                        color = ext.mutedText,
                                    )
                                }
                            }
                        }
                        if (idx < recentTx.lastIndex) {
                            HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoldableDashboardSectionCard(
    title: String,
    summary: String,
    icon: ImageVector,
    iconTint: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    headerTestTag: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ext = LocalKhaznatyColors.current
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "foldable_chevron",
    )

    KhaznatyCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp)
                .testTag(headerTestTag),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = iconTint.copy(alpha = 0.14f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!expanded) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = ext.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "طي القسم" else "توسيع القسم",
                tint = ext.mutedText,
                modifier = Modifier
                    .size(28.dp)
                    .rotate(chevronRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = ext.cardBorder.copy(alpha = 0.6f))
                Spacer(modifier = Modifier.height(12.dp))
                content()
            }
        }
    }
}

@Composable
private fun AssetBreakdownMiniCard(
    title: String,
    sharePct: Double,
    amountEgp: Double,
    subtitle: String,
    subtitleColor: Color,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = ext.subtleSurface,
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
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
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = iconTint.copy(alpha = 0.14f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LtrMonoText(
                    text = "${String.format(Locale.US, "%.0f", sharePct)}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.mutedText,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "${PortfolioMath.formatEgp(amountEgp)} ج.م",
                style = monoNumStyle(MaterialTheme.typography.titleLarge),
                maxLines = 1,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RateTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = ext.subtleSurface,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = ext.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = monoNumStyle(MaterialTheme.typography.titleSmall),
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
