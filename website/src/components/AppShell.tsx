import React, { useMemo, useState } from 'react';
import {
  CalendarCheck2,
  CheckCircle2,
  Crown,
  Globe,
  LogOut,
  PiggyBank,
  RefreshCw,
  Share,
  Shield,
  Target,
  Users,
  WifiOff,
  X,
} from 'lucide-react';
import { scheduleBadgeLabel } from '../domain';
import { useT } from '../i18n/useT';
import { useApp, type AppRoute } from '../state/AppContext';
import { ConfirmDialog } from './ConfirmDialog';

interface NavItem {
  id: AppRoute;
  labelBn: string;
  labelEn: string;
  icon: React.ComponentType<{ className?: string }>;
}

const PRIMARY_NAV: NavItem[] = [
  { id: 'today', labelBn: 'আজকে', labelEn: 'Today', icon: CalendarCheck2 },
  { id: 'goals', labelBn: 'গোল', labelEn: 'Goals', icon: Target },
  { id: 'habits', labelBn: 'অভ্যাস', labelEn: 'Habits', icon: CheckCircle2 },
  { id: 'group', labelBn: 'গ্রুপ', labelEn: 'Group', icon: Users },
  { id: 'fund', labelBn: 'ফান্ড', labelEn: 'Fund', icon: PiggyBank },
];

export function AppShell({ children }: { children: React.ReactNode }) {
  const {
    profile,
    route,
    setRoute,
    language,
    setLanguage,
    isManager,
    isSuperAdmin,
    isOnline,
    isSyncing,
    refreshFromCloud,
    handleLogout,
    incomingInvitations,
    incomingRestoreRequests,
  } = useApp();
  const { t, isBn } = useT();
  const [logoutOpen, setLogoutOpen] = useState(false);
  const [iosBannerDismissed, setIosBannerDismissed] = useState(
    () => localStorage.getItem('goalflow_ios_tip_dismissed') === '1'
  );

  const showIosTip = useMemo(() => {
    if (iosBannerDismissed) return false;
    const ua = navigator.userAgent || '';
    const isIos = /iPad|iPhone|iPod/.test(ua);
    const isStandalone =
      window.matchMedia('(display-mode: standalone)').matches ||
      Boolean((navigator as { standalone?: boolean }).standalone);
    return isIos && !isStandalone;
  }, [iosBannerDismissed]);

  const scheduleText = scheduleBadgeLabel(profile, language);
  const alertCount = incomingInvitations.length + incomingRestoreRequests.length;

  const secondaryNav: NavItem[] = [
    ...(isManager
      ? [{ id: 'manager' as AppRoute, labelBn: 'ম্যানেজার কনসোল', labelEn: 'Manager Console', icon: Shield }]
      : []),
    ...(isSuperAdmin
      ? [{ id: 'superadmin' as AppRoute, labelBn: 'সুপার অ্যাডমিন', labelEn: 'Super Admin', icon: Crown }]
      : []),
  ];

  const dismissIosTip = () => {
    setIosBannerDismissed(true);
    localStorage.setItem('goalflow_ios_tip_dismissed', '1');
  };

  return (
    <div className="min-h-screen flex bg-[#F2FAF7] text-[#181C1A]">
      {/* Desktop & Tablet Sidebar */}
      <aside className="hidden md:flex md:flex-col md:w-20 lg:w-64 shrink-0 sticky top-0 h-screen bg-white border-r border-[#DCE9E3] z-30">
        <div className="flex items-center gap-3 px-4 lg:px-5 h-16 border-b border-[#E8F3EE]">
          <div className="w-10 h-10 rounded-2xl bg-gradient-to-br from-[#0B6B53] to-[#074E3C] flex items-center justify-center text-white shadow-sm shrink-0">
            <Target className="w-5 h-5" />
          </div>
          <div className="hidden lg:block min-w-0">
            <div className="font-extrabold text-base text-[#074E3C] tracking-tight leading-none">GoalFlow</div>
            <div className="text-[11px] text-[#5C6460] mt-0.5 truncate">Accountability OS</div>
          </div>
        </div>

        {/* Profile chip on Desktop */}
        <div className="hidden lg:block px-4 py-3.5 border-b border-[#E8F3EE]">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-full bg-[#E5F4EE] text-[#074E3C] font-bold text-xs flex items-center justify-center shrink-0">
              {profile?.avatarInitials || 'GF'}
            </div>
            <div className="min-w-0 flex-1">
              <div className="text-sm font-bold text-[#181C1A] truncate">{profile?.fullName || 'GoalFlow'}</div>
              <div className="text-[11px] text-[#0B6B53] font-semibold truncate">{scheduleText}</div>
            </div>
          </div>
        </div>

        <nav className="flex-1 overflow-y-auto px-2 lg:px-3 py-4 space-y-1">
          {PRIMARY_NAV.map((item) => {
            const active = route === item.id;
            const Icon = item.icon;
            const showDot =
              (item.id === 'group' && incomingInvitations.length > 0) ||
              (item.id === 'goals' && incomingRestoreRequests.length > 0);
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setRoute(item.id)}
                title={isBn ? item.labelBn : item.labelEn}
                className={`w-full flex items-center justify-center lg:justify-start gap-3 px-3 py-2.5 rounded-xl text-sm font-semibold transition-colors relative cursor-pointer ${
                  active
                    ? 'bg-[#E5F4EE] text-[#074E3C]'
                    : 'text-[#5C6460] hover:bg-[#F2FAF7] hover:text-[#181C1A]'
                }`}
              >
                <Icon className="w-5 h-5 shrink-0" />
                <span className="hidden lg:inline truncate">{isBn ? item.labelBn : item.labelEn}</span>
                {showDot && <span className="absolute top-2 right-2 w-2 h-2 rounded-full bg-[#C8922A]" />}
              </button>
            );
          })}

          {secondaryNav.length > 0 && (
            <>
              <div className="my-3 border-t border-[#E8F3EE]" />
              {secondaryNav.map((item) => {
                const active = route === item.id;
                const Icon = item.icon;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setRoute(item.id)}
                    title={isBn ? item.labelBn : item.labelEn}
                    className={`w-full flex items-center justify-center lg:justify-start gap-3 px-3 py-2.5 rounded-xl text-sm font-semibold transition-colors cursor-pointer ${
                      active
                        ? 'bg-[#0B6B53] text-white'
                        : 'text-[#0B6B53] hover:bg-[#E5F4EE]'
                    }`}
                  >
                    <Icon className="w-5 h-5 shrink-0" />
                    <span className="hidden lg:inline truncate">{isBn ? item.labelBn : item.labelEn}</span>
                  </button>
                );
              })}
            </>
          )}
        </nav>

        <div className="p-2 lg:p-3 border-t border-[#E8F3EE] space-y-1.5">
          <button
            type="button"
            onClick={() => refreshFromCloud(true)}
            disabled={!isOnline || isSyncing}
            className="w-full flex items-center justify-center lg:justify-start gap-3 px-3 py-2 rounded-xl text-xs font-semibold text-[#5C6460] hover:bg-[#F2FAF7] transition-colors cursor-pointer disabled:opacity-50"
            title={t('ক্লাউড রিফ্রেশ', 'Refresh Sync')}
          >
            {isOnline ? (
              <RefreshCw className={`w-4 h-4 shrink-0 ${isSyncing ? 'animate-spin text-[#0B6B53]' : ''}`} />
            ) : (
              <WifiOff className="w-4 h-4 shrink-0 text-[#B91C1C]" />
            )}
            <span className="hidden lg:inline truncate">
              {!isOnline
                ? t('অফলাইন মোড', 'Offline Mode')
                : isSyncing
                ? t('সিঙ্ক হচ্ছে...', 'Syncing...')
                : t('রিফ্রেশ করুন', 'Sync Now')}
            </span>
          </button>

          <button
            type="button"
            onClick={() => setLanguage(isBn ? 'en' : 'bn')}
            className="w-full flex items-center justify-center lg:justify-start gap-3 px-3 py-2 rounded-xl text-xs font-semibold text-[#5C6460] hover:bg-[#F2FAF7] transition-colors cursor-pointer"
          >
            <Globe className="w-4 h-4 shrink-0" />
            <span className="hidden lg:inline">{isBn ? 'Switch to English' : 'বাংলায় দেখুন'}</span>
          </button>

          <button
            type="button"
            onClick={() => setLogoutOpen(true)}
            className="w-full flex items-center justify-center lg:justify-start gap-3 px-3 py-2 rounded-xl text-xs font-semibold text-[#B91C1C] hover:bg-[#FEE2E2] transition-colors cursor-pointer"
          >
            <LogOut className="w-4 h-4 shrink-0" />
            <span className="hidden lg:inline">{t('লগআউট', 'Log Out')}</span>
          </button>
        </div>
      </aside>

      {/* Main content area */}
      <div className="flex-1 min-w-0 flex flex-col">
        {/* Mobile Top Bar */}
        <header className="md:hidden sticky top-0 z-20 bg-[#F2FAF7]/95 backdrop-blur-md border-b border-[#DCE9E3] pt-safe">
          <div className="flex items-center justify-between gap-2 px-4 h-14">
            <div className="flex items-center gap-2 min-w-0">
              <div className="w-8 h-8 rounded-xl bg-gradient-to-br from-[#0B6B53] to-[#074E3C] flex items-center justify-center text-white shrink-0">
                <Target className="w-4 h-4" />
              </div>
              <div className="min-w-0">
                <div className="font-extrabold text-base text-[#074E3C] leading-none truncate">GoalFlow</div>
                <div className="text-[10.5px] font-semibold text-[#0B6B53] truncate mt-0.5">{scheduleText}</div>
              </div>
            </div>
            <div className="flex items-center gap-1 shrink-0">
              {!isOnline && (
                <span className="inline-flex items-center gap-1 px-2 py-1 rounded-full bg-[#FEE2E2] text-[#B91C1C] text-[10px] font-bold">
                  <WifiOff className="w-3 h-3" />
                </span>
              )}
              <button
                type="button"
                onClick={() => refreshFromCloud(true)}
                className="p-2 rounded-full text-[#5C6460] hover:bg-[#E5F4EE] cursor-pointer"
                aria-label="Sync"
              >
                <RefreshCw className={`w-4 h-4 ${isSyncing ? 'animate-spin text-[#0B6B53]' : ''}`} />
              </button>
              <button
                type="button"
                onClick={() => setLanguage(isBn ? 'en' : 'bn')}
                className="px-2.5 py-1 rounded-full bg-white border border-[#DCE9E3] text-[11px] font-bold text-[#074E3C] cursor-pointer"
              >
                {isBn ? 'EN' : 'বাং'}
              </button>
              <button
                type="button"
                onClick={() => setLogoutOpen(true)}
                className="p-2 rounded-full text-[#B91C1C] hover:bg-[#FEE2E2] cursor-pointer"
                aria-label="Logout"
              >
                <LogOut className="w-4 h-4" />
              </button>
            </div>
          </div>
        </header>

        {/* Subtle iOS Safari Add-to-Home-Screen tip */}
        {showIosTip && (
          <div className="mx-4 mt-3 md:mx-6 flex items-center gap-2.5 px-3.5 py-2.5 rounded-2xl bg-[#E5F4EE] border border-[#0B6B53]/20 text-xs text-[#074E3C]">
            <Share className="w-4 h-4 shrink-0" />
            <span className="flex-1 leading-snug">
              {t(
                'iPhone-এ অ্যাপের মতো ব্যবহার করতে নিচে Share → "Add to Home Screen" চাপুন।',
                'Tap Share → "Add to Home Screen" in Safari to install GoalFlow on your iPhone.'
              )}
            </span>
            <button type="button" onClick={dismissIosTip} className="p-1 cursor-pointer" aria-label="Dismiss tip">
              <X className="w-3.5 h-3.5" />
            </button>
          </div>
        )}

        {/* Offline Banner */}
        {!isOnline && (
          <div className="mx-4 mt-3 md:mx-6 lg:mx-8 flex items-center gap-2 px-3.5 py-2 rounded-xl bg-[#FEE2E2] border border-[#B91C1C]/20 text-xs font-semibold text-[#B91C1C]">
            <WifiOff className="w-4 h-4 shrink-0" />
            <span>
              {t(
                'আপনি অফলাইনে আছেন — সংরক্ষিত ডেটা দেখানো হচ্ছে। ইন্টারনেট ফিরলেই অটো-সিঙ্ক হবে।',
                'You are offline — showing cached data. Sync will resume when reconnected.'
              )}
            </span>
          </div>
        )}

        {/* Page body */}
        <main className="flex-1 w-full max-w-6xl mx-auto px-4 md:px-6 lg:px-8 pt-4 pb-24 md:py-6">
          {children}
        </main>
      </div>

      {/* Mobile Bottom 5-Tab Navigation Bar */}
      <nav className="md:hidden fixed bottom-0 left-0 right-0 z-30 bg-white/95 backdrop-blur-md border-t border-[#DCE9E3] pb-safe">
        <div className="grid grid-cols-5 h-16 px-1">
          {PRIMARY_NAV.map((item) => {
            const active = route === item.id;
            const Icon = item.icon;
            const showDot =
              (item.id === 'group' && incomingInvitations.length > 0) ||
              (item.id === 'goals' && incomingRestoreRequests.length > 0) ||
              (item.id === 'group' && alertCount > 0 && isManager);
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => setRoute(item.id)}
                className="flex flex-col items-center justify-center gap-0.5 relative cursor-pointer"
              >
                <div
                  className={`px-3.5 py-1 rounded-full transition-colors ${
                    active ? 'bg-[#E5F4EE] text-[#074E3C]' : 'text-[#5C6460]'
                  }`}
                >
                  <Icon className="w-5 h-5" />
                </div>
                <span
                  className={`text-[10.5px] leading-tight ${
                    active ? 'font-bold text-[#074E3C]' : 'font-medium text-[#5C6460]'
                  }`}
                >
                  {isBn ? item.labelBn : item.labelEn}
                </span>
                {showDot && <span className="absolute top-1.5 right-4 w-2 h-2 rounded-full bg-[#C8922A]" />}
              </button>
            );
          })}
        </div>
      </nav>

      <ConfirmDialog
        open={logoutOpen}
        onClose={() => setLogoutOpen(false)}
        onConfirm={async () => {
          setLogoutOpen(false);
          await handleLogout();
        }}
        title={t('লগআউট করবেন?', 'Log Out?')}
        message={t(
          'আপনি কি নিশ্চিত যে আপনার GoalFlow অ্যাকাউন্ট থেকে লগআউট করতে চান?',
          'Are you sure you want to log out of your GoalFlow account?'
        )}
        confirmLabel={t('হ্যাঁ, লগআউট', 'Yes, Log Out')}
        cancelLabel={t('না, থাকুন', 'Cancel')}
        destructive
      />
    </div>
  );
}
