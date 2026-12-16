package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import com.squareup.moshi.JsonClass

enum class WalletProviderId(val wireName: String) {
    CASH("cash"),
    BANK("bank"),
    VODAFONE_CASH("vodafone_cash"),
    ETISALAT_CASH("etisalat_cash"),
    ORANGE_CASH("orange_cash"),
    WE_PAY("we_pay"),
    INSTAPAY("instapay");

    companion object {
        fun fromWire(value: String?): WalletProviderId =
            entries.firstOrNull { it.wireName == value } ?: CASH
    }
}

enum class GoldKarat(val wireName: String, val labelAr: String) {
    KARAT_24("24", "عيار 24 (سبائك)"),
    KARAT_21("21", "عيار 21"),
    KARAT_18("18", "عيار 18"),
    POUND("pound", "جنيه ذهب (8 جم عيار 21)");

    companion object {
        fun fromWire(value: String?): GoldKarat =
            entries.firstOrNull { it.wireName == value } ?: KARAT_21
    }
}

enum class ForeignCurrencyCode(val code: String, val labelAr: String) {
    USD("USD", "دولار أمريكي (USD)"),
    EUR("EUR", "يورو (EUR)"),
    SAR("SAR", "ريال سعودي (SAR)"),
    AED("AED", "درهم إماراتي (AED)"),
    GBP("GBP", "جنيه إسترليني (GBP)"),
    KWD("KWD", "دينار كويتي (KWD)"),
    QAR("QAR", "ريال قطري (QAR)");

    companion object {
        fun fromCode(value: String?): ForeignCurrencyCode =
            entries.firstOrNull { it.code == value } ?: USD
    }
}

enum class TransactionType(val wireName: String, val labelAr: String) {
    INCOME("income", "دخل"),
    EXPENSE("expense", "مصروف"),
    TRANSFER("transfer", "تحويل"),
    WITHDRAWAL("withdrawal", "سحب نقدي"),
    ASSET_BUY("asset_buy", "شراء أصل"),
    ASSET_SELL("asset_sell", "بيع أصل");

    companion object {
        fun fromWire(value: String?): TransactionType =
            entries.firstOrNull { it.wireName == value } ?: EXPENSE
    }
}

enum class AlertAssetKey(val wireName: String, val labelAr: String) {
    USD("USD", "الدولار الأمريكي (USD)"),
    EUR("EUR", "اليورو (EUR)"),
    SAR("SAR", "الريال السعودي (SAR)"),
    AED("AED", "الدرهم الإماراتي (AED)"),
    GBP("GBP", "الجنيه الإسترليني (GBP)"),
    GOLD_24K("GOLD_24K", "ذهب عيار 24 (جرام)"),
    GOLD_21K("GOLD_21K", "ذهب عيار 21 (جرام)"),
    GOLD_18K("GOLD_18K", "ذهب عيار 18 (جرام)"),
    GOLD_POUND("GOLD_POUND", "الجنيه الذهب");

    companion object {
        fun fromWire(value: String?): AlertAssetKey =
            entries.firstOrNull { it.wireName == value } ?: GOLD_21K
    }
}

enum class AlertRuleCondition(val wireName: String, val labelAr: String) {
    PCT_CHANGE("pct_change", "تغير بنسبة مئوية (%)"),
    ABOVE_PRICE("above_price", "تجاوز سعر معين (ج.م)"),
    BELOW_PRICE("below_price", "هبوط دون سعر معين (ج.م)");

    companion object {
        fun fromWire(value: String?): AlertRuleCondition =
            entries.firstOrNull { it.wireName == value } ?: PCT_CHANGE
    }
}

@Keep
@IgnoreExtraProperties
data class UserPortfolioProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val theme: String = "dark",
    val localGoldPremiumPct: Double = 0.0,
    val autoRefreshSeconds: Int = 60,
    val seeded: Boolean = false,
    val lastBackupAt: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WalletAccount(
    @DocumentId val id: String = "",
    val name: String = "",
    val provider: String = WalletProviderId.CASH.wireName,
    val phoneNumber: String? = null,
    val accountHint: String? = null,
    val balanceEgp: Double = 0.0,
    val dailyUsedEgp: Double = 0.0,
    val monthlyUsedEgp: Double = 0.0,
    val updatedAtIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val providerEnum: WalletProviderId
        get() = WalletProviderId.fromWire(provider)
}

@Keep
@IgnoreExtraProperties
data class GoldHolding(
    @DocumentId val id: String = "",
    val label: String = "",
    val karat: String = GoldKarat.KARAT_21.wireName,
    val quantity: Double = 0.0,
    val avgBuyPriceEgp: Double = 0.0,
    val purchasedAt: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val karatEnum: GoldKarat
        get() = GoldKarat.fromWire(karat)
}

@Keep
@IgnoreExtraProperties
data class CurrencyHolding(
    @DocumentId val id: String = "",
    val currency: String = ForeignCurrencyCode.USD.code,
    val amount: Double = 0.0,
    val avgBuyRateEgp: Double = 0.0,
    val note: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val currencyEnum: ForeignCurrencyCode
        get() = ForeignCurrencyCode.fromCode(currency)
}

@Keep
@IgnoreExtraProperties
data class TransactionRecord(
    @DocumentId val id: String = "",
    val type: String = TransactionType.EXPENSE.wireName,
    val category: String = "أخرى",
    val title: String = "",
    val amountEgp: Double = 0.0,
    val feeEgp: Double? = null,
    val walletId: String? = null,
    val recipientPhone: String? = null,
    val recipientProvider: String? = null,
    val date: String = "",
    val notes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val typeEnum: TransactionType
        get() = TransactionType.fromWire(type)
}

@Keep
@IgnoreExtraProperties
data class PriceAlertRule(
    @DocumentId val id: String = "",
    val asset: String = AlertAssetKey.GOLD_21K.wireName,
    val condition: String = AlertRuleCondition.PCT_CHANGE.wireName,
    val threshold: Double = 2.0,
    val baselinePriceEgp: Double = 0.0,
    val enabled: Boolean = true,
    val createdAtIso: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val assetEnum: AlertAssetKey
        get() = AlertAssetKey.fromWire(asset)
    val conditionEnum: AlertRuleCondition
        get() = AlertRuleCondition.fromWire(condition)
}

@Keep
@IgnoreExtraProperties
data class TriggeredAlert(
    @DocumentId val id: String = "",
    val ruleId: String = "",
    val asset: String = AlertAssetKey.GOLD_21K.wireName,
    val title: String = "",
    val message: String = "",
    val previousPriceEgp: Double = 0.0,
    val currentPriceEgp: Double = 0.0,
    val changePct: Double = 0.0,
    val triggeredAt: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CloudBackupSummary(
    @DocumentId val id: String = "",
    val name: String = "",
    val modifiedTime: String = "",
    val walletCount: Int = 0,
    val txCount: Int = 0,
)

data class MarketRates(
    val usdToEgp: Double,
    val currencies: Map<String, Double>,
    val goldUsdPerOunce: Double,
    val gold24kEgp: Double,
    val gold21kEgp: Double,
    val gold18kEgp: Double,
    val goldPoundEgp: Double,
    val localGoldPremiumPct: Double = 0.0,
    val updatedAt: String,
    val source: String,
    val cached: Boolean = false,
)

enum class GoldPriceSource(
    val wireName: String,
    val labelAr: String,
    val shortLabelAr: String,
    val url: String? = null,
) {
    ISAGHA("isagha", "آي صاغة (iSagha)", "آي صاغة", "https://market.isagha.com/prices"),
    GOLD_BULLION("gold_bullion", "جولد بيليون (Gold Bullion)", "جولد بيليون", "https://goldbullioneg.com/"),
    EDAHAB("edahab", "إي دهب (eDahab)", "إي دهب", "https://edahabapp.com/prices-dashboard"),
    GLOBAL_PLUS_PREMIUM("global_plus_premium", "السعر العالمي + الفارق", "العالمي + الفارق", "https://api.goldprice.dev/v1/prices?symbol=XAU-EGP-SPOT");

    val isLocalEgyptianSource: Boolean
        get() = this != GLOBAL_PLUS_PREMIUM

    companion object {
        fun fromWire(value: String?): GoldPriceSource =
            entries.firstOrNull { it.wireName == value } ?: ISAGHA
    }
}

data class KaratPricePair(
    val sellEgp: Double,
    val buyEgp: Double,
) {
    val primaryEgp: Double
        get() = if (sellEgp > 0.0) sellEgp else buyEgp
}

data class ScrapedGoldSourcePrices(
    val source: GoldPriceSource,
    val k24: KaratPricePair? = null,
    val k21: KaratPricePair? = null,
    val k18: KaratPricePair? = null,
    val ounceSellEgp: Double? = null,
    val ounceBuyEgp: Double? = null,
    val ounceCalculatedFrom24k: Boolean = true,
    val fetchedAtMs: Long = 0L,
    val isLive: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasAnyPrice: Boolean
        get() = k24 != null || k21 != null || k18 != null
}

data class GlobalGoldSpotPrices(
    val ounceEgp: Double,
    val k24Egp: Double,
    val k21Egp: Double,
    val k18Egp: Double,
    val fetchedAtMs: Long,
    val fromGoldPriceDev: Boolean = false,
)

data class GoldMarketSnapshot(
    val sources: Map<GoldPriceSource, ScrapedGoldSourcePrices> = emptyMap(),
    val globalSpot: GlobalGoldSpotPrices? = null,
    val fxUsdToEgp: Double = 50.45,
    val fxCurrencies: Map<String, Double> = emptyMap(),
    val fxGoldUsdPerOunce: Double = 3683.8,
    val lastUpdatedMs: Long = 0L,
    val fromCache: Boolean = false,
)

data class LocalGoldPremiumInfo(
    val referenceLocalSource: GoldPriceSource,
    val local21kEgp: Double?,
    val global21kEgp: Double?,
    val autoPremiumPercent: Double,
    val autoDiffEgp: Double,
    val appliedPremiumPercent: Double,
    val isManualOverride: Boolean,
)

data class SecuritySettings(
    val pinEnabled: Boolean = false,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val biometricEnabled: Boolean = false,
    val requireAuthOnTransfer: Boolean = true,
)

data class PortfolioState(
    val version: Int = 1,
    val wallets: List<WalletAccount> = emptyList(),
    val goldHoldings: List<GoldHolding> = emptyList(),
    val currencyHoldings: List<CurrencyHolding> = emptyList(),
    val transactions: List<TransactionRecord> = emptyList(),
    val alertRules: List<PriceAlertRule> = emptyList(),
    val triggeredAlerts: List<TriggeredAlert> = emptyList(),
    val localGoldPremiumPct: Double = 0.0,
    val autoRefreshSeconds: Int = 60,
    val theme: String = "dark",
    val security: SecuritySettings = SecuritySettings(),
    val lastBackupAt: String? = null,
)

// JSON Backup DTOs compatible with Khaznaty Web export/import format
@JsonClass(generateAdapter = true)
data class BackupWalletDto(
    val id: String,
    val name: String,
    val provider: String,
    val phoneNumber: String? = null,
    val accountHint: String? = null,
    val balanceEgp: Double,
    val dailyUsedEgp: Double = 0.0,
    val monthlyUsedEgp: Double = 0.0,
    val updatedAt: String = "",
)

@JsonClass(generateAdapter = true)
data class BackupGoldDto(
    val id: String,
    val label: String,
    val karat: String,
    val quantity: Double,
    val avgBuyPriceEgp: Double,
    val purchasedAt: String = "",
)

@JsonClass(generateAdapter = true)
data class BackupCurrencyDto(
    val id: String,
    val currency: String,
    val amount: Double,
    val avgBuyRateEgp: Double,
    val note: String? = null,
)

@JsonClass(generateAdapter = true)
data class BackupTransactionDto(
    val id: String,
    val type: String,
    val category: String,
    val title: String,
    val amountEgp: Double,
    val feeEgp: Double? = null,
    val walletId: String? = null,
    val recipientPhone: String? = null,
    val recipientProvider: String? = null,
    val date: String,
    val notes: String? = null,
)

@JsonClass(generateAdapter = true)
data class BackupAlertRuleDto(
    val id: String,
    val asset: String,
    val condition: String,
    val threshold: Double,
    val baselinePriceEgp: Double,
    val enabled: Boolean = true,
    val createdAt: String = "",
)

@JsonClass(generateAdapter = true)
data class PortfolioBackupJson(
    val version: Int = 1,
    val wallets: List<BackupWalletDto> = emptyList(),
    val goldHoldings: List<BackupGoldDto> = emptyList(),
    val currencyHoldings: List<BackupCurrencyDto> = emptyList(),
    val transactions: List<BackupTransactionDto> = emptyList(),
    val alertRules: List<BackupAlertRuleDto> = emptyList(),
    val localGoldPremiumPct: Double = 0.0,
    val autoRefreshSeconds: Int = 60,
    val theme: String = "dark",
    val lastBackupAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class GuestTriggeredAlertDto(
    val id: String,
    val ruleId: String,
    val asset: String,
    val title: String,
    val message: String,
    val previousPriceEgp: Double,
    val currentPriceEgp: Double,
    val changePct: Double,
    val triggeredAt: String,
    val read: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class GuestLocalStateDto(
    val portfolio: PortfolioBackupJson,
    val triggeredAlerts: List<GuestTriggeredAlertDto> = emptyList(),
)

