import { useCallback, useEffect, useRef, useState } from 'react';
import { AssetsView } from './components/AssetsView';
import { AlertsView } from './components/AlertsView';
import { DashboardView } from './components/DashboardView';
import { LockScreen } from './components/LockScreen';
import { MonthlyAnalyticsView } from './components/MonthlyAnalyticsView';
import { OfflineIndicator } from './components/OfflineIndicator';
import { QuickTransactionModal } from './components/QuickTransactionModal';
import { SecurityBackupView } from './components/SecurityBackupView';
import { Sidebar, type NavTabId } from './components/Sidebar';
import { TopHeader } from './components/TopHeader';
import { WalletsTransferView } from './components/WalletsTransferView';
import { createInitialPortfolioState, INITIAL_MARKET_RATES } from './data/seedData';
import type {
  CurrencyHolding,
  GoldHolding,
  MarketRates,
  PortfolioState,
  PriceAlertRule,
  SecuritySettings,
  TransactionCategory,
  TransactionRecord,
  TransactionType,
  WalletAccount,
  WalletProviderId,
} from './types/portfolio';
import { EGYPTIAN_WALLET_PROVIDERS } from './utils/egyptianWallets';
import {
  applyQuickTransactionToWallets,
  evaluatePriceAlerts,
  type QuickTxAccountChannel,
} from './utils/portfolioMath';

const STORAGE_KEY = 'khaznaty_portfolio_v1';

function loadSavedState(): PortfolioState {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (parsed && Array.isArray(parsed.wallets) && Array.isArray(parsed.transactions)) {
        return parsed as PortfolioState;
      }
    }
  } catch {
    // Ignore storage corruption and return fresh seed
  }
  return createInitialPortfolioState();
}

export default function App() {
  const [state, setState] = useState<PortfolioState>(() => loadSavedState());
  const [rates, setRates] = useState<MarketRates>(() => ({
    ...INITIAL_MARKET_RATES,
    localGoldPremiumPct: loadSavedState().localGoldPremiumPct ?? 0,
  }));
  const [activeTab, setActiveTab] = useState<NavTabId>('dashboard');
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [quickTxOpen, setQuickTxOpen] = useState(false);

  const [isLocked, setIsLocked] = useState<boolean>(() => {
    if (typeof window !== 'undefined') {
      const params = new URLSearchParams(window.location.search);
      if (params.get('autostart') === '1') return false;
    }
    return loadSavedState().security.pinEnabled;
  });

  // Persist state to localStorage
  useEffect(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch {
      // Ignore quota errors
    }
  }, [state]);

  // Sync Tailwind dark class on <html>
  useEffect(() => {
    const root = document.documentElement;
    if (state.theme === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
  }, [state.theme]);

  const stateRef = useRef(state);
  stateRef.current = state;

  const refreshMarketRates = useCallback(async (force = false) => {
    setIsRefreshing(true);
    try {
      const url = force ? '/api/market-rates?force=1' : '/api/market-rates';
      const res = await fetch(url);
      if (!res.ok) return;
      const data = await res.json();
      const nextRates: MarketRates = {
        ...data,
        localGoldPremiumPct: stateRef.current.localGoldPremiumPct ?? 0,
      };
      setRates(nextRates);

      // Evaluate price change alert rules against newly fetched live rates
      setState((prev) => {
        const { newAlerts, updatedRules } = evaluatePriceAlerts(
          prev.alertRules,
          nextRates,
          prev.triggeredAlerts,
        );
        if (newAlerts.length === 0) return prev;

        if (
          typeof window !== 'undefined' &&
          'Notification' in window &&
          Notification.permission === 'granted'
        ) {
          try {
            new Notification(newAlerts[0].title, { body: newAlerts[0].message });
          } catch {
            // Ignore notification errors in restricted contexts
          }
        }

        return {
          ...prev,
          alertRules: updatedRules,
          triggeredAlerts: [...newAlerts, ...prev.triggeredAlerts].slice(0, 50),
        };
      });
    } catch {
      // Keep last known rates quietly
    } finally {
      setIsRefreshing(false);
    }
  }, []);

  // Initial fetch & configurable auto-refresh interval
  useEffect(() => {
    refreshMarketRates(false);
  }, [refreshMarketRates]);

  useEffect(() => {
    if (!state.autoRefreshSeconds || state.autoRefreshSeconds <= 0) return;
    const id = window.setInterval(() => {
      refreshMarketRates(true);
    }, state.autoRefreshSeconds * 1000);
    return () => window.clearInterval(id);
  }, [state.autoRefreshSeconds, refreshMarketRates]);

  // Keep rates.localGoldPremiumPct synced when user adjusts local premium
  useEffect(() => {
    setRates((prev) => ({
      ...prev,
      localGoldPremiumPct: state.localGoldPremiumPct,
    }));
  }, [state.localGoldPremiumPct]);

  if (isLocked && state.security.pinEnabled) {
    return (
      <LockScreen
        security={state.security}
        onUnlock={() => setIsLocked(false)}
      />
    );
  }

  const handleAddQuickTx = (payload: {
    type: TransactionType;
    category: TransactionCategory;
    title: string;
    amountEgp: number;
    accountChannel: QuickTxAccountChannel;
    walletId?: string;
    date: string;
    notes?: string;
  }) => {
    setState((prev) => {
      const { wallets: nextWallets, resolvedWalletId } = applyQuickTransactionToWallets(
        prev.wallets,
        {
          type: payload.type,
          amountEgp: payload.amountEgp,
          accountChannel: payload.accountChannel,
          walletId: payload.walletId,
        },
      );
      const newTx: TransactionRecord = {
        id: `tx-${Date.now()}`,
        type: payload.type,
        category: payload.category,
        title: payload.title,
        amountEgp: payload.amountEgp,
        walletId: resolvedWalletId,
        date: payload.date,
        notes: payload.notes,
      };
      return {
        ...prev,
        wallets: nextWallets,
        transactions: [newTx, ...prev.transactions],
      };
    });
  };

  const handleAddWallet = (
    wallet: Omit<WalletAccount, 'id' | 'dailyUsedEgp' | 'monthlyUsedEgp' | 'updatedAt'>,
  ) => {
    const created: WalletAccount = {
      ...wallet,
      id: `w-${Date.now()}`,
      dailyUsedEgp: 0,
      monthlyUsedEgp: 0,
      updatedAt: new Date().toISOString(),
    };
    setState((prev) => ({
      ...prev,
      wallets: [...prev.wallets, created],
    }));
  };

  const handleDeleteWallet = (walletId: string) => {
    setState((prev) => ({
      ...prev,
      wallets: prev.wallets.filter((w) => w.id !== walletId),
    }));
  };

  const handleUpdateWalletBalance = (walletId: string, newBalanceEgp: number) => {
    const safeBalance = Math.max(0, newBalanceEgp);
    setState((prev) => ({
      ...prev,
      wallets: prev.wallets.map((w) =>
        w.id === walletId
          ? { ...w, balanceEgp: safeBalance, updatedAt: new Date().toISOString() }
          : w,
      ),
    }));
  };

  const handleSetCashInHand = (newBalanceEgp: number) => {
    const safeBalance = Math.max(0, newBalanceEgp);
    setState((prev) => {
      const existingCash = prev.wallets.find((w) => w.provider === 'cash');
      if (existingCash) {
        return {
          ...prev,
          wallets: prev.wallets.map((w) =>
            w.id === existingCash.id
              ? { ...w, balanceEgp: safeBalance, updatedAt: new Date().toISOString() }
              : w,
          ),
        };
      }
      return {
        ...prev,
        wallets: [
          ...prev.wallets,
          {
            id: `w-cash-${Date.now()}`,
            name: 'سيولة نقدية (كاش)',
            provider: 'cash',
            balanceEgp: safeBalance,
            dailyUsedEgp: 0,
            monthlyUsedEgp: 0,
            updatedAt: new Date().toISOString(),
          },
        ],
      };
    });
  };

  const handleExecuteTransferOrWithdrawal = (payload: {
    mode: 'transfer' | 'withdrawal' | 'deposit';
    sourceWalletId: string;
    amountEgp: number;
    feeEgp: number;
    recipientPhone?: string;
    recipientProvider?: WalletProviderId;
    note?: string;
    depositCategory?: TransactionCategory;
    addToCashInHand?: boolean;
  }) => {
    const nowIso = new Date().toISOString();

    if (payload.mode === 'deposit') {
      const channel: QuickTxAccountChannel =
        payload.sourceWalletId === '__auto_cash__'
          ? 'cash'
          : payload.sourceWalletId === '__auto_bank__'
            ? 'bank'
            : 'ewallet';
      const targetCategory = payload.depositCategory ?? 'استلام تحويل بنكي';

      setState((prev) => {
        const { wallets: nextWallets, resolvedWalletId } = applyQuickTransactionToWallets(
          prev.wallets,
          {
            type: 'income',
            amountEgp: payload.amountEgp,
            accountChannel: channel,
            walletId: channel === 'ewallet' ? payload.sourceWalletId : undefined,
          },
          nowIso,
        );
        const targetWallet = nextWallets.find((w) => w.id === resolvedWalletId);
        const baseTitle = targetWallet
          ? `استقبال في ${targetWallet.name}`
          : 'استقبال أموال';
        const tx: TransactionRecord = {
          id: `tx-${Date.now()}`,
          type: 'income',
          category: targetCategory,
          title: payload.note ? `${baseTitle} — ${payload.note}` : baseTitle,
          amountEgp: payload.amountEgp,
          walletId: resolvedWalletId,
          date: nowIso,
          notes: payload.note,
        };
        return {
          ...prev,
          wallets: nextWallets,
          transactions: [tx, ...prev.transactions],
        };
      });
      return;
    }

    const totalOutflow = payload.amountEgp + payload.feeEgp;
    const recipientName = payload.recipientProvider
      ? EGYPTIAN_WALLET_PROVIDERS[payload.recipientProvider].nameAr
      : '';

    const title =
      payload.mode === 'transfer'
        ? payload.recipientPhone
          ? `تحويل إلى ${payload.recipientPhone} (${recipientName})`
          : 'تحويل / دفع نقدي'
        : 'سحب نقدي (ATM / فرع)';

    const tx: TransactionRecord = {
      id: `tx-${Date.now()}`,
      type: payload.mode === 'transfer' ? 'transfer' : 'withdrawal',
      category: payload.mode === 'transfer' ? 'تحويل محفظة' : 'سحب نقدي',
      title: payload.note ? `${title} — ${payload.note}` : title,
      amountEgp: payload.amountEgp,
      feeEgp: payload.feeEgp,
      walletId: payload.sourceWalletId,
      recipientPhone: payload.recipientPhone,
      recipientProvider: payload.recipientProvider,
      date: nowIso,
      notes: payload.note,
    };

    setState((prev) => {
      let nextWallets = prev.wallets.map((w) => {
        if (w.id !== payload.sourceWalletId) return w;
        return {
          ...w,
          balanceEgp: Math.max(0, w.balanceEgp - totalOutflow),
          dailyUsedEgp: w.dailyUsedEgp + payload.amountEgp,
          monthlyUsedEgp: w.monthlyUsedEgp + payload.amountEgp,
          updatedAt: nowIso,
        };
      });

      // If withdrawing from ATM and user opted to add withdrawn cash to Cash in Hand
      if (payload.mode === 'withdrawal' && payload.addToCashInHand) {
        const cashRes = applyQuickTransactionToWallets(
          nextWallets,
          {
            type: 'income',
            amountEgp: payload.amountEgp,
            accountChannel: 'cash',
          },
          nowIso,
        );
        nextWallets = cashRes.wallets;
      }

      return {
        ...prev,
        wallets: nextWallets,
        transactions: [tx, ...prev.transactions],
      };
    });
  };

  const handleAddGold = (item: Omit<GoldHolding, 'id'>) => {
    setState((prev) => ({
      ...prev,
      goldHoldings: [...prev.goldHoldings, { ...item, id: `gold-${Date.now()}` }],
    }));
  };

  const handleDeleteGold = (id: string) => {
    setState((prev) => ({
      ...prev,
      goldHoldings: prev.goldHoldings.filter((g) => g.id !== id),
    }));
  };

  const handleAddCurrency = (item: Omit<CurrencyHolding, 'id'>) => {
    setState((prev) => ({
      ...prev,
      currencyHoldings: [...prev.currencyHoldings, { ...item, id: `fx-${Date.now()}` }],
    }));
  };

  const handleDeleteCurrency = (id: string) => {
    setState((prev) => ({
      ...prev,
      currencyHoldings: prev.currencyHoldings.filter((c) => c.id !== id),
    }));
  };

  const handleDeleteTransaction = (txId: string) => {
    setState((prev) => ({
      ...prev,
      transactions: prev.transactions.filter((t) => t.id !== txId),
    }));
  };

  const handleAddRule = (rule: Omit<PriceAlertRule, 'id' | 'createdAt'>) => {
    setState((prev) => ({
      ...prev,
      alertRules: [
        {
          ...rule,
          id: `rule-${Date.now()}`,
          createdAt: new Date().toISOString(),
        },
        ...prev.alertRules,
      ],
    }));
  };

  const handleToggleRule = (ruleId: string) => {
    setState((prev) => ({
      ...prev,
      alertRules: prev.alertRules.map((r) =>
        r.id === ruleId ? { ...r, enabled: !r.enabled } : r,
      ),
    }));
  };

  const handleDeleteRule = (ruleId: string) => {
    setState((prev) => ({
      ...prev,
      alertRules: prev.alertRules.filter((r) => r.id !== ruleId),
    }));
  };

  const unreadAlertsCount = state.triggeredAlerts.filter((a) => !a.read).length;

  return (
    <div className="min-h-screen flex bg-slate-50 dark:bg-slate-950 text-slate-900 dark:text-slate-100">
      <Sidebar
        activeTab={activeTab}
        onSelectTab={setActiveTab}
        unreadAlertsCount={unreadAlertsCount}
      />

      <div className="flex-1 min-w-0 flex flex-col">
        <TopHeader
          activeTab={activeTab}
          theme={state.theme}
          onToggleTheme={() =>
            setState((prev) => ({
              ...prev,
              theme: prev.theme === 'dark' ? 'light' : 'dark',
            }))
          }
          isRefreshing={isRefreshing}
          lastUpdatedIso={rates.updatedAt}
          onRefreshRates={() => refreshMarketRates(true)}
          pinEnabled={state.security.pinEnabled}
          onLockNow={() => setIsLocked(true)}
          onOpenQuickTx={() => setQuickTxOpen(true)}
        />

        <main className="flex-1 p-4 sm:p-6 lg:p-8 pb-24 lg:pb-8 max-w-7xl w-full mx-auto">
          {activeTab === 'dashboard' && (
            <DashboardView
              state={state}
              rates={rates}
              onNavigate={setActiveTab}
              onUpdateCashBalance={handleSetCashInHand}
            />
          )}

          {activeTab === 'wallets' && (
            <WalletsTransferView
              wallets={state.wallets}
              security={state.security}
              onAddWallet={handleAddWallet}
              onDeleteWallet={handleDeleteWallet}
              onUpdateWalletBalance={handleUpdateWalletBalance}
              onExecuteTransferOrWithdrawal={handleExecuteTransferOrWithdrawal}
            />
          )}

          {activeTab === 'assets' && (
            <AssetsView
              goldHoldings={state.goldHoldings}
              currencyHoldings={state.currencyHoldings}
              rates={rates}
              localGoldPremiumPct={state.localGoldPremiumPct}
              onUpdateLocalGoldPremium={(pct) =>
                setState((prev) => ({ ...prev, localGoldPremiumPct: pct }))
              }
              onAddGold={handleAddGold}
              onDeleteGold={handleDeleteGold}
              onAddCurrency={handleAddCurrency}
              onDeleteCurrency={handleDeleteCurrency}
            />
          )}

          {activeTab === 'analytics' && (
            <MonthlyAnalyticsView
              state={state}
              rates={rates}
              onDeleteTransaction={handleDeleteTransaction}
            />
          )}

          {activeTab === 'alerts' && (
            <AlertsView
              rules={state.alertRules}
              triggeredAlerts={state.triggeredAlerts}
              rates={rates}
              autoRefreshSeconds={state.autoRefreshSeconds}
              onChangeAutoRefresh={(sec) =>
                setState((prev) => ({ ...prev, autoRefreshSeconds: sec }))
              }
              onAddRule={handleAddRule}
              onToggleRule={handleToggleRule}
              onDeleteRule={handleDeleteRule}
              onMarkAllRead={() =>
                setState((prev) => ({
                  ...prev,
                  triggeredAlerts: prev.triggeredAlerts.map((a) => ({ ...a, read: true })),
                }))
              }
              onClearAlerts={() =>
                setState((prev) => ({ ...prev, triggeredAlerts: [] }))
              }
            />
          )}

          {activeTab === 'security' && (
            <SecurityBackupView
              state={state}
              onUpdateSecurity={(nextSecurity: SecuritySettings) =>
                setState((prev) => ({ ...prev, security: nextSecurity }))
              }
              onLockNow={() => setIsLocked(true)}
              onRestoreState={(restored) => setState(restored)}
              onMarkBackedUp={(isoTime) =>
                setState((prev) => ({ ...prev, lastBackupAt: isoTime }))
              }
            />
          )}
        </main>
      </div>

      <QuickTransactionModal
        open={quickTxOpen}
        wallets={state.wallets}
        onClose={() => setQuickTxOpen(false)}
        onSubmit={handleAddQuickTx}
      />

      <OfflineIndicator />
    </div>
  );
}
