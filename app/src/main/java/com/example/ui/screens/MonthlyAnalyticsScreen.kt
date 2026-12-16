package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.PortfolioMath
import com.example.model.MarketRates
import com.example.model.PortfolioState
import com.example.model.TransactionRecord
import com.example.model.TransactionType
import com.example.ui.components.ConfirmModal
import com.example.ui.components.KhaznatyCard
import com.example.ui.components.KhaznatyDropdownField
import com.example.ui.components.LtrMonoText
import com.example.ui.theme.LocalKhaznatyColors
import com.example.ui.theme.monoNumStyle
import java.time.YearMonth
import java.util.Locale
import kotlin.math.max

private data class MonthlyTrendBar(
    val monthKey: String,
    val label: String,
    val income: Double,
    val expense: Double,
)

@Composable
fun MonthlyAnalyticsScreen(
    state: PortfolioState,
    rates: MarketRates,
    onDeleteTransaction: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current

    val availableMonths = remember(state.transactions) {
        val set = linkedSetOf(PortfolioMath.currentMonthKey())
        state.transactions.forEach { set.add(PortfolioMath.getMonthKey(it.date)) }
        set.sortedDescending()
    }

    var selectedMonth by remember(availableMonths) {
        mutableStateOf(availableMonths.firstOrNull() ?: PortfolioMath.currentMonthKey())
    }
    var typeFilter by remember { mutableStateOf("all") } // all | income | expense
    var searchQuery by remember { mutableStateOf("") }
    var txToDelete by remember { mutableStateOf<TransactionRecord?>(null) }

    val monthly = remember(state.transactions, selectedMonth) {
        PortfolioMath.calculateMonthlySummary(state.transactions, selectedMonth)
    }
    val portfolioSummary = remember(state, rates) {
        PortfolioMath.calculatePortfolioSummary(state, rates)
    }

    val trendMonths = remember(state.transactions) {
        val current = YearMonth.now()
        (5 downTo 0).map { offset ->
            val ym = current.minusMonths(offset.toLong())
            val mk = ym.toString()
            val sum = PortfolioMath.calculateMonthlySummary(state.transactions, mk)
            MonthlyTrendBar(
                monthKey = mk,
                label = PortfolioMath.formatShortMonth(ym),
                income = sum.totalIncomeEgp,
                expense = sum.totalExpensesEgp,
            )
        }
    }

    val filteredTx = remember(state.transactions, selectedMonth, typeFilter, searchQuery) {
        state.transactions
            .filter { PortfolioMath.getMonthKey(it.date) == selectedMonth }
            .filter { tx ->
                when (typeFilter) {
                    "income" -> tx.typeEnum == TransactionType.INCOME || tx.typeEnum == TransactionType.ASSET_SELL
                    "expense" -> tx.typeEnum != TransactionType.INCOME && tx.typeEnum != TransactionType.ASSET_SELL
                    else -> true
                }
            }
            .filter { tx ->
                val q = searchQuery.trim().lowercase(Locale.getDefault())
                if (q.isEmpty()) true
                else {
                    tx.title.lowercase(Locale.getDefault()).contains(q) ||
                        tx.category.lowercase(Locale.getDefault()).contains(q) ||
                        (tx.recipientPhone ?: "").contains(q)
                }
            }
            .sortedByDescending { it.date }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Month Selector & 4 KPIs
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Text(
                    text = "التقرير الشهري: ${PortfolioMath.formatArabicMonth(selectedMonth)}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "إجمالي العمليات في هذا الشهر: ${monthly.transactionCount} عملية",
                    style = MaterialTheme.typography.bodySmall,
                    color = ext.mutedText,
                )
                Spacer(modifier = Modifier.height(10.dp))
                KhaznatyDropdownField(
                    label = "اختر الشهر",
                    selectedText = PortfolioMath.formatArabicMonth(selectedMonth),
                    options = availableMonths.map { it to PortfolioMath.formatArabicMonth(it) },
                    onSelect = { selectedMonth = it },
                )

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = ext.cardBorder)
                Spacer(modifier = Modifier.height(14.dp))

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMiniBox(
                            label = "إجمالي الدخل الشهري",
                            value = "+${PortfolioMath.formatEgp(monthly.totalIncomeEgp)} ج.م",
                            valueColor = ext.positive,
                            modifier = Modifier.weight(1f),
                        )
                        KpiMiniBox(
                            label = "المصروفات والتحويلات",
                            value = "-${PortfolioMath.formatEgp(monthly.totalExpensesEgp)} ج.م",
                            valueColor = ext.negative,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiMiniBox(
                            label = "صافي الفائض / العجز",
                            value = "${if (monthly.netCashflowEgp >= 0) "+" else ""}${PortfolioMath.formatEgp(monthly.netCashflowEgp)} ج.م",
                            valueColor = if (monthly.netCashflowEgp >= 0) MaterialTheme.colorScheme.onSurface else ext.negative,
                            modifier = Modifier.weight(1f),
                        )
                        KpiMiniBox(
                            label = "أرباح الأصول غير المحققة",
                            value = "${if (portfolioSummary.totalAssetPnlEgp >= 0) "+" else ""}${PortfolioMath.formatEgp(portfolioSummary.totalAssetPnlEgp)} ج.م",
                            valueColor = if (portfolioSummary.totalAssetPnlEgp >= 0) ext.positive else ext.negative,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 6-Month Native Compose Canvas Grouped Bar Chart
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("مقارنة الدخل والمصروفات (آخر 6 أشهر)", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(ext.positive))
                            Text("الدخل", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(ext.negative))
                            Text("المصروفات", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                val maxChartVal = remember(trendMonths) {
                    max(1000.0, trendMonths.maxOfOrNull { max(it.income, it.expense) } ?: 1000.0)
                }
                val incomeColor = ext.positive
                val expenseColor = ext.negative
                val highlightColor = ext.subtleSurface

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                ) {
                    val slotWidth = size.width / trendMonths.size.coerceAtLeast(1)
                    val barWidth = (slotWidth * 0.28f).coerceAtLeast(10f)
                    val gap = barWidth * 0.25f

                    trendMonths.forEachIndexed { idx, item ->
                        val slotX = idx * slotWidth
                        if (item.monthKey == selectedMonth) {
                            drawRoundRect(
                                color = highlightColor,
                                topLeft = Offset(slotX + 4f, 0f),
                                size = Size(slotWidth - 8f, size.height),
                                cornerRadius = CornerRadius(14f, 14f),
                            )
                        }
                        val centerX = slotX + slotWidth / 2f
                        val incHeight = ((item.income / maxChartVal) * (size.height - 12f)).toFloat().coerceAtLeast(6f)
                        val expHeight = ((item.expense / maxChartVal) * (size.height - 12f)).toFloat().coerceAtLeast(6f)

                        drawRoundRect(
                            color = incomeColor,
                            topLeft = Offset(centerX - barWidth - gap / 2f, size.height - incHeight),
                            size = Size(barWidth, incHeight),
                            cornerRadius = CornerRadius(8f, 8f),
                        )
                        drawRoundRect(
                            color = expenseColor,
                            topLeft = Offset(centerX + gap / 2f, size.height - expHeight),
                            size = Size(barWidth, expHeight),
                            cornerRadius = CornerRadius(8f, 8f),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    trendMonths.forEach { item ->
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.monthKey == selectedMonth) MaterialTheme.colorScheme.primary else ext.mutedText,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }

        // Expense Breakdown by Category
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Text("توزيع المصروفات حسب الفئة", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                if (monthly.expensesByCategory.isEmpty()) {
                    Text(
                        text = "لا توجد مصروفات مسجلة في ${PortfolioMath.formatArabicMonth(selectedMonth)}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                } else {
                    monthly.expensesByCategory.forEach { cat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(cat.category, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${PortfolioMath.formatEgp(cat.amountEgp)} ج.م · ${String.format(Locale.US, "%.1f", cat.pct)}%",
                                style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                color = ext.mutedText,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (cat.pct / 100.0).toFloat().coerceIn(0f, 1f) },
                            color = ext.negative,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(999.dp)),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }
            }
        }

        // Filterable Ledger Header
        item {
            KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                Text("سجل المعاملات (${filteredTx.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("all" to "الكل", "income" to "الدخل", "expense" to "المصروفات")
                        .forEachIndexed { idx, (key, lbl) ->
                            SegmentedButton(
                                selected = typeFilter == key,
                                onClick = { typeFilter = key },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("ابحث بالوصف أو الفئة أو الهاتف...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ledger_search_input"),
                )
            }
        }

        if (filteredTx.isEmpty()) {
            item {
                KhaznatyCard(modifier = Modifier.widthIn(max = 840.dp)) {
                    Text(
                        text = "لا توجد معاملات مطابقة للبحث في هذا الشهر.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                }
            }
        } else {
            itemsIndexed(filteredTx, key = { _, tx -> tx.id }) { _, tx ->
                val isCredit = tx.typeEnum == TransactionType.INCOME || tx.typeEnum == TransactionType.ASSET_SELL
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
                                modifier = Modifier.size(38.dp),
                                shape = CircleShape,
                                color = (if (isCredit) ext.positive else ext.negative).copy(alpha = 0.14f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isCredit) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                                        contentDescription = null,
                                        tint = if (isCredit) ext.positive else ext.negative,
                                        modifier = Modifier.size(18.dp),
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
                                    text = "${tx.typeEnum.labelAr} · ${tx.category} · ${PortfolioMath.formatArabicDate(tx.date)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                LtrMonoText(
                                    text = "${if (isCredit) "+" else "-"}${PortfolioMath.formatEgp(tx.amountEgp + (tx.feeEgp ?: 0.0))} ج.م",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isCredit) ext.positive else MaterialTheme.colorScheme.onSurface,
                                )
                                if ((tx.feeEgp ?: 0.0) > 0.0) {
                                    Text(
                                        text = "شامل ${PortfolioMath.formatEgp(tx.feeEgp!!)} رسوم",
                                        style = monoNumStyle(MaterialTheme.typography.labelSmall),
                                        color = ext.mutedText,
                                    )
                                }
                            }
                            IconButton(
                                onClick = { txToDelete = tx },
                                modifier = Modifier.testTag("delete_tx_${tx.id}"),
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "حذف ${tx.title}", tint = ext.mutedText)
                            }
                        }
                    }
                }
            }
        }
    }

    ConfirmModal(
        open = txToDelete != null,
        title = "حذف المعاملة وعكس الرصيد",
        description = txToDelete?.let { t ->
            val reverseDesc = if (t.typeEnum == TransactionType.INCOME || t.typeEnum == TransactionType.ASSET_SELL) {
                "سيتم خصم ${PortfolioMath.formatEgp(t.amountEgp)} ج.م من الحساب/الكاش المرتبط."
            } else {
                "سيتم رد ${PortfolioMath.formatEgp(t.amountEgp + (t.feeEgp ?: 0.0))} ج.م إلى الحساب المرتبط تلقائياً."
            }
            "هل تريد حذف \"${t.title}\"؟\n$reverseDesc"
        } ?: "",
        confirmLabel = "حذف وعكس الرصيد",
        destructive = true,
        onConfirm = {
            txToDelete?.let { onDeleteTransaction(it.id) }
            txToDelete = null
        },
        onCancel = { txToDelete = null },
    )
}

@Composable
private fun KpiMiniBox(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    val ext = LocalKhaznatyColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = ext.subtleSurface,
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = ext.mutedText, maxLines = 1)
            Spacer(modifier = Modifier.height(4.dp))
            LtrMonoText(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                color = valueColor,
            )
        }
    }
}
