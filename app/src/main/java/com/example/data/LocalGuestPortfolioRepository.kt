package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.PortfolioMath
import com.example.domain.QuickTxAccountChannel
import com.example.model.AlertAssetKey
import com.example.model.AlertRuleCondition
import com.example.model.BackupAlertRuleDto
import com.example.model.BackupCurrencyDto
import com.example.model.BackupGoldDto
import com.example.model.BackupTransactionDto
import com.example.model.BackupWalletDto
import com.example.model.CloudBackupSummary
import com.example.model.CurrencyHolding
import com.example.model.ForeignCurrencyCode
import com.example.model.GoldHolding
import com.example.model.GoldKarat
import com.example.model.GuestLocalStateDto
import com.example.model.GuestTriggeredAlertDto
import com.example.model.PortfolioBackupJson
import com.example.model.PortfolioState
import com.example.model.PriceAlertRule
import com.example.model.TransactionRecord
import com.example.model.TransactionType
import com.example.model.TriggeredAlert
import com.example.model.WalletAccount
import com.example.model.WalletProviderId
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID
import kotlin.math.max

private val Context.guestPortfolioDataStore by preferencesDataStore(name = "khaznaty_guest_portfolio")

class LocalGuestPortfolioRepository(
    private val context: Context,
) : PortfolioDataSource {
    private object Keys {
        val PORTFOLIO_JSON = stringPreferencesKey("guest_portfolio_state_json")
    }

    private fun newId(prefix: String): String = Companion.newId(prefix)

    private fun decodeOrSeed(raw: String?): PortfolioState {
        if (raw.isNullOrBlank()) return SeedData.createInitialPortfolioState()
        return decodeLocalStateJson(raw) ?: SeedData.createInitialPortfolioState()
    }

    private suspend fun updateState(transform: (PortfolioState) -> PortfolioState): Result<Unit> {
        return runCatching {
            context.guestPortfolioDataStore.edit { prefs ->
                val current = decodeOrSeed(prefs[Keys.PORTFOLIO_JSON])
                val updated = transform(current)
                prefs[Keys.PORTFOLIO_JSON] = encodeLocalStateJson(updated)
            }
        }.map { }
    }

    override suspend fun ensureInitialSeedIfNeeded(): Result<Unit> {
        return runCatching {
            context.guestPortfolioDataStore.edit { prefs ->
                if (prefs[Keys.PORTFOLIO_JSON].isNullOrBlank()) {
                    val seed = SeedData.createInitialPortfolioState()
                    prefs[Keys.PORTFOLIO_JSON] = encodeLocalStateJson(seed)
                }
            }
        }.map { }
    }

    override fun observePortfolioState(): Flow<PortfolioState> =
        context.guestPortfolioDataStore.data.map { prefs ->
            val state = decodeOrSeed(prefs[Keys.PORTFOLIO_JSON])
            state.copy(
                transactions = state.transactions.sortedByDescending { it.date },
                triggeredAlerts = state.triggeredAlerts.sortedByDescending { it.triggeredAt },
            )
        }

    override fun observeCloudBackups(): Flow<List<CloudBackupSummary>> = flowOf(emptyList())

    override suspend fun updateTheme(theme: String): Result<Unit> = updateState { state ->
        state.copy(theme = if (theme == "light") "light" else "dark")
    }

    override suspend fun updateLocalGoldPremium(pct: Double): Result<Unit> = updateState { state ->
        state.copy(localGoldPremiumPct = pct.coerceIn(-15.0, 30.0))
    }

    override suspend fun updateAutoRefresh(seconds: Int): Result<Unit> = updateState { state ->
        val valid = if (seconds in listOf(0, 60, 300)) seconds else 60
        state.copy(autoRefreshSeconds = valid)
    }

    override suspend fun setCashInHand(
        newBalanceEgp: Double,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> = updateState { state ->
        val clamped = max(0.0, newBalanceEgp)
        val nowIso = Instant.now().toString()
        val existingCash = state.wallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
        val nextWallets = if (existingCash != null) {
            state.wallets.map { w ->
                if (w.id == existingCash.id) w.copy(balanceEgp = clamped, updatedAtIso = nowIso) else w
            }
        } else {
            state.wallets + WalletAccount(
                id = newId("wcash"),
                name = "سيولة نقدية (كاش)",
                provider = WalletProviderId.CASH.wireName,
                balanceEgp = clamped,
                updatedAtIso = nowIso,
            )
        }
        state.copy(wallets = nextWallets)
    }

    override suspend fun addWallet(
        name: String,
        provider: WalletProviderId,
        phoneNumber: String?,
        accountHint: String?,
        balanceEgp: Double,
    ): Result<Unit> = updateState { state ->
        val wallet = WalletAccount(
            id = newId("w"),
            name = name.trim().take(120),
            provider = provider.wireName,
            phoneNumber = phoneNumber?.trim()?.take(20)?.takeIf { it.isNotEmpty() },
            accountHint = accountHint?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
            balanceEgp = max(0.0, balanceEgp),
            dailyUsedEgp = 0.0,
            monthlyUsedEgp = 0.0,
            updatedAtIso = Instant.now().toString(),
        )
        state.copy(wallets = state.wallets + wallet)
    }

    override suspend fun updateWalletBalance(walletId: String, newBalanceEgp: Double): Result<Unit> =
        updateState { state ->
            val nowIso = Instant.now().toString()
            state.copy(
                wallets = state.wallets.map { w ->
                    if (w.id == walletId) {
                        w.copy(balanceEgp = max(0.0, newBalanceEgp), updatedAtIso = nowIso)
                    } else {
                        w
                    }
                },
            )
        }

    override suspend fun deleteWallet(walletId: String): Result<Unit> = updateState { state ->
        state.copy(wallets = state.wallets.filterNot { it.id == walletId })
    }

    override suspend fun addGoldHolding(
        label: String,
        karat: GoldKarat,
        quantity: Double,
        avgBuyPriceEgp: Double,
        purchasedAt: String,
    ): Result<Unit> {
        if (quantity <= 0.0 || avgBuyPriceEgp <= 0.0 || label.isBlank()) {
            return Result.failure(IllegalArgumentException("بيانات الذهب غير مكتملة"))
        }
        return updateState { state ->
            val item = GoldHolding(
                id = newId("gold"),
                label = label.trim().take(150),
                karat = karat.wireName,
                quantity = quantity,
                avgBuyPriceEgp = avgBuyPriceEgp,
                purchasedAt = purchasedAt.take(32),
            )
            state.copy(goldHoldings = state.goldHoldings + item)
        }
    }

    override suspend fun sellGoldHolding(
        holding: GoldHolding,
        soldQuantity: Double,
        totalProceedsEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> {
        if (soldQuantity <= 0.0 || soldQuantity > holding.quantity + 0.0001 || totalProceedsEgp <= 0.0) {
            return Result.failure(IllegalArgumentException("بيانات البيع غير صالحة"))
        }
        return updateState { state ->
            val nowIso = Instant.now().toString()
            val remaining = holding.quantity - soldQuantity
            val nextGold = if (remaining <= 0.0001) {
                state.goldHoldings.filterNot { it.id == holding.id }
            } else {
                state.goldHoldings.map { g ->
                    if (g.id == holding.id) g.copy(quantity = remaining) else g
                }
            }
            val (nextWallets, targetWalletId) = applyChannelChange(
                wallets = state.wallets,
                amountEgp = totalProceedsEgp,
                isCredit = true,
                accountChannel = accountChannel,
                walletId = walletId,
                nowIso = nowIso,
            )
            val unitLabel = if (holding.karatEnum == GoldKarat.POUND) "جنيه" else "جم"
            val costBasisSold = holding.avgBuyPriceEgp * soldQuantity
            val tx = TransactionRecord(
                id = newId("tx"),
                type = TransactionType.ASSET_SELL.wireName,
                category = "بيع ذهب",
                title = "بيع ${PortfolioMath.formatNumber(soldQuantity, 2)} $unitLabel — ${holding.label}".take(200),
                amountEgp = totalProceedsEgp,
                walletId = targetWalletId,
                date = nowIso,
                notes = "${holding.karatEnum.labelAr} · تكلفة الشراء ${PortfolioMath.formatEgp(costBasisSold)} ج.م".take(500),
            )
            state.copy(
                wallets = nextWallets,
                goldHoldings = nextGold,
                transactions = listOf(tx) + state.transactions,
            )
        }
    }

    override suspend fun deleteGoldHolding(holdingId: String): Result<Unit> = updateState { state ->
        state.copy(goldHoldings = state.goldHoldings.filterNot { it.id == holdingId })
    }

    override suspend fun addCurrencyHolding(
        currency: ForeignCurrencyCode,
        amount: Double,
        avgBuyRateEgp: Double,
        note: String?,
    ): Result<Unit> {
        if (amount <= 0.0 || avgBuyRateEgp <= 0.0) {
            return Result.failure(IllegalArgumentException("بيانات العملة غير صالحة"))
        }
        return updateState { state ->
            val item = CurrencyHolding(
                id = newId("fx"),
                currency = currency.code,
                amount = amount,
                avgBuyRateEgp = avgBuyRateEgp,
                note = note?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
            )
            state.copy(currencyHoldings = state.currencyHoldings + item)
        }
    }

    override suspend fun sellCurrencyHolding(
        holding: CurrencyHolding,
        soldAmount: Double,
        totalProceedsEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> {
        if (soldAmount <= 0.0 || soldAmount > holding.amount + 0.0001 || totalProceedsEgp <= 0.0) {
            return Result.failure(IllegalArgumentException("بيانات البيع غير صالحة"))
        }
        return updateState { state ->
            val nowIso = Instant.now().toString()
            val remaining = holding.amount - soldAmount
            val nextFx = if (remaining <= 0.0001) {
                state.currencyHoldings.filterNot { it.id == holding.id }
            } else {
                state.currencyHoldings.map { fx ->
                    if (fx.id == holding.id) fx.copy(amount = remaining) else fx
                }
            }
            val (nextWallets, targetWalletId) = applyChannelChange(
                wallets = state.wallets,
                amountEgp = totalProceedsEgp,
                isCredit = true,
                accountChannel = accountChannel,
                walletId = walletId,
                nowIso = nowIso,
            )
            val effectiveRate = totalProceedsEgp / soldAmount
            val tx = TransactionRecord(
                id = newId("tx"),
                type = TransactionType.ASSET_SELL.wireName,
                category = "بيع عملات",
                title = "بيع ${PortfolioMath.formatNumber(soldAmount, 2)} ${holding.currency}".take(200),
                amountEgp = totalProceedsEgp,
                walletId = targetWalletId,
                date = nowIso,
                notes = "سعر البيع ${PortfolioMath.formatNumber(effectiveRate, 2)} ج.م · الشراء ${PortfolioMath.formatNumber(holding.avgBuyRateEgp, 2)} ج.م".take(500),
            )
            state.copy(
                wallets = nextWallets,
                currencyHoldings = nextFx,
                transactions = listOf(tx) + state.transactions,
            )
        }
    }

    override suspend fun deleteCurrencyHolding(holdingId: String): Result<Unit> = updateState { state ->
        state.copy(currencyHoldings = state.currencyHoldings.filterNot { it.id == holdingId })
    }

    override suspend fun executeQuickTransaction(
        type: TransactionType,
        category: String,
        title: String,
        amountEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        dateIso: String,
        notes: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> {
        if (amountEgp <= 0.0 || title.isBlank()) {
            return Result.failure(IllegalArgumentException("بيانات المعاملة غير مكتملة"))
        }
        return updateState { state ->
            val nowIso = Instant.now().toString()
            val isCredit = type == TransactionType.INCOME || type == TransactionType.ASSET_SELL
            val (nextWallets, targetWalletId) = applyChannelChange(
                wallets = state.wallets,
                amountEgp = amountEgp,
                isCredit = isCredit,
                accountChannel = accountChannel,
                walletId = walletId,
                nowIso = nowIso,
            )
            val tx = TransactionRecord(
                id = newId("tx"),
                type = type.wireName,
                category = category.take(80).ifBlank { "أخرى" },
                title = title.trim().take(200),
                amountEgp = amountEgp,
                walletId = targetWalletId,
                date = dateIso.ifBlank { nowIso }.take(64),
                notes = notes?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
            )
            state.copy(
                wallets = nextWallets,
                transactions = listOf(tx) + state.transactions,
            )
        }
    }

    override suspend fun executeTransferOrWithdrawal(
        mode: String,
        sourceWalletId: String,
        amountEgp: Double,
        feeEgp: Double,
        recipientPhone: String?,
        recipientProvider: WalletProviderId?,
        note: String?,
        depositCategory: String?,
        addToCashInHand: Boolean,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> {
        if (amountEgp <= 0.0) {
            return Result.failure(IllegalArgumentException("المبلغ غير صحيح"))
        }
        return updateState { state ->
            val nowIso = Instant.now().toString()
            var nextWallets = state.wallets

            if (mode == "deposit") {
                val resolvedWalletId: String
                val resolvedWalletName: String
                if (sourceWalletId == "__auto_cash__" || sourceWalletId == "__auto_bank__") {
                    val isCash = sourceWalletId == "__auto_cash__"
                    val existing = nextWallets.firstOrNull {
                        it.providerEnum == (if (isCash) WalletProviderId.CASH else WalletProviderId.BANK)
                    }
                    if (existing != null) {
                        resolvedWalletId = existing.id
                        resolvedWalletName = existing.name
                        nextWallets = nextWallets.map { w ->
                            if (w.id == existing.id) {
                                w.copy(balanceEgp = w.balanceEgp + amountEgp, updatedAtIso = nowIso)
                            } else {
                                w
                            }
                        }
                    } else {
                        resolvedWalletId = newId(if (isCash) "wcash" else "wbank")
                        resolvedWalletName = if (isCash) "سيولة نقدية (كاش)" else "حساب بنكي"
                        val newW = WalletAccount(
                            id = resolvedWalletId,
                            name = resolvedWalletName,
                            provider = if (isCash) WalletProviderId.CASH.wireName else WalletProviderId.BANK.wireName,
                            balanceEgp = amountEgp,
                            updatedAtIso = nowIso,
                        )
                        nextWallets = nextWallets + newW
                    }
                } else {
                    val src = nextWallets.firstOrNull { it.id == sourceWalletId }
                        ?: throw IllegalArgumentException("المحفظة غير موجودة")
                    resolvedWalletId = src.id
                    resolvedWalletName = src.name
                    nextWallets = nextWallets.map { w ->
                        if (w.id == src.id) {
                            w.copy(balanceEgp = w.balanceEgp + amountEgp, updatedAtIso = nowIso)
                        } else {
                            w
                        }
                    }
                }
                val tx = TransactionRecord(
                    id = newId("tx"),
                    type = TransactionType.INCOME.wireName,
                    category = depositCategory?.take(80)?.ifBlank { "استلام تحويل بنكي" } ?: "استلام تحويل بنكي",
                    title = (note?.trim()?.takeIf { it.isNotEmpty() } ?: "استقبال أموال في $resolvedWalletName").take(200),
                    amountEgp = amountEgp,
                    walletId = resolvedWalletId,
                    date = nowIso,
                    notes = note?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                )
                state.copy(
                    wallets = nextWallets,
                    transactions = listOf(tx) + state.transactions,
                )
            } else {
                val src = nextWallets.firstOrNull { it.id == sourceWalletId }
                    ?: throw IllegalArgumentException("المحفظة غير موجودة")
                val totalDebit = amountEgp + max(0.0, feeEgp)
                nextWallets = nextWallets.map { w ->
                    if (w.id == src.id) {
                        w.copy(
                            balanceEgp = max(0.0, w.balanceEgp - totalDebit),
                            dailyUsedEgp = w.dailyUsedEgp + amountEgp,
                            monthlyUsedEgp = w.monthlyUsedEgp + amountEgp,
                            updatedAtIso = nowIso,
                        )
                    } else {
                        w
                    }
                }
                val cashDepositedOnWithdrawal =
                    mode == "withdrawal" && src.providerEnum != WalletProviderId.CASH && addToCashInHand
                if (cashDepositedOnWithdrawal) {
                    val cashW = nextWallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
                    nextWallets = if (cashW != null) {
                        nextWallets.map { w ->
                            if (w.id == cashW.id) {
                                w.copy(balanceEgp = w.balanceEgp + amountEgp, updatedAtIso = nowIso)
                            } else {
                                w
                            }
                        }
                    } else {
                        nextWallets + WalletAccount(
                            id = newId("wcash"),
                            name = "سيولة نقدية (كاش)",
                            provider = WalletProviderId.CASH.wireName,
                            balanceEgp = amountEgp,
                            updatedAtIso = nowIso,
                        )
                    }
                }

                val isTransfer = mode == "transfer"
                val defaultTitle = if (isTransfer) {
                    if (!recipientPhone.isNullOrBlank()) {
                        "تحويل إلى $recipientPhone (${src.name})"
                    } else {
                        "تحويل من ${src.name}"
                    }
                } else {
                    "سحب نقدي — ${src.name}"
                }
                val tx = TransactionRecord(
                    id = newId("tx"),
                    type = if (isTransfer) TransactionType.TRANSFER.wireName else TransactionType.WITHDRAWAL.wireName,
                    category = if (isTransfer) "تحويل محفظة" else "سحب نقدي",
                    title = (note?.trim()?.takeIf { it.isNotEmpty() } ?: defaultTitle).take(200),
                    amountEgp = amountEgp,
                    feeEgp = feeEgp.takeIf { it > 0.0 },
                    walletId = src.id,
                    recipientPhone = recipientPhone?.take(20)?.takeIf { it.isNotEmpty() },
                    recipientProvider = when {
                        recipientProvider != null -> recipientProvider.wireName
                        cashDepositedOnWithdrawal -> WalletProviderId.CASH.wireName
                        else -> null
                    },
                    date = nowIso,
                    notes = note?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                )
                state.copy(
                    wallets = nextWallets,
                    transactions = listOf(tx) + state.transactions,
                )
            }
        }
    }

    override suspend fun deleteTransaction(
        tx: TransactionRecord,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> = updateState { state ->
        val nowIso = Instant.now().toString()
        val revMap = PortfolioRepository.computeWalletReversalsForDeletedTx(tx, state.wallets)
            .associateBy { it.walletId }
        val nextWallets = state.wallets.map { w ->
            val rev = revMap[w.id]
            if (rev != null) {
                w.copy(
                    balanceEgp = rev.newBalanceEgp,
                    dailyUsedEgp = rev.newDailyUsedEgp,
                    monthlyUsedEgp = rev.newMonthlyUsedEgp,
                    updatedAtIso = nowIso,
                )
            } else {
                w
            }
        }
        state.copy(
            wallets = nextWallets,
            transactions = state.transactions.filterNot { it.id == tx.id },
        )
    }

    override suspend fun addAlertRule(
        asset: AlertAssetKey,
        condition: AlertRuleCondition,
        threshold: Double,
        baselinePriceEgp: Double,
    ): Result<Unit> {
        if (threshold <= 0.0) return Result.failure(IllegalArgumentException("قيمة التنبيه غير صالحة"))
        return updateState { state ->
            val rule = PriceAlertRule(
                id = newId("rule"),
                asset = asset.wireName,
                condition = condition.wireName,
                threshold = threshold,
                baselinePriceEgp = max(0.0, baselinePriceEgp),
                enabled = true,
                createdAtIso = Instant.now().toString(),
            )
            state.copy(alertRules = state.alertRules + rule)
        }
    }

    override suspend fun toggleAlertRule(rule: PriceAlertRule): Result<Unit> = updateState { state ->
        state.copy(
            alertRules = state.alertRules.map { r ->
                if (r.id == rule.id) r.copy(enabled = !rule.enabled) else r
            },
        )
    }

    override suspend fun deleteAlertRule(ruleId: String): Result<Unit> = updateState { state ->
        state.copy(alertRules = state.alertRules.filterNot { it.id == ruleId })
    }

    override suspend fun applyEvaluatedAlerts(
        newAlerts: List<TriggeredAlert>,
        updatedRules: List<PriceAlertRule>,
        previousRules: List<PriceAlertRule>,
    ): Result<Unit> {
        if (newAlerts.isEmpty()) return Result.success(Unit)
        return updateState { state ->
            val updatedById = updatedRules.associateBy { it.id }
            state.copy(
                alertRules = state.alertRules.map { updatedById[it.id] ?: it },
                triggeredAlerts = newAlerts + state.triggeredAlerts,
            )
        }
    }

    override suspend fun markAllAlertsRead(alerts: List<TriggeredAlert>): Result<Unit> = updateState { state ->
        state.copy(triggeredAlerts = state.triggeredAlerts.map { it.copy(read = true) })
    }

    override suspend fun clearTriggeredAlerts(alerts: List<TriggeredAlert>): Result<Unit> = updateState { state ->
        state.copy(triggeredAlerts = emptyList())
    }

    override fun serializeStateToJson(state: PortfolioState): String {
        val nowIso = Instant.now().toString()
        val dto = PortfolioBackupJson(
            version = 1,
            wallets = state.wallets.map { w ->
                BackupWalletDto(
                    id = w.id,
                    name = w.name,
                    provider = w.provider,
                    phoneNumber = w.phoneNumber,
                    accountHint = w.accountHint,
                    balanceEgp = w.balanceEgp,
                    dailyUsedEgp = w.dailyUsedEgp,
                    monthlyUsedEgp = w.monthlyUsedEgp,
                    updatedAt = w.updatedAtIso.ifBlank { nowIso },
                )
            },
            goldHoldings = state.goldHoldings.map { g ->
                BackupGoldDto(
                    id = g.id,
                    label = g.label,
                    karat = g.karat,
                    quantity = g.quantity,
                    avgBuyPriceEgp = g.avgBuyPriceEgp,
                    purchasedAt = g.purchasedAt,
                )
            },
            currencyHoldings = state.currencyHoldings.map { fx ->
                BackupCurrencyDto(
                    id = fx.id,
                    currency = fx.currency,
                    amount = fx.amount,
                    avgBuyRateEgp = fx.avgBuyRateEgp,
                    note = fx.note,
                )
            },
            transactions = state.transactions.map { tx ->
                BackupTransactionDto(
                    id = tx.id,
                    type = tx.type,
                    category = tx.category,
                    title = tx.title,
                    amountEgp = tx.amountEgp,
                    feeEgp = tx.feeEgp,
                    walletId = tx.walletId,
                    recipientPhone = tx.recipientPhone,
                    recipientProvider = tx.recipientProvider,
                    date = tx.date,
                    notes = tx.notes,
                )
            },
            alertRules = state.alertRules.map { r ->
                BackupAlertRuleDto(
                    id = r.id,
                    asset = r.asset,
                    condition = r.condition,
                    threshold = r.threshold,
                    baselinePriceEgp = r.baselinePriceEgp,
                    enabled = r.enabled,
                    createdAt = r.createdAtIso.ifBlank { nowIso },
                )
            },
            localGoldPremiumPct = state.localGoldPremiumPct,
            autoRefreshSeconds = state.autoRefreshSeconds,
            theme = state.theme,
            lastBackupAt = nowIso,
        )
        return backupAdapter.toJson(dto)
    }

    override fun parseBackupJson(rawJson: String): PortfolioBackupJson {
        return backupAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("ملف النسخة الاحتياطية غير صالح")
    }

    override suspend fun restoreFromBackupJson(backup: PortfolioBackupJson): Result<Unit> = updateState {
        val nowIso = Instant.now().toString()
        PortfolioState(
            version = 1,
            wallets = backup.wallets.map { w ->
                WalletAccount(
                    id = w.id.ifBlank { newId("w") },
                    name = w.name.take(120).ifBlank { "محفظة" },
                    provider = WalletProviderId.fromWire(w.provider).wireName,
                    phoneNumber = w.phoneNumber?.take(20)?.takeIf { it.isNotEmpty() },
                    accountHint = w.accountHint?.take(120)?.takeIf { it.isNotEmpty() },
                    balanceEgp = max(0.0, w.balanceEgp),
                    dailyUsedEgp = max(0.0, w.dailyUsedEgp),
                    monthlyUsedEgp = max(0.0, w.monthlyUsedEgp),
                    updatedAtIso = w.updatedAt.ifBlank { nowIso }.take(64),
                )
            },
            goldHoldings = backup.goldHoldings
                .filter { it.quantity > 0.0 && it.avgBuyPriceEgp > 0.0 }
                .map { g ->
                    GoldHolding(
                        id = g.id.ifBlank { newId("gold") },
                        label = g.label.take(150).ifBlank { "ذهب" },
                        karat = GoldKarat.fromWire(g.karat).wireName,
                        quantity = g.quantity,
                        avgBuyPriceEgp = g.avgBuyPriceEgp,
                        purchasedAt = g.purchasedAt.ifBlank { nowIso.take(10) }.take(32),
                    )
                },
            currencyHoldings = backup.currencyHoldings
                .filter { it.amount > 0.0 && it.avgBuyRateEgp > 0.0 }
                .map { fx ->
                    CurrencyHolding(
                        id = fx.id.ifBlank { newId("fx") },
                        currency = ForeignCurrencyCode.fromCode(fx.currency).code,
                        amount = fx.amount,
                        avgBuyRateEgp = fx.avgBuyRateEgp,
                        note = fx.note?.take(200)?.takeIf { it.isNotEmpty() },
                    )
                },
            transactions = backup.transactions.map { tx ->
                TransactionRecord(
                    id = tx.id.ifBlank { newId("tx") },
                    type = TransactionType.fromWire(tx.type).wireName,
                    category = tx.category.take(80).ifBlank { "أخرى" },
                    title = tx.title.take(200).ifBlank { "معاملة" },
                    amountEgp = max(0.0, tx.amountEgp),
                    feeEgp = tx.feeEgp?.takeIf { it >= 0.0 },
                    walletId = tx.walletId,
                    recipientPhone = tx.recipientPhone?.take(20),
                    recipientProvider = tx.recipientProvider?.let { WalletProviderId.fromWire(it).wireName },
                    date = tx.date.ifBlank { nowIso }.take(64),
                    notes = tx.notes?.take(500),
                )
            },
            alertRules = backup.alertRules
                .filter { it.threshold > 0.0 }
                .map { r ->
                    PriceAlertRule(
                        id = r.id.ifBlank { newId("rule") },
                        asset = AlertAssetKey.fromWire(r.asset).wireName,
                        condition = AlertRuleCondition.fromWire(r.condition).wireName,
                        threshold = r.threshold,
                        baselinePriceEgp = max(0.0, r.baselinePriceEgp),
                        enabled = r.enabled,
                        createdAtIso = r.createdAt.ifBlank { nowIso }.take(64),
                    )
                },
            triggeredAlerts = emptyList(),
            localGoldPremiumPct = backup.localGoldPremiumPct.coerceIn(-15.0, 30.0),
            autoRefreshSeconds = if (backup.autoRefreshSeconds in listOf(0, 60, 300)) backup.autoRefreshSeconds else 60,
            theme = if (backup.theme == "light") "light" else "dark",
            lastBackupAt = (backup.lastBackupAt ?: nowIso).take(64),
        )
    }

    override suspend fun markBackedUp(isoTime: String): Result<Unit> = updateState { state ->
        state.copy(lastBackupAt = isoTime.take(64))
    }

    override suspend fun createCloudBackup(state: PortfolioState): Result<String> =
        Result.failure(IllegalStateException("يتطلب النسخ السحابي تسجيل الدخول بحساب Google"))

    override suspend fun restoreFromCloudBackup(backupId: String): Result<Unit> =
        Result.failure(IllegalStateException("يتطلب النسخ السحابي تسجيل الدخول بحساب Google"))

    override suspend fun deleteCloudBackup(backupId: String): Result<Unit> =
        Result.failure(IllegalStateException("يتطلب النسخ السحابي تسجيل الدخول بحساب Google"))

    private fun applyChannelChange(
        wallets: List<WalletAccount>,
        amountEgp: Double,
        isCredit: Boolean,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        nowIso: String,
    ): Pair<List<WalletAccount>, String?> {
        return when (accountChannel) {
            QuickTxAccountChannel.NONE -> wallets to null
            QuickTxAccountChannel.CASH -> {
                val cashW = wallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
                if (cashW != null) {
                    val nextBal = if (isCredit) cashW.balanceEgp + amountEgp else max(0.0, cashW.balanceEgp - amountEgp)
                    wallets.map {
                        if (it.id == cashW.id) it.copy(balanceEgp = nextBal, updatedAtIso = nowIso) else it
                    } to cashW.id
                } else {
                    val newId = newId("wcash")
                    val created = WalletAccount(
                        id = newId,
                        name = "سيولة نقدية (كاش)",
                        provider = WalletProviderId.CASH.wireName,
                        balanceEgp = if (isCredit) amountEgp else 0.0,
                        updatedAtIso = nowIso,
                    )
                    (wallets + created) to newId
                }
            }
            QuickTxAccountChannel.BANK -> {
                val bankW = wallets.firstOrNull { it.id == walletId }
                    ?: wallets.firstOrNull {
                        it.providerEnum == WalletProviderId.BANK || it.providerEnum == WalletProviderId.INSTAPAY
                    }
                if (bankW != null) {
                    val nextBal = if (isCredit) bankW.balanceEgp + amountEgp else max(0.0, bankW.balanceEgp - amountEgp)
                    wallets.map {
                        if (it.id == bankW.id) it.copy(balanceEgp = nextBal, updatedAtIso = nowIso) else it
                    } to bankW.id
                } else {
                    val newId = newId("wbank")
                    val created = WalletAccount(
                        id = newId,
                        name = "حساب بنكي",
                        provider = WalletProviderId.BANK.wireName,
                        balanceEgp = if (isCredit) amountEgp else 0.0,
                        updatedAtIso = nowIso,
                    )
                    (wallets + created) to newId
                }
            }
            QuickTxAccountChannel.EWALLET -> {
                val ew = wallets.firstOrNull { it.id == walletId }
                if (ew != null) {
                    val nextBal = if (isCredit) ew.balanceEgp + amountEgp else max(0.0, ew.balanceEgp - amountEgp)
                    wallets.map {
                        if (it.id == ew.id) it.copy(balanceEgp = nextBal, updatedAtIso = nowIso) else it
                    } to ew.id
                } else {
                    wallets to null
                }
            }
        }
    }

    companion object {
        private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        private val localStateAdapter = moshi.adapter(GuestLocalStateDto::class.java)
        private val backupAdapter = moshi.adapter(PortfolioBackupJson::class.java).indent("  ")

        private fun newId(prefix: String): String =
            "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        fun toBackupDto(state: PortfolioState, lastBackupAtOverride: String? = state.lastBackupAt): PortfolioBackupJson {
            val nowIso = Instant.now().toString()
            return PortfolioBackupJson(
                version = 1,
                wallets = state.wallets.map { w ->
                    BackupWalletDto(
                        id = w.id,
                        name = w.name,
                        provider = w.provider,
                        phoneNumber = w.phoneNumber,
                        accountHint = w.accountHint,
                        balanceEgp = w.balanceEgp,
                        dailyUsedEgp = w.dailyUsedEgp,
                        monthlyUsedEgp = w.monthlyUsedEgp,
                        updatedAt = w.updatedAtIso.ifBlank { nowIso },
                    )
                },
                goldHoldings = state.goldHoldings.map { g ->
                    BackupGoldDto(
                        id = g.id,
                        label = g.label,
                        karat = g.karat,
                        quantity = g.quantity,
                        avgBuyPriceEgp = g.avgBuyPriceEgp,
                        purchasedAt = g.purchasedAt,
                    )
                },
                currencyHoldings = state.currencyHoldings.map { fx ->
                    BackupCurrencyDto(
                        id = fx.id,
                        currency = fx.currency,
                        amount = fx.amount,
                        avgBuyRateEgp = fx.avgBuyRateEgp,
                        note = fx.note,
                    )
                },
                transactions = state.transactions.map { tx ->
                    BackupTransactionDto(
                        id = tx.id,
                        type = tx.type,
                        category = tx.category,
                        title = tx.title,
                        amountEgp = tx.amountEgp,
                        feeEgp = tx.feeEgp,
                        walletId = tx.walletId,
                        recipientPhone = tx.recipientPhone,
                        recipientProvider = tx.recipientProvider,
                        date = tx.date,
                        notes = tx.notes,
                    )
                },
                alertRules = state.alertRules.map { r ->
                    BackupAlertRuleDto(
                        id = r.id,
                        asset = r.asset,
                        condition = r.condition,
                        threshold = r.threshold,
                        baselinePriceEgp = r.baselinePriceEgp,
                        enabled = r.enabled,
                        createdAt = r.createdAtIso.ifBlank { nowIso },
                    )
                },
                localGoldPremiumPct = state.localGoldPremiumPct,
                autoRefreshSeconds = state.autoRefreshSeconds,
                theme = state.theme,
                lastBackupAt = lastBackupAtOverride,
            )
        }

        fun encodeLocalStateJson(state: PortfolioState): String {
            val dto = GuestLocalStateDto(
                portfolio = toBackupDto(state, lastBackupAtOverride = state.lastBackupAt),
                triggeredAlerts = state.triggeredAlerts.map { alert ->
                    GuestTriggeredAlertDto(
                        id = alert.id,
                        ruleId = alert.ruleId,
                        asset = alert.asset,
                        title = alert.title,
                        message = alert.message,
                        previousPriceEgp = alert.previousPriceEgp,
                        currentPriceEgp = alert.currentPriceEgp,
                        changePct = alert.changePct,
                        triggeredAt = alert.triggeredAt,
                        read = alert.read,
                    )
                },
            )
            return localStateAdapter.toJson(dto)
        }

        fun decodeLocalStateJson(raw: String): PortfolioState? {
            val dto = runCatching { localStateAdapter.fromJson(raw) }.getOrNull() ?: return null
            val nowIso = Instant.now().toString()
            val backup = dto.portfolio
            return PortfolioState(
                version = backup.version,
                wallets = backup.wallets.map { w ->
                    WalletAccount(
                        id = w.id.ifBlank { newId("w") },
                        name = w.name.take(120).ifBlank { "محفظة" },
                        provider = WalletProviderId.fromWire(w.provider).wireName,
                        phoneNumber = w.phoneNumber?.take(20)?.takeIf { it.isNotEmpty() },
                        accountHint = w.accountHint?.take(120)?.takeIf { it.isNotEmpty() },
                        balanceEgp = max(0.0, w.balanceEgp),
                        dailyUsedEgp = max(0.0, w.dailyUsedEgp),
                        monthlyUsedEgp = max(0.0, w.monthlyUsedEgp),
                        updatedAtIso = w.updatedAt.ifBlank { nowIso }.take(64),
                    )
                },
                goldHoldings = backup.goldHoldings
                    .filter { it.quantity > 0.0 && it.avgBuyPriceEgp > 0.0 }
                    .map { g ->
                        GoldHolding(
                            id = g.id.ifBlank { newId("gold") },
                            label = g.label.take(150).ifBlank { "ذهب" },
                            karat = GoldKarat.fromWire(g.karat).wireName,
                            quantity = g.quantity,
                            avgBuyPriceEgp = g.avgBuyPriceEgp,
                            purchasedAt = g.purchasedAt.ifBlank { nowIso.take(10) }.take(32),
                        )
                    },
                currencyHoldings = backup.currencyHoldings
                    .filter { it.amount > 0.0 && it.avgBuyRateEgp > 0.0 }
                    .map { fx ->
                        CurrencyHolding(
                            id = fx.id.ifBlank { newId("fx") },
                            currency = ForeignCurrencyCode.fromCode(fx.currency).code,
                            amount = fx.amount,
                            avgBuyRateEgp = fx.avgBuyRateEgp,
                            note = fx.note?.take(200)?.takeIf { it.isNotEmpty() },
                        )
                    },
                transactions = backup.transactions.map { tx ->
                    TransactionRecord(
                        id = tx.id.ifBlank { newId("tx") },
                        type = TransactionType.fromWire(tx.type).wireName,
                        category = tx.category.take(80).ifBlank { "أخرى" },
                        title = tx.title.take(200).ifBlank { "معاملة" },
                        amountEgp = max(0.0, tx.amountEgp),
                        feeEgp = tx.feeEgp?.takeIf { it >= 0.0 },
                        walletId = tx.walletId,
                        recipientPhone = tx.recipientPhone?.take(20),
                        recipientProvider = tx.recipientProvider?.let { WalletProviderId.fromWire(it).wireName },
                        date = tx.date.ifBlank { nowIso }.take(64),
                        notes = tx.notes?.take(500),
                    )
                },
                alertRules = backup.alertRules
                    .filter { it.threshold > 0.0 }
                    .map { r ->
                        PriceAlertRule(
                            id = r.id.ifBlank { newId("rule") },
                            asset = AlertAssetKey.fromWire(r.asset).wireName,
                            condition = AlertRuleCondition.fromWire(r.condition).wireName,
                            threshold = r.threshold,
                            baselinePriceEgp = max(0.0, r.baselinePriceEgp),
                            enabled = r.enabled,
                            createdAtIso = r.createdAt.ifBlank { nowIso }.take(64),
                        )
                    },
                triggeredAlerts = dto.triggeredAlerts.map { alert ->
                    TriggeredAlert(
                        id = alert.id,
                        ruleId = alert.ruleId,
                        asset = AlertAssetKey.fromWire(alert.asset).wireName,
                        title = alert.title,
                        message = alert.message,
                        previousPriceEgp = alert.previousPriceEgp,
                        currentPriceEgp = alert.currentPriceEgp,
                        changePct = alert.changePct,
                        triggeredAt = alert.triggeredAt,
                        read = alert.read,
                    )
                },
                localGoldPremiumPct = backup.localGoldPremiumPct.coerceIn(-15.0, 30.0),
                autoRefreshSeconds = if (backup.autoRefreshSeconds in listOf(0, 60, 300)) backup.autoRefreshSeconds else 60,
                theme = if (backup.theme == "light") "light" else "dark",
                lastBackupAt = backup.lastBackupAt?.take(64),
            )
        }
    }
}
