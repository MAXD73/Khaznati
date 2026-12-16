package com.example

import com.example.data.AppUpdateRepository
import com.example.data.LocalGuestPortfolioRepository
import com.example.data.MarketRatesRepository
import com.example.data.PortfolioRepository
import com.example.data.SeedData
import com.example.domain.EgyptianWallets
import com.example.domain.PortfolioMath
import com.example.model.AlertAssetKey
import com.example.model.AlertRuleCondition
import com.example.model.CurrencyHolding
import com.example.model.ForeignCurrencyCode
import com.example.model.GoldHolding
import com.example.model.GoldKarat
import com.example.model.GoldMarketSnapshot
import com.example.model.GoldPriceSource
import com.example.model.KaratPricePair
import com.example.model.MarketRates
import com.example.model.PriceAlertRule
import com.example.model.ScrapedGoldSourcePrices
import com.example.model.TransactionRecord
import com.example.model.TransactionType
import com.example.model.TriggeredAlert
import com.example.model.WalletAccount
import com.example.model.WalletProviderId
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhaznatyDomainTest {

    private val sampleRates = MarketRates(
        usdToEgp = 50.0,
        currencies = mapOf("EGP" to 1.0, "USD" to 50.0, "EUR" to 55.0, "SAR" to 13.5),
        goldUsdPerOunce = 3000.0,
        gold24kEgp = 5000.0,
        gold21kEgp = 4375.0,
        gold18kEgp = 3750.0,
        goldPoundEgp = 35000.0,
        localGoldPremiumPct = 0.0,
        updatedAt = "2026-12-10T12:00:00Z",
        source = "test",
    )

    @Test
    fun `egyptian phone normalization handles arabic digits and country code`() {
        assertEquals("01012345678", EgyptianWallets.normalizeEgyptianPhone("٠١٠١٢٣٤٥٦٧٨"))
        assertEquals("01198765432", EgyptianWallets.normalizeEgyptianPhone("+20 11 9876 5432"))
        assertEquals("01255556666", EgyptianWallets.normalizeEgyptianPhone("00201255556666"))
        assertTrue(EgyptianWallets.isValidEgyptianMobile("01511112222"))
        assertFalse(EgyptianWallets.isValidEgyptianMobile("01311112222"))
    }

    @Test
    fun `egyptian carrier auto-detection identifies prefixes`() {
        assertEquals(WalletProviderId.VODAFONE_CASH, EgyptianWallets.detectEgyptianWalletFromPhone("01012345678"))
        assertEquals(WalletProviderId.ETISALAT_CASH, EgyptianWallets.detectEgyptianWalletFromPhone("01112345678"))
        assertEquals(WalletProviderId.ORANGE_CASH, EgyptianWallets.detectEgyptianWalletFromPhone("01212345678"))
        assertEquals(WalletProviderId.WE_PAY, EgyptianWallets.detectEgyptianWalletFromPhone("01512345678"))
        assertNull(EgyptianWallets.detectEgyptianWalletFromPhone("01912345678"))
    }

    @Test
    fun `wallet fee estimation and ussd builder match egyptian rules`() {
        assertEquals(
            1.0,
            EgyptianWallets.estimateWalletFee(WalletProviderId.VODAFONE_CASH, WalletProviderId.VODAFONE_CASH, 2000.0, false),
            0.001,
        )
        assertEquals(
            10.0,
            EgyptianWallets.estimateWalletFee(WalletProviderId.VODAFONE_CASH, WalletProviderId.ORANGE_CASH, 2000.0, false),
            0.001,
        )
        assertEquals(
            15.0,
            EgyptianWallets.estimateWalletFee(WalletProviderId.VODAFONE_CASH, WalletProviderId.ORANGE_CASH, 10000.0, false),
            0.001,
        )
        assertEquals(
            20.0,
            EgyptianWallets.estimateWalletFee(WalletProviderId.VODAFONE_CASH, null, 2000.0, true),
            0.001,
        )
        assertEquals(
            0.0,
            EgyptianWallets.estimateWalletFee(WalletProviderId.INSTAPAY, WalletProviderId.VODAFONE_CASH, 5000.0, false),
            0.001,
        )
        assertEquals(
            "*9*7*01012345678*500#",
            EgyptianWallets.buildWalletUssdCode(WalletProviderId.VODAFONE_CASH, false, "01012345678", 500.0),
        )
        assertEquals(
            "*9*3*500#",
            EgyptianWallets.buildWalletUssdCode(WalletProviderId.VODAFONE_CASH, true, "", 500.0),
        )
    }

    @Test
    fun `portfolio summary calculates cash wallets gold and fx net worth and pnl`() {
        val wallets = listOf(
            WalletAccount(id = "w1", name = "Cash", provider = "cash", balanceEgp = 1000.0),
            WalletAccount(id = "w2", name = "VF", provider = "vodafone_cash", balanceEgp = 4000.0),
            WalletAccount(id = "w3", name = "Insta", provider = "instapay", balanceEgp = 5000.0),
        )
        val gold = listOf(
            GoldHolding(id = "g1", label = "24k", karat = "24", quantity = 10.0, avgBuyPriceEgp = 4500.0),
        )
        val fx = listOf(
            CurrencyHolding(id = "fx1", currency = ForeignCurrencyCode.USD.code, amount = 100.0, avgBuyRateEgp = 48.0),
        )

        val summary = PortfolioMath.calculatePortfolioSummary(wallets, gold, fx, sampleRates)
        assertEquals(1000.0, summary.cashInHandEgp, 0.01)
        assertEquals(9000.0, summary.eWalletsAndBankEgp, 0.01)
        assertEquals(50000.0, summary.goldValueEgp, 0.01)
        assertEquals(5000.0, summary.goldPnlEgp, 0.01)
        assertEquals(5000.0, summary.fxValueEgp, 0.01)
        assertEquals(200.0, summary.fxPnlEgp, 0.01)
        assertEquals(65000.0, summary.totalNetWorthEgp, 0.01)
    }

    @Test
    fun `monthly summary and price alert evaluation work accurately`() {
        val txs = listOf(
            TransactionRecord(id = "t1", type = TransactionType.INCOME.wireName, category = "راتب", title = "Salary", amountEgp = 20000.0, date = "2026-12-01T10:00:00Z"),
            TransactionRecord(id = "t2", type = TransactionType.TRANSFER.wireName, category = "تحويل محفظة", title = "Send", amountEgp = 2000.0, feeEgp = 10.0, date = "2026-12-05T10:00:00Z"),
            TransactionRecord(id = "t3", type = TransactionType.EXPENSE.wireName, category = "أخرى", title = "Old", amountEgp = 500.0, date = "2026-11-05T10:00:00Z"),
        )
        val monthly = PortfolioMath.calculateMonthlySummary(txs, "2026-12")
        assertEquals(20000.0, monthly.totalIncomeEgp, 0.01)
        assertEquals(2010.0, monthly.totalExpensesEgp, 0.01)
        assertEquals(17990.0, monthly.netCashflowEgp, 0.01)
        assertEquals(2, monthly.transactionCount)

        val rules = listOf(
            PriceAlertRule(
                id = "r1",
                asset = AlertAssetKey.USD.wireName,
                condition = AlertRuleCondition.PCT_CHANGE.wireName,
                threshold = 2.0,
                baselinePriceEgp = 45.0,
                enabled = true,
                createdAtIso = "2026-12-01T00:00:00Z",
            ),
        )
        val (alerts, updatedRules) = PortfolioMath.evaluatePriceAlerts(rules, sampleRates, emptyList(), nowMillis = 1_700_000_000_000L)
        assertEquals(1, alerts.size)
        assertNotNull(alerts.firstOrNull())
        assertEquals(50.0, updatedRules.first().baselinePriceEgp, 0.01)
    }

    @Test
    fun `jsoup helper extracts 24k 21k 18k sell and buy prices and computes ounce`() {
        val html = """
            <html><body>
              <table>
                <tr><td>عيار 24</td><td>4,571.50</td><td>4,548.00</td></tr>
                <tr><td>عيار 21</td><td>4,000.00</td><td>3,980.00</td></tr>
                <tr><td>عيار 18</td><td>3,428.50</td><td>3,410.00</td></tr>
              </table>
            </body></html>
        """.trimIndent()
        val doc = Jsoup.parse(html)
        val repo = MarketRatesRepository()
        val parsed = repo.parseAllKaratsFromDoc(doc, sellFirst = true)

        assertEquals(4571.50 to 4548.00, parsed["k24"])
        assertEquals(4000.00 to 3980.00, parsed["k21"])
        assertEquals(3428.50 to 3410.00, parsed["k18"])

        val scraped = repo.parseScrapedDocument(GoldPriceSource.ISAGHA, doc, sellFirst = true, nowMs = 1000L)
        assertTrue(scraped.isLive)
        assertTrue(scraped.ounceCalculatedFrom24k)
        assertEquals(4571.50 * MarketRatesRepository.OUNCE_GRAMS, scraped.ounceSellEgp ?: 0.0, 0.05)
        assertEquals(4548.00 * MarketRatesRepository.OUNCE_GRAMS, scraped.ounceBuyEgp ?: 0.0, 0.05)
    }

    @Test
    fun `goldprice dev parser and auto vs manual local premium resolution work accurately`() {
        val repo = MarketRatesRepository()
        assertEquals(175000.0, repo.parseGoldPriceDevResponse("""{"symbol":"XAU-EGP-SPOT","price":175000.0}""") ?: 0.0, 0.01)
        assertEquals(176200.0, repo.parseGoldPriceDevResponse("""{"data":{"spot":176200.0}}""") ?: 0.0, 0.01)

        val globalSpot = MarketRatesRepository.buildGlobalSpot(ounceEgp = 177_734.28, fetchedAtMs = 1000L, fromGoldPriceDev = true)
        // global 24k ~= 5714.29, global 21k ~= 5000.00
        assertEquals(5000.0, globalSpot.k21Egp, 0.05)

        val snapshot = GoldMarketSnapshot(
            sources = mapOf(
                GoldPriceSource.ISAGHA to ScrapedGoldSourcePrices(
                    source = GoldPriceSource.ISAGHA,
                    k24 = KaratPricePair(6000.0, 5970.0),
                    k21 = KaratPricePair(5250.0, 5220.0),
                    k18 = KaratPricePair(4500.0, 4475.0),
                    isLive = true,
                ),
            ),
            globalSpot = globalSpot,
            lastUpdatedMs = 1000L,
        )

        // Local 21k = 5250, Global 21k = 5000 => +5.0% (+250 EGP)
        val autoInfo = MarketRatesRepository.computeLocalPremiumInfo(
            snapshot = snapshot,
            selectedSource = GoldPriceSource.ISAGHA,
            lastLocalSource = GoldPriceSource.ISAGHA,
            isManualOverride = false,
            manualPremiumPct = 0.0,
        )
        assertEquals(5.0, autoInfo.autoPremiumPercent, 0.05)
        assertEquals(250.0, autoInfo.autoDiffEgp, 0.05)
        assertEquals(5.0, autoInfo.appliedPremiumPercent, 0.05)

        // Local source should not double-apply premium in PortfolioMath
        val localRates = MarketRatesRepository.resolveMarketRates(
            snapshot = snapshot,
            selectedSource = GoldPriceSource.ISAGHA,
            lastLocalSource = GoldPriceSource.ISAGHA,
            isManualPremium = false,
            manualPremiumPct = 0.0,
        )
        assertEquals(5250.0, PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_21, localRates), 0.05)

        // Global + Manual Premium (+8%) applies immediately to global spot
        val globalRates = MarketRatesRepository.resolveMarketRates(
            snapshot = snapshot,
            selectedSource = GoldPriceSource.GLOBAL_PLUS_PREMIUM,
            lastLocalSource = GoldPriceSource.ISAGHA,
            isManualPremium = true,
            manualPremiumPct = 8.0,
        )
        assertEquals(5400.0, PortfolioMath.getEffectiveGoldPriceEgp(GoldKarat.KARAT_21, globalRates), 0.1)
    }

    @Test
    fun `gold scraping handles live isagha goldbullion and edahab html layouts`() {
        val repo = MarketRatesRepository()

        // 1. iSagha table with spread/gap numbers (195, 167.25, 223) between sell and buy
        val isaghaHtml = """
            <html><body>
              <table>
                <tr><td>عيار 24</td><td>6685.75 ج.م</td><td>223 ج.م</td><td>6657.25 ج.م</td><td>178 ج.م</td></tr>
                <tr><td>عيار 21</td><td>5850 ج.م</td><td>195 ج.م</td><td>5800 ج.م</td><td>156 ج.م</td></tr>
                <tr><td>عيار 18</td><td>5014.25 ج.م</td><td>167.25 ج.م</td><td>4992.75 ج.م</td><td>134 ج.م</td></tr>
              </table>
            </body></html>
        """.trimIndent()
        val isaghaParsed = repo.parseAllKaratsFromDoc(Jsoup.parse(isaghaHtml), sellFirst = true)
        assertEquals(6685.75 to 6657.25, isaghaParsed["k24"])
        assertEquals(5850.0 to 5800.0, isaghaParsed["k21"])
        assertEquals(5014.25 to 4992.75, isaghaParsed["k18"])

        // 2. Gold Bullion wrapper div.gbs-fp__kars containing a.gbs-fp__kar links & Arabic-Indic digits
        val gbHtml = """
            <html><body>
              <div class="gbs-fp__kars">
                <a class="gbs-fp__kar" href="/gold-24"><span>عيار ٢٤</span><span>6,686</span><span>6,663</span></a>
                <a class="gbs-fp__kar" href="/gold-21"><span>عيار ٢١</span><span>5,850</span><span>5,830</span></a>
                <a class="gbs-fp__kar" href="/gold-18"><span>عيار ١٨</span><span>5,014</span><span>4,997</span></a>
              </div>
            </body></html>
        """.trimIndent()
        val gbParsed = repo.parseAllKaratsFromDoc(Jsoup.parse(gbHtml), sellFirst = true)
        assertEquals(6686.0 to 6663.0, gbParsed["k24"])
        assertEquals(5850.0 to 5830.0, gbParsed["k21"])
        assertEquals(5014.0 to 4997.0, gbParsed["k18"])

        // 3. eDahab section.card main21 + div.card mini with gap value 232.86
        val edahabHtml = """
            <html><body>
              <section class="card main21">
                <div>عيار 21</div><div>بيع 5,850</div><div>شراء 5,830</div><div>الفرق 232.86</div>
              </section>
              <div class="card mini"><div>عيار 24</div><div>6,686</div><div>6,663</div></div>
              <div class="card mini"><div>عيار 18</div><div>5,015</div><div>4,997</div></div>
            </body></html>
        """.trimIndent()
        val edahabParsed = repo.parseAllKaratsFromDoc(Jsoup.parse(edahabHtml), sellFirst = true)
        assertEquals(6686.0 to 6663.0, edahabParsed["k24"])
        assertEquals(5850.0 to 5830.0, edahabParsed["k21"])
        assertEquals(5015.0 to 4997.0, edahabParsed["k18"])
    }

    @Test
    fun `deleting transactions computes exact wallet and cash balance reversals`() {
        val wallets = listOf(
            WalletAccount(id = "w_cash", name = "كاش", provider = WalletProviderId.CASH.wireName, balanceEgp = 5000.0),
            WalletAccount(
                id = "w_vf",
                name = "فودافون كاش",
                provider = WalletProviderId.VODAFONE_CASH.wireName,
                balanceEgp = 3000.0,
                dailyUsedEgp = 1000.0,
                monthlyUsedEgp = 4000.0,
            ),
        )

        // 1. Delete INCOME (+1000 into cash) -> deducts 1000 back from cash
        val incTx = TransactionRecord(
            id = "tx1",
            type = TransactionType.INCOME.wireName,
            category = "راتب",
            title = "راتب",
            amountEgp = 1000.0,
            walletId = "w_cash",
            date = "2026-12-10T10:00:00Z",
        )
        val incRev = PortfolioRepository.computeWalletReversalsForDeletedTx(incTx, wallets)
        assertEquals(1, incRev.size)
        assertEquals("w_cash", incRev[0].walletId)
        assertEquals(4000.0, incRev[0].newBalanceEgp, 0.01)

        // 2. Delete EXPENSE (-1000 from VF Cash) -> refunds 1000 back to VF Cash
        val expTx = TransactionRecord(
            id = "tx2",
            type = TransactionType.EXPENSE.wireName,
            category = "فواتير",
            title = "فاتورة",
            amountEgp = 1000.0,
            walletId = "w_vf",
            date = "2026-12-10T10:00:00Z",
        )
        val expRev = PortfolioRepository.computeWalletReversalsForDeletedTx(expTx, wallets)
        assertEquals(1, expRev.size)
        assertEquals("w_vf", expRev[0].walletId)
        assertEquals(4000.0, expRev[0].newBalanceEgp, 0.01)

        // 3. Delete WITHDRAWAL (1000 + 20 fee from VF Cash, added to Cash in Hand) -> refunds 1020 + limits to VF, deducts 1000 from Cash
        val wdrTx = TransactionRecord(
            id = "tx3",
            type = TransactionType.WITHDRAWAL.wireName,
            category = "سحب نقدي",
            title = "سحب",
            amountEgp = 1000.0,
            feeEgp = 20.0,
            walletId = "w_vf",
            recipientProvider = WalletProviderId.CASH.wireName,
            date = "2026-12-10T10:00:00Z",
        )
        val wdrRev = PortfolioRepository.computeWalletReversalsForDeletedTx(wdrTx, wallets).associateBy { it.walletId }
        assertEquals(2, wdrRev.size)
        assertEquals(4020.0, wdrRev["w_vf"]?.newBalanceEgp ?: 0.0, 0.01)
        assertEquals(0.0, wdrRev["w_vf"]?.newDailyUsedEgp ?: -1.0, 0.01)
        assertEquals(3000.0, wdrRev["w_vf"]?.newMonthlyUsedEgp ?: 0.0, 0.01)
        assertEquals(4000.0, wdrRev["w_cash"]?.newBalanceEgp ?: 0.0, 0.01)

        // 4. Delete ASSET_SELL (+2500 into VF Cash) -> deducts 2500 back from VF Cash
        val sellTx = TransactionRecord(
            id = "tx4",
            type = TransactionType.ASSET_SELL.wireName,
            category = "بيع ذهب",
            title = "بيع سبيكة",
            amountEgp = 2500.0,
            walletId = "w_vf",
            date = "2026-12-10T10:00:00Z",
        )
        val sellRev = PortfolioRepository.computeWalletReversalsForDeletedTx(sellTx, wallets)
        assertEquals(1, sellRev.size)
        assertEquals(500.0, sellRev[0].newBalanceEgp, 0.01)
    }

    @Test
    fun `new user initial portfolio state starts completely blank`() {
        val fresh = SeedData.createInitialPortfolioState()
        assertTrue(fresh.wallets.isEmpty())
        assertTrue(fresh.goldHoldings.isEmpty())
        assertTrue(fresh.currencyHoldings.isEmpty())
        assertTrue(fresh.transactions.isEmpty())
        assertTrue(fresh.alertRules.isEmpty())
        assertTrue(fresh.triggeredAlerts.isEmpty())
    }

    @Test
    fun `guest mode local portfolio json serialization preserves all holdings transactions and alerts`() {
        val initial = SeedData.createDemoPortfolioState().copy(
            triggeredAlerts = listOf(
                TriggeredAlert(
                    id = "al_1",
                    ruleId = "rule-gold21-pct",
                    asset = AlertAssetKey.GOLD_21K.wireName,
                    title = "تنبيه عيار 21",
                    message = "ارتفع السعر بنسبة 2.5%",
                    previousPriceEgp = 5200.0,
                    currentPriceEgp = 5330.0,
                    changePct = 2.5,
                    triggeredAt = "2026-12-14T10:00:00Z",
                    read = false,
                ),
            ),
            lastBackupAt = "2026-12-14T12:00:00Z",
        )

        val encoded = LocalGuestPortfolioRepository.encodeLocalStateJson(initial)
        val decoded = LocalGuestPortfolioRepository.decodeLocalStateJson(encoded)

        assertNotNull(decoded)
        decoded!!
        assertEquals(initial.wallets.size, decoded.wallets.size)
        assertEquals(initial.goldHoldings.size, decoded.goldHoldings.size)
        assertEquals(initial.currencyHoldings.size, decoded.currencyHoldings.size)
        assertEquals(initial.transactions.size, decoded.transactions.size)
        assertEquals(initial.alertRules.size, decoded.alertRules.size)
        assertEquals(1, decoded.triggeredAlerts.size)
        assertEquals("al_1", decoded.triggeredAlerts.first().id)
        assertEquals(5330.0, decoded.triggeredAlerts.first().currentPriceEgp, 0.01)
        assertEquals("2026-12-14T12:00:00Z", decoded.lastBackupAt)
    }

    @Test
    fun `github release version comparison and apk asset parsing work accurately`() {
        assertTrue(AppUpdateRepository.compareVersionStrings("v1.1", "1.0") > 0)
        assertTrue(AppUpdateRepository.compareVersionStrings("1.0.2", "1.0") > 0)
        assertTrue(AppUpdateRepository.compareVersionStrings("v2.0.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateRepository.compareVersionStrings("v1.0.0", "1.0"))
        assertTrue(AppUpdateRepository.compareVersionStrings("1.0", "1.1") < 0)

        val releaseJson = """
            {
              "tag_name": "v1.2",
              "name": "خزنتي v1.2",
              "body": "تحسينات في الأداء والأسعار الحية",
              "html_url": "https://github.com/MAXD73/Khaznaty/releases/tag/v1.2",
              "published_at": "2026-12-16T08:00:00Z",
              "draft": false,
              "assets": [
                {
                  "name": "khaznaty-v1.2.apk",
                  "size": 15728640,
                  "browser_download_url": "https://github.com/MAXD73/Khaznaty/releases/download/v1.2/khaznaty-v1.2.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateRepository.parseGitHubReleaseJson(releaseJson)
        assertNotNull(parsed)
        parsed!!
        assertEquals("1.2", parsed.latestVersionName)
        assertEquals("https://github.com/MAXD73/Khaznaty/releases/download/v1.2/khaznaty-v1.2.apk", parsed.apkDownloadUrl)
        assertEquals("khaznaty-v1.2.apk", parsed.apkFileName)
        assertEquals(15728640L, parsed.apkSizeBytes)

        val draftJson = """{"tag_name":"v9.9","draft":true,"assets":[]}"""
        assertNull(AppUpdateRepository.parseGitHubReleaseJson(draftJson))
    }
}
