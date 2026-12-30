import React, { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react';
import type { Session } from '@supabase/supabase-js';
import {
  computeRolledUpGoals,
  effectiveScoringStartDate,
  evaluateGoalFlowProgress,
  evaluateMonthlyMemberReport,
  isUserGroupManager,
  todayLocalIso,
  type AccountabilityGroup,
  type AppLanguage,
  type DailyProgressLog,
  type DailyTask,
  type DailyTimeLog,
  type DeletionRequest,
  type GoalFlowProgressSummary,
  type GoalRestoreRequest,
  type GroupInvitation,
  type Habit,
  type MonthlyFundEntry,
  type SadaqahDisbursement,
  type SmartGoal,
  type UserProfile,
  type WeeklyScheduleSlot,
  type WeeklySubmission,
} from '../domain';
import { clearAllOfflineData, kvGet, kvSet } from '../data/localDb';
import { mapUserFacingError } from '../data/errorMapper';
import { supabase, isSupabaseConfigured } from '../data/supabaseClient';
import {
  pullCloudSnapshot,
  signOutCloud,
  syncMyProgressPercentages,
  updateProfileLanguage,
} from '../data/syncService';
import type { CloudSnapshotData } from '../data/mappers';

export type AppRoute = 'today' | 'goals' | 'habits' | 'group' | 'fund' | 'manager' | 'superadmin';

export interface ToastMessage {
  id: string;
  text: string;
  type: 'success' | 'error' | 'info';
}

interface AppContextValue {
  session: Session | null;
  authReady: boolean;
  isPasswordRecovery: boolean;
  clearPasswordRecovery: () => void;
  language: AppLanguage;
  setLanguage: (lang: AppLanguage) => void;
  route: AppRoute;
  setRoute: (route: AppRoute) => void;
  isOnline: boolean;
  isSyncing: boolean;
  profile: UserProfile | null;
  group: AccountabilityGroup | null;
  hasPendingJoin: boolean;
  isManager: boolean;
  isSuperAdmin: boolean;
  goals: SmartGoal[];
  archivedGoals: SmartGoal[];
  progressLogs: DailyProgressLog[];
  scheduleSlots: WeeklyScheduleSlot[];
  habits: Habit[];
  dailyTasks: DailyTask[];
  timeLogs: DailyTimeLog[];
  deletionRequests: DeletionRequest[];
  weeklySubmissions: WeeklySubmission[];
  fundEntries: MonthlyFundEntry[];
  sadaqahDisbursements: SadaqahDisbursement[];
  incomingInvitations: GroupInvitation[];
  sentInvitations: GroupInvitation[];
  incomingRestoreRequests: GoalRestoreRequest[];
  sentRestoreRequests: GoalRestoreRequest[];
  memberIncomes: Record<string, number>;
  todaySummary: GoalFlowProgressSummary;
  monthlyReportSummary: GoalFlowProgressSummary;
  toasts: ToastMessage[];
  showToast: (text: string, type?: ToastMessage['type']) => void;
  dismissToast: (id: string) => void;
  refreshFromCloud: (forceFull?: boolean) => Promise<void>;
  applyOptimisticState: (updater: (prev: CloudSnapshotData) => CloudSnapshotData) => void;
  handleLogout: () => Promise<void>;
}

const EMPTY_SNAPSHOT: CloudSnapshotData = {
  unchanged: false,
  fingerprint: null,
  profile: null,
  group: null,
  hasPendingJoin: false,
  goals: [],
  archivedGoals: [],
  progressLogs: [],
  scheduleSlots: [],
  habits: [],
  dailyTasks: [],
  timeLogs: [],
  deletionRequests: [],
  weeklySubmissions: [],
  fundEntries: [],
  sadaqahDisbursements: [],
  incomingInvitations: [],
  sentInvitations: [],
  incomingRestoreRequests: [],
  sentRestoreRequests: [],
  memberIncomes: {},
};

const CACHE_KEY = 'goalflow_snapshot_v1';
const LANG_KEY = 'goalflow_lang';

const AppContext = createContext<AppContextValue | null>(null);

export function AppProvider({ children }: { children: React.ReactNode }) {
  const [session, setSession] = useState<Session | null>(null);
  const [authReady, setAuthReady] = useState(!isSupabaseConfigured);
  const [isPasswordRecovery, setIsPasswordRecovery] = useState(
    () =>
      window.location.pathname === '/reset-password' ||
      window.location.hash.includes('type=recovery')
  );
  const [language, setLanguageState] = useState<AppLanguage>(() => {
    const saved = localStorage.getItem(LANG_KEY);
    return saved === 'en' ? 'en' : 'bn';
  });
  const [route, setRoute] = useState<AppRoute>('today');
  const [isOnline, setIsOnline] = useState(() => navigator.onLine);
  const [isSyncing, setIsSyncing] = useState(false);
  const [snapshot, setSnapshot] = useState<CloudSnapshotData>(EMPTY_SNAPSHOT);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);
  const fingerprintRef = useRef<string | null>(null);
  const lastPushedPctRef = useRef<string>('');
  const syncInFlightRef = useRef(false);

  const showToast = useCallback((text: string, type: ToastMessage['type'] = 'info') => {
    const id = `${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
    setToasts((prev) => [...prev.slice(-3), { id, text, type }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 4200);
  }, []);

  const dismissToast = useCallback((id: string) => {
    setToasts((prev) => prev.filter((t) => t.id !== id));
  }, []);

  const setLanguage = useCallback(
    (lang: AppLanguage) => {
      setLanguageState(lang);
      localStorage.setItem(LANG_KEY, lang);
      const uid = session?.user?.id;
      if (uid) {
        updateProfileLanguage(uid, lang).catch(() => {});
      }
    },
    [session?.user?.id]
  );

  // Load cached IndexedDB snapshot immediately for offline-first boot
  useEffect(() => {
    kvGet<CloudSnapshotData>(CACHE_KEY).then((cached) => {
      if (cached && cached.profile) {
        fingerprintRef.current = cached.fingerprint;
        setSnapshot(cached);
      }
    });
  }, []);

  // Network online/offline listeners
  useEffect(() => {
    const onOnline = () => setIsOnline(true);
    const onOffline = () => setIsOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
    };
  }, []);

  // Supabase Auth session tracking
  useEffect(() => {
    if (!supabase) return;
    supabase.auth.getSession().then(({ data }) => {
      setSession(data.session);
      setAuthReady(true);
    });
    const { data: sub } = supabase.auth.onAuthStateChange((event, newSession) => {
      setSession(newSession);
      setAuthReady(true);
      if (event === 'PASSWORD_RECOVERY') {
        setIsPasswordRecovery(true);
      }
      if (event === 'SIGNED_OUT') {
        fingerprintRef.current = null;
        lastPushedPctRef.current = '';
        setSnapshot(EMPTY_SNAPSHOT);
      }
    });
    return () => {
      sub.subscription.unsubscribe();
    };
  }, []);

  const refreshFromCloud = useCallback(
    async (forceFull = false) => {
      const uid = session?.user?.id;
      if (!uid || !supabase || !navigator.onLine || syncInFlightRef.current) return;
      syncInFlightRef.current = true;
      setIsSyncing(true);
      try {
        const pulled = await pullCloudSnapshot(uid, forceFull ? null : fingerprintRef.current);
        if (!pulled.unchanged) {
          fingerprintRef.current = pulled.fingerprint;
          setSnapshot(pulled);
          await kvSet(CACHE_KEY, pulled);
        }
      } catch (err) {
        if (forceFull) {
          showToast(mapUserFacingError(err, language), 'error');
        }
      } finally {
        syncInFlightRef.current = false;
        setIsSyncing(false);
      }
    },
    [session?.user?.id, language, showToast]
  );

  // Pull silently on login, reconnect, and tab focus
  useEffect(() => {
    if (!session?.user?.id) return;
    void refreshFromCloud(true);
  }, [session?.user?.id]);

  useEffect(() => {
    if (!session?.user?.id) return;
    const onFocus = () => {
      if (navigator.onLine) void refreshFromCloud(false);
    };
    window.addEventListener('focus', onFocus);
    window.addEventListener('online', onFocus);
    return () => {
      window.removeEventListener('focus', onFocus);
      window.removeEventListener('online', onFocus);
    };
  }, [session?.user?.id, refreshFromCloud]);

  // If user signed up with a pending invite code, auto-request join once verified & signed in
  useEffect(() => {
    const uid = session?.user?.id;
    const pendingCode = localStorage.getItem('goalflow_pending_invite_code')?.trim();
    if (!uid || !pendingCode || !supabase) return;
    if (snapshot.group || snapshot.hasPendingJoin) {
      localStorage.removeItem('goalflow_pending_invite_code');
      return;
    }
    if (!snapshot.profile) return;
    localStorage.removeItem('goalflow_pending_invite_code');
    supabase
      .rpc('request_join_group_by_code', { p_invite_code: pendingCode.toUpperCase() })
      .then(({ error }) => {
        if (!error) {
          showToast(
            language === 'bn'
              ? `গ্রুপ কোড (${pendingCode}) দিয়ে জয়েন অনুরোধ পাঠানো হয়েছে!`
              : `Join request sent for code ${pendingCode}!`,
            'success'
          );
          void refreshFromCloud(true);
        }
      });
  }, [session?.user?.id, snapshot.profile, snapshot.group, snapshot.hasPendingJoin, language, refreshFromCloud, showToast]);

  const applyOptimisticState = useCallback((updater: (prev: CloudSnapshotData) => CloudSnapshotData) => {
    setSnapshot((prev) => {
      const next = updater(prev);
      void kvSet(CACHE_KEY, next);
      return next;
    });
  }, []);

  const handleLogout = useCallback(async () => {
    await signOutCloud();
    await clearAllOfflineData();
    fingerprintRef.current = null;
    lastPushedPctRef.current = '';
    setSnapshot(EMPTY_SNAPSHOT);
    setRoute('today');
    setIsPasswordRecovery(false);
  }, []);

  const todayIso = todayLocalIso();

  const rolledUpGoals = useMemo(
    () => computeRolledUpGoals(snapshot.goals, snapshot.progressLogs, todayIso),
    [snapshot.goals, snapshot.progressLogs, todayIso]
  );

  const effectiveStart = useMemo(
    () => effectiveScoringStartDate(snapshot.profile, todayIso),
    [snapshot.profile, todayIso]
  );

  const todayTimeLog = useMemo(
    () => snapshot.timeLogs.find((t) => t.dateIso === todayIso) ?? null,
    [snapshot.timeLogs, todayIso]
  );

  const todaySummary = useMemo(() => {
    const activeWeeklies = rolledUpGoals.filter((g) => g.horizon === 'WEEKLY');
    const parentIds = new Set(rolledUpGoals.map((g) => g.parentGoalId).filter(Boolean) as string[]);
    const standalones = rolledUpGoals.filter(
      (g) => (g.horizon === 'MONTHLY' || g.horizon === 'QUARTERLY') && g.parentGoalId === null && !parentIds.has(g.id)
    );
    const scoringGoals = [...activeWeeklies, ...standalones];
    return evaluateGoalFlowProgress(scoringGoals, snapshot.habits, todayTimeLog, todayIso, effectiveStart, false);
  }, [rolledUpGoals, snapshot.habits, todayTimeLog, todayIso, effectiveStart]);

  const monthlyReportSummary = useMemo(
    () => evaluateMonthlyMemberReport(rolledUpGoals, snapshot.progressLogs, snapshot.habits, todayIso, effectiveStart),
    [rolledUpGoals, snapshot.progressLogs, snapshot.habits, todayIso, effectiveStart]
  );

  // Sync calculated percentages silently to group_members when online
  useEffect(() => {
    const gid = snapshot.group?.id;
    const uid = session?.user?.id;
    if (!gid || !uid || !isOnline) return;
    const w = Math.round(todaySummary.overallPercent);
    const m = Math.round(monthlyReportSummary.overallPercent);
    const g = Math.round(monthlyReportSummary.goalScore.weightedPercent);
    const h = Math.round(monthlyReportSummary.habitScore.weightedPercent);
    const key = `${gid}:${w}:${m}:${g}:${h}`;
    if (key === lastPushedPctRef.current) return;
    lastPushedPctRef.current = key;
    const timer = window.setTimeout(() => {
      syncMyProgressPercentages(gid, w, m, g, h).catch(() => {});
    }, 1200);
    return () => window.clearTimeout(timer);
  }, [
    snapshot.group?.id,
    session?.user?.id,
    isOnline,
    todaySummary.overallPercent,
    monthlyReportSummary.overallPercent,
    monthlyReportSummary.goalScore.weightedPercent,
    monthlyReportSummary.habitScore.weightedPercent,
  ]);

  const isSuperAdmin = Boolean(snapshot.profile?.isSuperAdmin);
  const isManager = isUserGroupManager(snapshot.group, session?.user?.id, isSuperAdmin);

  const value: AppContextValue = {
    session,
    authReady,
    isPasswordRecovery,
    clearPasswordRecovery: () => {
      setIsPasswordRecovery(false);
      if (window.location.pathname === '/reset-password' || window.location.pathname === '/auth-callback') {
        window.history.replaceState({}, '', '/');
      }
    },
    language,
    setLanguage,
    route,
    setRoute,
    isOnline,
    isSyncing,
    profile: snapshot.profile,
    group: snapshot.group,
    hasPendingJoin: snapshot.hasPendingJoin,
    isManager,
    isSuperAdmin,
    goals: rolledUpGoals,
    archivedGoals: snapshot.archivedGoals,
    progressLogs: snapshot.progressLogs,
    scheduleSlots: snapshot.scheduleSlots,
    habits: snapshot.habits,
    dailyTasks: snapshot.dailyTasks,
    timeLogs: snapshot.timeLogs,
    deletionRequests: snapshot.deletionRequests,
    weeklySubmissions: snapshot.weeklySubmissions,
    fundEntries: snapshot.fundEntries,
    sadaqahDisbursements: snapshot.sadaqahDisbursements,
    incomingInvitations: snapshot.incomingInvitations,
    sentInvitations: snapshot.sentInvitations,
    incomingRestoreRequests: snapshot.incomingRestoreRequests,
    sentRestoreRequests: snapshot.sentRestoreRequests,
    memberIncomes: snapshot.memberIncomes,
    todaySummary,
    monthlyReportSummary,
    toasts,
    showToast,
    dismissToast,
    refreshFromCloud,
    applyOptimisticState,
    handleLogout,
  };

  return <AppContext.Provider value={value}>{children}</AppContext.Provider>;
}

export function useApp(): AppContextValue {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useApp must be used inside AppProvider');
  return ctx;
}
