import React, { useCallback, useEffect, useState } from 'react';
import { Lock, RefreshCw, RotateCcw, Wallet } from 'lucide-react';
import {
  formatBdt,
  formatDateLabel,
  formatGoalNumber,
  formatGoalPercent,
  formatMonthYearLabel,
  todayLocalIso,
  type GroupMember,
  type MemberInspectionSnapshot,
} from '../../domain';
import { CircularThresholdGauge } from '../../components/CircularThresholdGauge';
import { Modal } from '../../components/Modal';
import { mapUserFacingError } from '../../data/errorMapper';
import { inspectMemberProgress, requestGoalRestore } from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';

interface Props {
  member: GroupMember | null;
  onClose: () => void;
}

export function MemberProgressModal({ member, onClose }: Props) {
  const { group, profile, isManager, sentRestoreRequests, memberIncomes, language, showToast, refreshFromCloud } = useApp();
  const { t, isBn } = useT();
  const [snap, setSnap] = useState<MemberInspectionSnapshot | null>(null);
  const [loading, setLoading] = useState(false);
  const [tab, setTab] = useState<'active' | 'history'>('active');
  const [undoGoalId, setUndoGoalId] = useState<string | null>(null);
  const [undoReason, setUndoReason] = useState('');

  const load = useCallback(async () => {
    if (!member || !group || !profile) return;
    setLoading(true);
    try {
      const res = await inspectMemberProgress(
        member,
        group,
        profile.id,
        isManager,
        sentRestoreRequests,
        memberIncomes
      );
      setSnap(res);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    } finally {
      setLoading(false);
    }
  }, [member, group, profile, isManager, sentRestoreRequests, memberIncomes, language, showToast]);

  useEffect(() => {
    if (member) {
      setTab('active');
      void load();
    } else {
      setSnap(null);
    }
  }, [member, load]);

  const handleSendUndo = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!undoGoalId || !group) return;
    try {
      await requestGoalRestore(group.id, undoGoalId, undoReason);
      showToast(t('পুনরুদ্ধার (Undo) অনুরোধ সদস্যের কাছে পাঠানো হয়েছে!', 'Undo restore request sent to member!'), 'success');
      setUndoGoalId(null);
      setUndoReason('');
      await refreshFromCloud(true);
      await load();
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const monthLabel = formatMonthYearLabel(todayLocalIso(), isBn);
  const report = snap?.monthlyReport;
  const overall = Math.round(report?.overallPercent ?? member?.currentMonthCompletionPercent ?? 0);
  const goalPct = Math.round(report?.goalScore.weightedPercent ?? member?.goalCompletionPercent ?? 0);
  const habitPct = Math.round(report?.habitScore.weightedPercent ?? member?.habitCompletionPercent ?? 0);

  return (
    <Modal
      open={Boolean(member)}
      onClose={onClose}
      title={member?.fullName ?? ''}
      subtitle={`${monthLabel} • ${t('মাসিক প্রোফাইল রিপোর্ট', 'Calendar-Month Profile Report')}`}
      maxWidth="max-w-2xl"
    >
      <div className="space-y-4">
        {/* Refresh & Income header */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-3">
            <CircularThresholdGauge percent={overall} size={80} strokeWidth={8} darkSurface={false} showSubLabel={false} />
            <div className="space-y-1">
              <div className="text-sm font-extrabold text-[#181C1A]">
                {t('মোট', 'Overall')}: {overall}%
              </div>
              <div className="flex flex-wrap gap-1.5 text-xs font-bold">
                <span className="px-2.5 py-0.5 rounded-full bg-[#E5F4EE] text-[#074E3C]">
                  {t('গোল', 'Goal')}: {goalPct}%
                </span>
                <span className="px-2.5 py-0.5 rounded-full bg-[#F7EDDA] text-[#8F6515]">
                  {t('অভ্যাস', 'Habit')}: {habitPct}%
                </span>
              </div>
              {snap?.visibleMonthlyIncomeBdt !== null && snap?.visibleMonthlyIncomeBdt !== undefined && (
                <div className="inline-flex items-center gap-1 text-xs font-bold text-[#0B6B53]">
                  <Wallet className="w-3.5 h-3.5" />
                  {t('বর্তমান মাসিক আয়', 'Monthly Income')}: {formatBdt(snap.visibleMonthlyIncomeBdt, isBn)}
                </div>
              )}
            </div>
          </div>
          <button
            type="button"
            onClick={load}
            disabled={loading}
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-[#E8F3EE] text-[#074E3C] text-xs font-bold hover:bg-[#DCE9E3] cursor-pointer disabled:opacity-50"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${loading ? 'animate-spin' : ''}`} />
            {t('রিফ্রেশ', 'Refresh')}
          </button>
        </div>

        {loading && !snap ? (
          <div className="py-10 text-center text-sm text-[#5C6460]">
            {t('লোড হচ্ছে...', 'Loading member report...')}
          </div>
        ) : snap && !snap.canViewProgress ? (
          <div className="p-6 rounded-2xl bg-[#F2FAF7] border border-[#DCE9E3] text-center space-y-2">
            <Lock className="w-7 h-7 mx-auto text-[#5C6460]" />
            <div className="font-bold text-sm text-[#181C1A]">
              {t('গোল ও অভ্যাস লক করা আছে', 'Goals & Habits are Locked')}
            </div>
            <p className="text-xs text-[#5C6460]">
              {t(
                'গ্রুপ সেটিংসে "সবার গোল ও অভ্যাস দেখা" বন্ধ থাকলে ম্যানেজারসহ কেউই অন্য সদস্যের গোল/অভ্যাস দেখতে পারবে না।',
                'When Shared Goals & Habits visibility is OFF, nobody (including Managers) can inspect other members.'
              )}
            </p>
          </div>
        ) : snap ? (
          <div className="space-y-4">
            {snap.canViewHistory && (
              <div className="grid grid-cols-2 p-1 rounded-xl bg-[#E8F3EE]">
                <button
                  type="button"
                  onClick={() => setTab('active')}
                  className={`py-2 rounded-lg text-xs font-bold cursor-pointer ${
                    tab === 'active' ? 'bg-[#0B6B53] text-white' : 'text-[#5C6460]'
                  }`}
                >
                  {t(`বর্তমান গোল ও অভ্যাস (${snap.goals.length})`, `Active (${snap.goals.length})`)}
                </button>
                <button
                  type="button"
                  onClick={() => setTab('history')}
                  className={`py-2 rounded-lg text-xs font-bold cursor-pointer ${
                    tab === 'history' ? 'bg-[#0B6B53] text-white' : 'text-[#5C6460]'
                  }`}
                >
                  {t(`পূর্বের গোল / History (${snap.archivedGoals.length})`, `History (${snap.archivedGoals.length})`)}
                </button>
              </div>
            )}

            {tab === 'active' ? (
              <div className="space-y-4">
                <div>
                  <h4 className="text-xs font-extrabold text-[#5C6460] uppercase mb-2">
                    {t('বর্তমান গোলসমূহ', 'Active Goals')} ({snap.goals.length})
                  </h4>
                  {snap.goals.length === 0 ? (
                    <p className="text-xs text-[#5C6460] bg-[#F2FAF7] rounded-xl p-4 text-center">
                      {t('কোনো সক্রিয় গোল নেই।', 'No active goals.')}
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {snap.goals.map((g) => (
                        <div key={g.id} className="p-3 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] flex items-center justify-between gap-2">
                          <div className="min-w-0">
                            <div className="text-sm font-bold text-[#181C1A] truncate">{g.title}</div>
                            <div className="text-[11px] text-[#5C6460]">
                              {g.horizon} • {g.startDateIso ? formatDateLabel(g.startDateIso, isBn) : ''}
                            </div>
                          </div>
                          <div className="text-right shrink-0">
                            <div className="text-xs font-extrabold text-[#0B6B53]">{formatGoalPercent(g)}</div>
                            <div className="text-[11px] text-[#5C6460]">
                              {formatGoalNumber(g.currentValue)}/{formatGoalNumber(g.targetValue)} {g.unit}
                            </div>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>

                <div>
                  <h4 className="text-xs font-extrabold text-[#5C6460] uppercase mb-2">
                    {t('অভ্যাসসমূহ', 'Habits')} ({snap.habits.length})
                  </h4>
                  {snap.habits.length === 0 ? (
                    <p className="text-xs text-[#5C6460] bg-[#F2FAF7] rounded-xl p-4 text-center">
                      {t('কোনো অভ্যাস নেই।', 'No habits.')}
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {snap.habits.map((h) => (
                        <div key={h.id} className="p-3 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] flex items-center justify-between gap-2">
                          <div className="text-sm font-bold text-[#181C1A] truncate">{h.title}</div>
                          <span className="text-xs font-semibold text-[#074E3C] shrink-0">
                            🔥 {h.currentStreakDays}
                          </span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            ) : (
              <div className="space-y-2.5">
                {snap.archivedGoals.length === 0 ? (
                  <p className="text-xs text-[#5C6460] bg-[#F2FAF7] rounded-xl p-6 text-center">
                    {t('আর্কাইভ করা কোনো পূর্বের গোল নেই।', 'No archived goals in History.')}
                  </p>
                ) : (
                  snap.archivedGoals.map((g) => {
                    const isPending = snap.pendingRestoreGoalIds.includes(g.id);
                    return (
                      <div key={g.id} className="p-3.5 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] flex items-center justify-between gap-3">
                        <div className="min-w-0">
                          <div className="text-sm font-bold text-[#181C1A] truncate">{g.title}</div>
                          <div className="text-[11px] text-[#5C6460]">
                            {g.horizon} {g.deleteReason ? `• ${g.deleteReason}` : ''}
                          </div>
                        </div>
                        {snap.canRequestUndo && (
                          <button
                            type="button"
                            disabled={isPending}
                            onClick={() => {
                              setUndoGoalId(g.id);
                              setUndoReason('');
                            }}
                            className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-[#E5F4EE] text-[#074E3C] text-xs font-bold cursor-pointer disabled:opacity-50 shrink-0"
                          >
                            <RotateCcw className="w-3.5 h-3.5" />
                            {isPending ? t('অপেক্ষমাণ', 'Pending') : t('Undo', 'Undo')}
                          </button>
                        )}
                      </div>
                    );
                  })
                )}

                {undoGoalId && (
                  <form onSubmit={handleSendUndo} className="p-3.5 rounded-xl bg-[#F7EDDA] border border-[#C8922A]/40 space-y-2.5">
                    <div className="text-xs font-bold text-[#8F6515]">
                      {t('Undo (পুনরুদ্ধার) অনুরোধের কারণ লিখুন (ঐচ্ছিক):', 'Reason for restore request (optional):')}
                    </div>
                    <input
                      type="text"
                      value={undoReason}
                      onChange={(e) => setUndoReason(e.target.value)}
                      className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm"
                    />
                    <div className="flex justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => setUndoGoalId(null)}
                        className="px-3 py-1.5 rounded-lg bg-white text-xs font-bold text-[#5C6460] cursor-pointer"
                      >
                        {t('বাতিল', 'Cancel')}
                      </button>
                      <button
                        type="submit"
                        className="px-3 py-1.5 rounded-lg bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
                      >
                        {t('অনুরোধ পাঠান', 'Send Request')}
                      </button>
                    </div>
                  </form>
                )}
              </div>
            )}
          </div>
        ) : null}
      </div>
    </Modal>
  );
}
