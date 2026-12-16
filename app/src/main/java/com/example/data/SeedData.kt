package com.example.data

import com.example.model.AlertAssetKey
import com.example.model.AlertRuleCondition
import com.example.model.CurrencyHolding
import com.example.model.ForeignCurrencyCode
import com.example.model.GoldHolding
import com.example.model.GoldKarat
import com.example.model.MarketRates
import com.example.model.PortfolioState
import com.example.model.PriceAlertRule
import com.example.model.SecuritySettings
import com.example.model.TransactionRecord
import com.example.model.TransactionType
import com.example.model.WalletAccount
import com.example.model.WalletProviderId
import java.time.Instant
import java.time.YearMonth

object SeedData {
    val INITIAL_MARKET_RATES = MarketRates(
        usdToEgp = 50.45,
        currencies = mapOf(
            "EGP" to 1.0,
            "USD" to 50.45,
            "EUR" to 54.8,
            "SAR" to 13.45,
            "AED" to 13.73,
            "GBP" to 63.9,
            "KWD" to 164.2,
            "QAR" to 13.86,
        ),
        goldUsdPerOunce = 3683.8,
        gold24kEgp = 5975.0,
        gold21kEgp = 5228.1,
        gold18kEgp = 4481.25,
        goldPoundEgp = 41825.0,
        localGoldPremiumPct = 0.0,
        updatedAt = "2026-12-10T12:00:00.000Z",
        source = "بيانات أولية لحين التحديث الحي",
        cached = true,
    )

    fun createInitialPortfolioState(): PortfolioState {
        return PortfolioState(
            version = 1,
            theme = "dark",
            localGoldPremiumPct = 0.0,
            autoRefreshSeconds = 60,
            wallets = emptyList(),
            goldHoldings = emptyList(),
            currencyHoldings = emptyList(),
            transactions = emptyList(),
            alertRules = emptyList(),
            triggeredAlerts = emptyList(),
            security = SecuritySettings(),
        )
    }

    fun createDemoPortfolioState(): PortfolioState {
        val nowIso = Instant.now().toString()
        val currentYm = YearMonth.now()
        val prevYm = currentYm.minusMonths(1)
        val ym = currentYm.toString()
        val pym = prevYm.toString()

        return PortfolioState(
            version = 1,
            theme = "dark",
            localGoldPremiumPct = 0.0,
            autoRefreshSeconds = 60,
            wallets = listOf(
                WalletAccount(
                    id = "w-vodafone",
                    name = "فودافون كاش الرئيسية",
                    provider = WalletProviderId.VODAFONE_CASH.wireName,
                    phoneNumber = "01012457890",
                    balanceEgp = 14850.0,
                    dailyUsedEgp = 2500.0,
                    monthlyUsedEgp = 18400.0,
                    updatedAtIso = nowIso,
                ),
                WalletAccount(
                    id = "w-etisalat",
                    name = "اتصالات كاش",
                    provider = WalletProviderId.ETISALAT_CASH.wireName,
                    phoneNumber = "01145678912",
                    balanceEgp = 6400.0,
                    dailyUsedEgp = 0.0,
                    monthlyUsedEgp = 4200.0,
                    updatedAtIso = nowIso,
                ),
                WalletAccount(
                    id = "w-instapay",
                    name = "إنستاباي — حساب CIB",
                    provider = WalletProviderId.INSTAPAY.wireName,
                    accountHint = "ahmed@instapay",
                    balanceEgp = 42500.0,
                    dailyUsedEgp = 5000.0,
                    monthlyUsedEgp = 32000.0,
                    updatedAtIso = nowIso,
                ),
                WalletAccount(
                    id = "w-cash",
                    name = "سيولة نقدية (كاش)",
                    provider = WalletProviderId.CASH.wireName,
                    balanceEgp = 8750.0,
                    dailyUsedEgp = 0.0,
                    monthlyUsedEgp = 0.0,
                    updatedAtIso = nowIso,
                ),
            ),
            goldHoldings = listOf(
                GoldHolding(
                    id = "g-21-bar",
                    label = "مشغولات وسبائك عيار 21",
                    karat = GoldKarat.KARAT_21.wireName,
                    quantity = 28.0,
                    avgBuyPriceEgp = 4650.0,
                    purchasedAt = "$pym-10",
                ),
                GoldHolding(
                    id = "g-24-btc",
                    label = "سبيكة BTC عيار 24",
                    karat = GoldKarat.KARAT_24.wireName,
                    quantity = 15.0,
                    avgBuyPriceEgp = 5320.0,
                    purchasedAt = "$pym-02",
                ),
                GoldHolding(
                    id = "g-pound",
                    label = "جنيه ذهب مغلف (8 جم عيار 21)",
                    karat = GoldKarat.POUND.wireName,
                    quantity = 2.0,
                    avgBuyPriceEgp = 37400.0,
                    purchasedAt = "$ym-01",
                ),
            ),
            currencyHoldings = listOf(
                CurrencyHolding(
                    id = "fx-usd",
                    currency = ForeignCurrencyCode.USD.code,
                    amount = 2450.0,
                    avgBuyRateEgp = 48.2,
                    note = "ادخار دولاري",
                ),
                CurrencyHolding(
                    id = "fx-sar",
                    currency = ForeignCurrencyCode.SAR.code,
                    amount = 4200.0,
                    avgBuyRateEgp = 12.85,
                    note = "تحويلات عمل",
                ),
                CurrencyHolding(
                    id = "fx-eur",
                    currency = ForeignCurrencyCode.EUR.code,
                    amount = 650.0,
                    avgBuyRateEgp = 52.1,
                    note = "احتياطي سفر",
                ),
            ),
            transactions = listOf(
                TransactionRecord(
                    id = "tx-1",
                    type = TransactionType.INCOME.wireName,
                    category = "راتب وعمل",
                    title = "راتب ومستحقات شهرية",
                    amountEgp = 38500.0,
                    walletId = "w-instapay",
                    date = "$ym-01T10:00:00.000Z",
                    notes = "تحويل بنكي عبر إنستاباي",
                ),
                TransactionRecord(
                    id = "tx-2",
                    type = TransactionType.EXPENSE.wireName,
                    category = "مشتريات ومعيشة",
                    title = "مستلزمات منزلية وسوبرماركت",
                    amountEgp = 5400.0,
                    walletId = "w-cash",
                    date = "$ym-04T15:30:00.000Z",
                ),
                TransactionRecord(
                    id = "tx-3",
                    type = TransactionType.TRANSFER.wireName,
                    category = "تحويل محفظة",
                    title = "تحويل إلى 01099887766 (فودافون كاش)",
                    amountEgp = 2500.0,
                    feeEgp = 1.0,
                    walletId = "w-vodafone",
                    recipientPhone = "01099887766",
                    recipientProvider = WalletProviderId.VODAFONE_CASH.wireName,
                    date = "$ym-06T12:15:00.000Z",
                ),
                TransactionRecord(
                    id = "tx-4",
                    type = TransactionType.EXPENSE.wireName,
                    category = "فواتير واشتراكات",
                    title = "فواتير إنترنت وكهرباء وموبايل",
                    amountEgp = 1850.0,
                    walletId = "w-etisalat",
                    date = "$ym-08T09:45:00.000Z",
                ),
                TransactionRecord(
                    id = "tx-5",
                    type = TransactionType.INCOME.wireName,
                    category = "أرباح استثمار",
                    title = "عائد مشروع جانبي",
                    amountEgp = 9200.0,
                    walletId = "w-vodafone",
                    date = "$ym-09T18:20:00.000Z",
                ),
                TransactionRecord(
                    id = "tx-6",
                    type = TransactionType.INCOME.wireName,
                    category = "راتب وعمل",
                    title = "راتب الشهر السابق",
                    amountEgp = 36000.0,
                    walletId = "w-instapay",
                    date = "$pym-01T10:00:00.000Z",
                ),
                TransactionRecord(
                    id = "tx-7",
                    type = TransactionType.EXPENSE.wireName,
                    category = "مشتريات ومعيشة",
                    title = "مصروفات شهرية عامة",
                    amountEgp = 11200.0,
                    walletId = "w-cash",
                    date = "$pym-14T14:00:00.000Z",
                ),
                TransactionRecord(
                    id = "tx-8",
                    type = TransactionType.WITHDRAWAL.wireName,
                    category = "سحب نقدي",
                    title = "سحب نقدي ATM — فودافون كاش",
                    amountEgp = 3000.0,
                    feeEgp = 30.0,
                    walletId = "w-vodafone",
                    date = "$pym-20T17:00:00.000Z",
                ),
            ),
            alertRules = listOf(
                PriceAlertRule(
                    id = "rule-usd-pct",
                    asset = AlertAssetKey.USD.wireName,
                    condition = AlertRuleCondition.PCT_CHANGE.wireName,
                    threshold = 1.5,
                    baselinePriceEgp = 50.45,
                    enabled = true,
                    createdAtIso = nowIso,
                ),
                PriceAlertRule(
                    id = "rule-gold21-pct",
                    asset = AlertAssetKey.GOLD_21K.wireName,
                    condition = AlertRuleCondition.PCT_CHANGE.wireName,
                    threshold = 2.0,
                    baselinePriceEgp = 5228.1,
                    enabled = true,
                    createdAtIso = nowIso,
                ),
                PriceAlertRule(
                    id = "rule-gold24-target",
                    asset = AlertAssetKey.GOLD_24K.wireName,
                    condition = AlertRuleCondition.ABOVE_PRICE.wireName,
                    threshold = 6200.0,
                    baselinePriceEgp = 5975.0,
                    enabled = true,
                    createdAtIso = nowIso,
                ),
            ),
            triggeredAlerts = emptyList(),
            security = SecuritySettings(),
        )
    }
}
