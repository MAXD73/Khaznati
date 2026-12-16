package com.example.data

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
import com.example.model.PortfolioBackupJson
import com.example.model.PortfolioState
import com.example.model.PriceAlertRule
import com.example.model.TransactionRecord
import com.example.model.TransactionType
import com.example.model.TriggeredAlert
import com.example.model.UserPortfolioProfile
import com.example.model.WalletAccount
import com.example.model.WalletProviderId
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.time.Instant
import java.util.UUID
import kotlin.math.max

class PortfolioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) : PortfolioDataSource {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val backupAdapter = moshi.adapter(PortfolioBackupJson::class.java).indent("  ")

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")
        }
        return uid
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    override suspend fun ensureInitialSeedIfNeeded(): Result<Unit> {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) return Result.failure(IllegalStateException("Unauthenticated"))
        val docRef = userDoc(uid)
        return try {
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val seed = SeedData.createInitialPortfolioState()
                val batch = db.batch()
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to uid,
                        "theme" to "dark",
                        "localGoldPremiumPct" to 0.0,
                        "autoRefreshSeconds" to 60,
                        "seeded" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                seed.wallets.forEach { w ->
                    val ref = docRef.collection("wallets").document(sanitizeId(w.id))
                    batch.set(ref, walletCreateMap(w))
                }
                seed.goldHoldings.forEach { g ->
                    val ref = docRef.collection("goldHoldings").document(sanitizeId(g.id))
                    batch.set(ref, goldCreateMap(g))
                }
                seed.currencyHoldings.forEach { fx ->
                    val ref = docRef.collection("currencyHoldings").document(sanitizeId(fx.id))
                    batch.set(ref, currencyCreateMap(fx))
                }
                seed.transactions.forEach { tx ->
                    val ref = docRef.collection("transactions").document(sanitizeId(tx.id))
                    batch.set(ref, transactionCreateMap(tx))
                }
                seed.alertRules.forEach { rule ->
                    val ref = docRef.collection("alertRules").document(sanitizeId(rule.id))
                    batch.set(ref, alertRuleCreateMap(rule))
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path, auth)
            Result.failure(e)
        }
    }

    override fun observePortfolioState(): Flow<PortfolioState> {
        val profileFlow = observeProfile()
        val walletsFlow = observeWallets()
        val goldFlow = observeGoldHoldings()
        val fxFlow = observeCurrencyHoldings()
        val txFlow = observeTransactions()
        val rulesFlow = observeAlertRules()
        val triggeredFlow = observeTriggeredAlerts()

        val assetsCombined = combine(profileFlow, walletsFlow, goldFlow, fxFlow) { profile, wallets, gold, fx ->
            Quad(profile, wallets, gold, fx)
        }
        val ledgerCombined = combine(txFlow, rulesFlow, triggeredFlow) { txs, rules, alerts ->
            Triple(txs, rules, alerts)
        }
        return combine(assetsCombined, ledgerCombined) { (profile, wallets, gold, fx), (txs, rules, alerts) ->
            PortfolioState(
                version = 1,
                wallets = wallets,
                goldHoldings = gold,
                currencyHoldings = fx,
                transactions = txs.sortedByDescending { it.date },
                alertRules = rules,
                triggeredAlerts = alerts.sortedByDescending { it.triggeredAt },
                localGoldPremiumPct = profile.localGoldPremiumPct,
                autoRefreshSeconds = profile.autoRefreshSeconds,
                theme = profile.theme,
                lastBackupAt = profile.lastBackupAt,
            )
        }
    }

    private fun observeProfile(): Flow<UserPortfolioProfile> = flow {
        val uid = requireUserId()
        val docRef = userDoc(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    snap.toObject(UserPortfolioProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        ?: UserPortfolioProfile(id = uid, userId = uid)
                }
                .catch { error ->
                    val fsErr = unwrapFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.GET, docRef.path, auth)
                    }
                    throw error
                },
        )
    }

    private fun observeWallets(): Flow<List<WalletAccount>> = observeSubcollection(
        subcollection = "wallets",
        clazz = WalletAccount::class.java,
    )

    private fun observeGoldHoldings(): Flow<List<GoldHolding>> = observeSubcollection(
        subcollection = "goldHoldings",
        clazz = GoldHolding::class.java,
    )

    private fun observeCurrencyHoldings(): Flow<List<CurrencyHolding>> = observeSubcollection(
        subcollection = "currencyHoldings",
        clazz = CurrencyHolding::class.java,
    )

    private fun observeTransactions(): Flow<List<TransactionRecord>> = observeSubcollection(
        subcollection = "transactions",
        clazz = TransactionRecord::class.java,
    )

    private fun observeAlertRules(): Flow<List<PriceAlertRule>> = observeSubcollection(
        subcollection = "alertRules",
        clazz = PriceAlertRule::class.java,
    )

    private fun observeTriggeredAlerts(): Flow<List<TriggeredAlert>> = observeSubcollection(
        subcollection = "triggeredAlerts",
        clazz = TriggeredAlert::class.java,
    )

    override fun observeCloudBackups(): Flow<List<CloudBackupSummary>> = flow {
        val uid = requireUserId()
        val col = userDoc(uid).collection("backups")
        emitAll(
            col.snapshots()
                .map { snap ->
                    snap.documents.map { doc ->
                        val walletsList = doc.get("wallets") as? List<*>
                        val txList = doc.get("transactions") as? List<*>
                        CloudBackupSummary(
                            id = doc.id,
                            name = doc.getString("name") ?: doc.id,
                            modifiedTime = doc.getString("modifiedTime") ?: "",
                            walletCount = walletsList?.size ?: 0,
                            txCount = txList?.size ?: 0,
                        )
                    }.sortedByDescending { it.modifiedTime }
                }
                .catch { error ->
                    val fsErr = unwrapFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, col.path, auth)
                    }
                    throw error
                },
        )
    }

    private fun <T> observeSubcollection(subcollection: String, clazz: Class<T>): Flow<List<T>> = flow {
        val uid = requireUserId()
        val col = userDoc(uid).collection(subcollection)
        emitAll(
            col.snapshots()
                .map { snap -> snap.toObjects(clazz, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val fsErr = unwrapFirestoreException(error)
                    if (fsErr == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, col.path, auth)
                    }
                    throw error
                },
        )
    }

    override suspend fun updateTheme(theme: String): Result<Unit> = updateProfileFields(
        mapOf("theme" to if (theme == "light") "light" else "dark"),
    )

    override suspend fun updateLocalGoldPremium(pct: Double): Result<Unit> = updateProfileFields(
        mapOf("localGoldPremiumPct" to pct.coerceIn(-15.0, 30.0)),
    )

    override suspend fun updateAutoRefresh(seconds: Int): Result<Unit> {
        val valid = if (seconds in listOf(0, 60, 300)) seconds else 60
        return updateProfileFields(mapOf("autoRefreshSeconds" to valid))
    }

    private suspend fun updateProfileFields(fields: Map<String, Any>): Result<Unit> {
        var docPath = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
            docPath = ref.path
            val payload = fields + ("updatedAt" to FieldValue.serverTimestamp())
            ref.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun setCashInHand(newBalanceEgp: Double, currentWallets: List<WalletAccount>): Result<Unit> {
        val clamped = max(0.0, newBalanceEgp)
        val existingCash = currentWallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
        return if (existingCash != null) {
            updateWalletBalance(existingCash.id, clamped)
        } else {
            addWallet(
                name = "سيولة نقدية (كاش)",
                provider = WalletProviderId.CASH,
                phoneNumber = null,
                accountHint = null,
                balanceEgp = clamped,
            )
        }
    }

    override suspend fun addWallet(
        name: String,
        provider: WalletProviderId,
        phoneNumber: String?,
        accountHint: String?,
        balanceEgp: Double,
    ): Result<Unit> {
        var docPath = "users/unknown/wallets"
        return try {
            val uid = requireUserId()
            val id = newValidId("w")
            val ref = userDoc(uid).collection("wallets").document(id)
            docPath = ref.path
            val wallet = WalletAccount(
                id = id,
                name = name.trim().take(120),
                provider = provider.wireName,
                phoneNumber = phoneNumber?.trim()?.take(20)?.takeIf { it.isNotEmpty() },
                accountHint = accountHint?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
                balanceEgp = max(0.0, balanceEgp),
                dailyUsedEgp = 0.0,
                monthlyUsedEgp = 0.0,
                updatedAtIso = Instant.now().toString(),
            )
            ref.set(walletCreateMap(wallet)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun updateWalletBalance(walletId: String, newBalanceEgp: Double): Result<Unit> {
        var docPath = "users/unknown/wallets/$walletId"
        return try {
            val uid = requireUserId()
            require(walletId.isNotBlank())
            val ref = userDoc(uid).collection("wallets").document(walletId)
            docPath = ref.path
            ref.update(
                mapOf(
                    "balanceEgp" to max(0.0, newBalanceEgp),
                    "updatedAtIso" to Instant.now().toString(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun deleteWallet(walletId: String): Result<Unit> =
        deleteSubdoc("wallets", walletId)

    override suspend fun addGoldHolding(
        label: String,
        karat: GoldKarat,
        quantity: Double,
        avgBuyPriceEgp: Double,
        purchasedAt: String,
    ): Result<Unit> {
        var docPath = "users/unknown/goldHoldings"
        return try {
            val uid = requireUserId()
            require(quantity > 0.0 && avgBuyPriceEgp > 0.0 && label.isNotBlank())
            val id = newValidId("gold")
            val ref = userDoc(uid).collection("goldHoldings").document(id)
            docPath = ref.path
            val item = GoldHolding(
                id = id,
                label = label.trim().take(150),
                karat = karat.wireName,
                quantity = quantity,
                avgBuyPriceEgp = avgBuyPriceEgp,
                purchasedAt = purchasedAt.take(32),
            )
            ref.set(goldCreateMap(item)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun deleteGoldHolding(holdingId: String): Result<Unit> =
        deleteSubdoc("goldHoldings", holdingId)

    override suspend fun addCurrencyHolding(
        currency: ForeignCurrencyCode,
        amount: Double,
        avgBuyRateEgp: Double,
        note: String?,
    ): Result<Unit> {
        var docPath = "users/unknown/currencyHoldings"
        return try {
            val uid = requireUserId()
            require(amount > 0.0 && avgBuyRateEgp > 0.0)
            val id = newValidId("fx")
            val ref = userDoc(uid).collection("currencyHoldings").document(id)
            docPath = ref.path
            val item = CurrencyHolding(
                id = id,
                currency = currency.code,
                amount = amount,
                avgBuyRateEgp = avgBuyRateEgp,
                note = note?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
            )
            ref.set(currencyCreateMap(item)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun deleteCurrencyHolding(holdingId: String): Result<Unit> =
        deleteSubdoc("currencyHoldings", holdingId)

    override suspend fun sellGoldHolding(
        holding: GoldHolding,
        soldQuantity: Double,
        totalProceedsEgp: Double,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> {
        var path = "users/unknown/goldHoldings/${holding.id}"
        return try {
            val uid = requireUserId()
            require(soldQuantity > 0.0 && soldQuantity <= holding.quantity + 0.0001 && totalProceedsEgp > 0.0)
            val batch = db.batch()
            val nowIso = Instant.now().toString()

            val holdingRef = userDoc(uid).collection("goldHoldings").document(holding.id)
            path = holdingRef.path
            val remaining = holding.quantity - soldQuantity
            if (remaining <= 0.0001) {
                batch.delete(holdingRef)
            } else {
                batch.update(
                    holdingRef,
                    mapOf(
                        "quantity" to remaining,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            val targetWalletId = applyChannelCreditInBatch(
                batch = batch,
                uid = uid,
                amountEgp = totalProceedsEgp,
                isCredit = true,
                accountChannel = accountChannel,
                walletId = walletId,
                currentWallets = currentWallets,
                nowIso = nowIso,
            )

            val unitLabel = if (holding.karatEnum == GoldKarat.POUND) "جنيه" else "جم"
            val costBasisSold = holding.avgBuyPriceEgp * soldQuantity
            val txId = newValidId("tx")
            val txRef = userDoc(uid).collection("transactions").document(txId)
            val tx = TransactionRecord(
                id = txId,
                type = TransactionType.ASSET_SELL.wireName,
                category = "بيع ذهب",
                title = "بيع ${PortfolioMath.formatNumber(soldQuantity, 2)} $unitLabel — ${holding.label}".take(200),
                amountEgp = totalProceedsEgp,
                walletId = targetWalletId,
                date = nowIso,
                notes = "${holding.karatEnum.labelAr} · تكلفة الشراء ${PortfolioMath.formatEgp(costBasisSold)} ج.م".take(500),
            )
            batch.set(txRef, transactionCreateMap(tx))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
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
        var path = "users/unknown/currencyHoldings/${holding.id}"
        return try {
            val uid = requireUserId()
            require(soldAmount > 0.0 && soldAmount <= holding.amount + 0.0001 && totalProceedsEgp > 0.0)
            val batch = db.batch()
            val nowIso = Instant.now().toString()

            val holdingRef = userDoc(uid).collection("currencyHoldings").document(holding.id)
            path = holdingRef.path
            val remaining = holding.amount - soldAmount
            if (remaining <= 0.0001) {
                batch.delete(holdingRef)
            } else {
                batch.update(
                    holdingRef,
                    mapOf(
                        "amount" to remaining,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            val targetWalletId = applyChannelCreditInBatch(
                batch = batch,
                uid = uid,
                amountEgp = totalProceedsEgp,
                isCredit = true,
                accountChannel = accountChannel,
                walletId = walletId,
                currentWallets = currentWallets,
                nowIso = nowIso,
            )

            val effectiveRate = totalProceedsEgp / soldAmount
            val txId = newValidId("tx")
            val txRef = userDoc(uid).collection("transactions").document(txId)
            val tx = TransactionRecord(
                id = txId,
                type = TransactionType.ASSET_SELL.wireName,
                category = "بيع عملات",
                title = "بيع ${PortfolioMath.formatNumber(soldAmount, 2)} ${holding.currency}".take(200),
                amountEgp = totalProceedsEgp,
                walletId = targetWalletId,
                date = nowIso,
                notes = "سعر البيع ${PortfolioMath.formatNumber(effectiveRate, 2)} ج.م · الشراء ${PortfolioMath.formatNumber(holding.avgBuyRateEgp, 2)} ج.م".take(500),
            )
            batch.set(txRef, transactionCreateMap(tx))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    private fun applyChannelCreditInBatch(
        batch: WriteBatch,
        uid: String,
        amountEgp: Double,
        isCredit: Boolean,
        accountChannel: QuickTxAccountChannel,
        walletId: String?,
        currentWallets: List<WalletAccount>,
        nowIso: String,
    ): String? {
        return when (accountChannel) {
            QuickTxAccountChannel.NONE -> null
            QuickTxAccountChannel.CASH -> {
                val cashWallet = currentWallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
                if (cashWallet != null) {
                    val nextBal = if (isCredit) cashWallet.balanceEgp + amountEgp else max(0.0, cashWallet.balanceEgp - amountEgp)
                    batch.update(
                        userDoc(uid).collection("wallets").document(cashWallet.id),
                        mapOf(
                            "balanceEgp" to nextBal,
                            "updatedAtIso" to nowIso,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    cashWallet.id
                } else {
                    val newId = newValidId("wcash")
                    val created = WalletAccount(
                        id = newId,
                        name = "سيولة نقدية (كاش)",
                        provider = WalletProviderId.CASH.wireName,
                        balanceEgp = if (isCredit) amountEgp else 0.0,
                        updatedAtIso = nowIso,
                    )
                    batch.set(userDoc(uid).collection("wallets").document(newId), walletCreateMap(created))
                    newId
                }
            }
            QuickTxAccountChannel.BANK -> {
                val bankWallet = currentWallets.firstOrNull { it.id == walletId }
                    ?: currentWallets.firstOrNull {
                        it.providerEnum == WalletProviderId.BANK || it.providerEnum == WalletProviderId.INSTAPAY
                    }
                if (bankWallet != null) {
                    val nextBal = if (isCredit) bankWallet.balanceEgp + amountEgp else max(0.0, bankWallet.balanceEgp - amountEgp)
                    batch.update(
                        userDoc(uid).collection("wallets").document(bankWallet.id),
                        mapOf(
                            "balanceEgp" to nextBal,
                            "updatedAtIso" to nowIso,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    bankWallet.id
                } else {
                    val newId = newValidId("wbank")
                    val created = WalletAccount(
                        id = newId,
                        name = "حساب بنكي",
                        provider = WalletProviderId.BANK.wireName,
                        balanceEgp = if (isCredit) amountEgp else 0.0,
                        updatedAtIso = nowIso,
                    )
                    batch.set(userDoc(uid).collection("wallets").document(newId), walletCreateMap(created))
                    newId
                }
            }
            QuickTxAccountChannel.EWALLET -> {
                val ewallet = currentWallets.firstOrNull { it.id == walletId }
                if (ewallet != null) {
                    val nextBal = if (isCredit) ewallet.balanceEgp + amountEgp else max(0.0, ewallet.balanceEgp - amountEgp)
                    batch.update(
                        userDoc(uid).collection("wallets").document(ewallet.id),
                        mapOf(
                            "balanceEgp" to nextBal,
                            "updatedAtIso" to nowIso,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    ewallet.id
                } else {
                    null
                }
            }
        }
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
        var path = "users/unknown/transactions"
        return try {
            val uid = requireUserId()
            require(amountEgp > 0.0 && title.isNotBlank())
            val batch = db.batch()
            val nowIso = Instant.now().toString()
            var targetWalletId: String? = null

            when (accountChannel) {
                QuickTxAccountChannel.NONE -> targetWalletId = null
                QuickTxAccountChannel.CASH -> {
                    val cashWallet = currentWallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
                    if (cashWallet != null) {
                        targetWalletId = cashWallet.id
                        val nextBal = if (type == TransactionType.INCOME) {
                            cashWallet.balanceEgp + amountEgp
                        } else {
                            max(0.0, cashWallet.balanceEgp - amountEgp)
                        }
                        batch.update(
                            userDoc(uid).collection("wallets").document(cashWallet.id),
                            mapOf(
                                "balanceEgp" to nextBal,
                                "updatedAtIso" to nowIso,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    } else {
                        val newId = newValidId("wcash")
                        targetWalletId = newId
                        val created = WalletAccount(
                            id = newId,
                            name = "سيولة نقدية (كاش)",
                            provider = WalletProviderId.CASH.wireName,
                            balanceEgp = if (type == TransactionType.INCOME) amountEgp else 0.0,
                            updatedAtIso = nowIso,
                        )
                        batch.set(userDoc(uid).collection("wallets").document(newId), walletCreateMap(created))
                    }
                }
                QuickTxAccountChannel.BANK -> {
                    val bankWallet = currentWallets.firstOrNull { it.id == walletId }
                        ?: currentWallets.firstOrNull {
                            it.providerEnum == WalletProviderId.BANK || it.providerEnum == WalletProviderId.INSTAPAY
                        }
                    if (bankWallet != null) {
                        targetWalletId = bankWallet.id
                        val nextBal = if (type == TransactionType.INCOME) {
                            bankWallet.balanceEgp + amountEgp
                        } else {
                            max(0.0, bankWallet.balanceEgp - amountEgp)
                        }
                        batch.update(
                            userDoc(uid).collection("wallets").document(bankWallet.id),
                            mapOf(
                                "balanceEgp" to nextBal,
                                "updatedAtIso" to nowIso,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    } else {
                        val newId = newValidId("wbank")
                        targetWalletId = newId
                        val created = WalletAccount(
                            id = newId,
                            name = "حساب بنكي",
                            provider = WalletProviderId.BANK.wireName,
                            balanceEgp = if (type == TransactionType.INCOME) amountEgp else 0.0,
                            updatedAtIso = nowIso,
                        )
                        batch.set(userDoc(uid).collection("wallets").document(newId), walletCreateMap(created))
                    }
                }
                QuickTxAccountChannel.EWALLET -> {
                    val ewallet = currentWallets.firstOrNull { it.id == walletId }
                    if (ewallet != null) {
                        targetWalletId = ewallet.id
                        val nextBal = if (type == TransactionType.INCOME) {
                            ewallet.balanceEgp + amountEgp
                        } else {
                            max(0.0, ewallet.balanceEgp - amountEgp)
                        }
                        batch.update(
                            userDoc(uid).collection("wallets").document(ewallet.id),
                            mapOf(
                                "balanceEgp" to nextBal,
                                "updatedAtIso" to nowIso,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                }
            }

            val txId = newValidId("tx")
            val txRef = userDoc(uid).collection("transactions").document(txId)
            path = txRef.path
            val tx = TransactionRecord(
                id = txId,
                type = type.wireName,
                category = category.take(80),
                title = title.trim().take(200),
                amountEgp = amountEgp,
                walletId = targetWalletId,
                date = dateIso.take(64),
                notes = notes?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
            )
            batch.set(txRef, transactionCreateMap(tx))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    override suspend fun executeTransferOrWithdrawal(
        mode: String, // "transfer" | "withdrawal" | "deposit"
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
        var path = "users/unknown/transactions"
        return try {
            val uid = requireUserId()
            require(amountEgp > 0.0)
            val batch = db.batch()
            val nowIso = Instant.now().toString()

            var resolvedWalletId = sourceWalletId
            var resolvedWalletName = "حساب"

            if (mode == "deposit") {
                if (sourceWalletId == "__auto_cash__" || sourceWalletId == "__auto_bank__") {
                    val isCash = sourceWalletId == "__auto_cash__"
                    val existing = currentWallets.firstOrNull {
                        it.providerEnum == (if (isCash) WalletProviderId.CASH else WalletProviderId.BANK)
                    }
                    if (existing != null) {
                        resolvedWalletId = existing.id
                        resolvedWalletName = existing.name
                        batch.update(
                            userDoc(uid).collection("wallets").document(existing.id),
                            mapOf(
                                "balanceEgp" to (existing.balanceEgp + amountEgp),
                                "updatedAtIso" to nowIso,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    } else {
                        val newId = newValidId(if (isCash) "wcash" else "wbank")
                        resolvedWalletId = newId
                        resolvedWalletName = if (isCash) "سيولة نقدية (كاش)" else "حساب بنكي"
                        val newW = WalletAccount(
                            id = newId,
                            name = resolvedWalletName,
                            provider = if (isCash) WalletProviderId.CASH.wireName else WalletProviderId.BANK.wireName,
                            balanceEgp = amountEgp,
                            updatedAtIso = nowIso,
                        )
                        batch.set(userDoc(uid).collection("wallets").document(newId), walletCreateMap(newW))
                    }
                } else {
                    val target = currentWallets.firstOrNull { it.id == sourceWalletId }
                        ?: throw IllegalArgumentException("المحفظة المختارة غير موجودة")
                    resolvedWalletId = target.id
                    resolvedWalletName = target.name
                    batch.update(
                        userDoc(uid).collection("wallets").document(target.id),
                        mapOf(
                            "balanceEgp" to (target.balanceEgp + amountEgp),
                            "updatedAtIso" to nowIso,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                val txId = newValidId("tx")
                val txRef = userDoc(uid).collection("transactions").document(txId)
                path = txRef.path
                val cat = depositCategory ?: "استلام تحويل بنكي"
                val tx = TransactionRecord(
                    id = txId,
                    type = TransactionType.INCOME.wireName,
                    category = cat.take(80),
                    title = (note?.trim()?.takeIf { it.isNotEmpty() } ?: "استقبال أموال في $resolvedWalletName").take(200),
                    amountEgp = amountEgp,
                    walletId = resolvedWalletId,
                    date = nowIso,
                    notes = note?.trim()?.take(500)?.takeIf { it.isNotEmpty() },
                )
                batch.set(txRef, transactionCreateMap(tx))
            } else {
                val src = currentWallets.firstOrNull { it.id == sourceWalletId }
                    ?: throw IllegalArgumentException("المحفظة المختارة غير موجودة")
                val totalDeduction = amountEgp + feeEgp
                batch.update(
                    userDoc(uid).collection("wallets").document(src.id),
                    mapOf(
                        "balanceEgp" to max(0.0, src.balanceEgp - totalDeduction),
                        "dailyUsedEgp" to (src.dailyUsedEgp + amountEgp),
                        "monthlyUsedEgp" to (src.monthlyUsedEgp + amountEgp),
                        "updatedAtIso" to nowIso,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )

                if (mode == "withdrawal" && src.providerEnum != WalletProviderId.CASH && addToCashInHand) {
                    val cashW = currentWallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
                    if (cashW != null) {
                        batch.update(
                            userDoc(uid).collection("wallets").document(cashW.id),
                            mapOf(
                                "balanceEgp" to (cashW.balanceEgp + amountEgp),
                                "updatedAtIso" to nowIso,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    } else {
                        val cashId = newValidId("wcash")
                        val newCash = WalletAccount(
                            id = cashId,
                            name = "سيولة نقدية (كاش)",
                            provider = WalletProviderId.CASH.wireName,
                            balanceEgp = amountEgp,
                            updatedAtIso = nowIso,
                        )
                        batch.set(userDoc(uid).collection("wallets").document(cashId), walletCreateMap(newCash))
                    }
                }

                val txId = newValidId("tx")
                val txRef = userDoc(uid).collection("transactions").document(txId)
                path = txRef.path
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
                val cashDepositedOnWithdrawal =
                    mode == "withdrawal" && src.providerEnum != WalletProviderId.CASH && addToCashInHand
                val tx = TransactionRecord(
                    id = txId,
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
                batch.set(txRef, transactionCreateMap(tx))
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    override suspend fun deleteTransaction(
        tx: TransactionRecord,
        currentWallets: List<WalletAccount>,
    ): Result<Unit> {
        var docPath = "users/unknown/transactions/${tx.id}"
        return try {
            val uid = requireUserId()
            require(tx.id.isNotBlank())
            val batch = db.batch()
            val nowIso = Instant.now().toString()
            val txRef = userDoc(uid).collection("transactions").document(tx.id)
            docPath = txRef.path

            val walletUpdates = computeWalletReversalsForDeletedTx(tx, currentWallets)
            walletUpdates.forEach { rev ->
                val wRef = userDoc(uid).collection("wallets").document(rev.walletId)
                batch.update(
                    wRef,
                    mapOf(
                        "balanceEgp" to rev.newBalanceEgp,
                        "dailyUsedEgp" to rev.newDailyUsedEgp,
                        "monthlyUsedEgp" to rev.newMonthlyUsedEgp,
                        "updatedAtIso" to nowIso,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            batch.delete(txRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun addAlertRule(
        asset: AlertAssetKey,
        condition: AlertRuleCondition,
        threshold: Double,
        baselinePriceEgp: Double,
    ): Result<Unit> {
        var docPath = "users/unknown/alertRules"
        return try {
            val uid = requireUserId()
            require(threshold > 0.0)
            val id = newValidId("rule")
            val ref = userDoc(uid).collection("alertRules").document(id)
            docPath = ref.path
            val rule = PriceAlertRule(
                id = id,
                asset = asset.wireName,
                condition = condition.wireName,
                threshold = threshold,
                baselinePriceEgp = max(0.0, baselinePriceEgp),
                enabled = true,
                createdAtIso = Instant.now().toString(),
            )
            ref.set(alertRuleCreateMap(rule)).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun toggleAlertRule(rule: PriceAlertRule): Result<Unit> {
        var docPath = "users/unknown/alertRules/${rule.id}"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("alertRules").document(rule.id)
            docPath = ref.path
            ref.update(
                mapOf(
                    "enabled" to !rule.enabled,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun deleteAlertRule(ruleId: String): Result<Unit> =
        deleteSubdoc("alertRules", ruleId)

    override suspend fun applyEvaluatedAlerts(
        newAlerts: List<TriggeredAlert>,
        updatedRules: List<PriceAlertRule>,
        previousRules: List<PriceAlertRule>,
    ): Result<Unit> {
        if (newAlerts.isEmpty()) return Result.success(Unit)
        var path = "users/unknown/triggeredAlerts"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            newAlerts.forEach { alert ->
                val cleanId = sanitizeId(alert.id)
                val ref = userDoc(uid).collection("triggeredAlerts").document(cleanId)
                path = ref.path
                batch.set(ref, triggeredAlertCreateMap(alert))
            }
            val prevMap = previousRules.associateBy { it.id }
            updatedRules.forEach { next ->
                val prev = prevMap[next.id]
                if (prev != null && prev.baselinePriceEgp != next.baselinePriceEgp) {
                    val ref = userDoc(uid).collection("alertRules").document(next.id)
                    batch.update(
                        ref,
                        mapOf(
                            "baselinePriceEgp" to next.baselinePriceEgp,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    override suspend fun markAllAlertsRead(alerts: List<TriggeredAlert>): Result<Unit> {
        val unread = alerts.filter { !it.read }
        if (unread.isEmpty()) return Result.success(Unit)
        var path = "users/unknown/triggeredAlerts"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            unread.forEach { alert ->
                val ref = userDoc(uid).collection("triggeredAlerts").document(alert.id)
                path = ref.path
                batch.update(
                    ref,
                    mapOf(
                        "read" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path, auth)
            Result.failure(e)
        }
    }

    override suspend fun clearTriggeredAlerts(alerts: List<TriggeredAlert>): Result<Unit> {
        if (alerts.isEmpty()) return Result.success(Unit)
        var path = "users/unknown/triggeredAlerts"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            alerts.forEach { alert ->
                val ref = userDoc(uid).collection("triggeredAlerts").document(alert.id)
                path = ref.path
                batch.delete(ref)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path, auth)
            Result.failure(e)
        }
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
        val parsed = backupAdapter.fromJson(rawJson)
            ?: throw IllegalArgumentException("ملف النسخة الاحتياطية غير صالح")
        return parsed
    }

    override suspend fun markBackedUp(isoTime: String): Result<Unit> =
        updateProfileFields(mapOf("lastBackupAt" to isoTime.take(64)))

    override suspend fun createCloudBackup(state: PortfolioState): Result<String> {
        var docPath = "users/unknown/backups"
        return try {
            val uid = requireUserId()
            val nowIso = Instant.now().toString()
            val backupId = newValidId("bkp")
            val name = "khaznaty-backup-${nowIso.take(10)}-${nowIso.substring(11, 16).replace(":", "")}"
            val ref = userDoc(uid).collection("backups").document(backupId)
            docPath = ref.path

            val payload = mapOf(
                "name" to name.take(120),
                "modifiedTime" to nowIso,
                "theme" to if (state.theme == "light") "light" else "dark",
                "localGoldPremiumPct" to state.localGoldPremiumPct.coerceIn(-15.0, 30.0),
                "autoRefreshSeconds" to (if (state.autoRefreshSeconds in listOf(0, 60, 300)) state.autoRefreshSeconds else 60),
                "wallets" to state.wallets.take(100).map { w ->
                    mapOf(
                        "id" to sanitizeId(w.id),
                        "name" to w.name.take(120),
                        "provider" to w.providerEnum.wireName,
                        "phoneNumber" to w.phoneNumber,
                        "accountHint" to w.accountHint,
                        "balanceEgp" to max(0.0, w.balanceEgp),
                        "dailyUsedEgp" to max(0.0, w.dailyUsedEgp),
                        "monthlyUsedEgp" to max(0.0, w.monthlyUsedEgp),
                        "updatedAtIso" to w.updatedAtIso.ifBlank { nowIso },
                    ).filterValues { it != null }
                },
                "goldHoldings" to state.goldHoldings.take(200).map { g ->
                    mapOf(
                        "id" to sanitizeId(g.id),
                        "label" to g.label.take(150),
                        "karat" to g.karatEnum.wireName,
                        "quantity" to g.quantity,
                        "avgBuyPriceEgp" to g.avgBuyPriceEgp,
                        "purchasedAt" to g.purchasedAt,
                    )
                },
                "currencyHoldings" to state.currencyHoldings.take(100).map { fx ->
                    mapOf(
                        "id" to sanitizeId(fx.id),
                        "currency" to fx.currencyEnum.code,
                        "amount" to fx.amount,
                        "avgBuyRateEgp" to fx.avgBuyRateEgp,
                        "note" to fx.note,
                    ).filterValues { it != null }
                },
                "transactions" to state.transactions.take(500).map { tx ->
                    mapOf(
                        "id" to sanitizeId(tx.id),
                        "type" to tx.typeEnum.wireName,
                        "category" to tx.category.take(80),
                        "title" to tx.title.take(200),
                        "amountEgp" to max(0.0, tx.amountEgp),
                        "feeEgp" to tx.feeEgp,
                        "walletId" to tx.walletId,
                        "recipientPhone" to tx.recipientPhone,
                        "recipientProvider" to tx.recipientProvider,
                        "date" to tx.date.ifBlank { nowIso },
                        "notes" to tx.notes,
                    ).filterValues { it != null }
                },
                "alertRules" to state.alertRules.take(100).map { r ->
                    mapOf(
                        "id" to sanitizeId(r.id),
                        "asset" to r.assetEnum.wireName,
                        "condition" to r.conditionEnum.wireName,
                        "threshold" to r.threshold,
                        "baselinePriceEgp" to r.baselinePriceEgp,
                        "enabled" to r.enabled,
                        "createdAtIso" to r.createdAtIso.ifBlank { nowIso },
                    )
                },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            val batch = db.batch()
            batch.set(ref, payload)
            batch.update(
                userDoc(uid),
                mapOf(
                    "lastBackupAt" to nowIso,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun restoreFromCloudBackup(backupId: String): Result<Unit> {
        var docPath = "users/unknown/backups/$backupId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("backups").document(backupId)
            docPath = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("النسخة السحابية غير موجودة"))
            }
            val wallets = mapListFromSnapshot(snap.get("wallets")).map { m ->
                BackupWalletDto(
                    id = (m["id"] as? String) ?: newValidId("w"),
                    name = (m["name"] as? String) ?: "محفظة",
                    provider = (m["provider"] as? String) ?: "cash",
                    phoneNumber = m["phoneNumber"] as? String,
                    accountHint = m["accountHint"] as? String,
                    balanceEgp = (m["balanceEgp"] as? Number)?.toDouble() ?: 0.0,
                    dailyUsedEgp = (m["dailyUsedEgp"] as? Number)?.toDouble() ?: 0.0,
                    monthlyUsedEgp = (m["monthlyUsedEgp"] as? Number)?.toDouble() ?: 0.0,
                    updatedAt = (m["updatedAtIso"] as? String) ?: Instant.now().toString(),
                )
            }
            val gold = mapListFromSnapshot(snap.get("goldHoldings")).map { m ->
                BackupGoldDto(
                    id = (m["id"] as? String) ?: newValidId("g"),
                    label = (m["label"] as? String) ?: "ذهب",
                    karat = (m["karat"] as? String) ?: "21",
                    quantity = (m["quantity"] as? Number)?.toDouble() ?: 1.0,
                    avgBuyPriceEgp = (m["avgBuyPriceEgp"] as? Number)?.toDouble() ?: 1.0,
                    purchasedAt = (m["purchasedAt"] as? String) ?: Instant.now().toString().take(10),
                )
            }
            val fx = mapListFromSnapshot(snap.get("currencyHoldings")).map { m ->
                BackupCurrencyDto(
                    id = (m["id"] as? String) ?: newValidId("fx"),
                    currency = (m["currency"] as? String) ?: "USD",
                    amount = (m["amount"] as? Number)?.toDouble() ?: 1.0,
                    avgBuyRateEgp = (m["avgBuyRateEgp"] as? Number)?.toDouble() ?: 1.0,
                    note = m["note"] as? String,
                )
            }
            val txs = mapListFromSnapshot(snap.get("transactions")).map { m ->
                BackupTransactionDto(
                    id = (m["id"] as? String) ?: newValidId("tx"),
                    type = (m["type"] as? String) ?: "expense",
                    category = (m["category"] as? String) ?: "أخرى",
                    title = (m["title"] as? String) ?: "معاملة",
                    amountEgp = (m["amountEgp"] as? Number)?.toDouble() ?: 0.0,
                    feeEgp = (m["feeEgp"] as? Number)?.toDouble(),
                    walletId = m["walletId"] as? String,
                    recipientPhone = m["recipientPhone"] as? String,
                    recipientProvider = m["recipientProvider"] as? String,
                    date = (m["date"] as? String) ?: Instant.now().toString(),
                    notes = m["notes"] as? String,
                )
            }
            val rules = mapListFromSnapshot(snap.get("alertRules")).map { m ->
                BackupAlertRuleDto(
                    id = (m["id"] as? String) ?: newValidId("rule"),
                    asset = (m["asset"] as? String) ?: "GOLD_21K",
                    condition = (m["condition"] as? String) ?: "pct_change",
                    threshold = (m["threshold"] as? Number)?.toDouble() ?: 2.0,
                    baselinePriceEgp = (m["baselinePriceEgp"] as? Number)?.toDouble() ?: 0.0,
                    enabled = (m["enabled"] as? Boolean) ?: true,
                    createdAt = (m["createdAtIso"] as? String) ?: Instant.now().toString(),
                )
            }

            val dto = PortfolioBackupJson(
                version = 1,
                wallets = wallets,
                goldHoldings = gold,
                currencyHoldings = fx,
                transactions = txs,
                alertRules = rules,
                localGoldPremiumPct = (snap.get("localGoldPremiumPct") as? Number)?.toDouble() ?: 0.0,
                autoRefreshSeconds = (snap.get("autoRefreshSeconds") as? Number)?.toInt() ?: 60,
                theme = snap.getString("theme") ?: "dark",
                lastBackupAt = snap.getString("modifiedTime"),
            )
            restoreFromBackupJson(dto)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, docPath, auth)
            Result.failure(e)
        }
    }

    override suspend fun restoreFromBackupJson(backup: PortfolioBackupJson): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val rootRef = userDoc(uid)
            path = rootRef.path
            val nowIso = Instant.now().toString()

            val subcollections = listOf(
                "wallets",
                "goldHoldings",
                "currencyHoldings",
                "transactions",
                "alertRules",
            )
            val existingDocs = subcollections.flatMap { sub ->
                rootRef.collection(sub).get().await().documents.map { it.reference }
            }

            val ops = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
            existingDocs.forEach { ref ->
                ops.add { batch -> batch.delete(ref) }
            }

            ops.add { batch ->
                batch.update(
                    rootRef,
                    mapOf(
                        "theme" to if (backup.theme == "light") "light" else "dark",
                        "localGoldPremiumPct" to backup.localGoldPremiumPct.coerceIn(-15.0, 30.0),
                        "autoRefreshSeconds" to (if (backup.autoRefreshSeconds in listOf(0, 60, 300)) backup.autoRefreshSeconds else 60),
                        "lastBackupAt" to (backup.lastBackupAt ?: nowIso).take(64),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            val walletIdMap = mutableMapOf<String, String>()
            backup.wallets.forEach { w ->
                val cleanId = sanitizeId(w.id)
                walletIdMap[w.id] = cleanId
                val ref = rootRef.collection("wallets").document(cleanId)
                val model = WalletAccount(
                    id = cleanId,
                    name = w.name.take(120).ifBlank { "محفظة" },
                    provider = WalletProviderId.fromWire(w.provider).wireName,
                    phoneNumber = w.phoneNumber?.take(20)?.takeIf { it.isNotEmpty() },
                    accountHint = w.accountHint?.take(120)?.takeIf { it.isNotEmpty() },
                    balanceEgp = max(0.0, w.balanceEgp),
                    dailyUsedEgp = max(0.0, w.dailyUsedEgp),
                    monthlyUsedEgp = max(0.0, w.monthlyUsedEgp),
                    updatedAtIso = w.updatedAt.ifBlank { nowIso }.take(64),
                )
                ops.add { batch -> batch.set(ref, walletCreateMap(model)) }
            }

            backup.goldHoldings.filter { it.quantity > 0.0 && it.avgBuyPriceEgp > 0.0 }.forEach { g ->
                val cleanId = sanitizeId(g.id)
                val ref = rootRef.collection("goldHoldings").document(cleanId)
                val model = GoldHolding(
                    id = cleanId,
                    label = g.label.take(150).ifBlank { "ذهب" },
                    karat = GoldKarat.fromWire(g.karat).wireName,
                    quantity = g.quantity,
                    avgBuyPriceEgp = g.avgBuyPriceEgp,
                    purchasedAt = g.purchasedAt.ifBlank { nowIso.take(10) }.take(32),
                )
                ops.add { batch -> batch.set(ref, goldCreateMap(model)) }
            }

            backup.currencyHoldings.filter { it.amount > 0.0 && it.avgBuyRateEgp > 0.0 }.forEach { fx ->
                val cleanId = sanitizeId(fx.id)
                val ref = rootRef.collection("currencyHoldings").document(cleanId)
                val model = CurrencyHolding(
                    id = cleanId,
                    currency = ForeignCurrencyCode.fromCode(fx.currency).code,
                    amount = fx.amount,
                    avgBuyRateEgp = fx.avgBuyRateEgp,
                    note = fx.note?.take(200)?.takeIf { it.isNotEmpty() },
                )
                ops.add { batch -> batch.set(ref, currencyCreateMap(model)) }
            }

            backup.transactions.forEach { tx ->
                val cleanId = sanitizeId(tx.id)
                val ref = rootRef.collection("transactions").document(cleanId)
                val model = TransactionRecord(
                    id = cleanId,
                    type = TransactionType.fromWire(tx.type).wireName,
                    category = tx.category.take(80).ifBlank { "أخرى" },
                    title = tx.title.take(200).ifBlank { "معاملة" },
                    amountEgp = max(0.0, tx.amountEgp),
                    feeEgp = tx.feeEgp?.takeIf { it >= 0.0 },
                    walletId = tx.walletId?.let { walletIdMap[it] ?: sanitizeId(it) },
                    recipientPhone = tx.recipientPhone?.take(20)?.takeIf { it.isNotEmpty() },
                    recipientProvider = tx.recipientProvider?.let { WalletProviderId.fromWire(it).wireName },
                    date = tx.date.ifBlank { nowIso }.take(64),
                    notes = tx.notes?.take(500)?.takeIf { it.isNotEmpty() },
                )
                ops.add { batch -> batch.set(ref, transactionCreateMap(model)) }
            }

            backup.alertRules.filter { it.threshold > 0.0 }.forEach { r ->
                val cleanId = sanitizeId(r.id)
                val ref = rootRef.collection("alertRules").document(cleanId)
                val model = PriceAlertRule(
                    id = cleanId,
                    asset = AlertAssetKey.fromWire(r.asset).wireName,
                    condition = AlertRuleCondition.fromWire(r.condition).wireName,
                    threshold = r.threshold,
                    baselinePriceEgp = max(0.0, r.baselinePriceEgp),
                    enabled = r.enabled,
                    createdAtIso = r.createdAt.ifBlank { nowIso }.take(64),
                )
                ops.add { batch -> batch.set(ref, alertRuleCreateMap(model)) }
            }

            // Commit in chunks of 450 operations to respect Firestore 500-op batch limit
            ops.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { op -> op(batch) }
                batch.commit().await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path, auth)
            Result.failure(e)
        }
    }

    override suspend fun deleteCloudBackup(backupId: String): Result<Unit> =
        deleteSubdoc("backups", backupId)

    private suspend fun deleteSubdoc(subcollection: String, docId: String): Result<Unit> {
        var docPath = "users/unknown/$subcollection/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank())
            val ref = userDoc(uid).collection(subcollection).document(docId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath, auth)
            Result.failure(e)
        }
    }

    private fun walletCreateMap(w: WalletAccount): Map<String, Any> = mapOf(
        "name" to w.name,
        "provider" to w.provider,
        "phoneNumber" to w.phoneNumber,
        "accountHint" to w.accountHint,
        "balanceEgp" to w.balanceEgp,
        "dailyUsedEgp" to w.dailyUsedEgp,
        "monthlyUsedEgp" to w.monthlyUsedEgp,
        "updatedAtIso" to w.updatedAtIso,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    ).filterValues { it != null }.mapValues { it.value!! }

    private fun goldCreateMap(g: GoldHolding): Map<String, Any> = mapOf(
        "label" to g.label,
        "karat" to g.karat,
        "quantity" to g.quantity,
        "avgBuyPriceEgp" to g.avgBuyPriceEgp,
        "purchasedAt" to g.purchasedAt,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun currencyCreateMap(fx: CurrencyHolding): Map<String, Any> = mapOf(
        "currency" to fx.currency,
        "amount" to fx.amount,
        "avgBuyRateEgp" to fx.avgBuyRateEgp,
        "note" to fx.note,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    ).filterValues { it != null }.mapValues { it.value!! }

    private fun transactionCreateMap(tx: TransactionRecord): Map<String, Any> = mapOf(
        "type" to tx.type,
        "category" to tx.category,
        "title" to tx.title,
        "amountEgp" to tx.amountEgp,
        "feeEgp" to tx.feeEgp,
        "walletId" to tx.walletId,
        "recipientPhone" to tx.recipientPhone,
        "recipientProvider" to tx.recipientProvider,
        "date" to tx.date,
        "notes" to tx.notes,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    ).filterValues { it != null }.mapValues { it.value!! }

    private fun alertRuleCreateMap(r: PriceAlertRule): Map<String, Any> = mapOf(
        "asset" to r.asset,
        "condition" to r.condition,
        "threshold" to r.threshold,
        "baselinePriceEgp" to r.baselinePriceEgp,
        "enabled" to r.enabled,
        "createdAtIso" to r.createdAtIso,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun triggeredAlertCreateMap(a: TriggeredAlert): Map<String, Any> = mapOf(
        "ruleId" to sanitizeId(a.ruleId),
        "asset" to a.asset,
        "title" to a.title.take(200),
        "message" to a.message.take(500),
        "previousPriceEgp" to max(0.0, a.previousPriceEgp),
        "currentPriceEgp" to max(0.0, a.currentPriceEgp),
        "changePct" to a.changePct,
        "triggeredAt" to a.triggeredAt.take(64),
        "read" to a.read,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun unwrapFirestoreException(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private fun newValidId(prefix: String): String =
        "$prefix-${UUID.randomUUID().toString().replace("-", "").take(12)}"

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "-").take(120)
        return cleaned.ifBlank { newValidId("doc") }
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapListFromSnapshot(value: Any?): List<Map<String, Any?>> {
        val raw = value as? List<*> ?: return emptyList()
        return raw.mapNotNull { it as? Map<String, Any?> }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    data class WalletBalanceReversal(
        val walletId: String,
        val newBalanceEgp: Double,
        val newDailyUsedEgp: Double,
        val newMonthlyUsedEgp: Double,
    )

    companion object {
        fun computeWalletReversalsForDeletedTx(
            tx: TransactionRecord,
            currentWallets: List<WalletAccount>,
        ): List<WalletBalanceReversal> {
            val updates = mutableListOf<WalletBalanceReversal>()
            val totalOutflow = tx.amountEgp + (tx.feeEgp ?: 0.0)
            val sourceWallet = tx.walletId?.let { wid -> currentWallets.firstOrNull { it.id == wid } }

            if (sourceWallet != null) {
                when (tx.typeEnum) {
                    TransactionType.INCOME, TransactionType.ASSET_SELL -> {
                        updates.add(
                            WalletBalanceReversal(
                                walletId = sourceWallet.id,
                                newBalanceEgp = max(0.0, sourceWallet.balanceEgp - tx.amountEgp),
                                newDailyUsedEgp = sourceWallet.dailyUsedEgp,
                                newMonthlyUsedEgp = sourceWallet.monthlyUsedEgp,
                            ),
                        )
                    }
                    TransactionType.EXPENSE, TransactionType.ASSET_BUY -> {
                        updates.add(
                            WalletBalanceReversal(
                                walletId = sourceWallet.id,
                                newBalanceEgp = sourceWallet.balanceEgp + totalOutflow,
                                newDailyUsedEgp = sourceWallet.dailyUsedEgp,
                                newMonthlyUsedEgp = sourceWallet.monthlyUsedEgp,
                            ),
                        )
                    }
                    TransactionType.TRANSFER -> {
                        updates.add(
                            WalletBalanceReversal(
                                walletId = sourceWallet.id,
                                newBalanceEgp = sourceWallet.balanceEgp + totalOutflow,
                                newDailyUsedEgp = max(0.0, sourceWallet.dailyUsedEgp - tx.amountEgp),
                                newMonthlyUsedEgp = max(0.0, sourceWallet.monthlyUsedEgp - tx.amountEgp),
                            ),
                        )
                    }
                    TransactionType.WITHDRAWAL -> {
                        updates.add(
                            WalletBalanceReversal(
                                walletId = sourceWallet.id,
                                newBalanceEgp = sourceWallet.balanceEgp + totalOutflow,
                                newDailyUsedEgp = max(0.0, sourceWallet.dailyUsedEgp - tx.amountEgp),
                                newMonthlyUsedEgp = max(0.0, sourceWallet.monthlyUsedEgp - tx.amountEgp),
                            ),
                        )
                        if (tx.recipientProvider == WalletProviderId.CASH.wireName &&
                            sourceWallet.providerEnum != WalletProviderId.CASH
                        ) {
                            val cashWallet = currentWallets.firstOrNull { it.providerEnum == WalletProviderId.CASH }
                            if (cashWallet != null && cashWallet.id != sourceWallet.id) {
                                updates.add(
                                    WalletBalanceReversal(
                                        walletId = cashWallet.id,
                                        newBalanceEgp = max(0.0, cashWallet.balanceEgp - tx.amountEgp),
                                        newDailyUsedEgp = cashWallet.dailyUsedEgp,
                                        newMonthlyUsedEgp = cashWallet.monthlyUsedEgp,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
            return updates
        }
    }
}
