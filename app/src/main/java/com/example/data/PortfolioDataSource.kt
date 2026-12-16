package com.example.data

import com.example.domain.QuickTxAccountChannel
import com.example.model.AlertAssetKey
import com.example.model.AlertRuleCondition
import com.example.model.CloudBackupSummary
import com.example.model.CurrencyHolding
import com.example.model.ForeignCurrencyCode
import com.example.model.GoldHolding
import com.example.model.GoldKarat
import com.example.model.PortfolioBackupJson
import com.example.model.PortfolioState
import com.example.model.PriceAlertRule
import com.example.model.TransactionRecord
import com.example.model.TransactionType
import com.example.model.TriggeredAlert
import com.example.model.WalletAccount
import com.example.model.WalletProviderId
import kotlinx.coroutines.flow.Flow
import java.time.Instant

interface PortfolioDataSource {
    suspend fun ensureInitialSeedIfNeeded(): Result<Unit>
    fun observePortfolioState(): Flow<PortfolioState>
    fun observeCloudBackups(): Flow<List<CloudBackupSummary>>

    suspend fun updateTheme(theme: String): Result<Unit>
    suspend fun updateLocalGoldPremium(pct: Double): Result<Unit>
    suspend fun updateAutoRefresh(seconds: Int): Result<Unit>

    suspend fun setCashInHand(newBalanceEgp: Double, currentWallets: List<WalletAccount>): Result<Unit>
    suspend fun addWallet(
        name: String,
        provider: WalletProviderId,
        phoneNumber: String?,
        accountHint: String?,
        balanceEgp: Double,
    ): Result<Unit>
    suspend fun updateWalletBalance(walletId: String, newBalanceEgp: Double): Result<Unit>
    suspend fun deleteWallet(walletId: String): Result<Unit>

    suspend fun addGoldHolding(
        label: String,
        karat: GoldKarat,
        quantity: Double,
        avgBuyPriceEgp: Double,
        purchasedAt: String,
    ): Result<Unit>
    suspend fun sellGoldHolding(
        holding: GoldHolding,
        soldQuantity: Double,
        totalProceedsEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit>
    suspend fun deleteGoldHolding(holdingId: String): Result<Unit>

    suspend fun addCurrencyHolding(
        currency: ForeignCurrencyCode,
        amount: Double,
        avgBuyRateEgp: Double,
        note: String?,
    ): Result<Unit>
    suspend fun sellCurrencyHolding(
        holding: CurrencyHolding,
        soldAmount: Double,
        totalProceedsEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit>
    suspend fun deleteCurrencyHolding(holdingId: String): Result<Unit>

    suspend fun executeQuickTransaction(
        type: TransactionType,
        category: String,
        title: String,
        amountEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        dateIso: String,
        notes: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit>

    suspend fun executeTransferOrWithdrawal(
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
    ): Result<Unit>

    suspend fun deleteTransaction(
        tx: TransactionRecord,
        currentWallets: List<WalletAccount>,
    ): Result<Unit>

    suspend fun addAlertRule(
        asset: AlertAssetKey,
        condition: AlertRuleCondition,
        threshold: Double,
        baselinePriceEgp: Double,
    ): Result<Unit>
    suspend fun toggleAlertRule(rule: PriceAlertRule): Result<Unit>
    suspend fun deleteAlertRule(ruleId: String): Result<Unit>
    suspend fun applyEvaluatedAlerts(
        newAlerts: List<TriggeredAlert>,
        updatedRules: List<PriceAlertRule>,
        previousRules: List<PriceAlertRule>,
    ): Result<Unit>
    suspend fun markAllAlertsRead(alerts: List<TriggeredAlert>): Result<Unit>
    suspend fun clearTriggeredAlerts(alerts: List<TriggeredAlert>): Result<Unit>

    fun serializeStateToJson(state: PortfolioState): String
    fun parseBackupJson(rawJson: String): PortfolioBackupJson
    suspend fun restoreFromBackupJson(backup: PortfolioBackupJson): Result<Unit>
    suspend fun markBackedUp(isoTime: String = Instant.now().toString()): Result<Unit>

    suspend fun createCloudBackup(state: PortfolioState): Result<String>
    suspend fun restoreFromCloudBackup(backupId: String): Result<Unit>
    suspend fun deleteCloudBackup(backupId: String): Result<Unit>
}
