import React, { useMemo, useState } from 'react';
import { Calendar, Check, History, Pencil, Plus, RotateCcw, Trash2, X } from 'lucide-react';
import {
  buildGoalSevenDayInputSlots,
  computeCascadeDates,
  evaluateGoalScore,
  formatDateLabel,
  formatGoalNumber,
  formatGoalPercent,
  getLifePriorityMeta,
  isFeatureUnlocked,
  LIFE_PRIORITIES,
  parseDecimalInput,
  propagateCascadeGoalEdit,
  resolveActiveWeeklyPlan,
  scheduleBadgeLabel,
  toBanglaDigits,
  todayLocalIso,
  validateGoalLogDateWindow,
  validateWeeklyGoalDayAllocation,
  type DailyProgressLog,
  type DeletionRequest,
  type GoalCreationScope,
  type GoalHorizon,
  type GoalPriorityRank,
  type LifePriority,
  type NextWeekGoalPrompt,
  type SmartGoal,
} from '../../domain';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { Modal } from '../../components/Modal';
import { generateUuid } from '../../data/mappers';
import { mapUserFacingError } from '../../data/errorMapper';
import {
  deleteProgressLogsForGoalDate,
  respondToGoalRestoreRequest,
  selfDeleteUnlockedItem,
  updateMyProgramSchedule,
  upsertDeletionRequest,
  upsertGoals,
  upsertProgressLogs,
} from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';
import { GoalFormModal } from './GoalFormModal';
import { TrialScheduleModal } from './TrialScheduleModal';

const HORIZON_TABS: { key: GoalHorizon; bn: string; en: string }[] = [
  { key: 'SIX_MONTH', bn: '৬ মাস', en: '6 Month' },
  { key: 'QUARTERLY', bn: 'কোয়ার্টার', en: 'Quarter' },
  { key: 'MONTHLY', bn: 'মাসিক', en: 'Monthly' },
  { key: 'WEEKLY', bn: 'সাপ্তাহিক', en: 'Weekly' },
];

export function GoalsPage() {
  const {
    profile,
    group,
    goals,
    progressLogs,
    incomingRestoreRequests,
    language,
    applyOptimisticState,
    showToast,
    refreshFromCloud,
  } = useApp();
  const { t, isBn } = useT();

  const todayIso = todayLocalIso();
  const [horizonTab, setHorizonTab] = useState<GoalHorizon>('WEEKLY');
  const [sectorFilter, setSectorFilter] = useState<LifePriority | 'ALL'>('ALL');
  const [formOpen, setFormOpen] = useState(false);
  const [editingGoal, setEditingGoal] = useState<SmartGoal | null>(null);
  const [trialModalOpen, setTrialModalOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<SmartGoal | null>(null);
  const [historyGoal, setHistoryGoal] = useState<SmartGoal | null>(null);

  const [dayLogCtx, setDayLogCtx] = useState<{ goal: SmartGoal; dateIso: string } | null>(null);
  const [dayUnitsInput, setDayUnitsInput] = useState('');
  const [dayNoteInput, setDayNoteInput] = useState('');

  const [nextWeekCtx, setNextWeekCtx] = useState<NextWeekGoalPrompt | null>(null);
  const [nextWeekTarget, setNextWeekTarget] = useState('');

  const myMember = group?.members.find((m) => m.userId === profile?.id) ?? null;
  const selfDeleteUnlocked = isFeatureUnlocked('SELF_EDIT_DELETE_GOALS_HABITS', group, myMember);

  const sevenDaySlots = useMemo(() => buildGoalSevenDayInputSlots(todayIso), [todayIso]);
  const activePlan = useMemo(() => resolveActiveWeeklyPlan(goals, todayIso), [goals, todayIso]);

  const displayedGoals = useMemo(() => {
    const base = goals.filter((g) => g.horizon === horizonTab);
    return sectorFilter === 'ALL' ? base : base.filter((g) => g.lifePriority === sectorFilter);
  }, [goals, horizonTab, sectorFilter]);

  const scoreSummary = useMemo(
    () => evaluateGoalScore(horizonTab === 'WEEKLY' ? activePlan.scoringGoalsForGoalFlow : displayedGoals),
    [horizonTab, activePlan.scoringGoalsForGoalFlow, displayedGoals]
  );

  const getDayTotal = (goalId: string, dateIso: string) =>
    progressLogs
      .filter((l) => l.weeklyGoalId === goalId && (l.makeupForDateIso || l.logDateIso) === dateIso)
      .reduce((a, l) => a + l.completedUnits, 0);

  const handleCreateGoal = async (payload: {
    scope: GoalCreationScope;
    startDateIso: string;
    title: string;
    lifePriority: LifePriority;
    priorityRank: GoalPriorityRank;
    unit: string;
    sixMonthTarget: number;
    quarterTarget: number;
    monthlyTarget: number;
    weeklyTarget: number;
    whyImportant: string;
  }) => {
    if (!profile) return;
    const dates = computeCascadeDates(payload.startDateIso);
    const created: SmartGoal[] = [];
    const base = {
      userId: profile.id,
      groupId: group?.id ?? null,
      lifePriority: payload.lifePriority,
      priorityRank: payload.priorityRank,
      title: payload.title,
      unit: payload.unit,
      whyImportant: payload.whyImportant,
      currentValue: 0,
      deleteReason: '',
    };

    if (payload.scope === 'FULL_CASCADE') {
      const s6Id = generateUuid();
      const qId = generateUuid();
      const mId = generateUuid();
      const wId = generateUuid();
      created.push(
        {
          ...base,
          id: s6Id,
          parentGoalId: null,
          horizon: 'SIX_MONTH',
          periodLabel: isBn ? '৬ মাস' : '6-Month',
          measurableMetric: `${formatGoalNumber(payload.sixMonthTarget)} ${payload.unit}`,
          targetValue: payload.sixMonthTarget,
          startDateIso: dates.startDateIso,
          dueDateIso: dates.sixMonthDueDateIso,
        },
        {
          ...base,
          id: qId,
          parentGoalId: s6Id,
          horizon: 'QUARTERLY',
          periodLabel: isBn ? '১ম কোয়ার্টার' : 'Quarter 1',
          measurableMetric: `${formatGoalNumber(payload.quarterTarget)} ${payload.unit}`,
          targetValue: payload.quarterTarget,
          startDateIso: dates.startDateIso,
          dueDateIso: dates.quarterlyDueDateIso,
        },
        {
          ...base,
          id: mId,
          parentGoalId: qId,
          horizon: 'MONTHLY',
          periodLabel: isBn ? '১ম মাস' : 'Month 1',
          measurableMetric: `${formatGoalNumber(payload.monthlyTarget)} ${payload.unit}`,
          targetValue: payload.monthlyTarget,
          startDateIso: dates.startDateIso,
          dueDateIso: dates.monthlyDueDateIso,
        },
        {
          ...base,
          id: wId,
          parentGoalId: mId,
          horizon: 'WEEKLY',
          periodLabel: isBn ? dates.initialWeekPeriodLabelBn : dates.initialWeekPeriodLabelEn,
          measurableMetric: `${formatGoalNumber(payload.weeklyTarget)} ${payload.unit}`,
          targetValue: payload.weeklyTarget,
          startDateIso: dates.weeklyStartDateIso,
          dueDateIso: dates.weeklyDueDateIso,
        }
      );
    } else if (payload.scope === 'QUARTERLY_ONLY') {
      created.push({
        ...base,
        id: generateUuid(),
        parentGoalId: null,
        horizon: 'QUARTERLY',
        periodLabel: isBn ? 'কোয়ার্টার (৩ মাস)' : 'Quarterly (3M)',
        measurableMetric: `${formatGoalNumber(payload.quarterTarget)} ${payload.unit}`,
        targetValue: payload.quarterTarget,
        startDateIso: dates.startDateIso,
        dueDateIso: dates.quarterlyDueDateIso,
      });
    } else if (payload.scope === 'MONTHLY_ONLY') {
      created.push({
        ...base,
        id: generateUuid(),
        parentGoalId: null,
        horizon: 'MONTHLY',
        periodLabel: isBn ? 'মাসিক (১ মাস)' : 'Monthly (1M)',
        measurableMetric: `${formatGoalNumber(payload.monthlyTarget)} ${payload.unit}`,
        targetValue: payload.monthlyTarget,
        startDateIso: dates.startDateIso,
        dueDateIso: dates.monthlyDueDateIso,
      });
    } else {
      created.push({
        ...base,
        id: generateUuid(),
        parentGoalId: null,
        horizon: 'WEEKLY',
        periodLabel: isBn ? dates.initialWeekPeriodLabelBn : dates.initialWeekPeriodLabelEn,
        measurableMetric: `${formatGoalNumber(payload.weeklyTarget)} ${payload.unit}`,
        targetValue: payload.weeklyTarget,
        startDateIso: dates.weeklyStartDateIso,
        dueDateIso: dates.weeklyDueDateIso,
      });
    }

    applyOptimisticState((prev) => ({ ...prev, goals: [...prev.goals, ...created] }));
    await upsertGoals(created);
    showToast(t('নতুন গোল সফলভাবে সেট হয়েছে!', 'Goal created successfully!'), 'success');
  };

  const handleEditGoal = async (payload: {
    goalId: string;
    title: string;
    targetValue: number;
    unit: string;
    priorityRank: GoalPriorityRank;
    whyImportant: string;
  }) => {
    const chain = propagateCascadeGoalEdit(
      goals,
      payload.goalId,
      payload.title,
      payload.targetValue,
      payload.unit,
      payload.priorityRank
    ).map((g) => (g.id === payload.goalId ? { ...g, whyImportant: payload.whyImportant } : g));
    if (chain.length === 0) return;

    const byId = new Map(chain.map((g) => [g.id, g]));
    applyOptimisticState((prev) => ({
      ...prev,
      goals: prev.goals.map((g) => byId.get(g.id) ?? g),
    }));
    await upsertGoals(chain);
    showToast(t('গোল আপডেট হয়েছে!', 'Goal updated!'), 'success');
  };

  const openDayLog = (goal: SmartGoal, dateIso: string) => {
    const check = validateGoalLogDateWindow(dateIso, todayIso);
    if (!check.ok) {
      showToast(isBn ? check.messageBn : check.messageEn, 'error');
      return;
    }
    const existing = getDayTotal(goal.id, dateIso);
    setDayLogCtx({ goal, dateIso });
    setDayUnitsInput(existing > 0 ? formatGoalNumber(existing) : '');
    setDayNoteInput('');
  };

  const handleSaveDayLog = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!dayLogCtx || !profile) return;
    const { goal, dateIso } = dayLogCtx;
    const parsed = parseDecimalInput(dayUnitsInput);
    if (parsed === null || parsed < 0) {
      showToast(t('সঠিক সংখ্যা লিখুন (০ বা তার বেশি)।', 'Enter a valid number.'), 'error');
      return;
    }

    const otherDaysTotal =
      goal.horizon === 'WEEKLY'
        ? Math.max(0, goal.currentValue - getDayTotal(goal.id, dateIso))
        : 0;

    if (goal.horizon === 'WEEKLY') {
      const check = validateWeeklyGoalDayAllocation(goal.targetValue, otherDaysTotal, parsed, goal.unit, isBn);
      if (!check.ok) {
        showToast(check.message, 'error');
        return;
      }
      if (check.reachedFullGoal) {
        showToast(t("🎉 You've done your goal! Have a relax ☕", "🎉 You've done your goal! Have a relax ☕"), 'success');
      }
    }

    const filteredLogs = progressLogs.filter(
      (l) => !(l.weeklyGoalId === goal.id && (l.makeupForDateIso || l.logDateIso) === dateIso)
    );
    const newLog: DailyProgressLog | null =
      parsed > 0
        ? {
            id: generateUuid(),
            userId: profile.id,
            groupId: group?.id ?? null,
            scheduleSlotId: null,
            weeklyGoalId: goal.id,
            logDateIso: dateIso,
            makeupForDateIso: null,
            completedUnits: parsed,
            note: dayNoteInput.trim(),
          }
        : null;

    applyOptimisticState((prev) => ({
      ...prev,
      progressLogs: newLog ? [...filteredLogs, newLog] : filteredLogs,
    }));
    setDayLogCtx(null);

    try {
      await deleteProgressLogsForGoalDate(goal.id, dateIso);
      if (newLog) await upsertProgressLogs([newLog]);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleCreateNextWeek = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!nextWeekCtx || !profile) return;
    const val = parseDecimalInput(nextWeekTarget);
    if (!val || val <= 0) {
      showToast(t('সঠিক সাপ্তাহিক লক্ষ্য সংখ্যা দিন।', 'Enter a valid weekly target.'), 'error');
      return;
    }
    const wg: SmartGoal = {
      id: generateUuid(),
      userId: profile.id,
      groupId: group?.id ?? null,
      parentGoalId: nextWeekCtx.monthlyGoal.id,
      horizon: 'WEEKLY',
      lifePriority: nextWeekCtx.monthlyGoal.lifePriority,
      priorityRank: nextWeekCtx.monthlyGoal.priorityRank,
      periodLabel: isBn ? nextWeekCtx.timeline.weekTitleBn : nextWeekCtx.timeline.weekTitleEn,
      title: nextWeekCtx.monthlyGoal.title,
      measurableMetric: `${formatGoalNumber(val)} ${nextWeekCtx.monthlyGoal.unit}`,
      targetValue: val,
      currentValue: 0,
      unit: nextWeekCtx.monthlyGoal.unit,
      startDateIso: nextWeekCtx.timeline.weekStartIso,
      dueDateIso: nextWeekCtx.timeline.weekEndIso,
      whyImportant: nextWeekCtx.monthlyGoal.whyImportant,
      deleteReason: '',
    };
    applyOptimisticState((prev) => ({ ...prev, goals: [...prev.goals, wg] }));
    setNextWeekCtx(null);
    try {
      await upsertGoals([wg]);
      showToast(t('পরবর্তী সপ্তাহের গোল যুক্ত হয়েছে!', 'Next week goal created!'), 'success');
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget || !profile) return;
    const target = deleteTarget;
    setDeleteTarget(null);
    try {
      if (selfDeleteUnlocked || !group) {
        await selfDeleteUnlockedItem('GOAL', target.id);
        // Remove target and descendants from active list into archived list
        const removeIds = new Set<string>([target.id]);
        let added = true;
        while (added) {
          added = false;
          for (const g of goals) {
            if (g.parentGoalId && removeIds.has(g.parentGoalId) && !removeIds.has(g.id)) {
              removeIds.add(g.id);
              added = true;
            }
          }
        }
        applyOptimisticState((prev) => ({
          ...prev,
          goals: prev.goals.filter((g) => !removeIds.has(g.id)),
          archivedGoals: [
            ...prev.archivedGoals,
            ...prev.goals
              .filter((g) => removeIds.has(g.id))
              .map((g) => ({ ...g, deletedAtIso: new Date().toISOString() })),
          ],
        }));
        showToast(t('গোলটি হিস্ট্রিতে আর্কাইভ করা হয়েছে।', 'Goal archived to History.'), 'success');
      } else {
        const req: DeletionRequest = {
          id: generateUuid(),
          groupId: group.id,
          requesterUserId: profile.id,
          requesterName: profile.fullName,
          targetType: 'GOAL',
          targetId: target.id,
          targetTitle: target.title,
          targetMeta: target.horizon,
          reason: '',
          status: 'PENDING',
          createdDateIso: todayIso,
        };
        await upsertDeletionRequest(req);
        showToast(t('ডিলিট অনুমোদনের আবেদন ম্যানেজারের কাছে পাঠানো হয়েছে!', 'Deletion request sent to Manager!'), 'info');
        void refreshFromCloud(true);
      }
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleRestoreRespond = async (requestId: string, accept: boolean) => {
    try {
      await respondToGoalRestoreRequest(requestId, accept);
      showToast(
        accept
          ? t('গোলটি আপনার তালিকায় ফিরিয়ে আনা হয়েছে!', 'Goal restored to your list!')
          : t('অনুরোধ বাতিল করা হয়েছে।', 'Restore request declined.'),
        accept ? 'success' : 'info'
      );
      void refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const goalPct = Math.round(scoreSummary.weightedPercent);

  return (
    <div className="space-y-5">
      {/* Incoming Goal Restore (Undo) Requests Banner */}
      {incomingRestoreRequests.length > 0 && (
        <div className="space-y-2">
          {incomingRestoreRequests.map((req) => (
            <div
              key={req.id}
              className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 rounded-2xl bg-[#F7EDDA] border border-[#C8922A]/40"
            >
              <div className="min-w-0">
                <div className="flex items-center gap-1.5 text-xs font-extrabold text-[#8F6515]">
                  <RotateCcw className="w-4 h-4" />
                  {t('ম্যানেজারের গোল পুনরুদ্ধার (Undo) অনুরোধ', 'Manager Goal Restore Request')}
                </div>
                <div className="text-sm font-bold text-[#181C1A] mt-0.5 truncate">{req.goalTitle}</div>
                <div className="text-xs text-[#5C6460]">
                  {req.requestedByName}
                  {req.reason ? ` — "${req.reason}"` : ''}
                </div>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => handleRestoreRespond(req.id, true)}
                  className="inline-flex items-center gap-1 px-3.5 py-2 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
                >
                  <Check className="w-3.5 h-3.5" />
                  {t('গ্রহণ করুন', 'Accept')}
                </button>
                <button
                  type="button"
                  onClick={() => handleRestoreRespond(req.id, false)}
                  className="inline-flex items-center gap-1 px-3 py-2 rounded-xl bg-white border border-[#DCE9E3] text-[#5C6460] text-xs font-bold cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                  {t('না', 'Decline')}
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-extrabold text-[#181C1A] tracking-tight">
            {t('গোল হায়ারার্কি', 'Goal Hierarchy')}
          </h1>
          <p className="text-xs text-[#5C6460] mt-0.5">
            {t('গোলের ক্ষেত্রে আজসহ পিছনের ৭ দিনের ইনপুট দেওয়া যাবে (সামনের দিন লকড)।', 'Log progress for today + past 6 days (7 days total). Future dates are locked.')}
          </p>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setTrialModalOpen(true)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2.5 rounded-xl bg-white border border-[#DCE9E3] text-[#074E3C] text-xs font-bold hover:bg-[#E5F4EE] cursor-pointer"
          >
            <Calendar className="w-4 h-4" />
            {scheduleBadgeLabel(profile, language)}
          </button>
          <button
            type="button"
            onClick={() => {
              setEditingGoal(null);
              setFormOpen(true);
            }}
            className="inline-flex items-center gap-1.5 px-4 py-2.5 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white text-sm font-bold cursor-pointer"
          >
            <Plus className="w-4 h-4" />
            {t('নতুন গোল', 'New Goal')}
          </button>
        </div>
      </div>

      {/* Horizon Segmented Bar */}
      <div className="grid grid-cols-4 p-1 rounded-2xl bg-[#E8F3EE] max-w-xl">
        {HORIZON_TABS.map((ht) => (
          <button
            key={ht.key}
            type="button"
            onClick={() => setHorizonTab(ht.key)}
            className={`py-2 rounded-xl text-xs sm:text-sm font-bold transition-colors cursor-pointer ${
              horizonTab === ht.key ? 'bg-[#0B6B53] text-white shadow-sm' : 'text-[#5C6460]'
            }`}
          >
            {isBn ? ht.bn : ht.en}
          </button>
        ))}
      </div>

      {/* Goal Score Card */}
      <div className={`card-gf p-4 sm:p-5 border-t-4 ${goalPct >= 80 ? 'border-t-[#0B6B53]' : 'border-t-[#B91C1C]'}`}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="text-xs font-bold text-[#5C6460]">
              {t('গোল স্কোর', 'Goal Score')} ({HORIZON_TABS.find((h) => h.key === horizonTab)?.[isBn ? 'bn' : 'en']})
            </div>
            <div className="text-xs text-[#5C6460] mt-1">
              {t('১ম (৭০%)', 'P1 (70%)')}: {Math.round(scoreSummary.primaryPercent)}% ({scoreSummary.primaryCount}/3) •{' '}
              {t('২য় (৩০%)', 'P2 (30%)')}: {Math.round(scoreSummary.secondaryPercent)}% ({scoreSummary.secondaryCount}/3)
            </div>
          </div>
          <span
            className={`px-3.5 py-1.5 rounded-full text-sm font-extrabold ${
              goalPct >= 80 ? 'bg-[#E5F4EE] text-[#074E3C]' : 'bg-[#FEE2E2] text-[#B91C1C]'
            }`}
          >
            {isBn ? `${toBanglaDigits(goalPct)}%` : `${goalPct}%`} •{' '}
            {goalPct >= 80 ? t('লক্ষ্যে', 'On Target') : t('নিচে', 'Below Target')}
          </span>
        </div>
      </div>

      {/* Life Sector Filter Chips */}
      <div className="flex items-center gap-2 overflow-x-auto no-scrollbar pb-1">
        <button
          type="button"
          onClick={() => setSectorFilter('ALL')}
          className={`px-3.5 py-1.5 rounded-full text-xs font-bold border shrink-0 cursor-pointer ${
            sectorFilter === 'ALL'
              ? 'bg-[#F7EDDA] border-[#C8922A] text-[#8F6515]'
              : 'bg-white border-[#DCE9E3] text-[#5C6460]'
          }`}
        >
          {t('সব সেক্টর', 'All Sectors')}
        </button>
        {LIFE_PRIORITIES.map((lp) => (
          <button
            key={lp.key}
            type="button"
            onClick={() => setSectorFilter(lp.key)}
            className={`px-3 py-1.5 rounded-full text-xs font-bold border shrink-0 cursor-pointer ${
              sectorFilter === lp.key
                ? 'bg-[#E5F4EE] border-[#0B6B53] text-[#074E3C]'
                : 'bg-white border-[#DCE9E3] text-[#5C6460]'
            }`}
          >
            {lp.emoji} {isBn ? lp.titleBn : lp.titleEn}
          </button>
        ))}
      </div>

      {/* Next-Week Prompts (if any) */}
      {horizonTab === 'WEEKLY' && activePlan.pendingNextWeekPrompts.length > 0 && (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
          {activePlan.pendingNextWeekPrompts.map((prompt) => (
            <div key={prompt.monthlyGoal.id} className="card-gf p-4 border-l-4 border-l-[#C8922A] space-y-2">
              <div className="text-xs font-bold text-[#8F6515]">
                {t('পরবর্তী সপ্তাহের গোল সেট করুন', 'Set Next Week Goal')}
              </div>
              <div className="font-bold text-sm text-[#181C1A]">{prompt.monthlyGoal.title}</div>
              <div className="text-xs text-[#5C6460]">
                {t(
                  `প্রস্তাবিত: ${formatGoalNumber(prompt.suggestedWeeklyTarget)} ${prompt.monthlyGoal.unit} (বাকি ${formatGoalNumber(prompt.remainingMonthlyTarget)})`,
                  `Suggested: ${formatGoalNumber(prompt.suggestedWeeklyTarget)} ${prompt.monthlyGoal.unit} (Remaining: ${formatGoalNumber(prompt.remainingMonthlyTarget)})`
                )}
              </div>
              <button
                type="button"
                onClick={() => {
                  setNextWeekCtx(prompt);
                  setNextWeekTarget(formatGoalNumber(prompt.suggestedWeeklyTarget));
                }}
                className="px-3.5 py-2 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
              >
                {t('এই সপ্তাহের লক্ষ্য যোগ করুন', 'Add This Week Goal')}
              </button>
            </div>
          ))}
        </div>
      )}

      {/* Goal Cards Grid */}
      {displayedGoals.length === 0 ? (
        <div className="card-gf p-10 text-center space-y-2">
          <p className="text-sm font-bold text-[#181C1A]">
            {t('এই ক্যাটাগরিতে এখনো কোনো গোল নেই।', 'No goals in this view yet.')}
          </p>
          <p className="text-xs text-[#5C6460]">
            {t('উপরের "+ নতুন গোল" বাটনে ক্লিক করে আপনার SMART গোল সেট করুন।', 'Click "+ New Goal" above to create your first SMART goal.')}
          </p>
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {displayedGoals.map((goal) => {
            const lp = getLifePriorityMeta(goal.lifePriority);
            const pct = goal.targetValue > 0 ? Math.min(100, Math.round((goal.currentValue * 100) / goal.targetValue)) : 0;
            const showSevenDayBar =
              goal.horizon === 'WEEKLY' ||
              (goal.horizon === 'MONTHLY' && activePlan.isBufferPeriod);
            const logsCount = progressLogs.filter((l) => l.weeklyGoalId === goal.id).length;

            return (
              <div key={goal.id} className="card-gf p-4 sm:p-5 space-y-3.5 flex flex-col justify-between">
                <div className="space-y-2.5">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span
                        className={`px-2.5 py-0.5 rounded-full text-[10.5px] font-bold ${
                          goal.priorityRank === 'PRIMARY_MUST_DO'
                            ? 'bg-[#F7EDDA] text-[#8F6515]'
                            : 'bg-[#E8F3EE] text-[#5C6460]'
                        }`}
                      >
                        {goal.priorityRank === 'PRIMARY_MUST_DO'
                          ? t('১ম প্রাধান্য', '1st Priority')
                          : t('২য় প্রাধান্য', '2nd Priority')}
                      </span>
                      <span className="px-2.5 py-0.5 rounded-full bg-[#E5F4EE] text-[#074E3C] text-[10.5px] font-semibold">
                        {goal.periodLabel}
                      </span>
                    </div>
                    <div className="flex items-center gap-1 shrink-0">
                      <button
                        type="button"
                        onClick={() => {
                          setEditingGoal(goal);
                          setFormOpen(true);
                        }}
                        className="p-1.5 rounded-lg text-[#5C6460] hover:bg-[#E8F3EE] cursor-pointer"
                        aria-label="Edit goal"
                      >
                        <Pencil className="w-4 h-4" />
                      </button>
                      <button
                        type="button"
                        onClick={() => setDeleteTarget(goal)}
                        className="p-1.5 rounded-lg text-[#5C6460] hover:bg-[#FEE2E2] hover:text-[#B91C1C] cursor-pointer"
                        aria-label="Delete goal"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  </div>

                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <h3 className="font-bold text-base text-[#181C1A] leading-snug">{goal.title}</h3>
                      <div className="text-xs text-[#5C6460] mt-0.5">
                        {lp.emoji} {isBn ? lp.titleBn : lp.titleEn}
                        {goal.startDateIso && goal.dueDateIso && (
                          <span className="ml-2">
                            • {formatDateLabel(goal.startDateIso, isBn)} – {formatDateLabel(goal.dueDateIso, isBn)}
                          </span>
                        )}
                      </div>
                    </div>
                    <div className="text-right shrink-0">
                      <div className={`text-sm font-extrabold ${pct >= 80 ? 'text-[#0B6B53]' : 'text-[#B91C1C]'}`}>
                        {formatGoalNumber(goal.currentValue)} / {formatGoalNumber(goal.targetValue)} {goal.unit}
                      </div>
                      <div className={`text-xs font-bold ${pct >= 80 ? 'text-[#0B6B53]' : 'text-[#B91C1C]'}`}>
                        {formatGoalPercent(goal)}
                      </div>
                    </div>
                  </div>

                  <div className="w-full h-2.5 rounded-full bg-[#E8F3EE] overflow-hidden">
                    <div
                      className={`h-full rounded-full transition-all ${pct >= 80 ? 'bg-[#0B6B53]' : 'bg-[#B91C1C]'}`}
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                </div>

                {/* Always-7-Day Rolling Input Bar [today-6 .. today] */}
                {showSevenDayBar && (
                  <div className="space-y-1.5 pt-1">
                    <div className="grid grid-cols-7 gap-1.5">
                      {sevenDaySlots.map((slot) => {
                        const logged = getDayTotal(goal.id, slot.dateIso);
                        const hasLog = logged > 0;
                        return (
                          <button
                            key={slot.dateIso}
                            type="button"
                            onClick={() => openDayLog(goal, slot.dateIso)}
                            className={`flex flex-col items-center justify-center py-2 px-1 rounded-xl border text-[11px] font-bold transition-colors cursor-pointer ${
                              hasLog
                                ? 'bg-[#0B6B53] border-[#0B6B53] text-white'
                                : slot.isToday
                                ? 'bg-white border-[#0B6B53] border-2 text-[#074E3C]'
                                : slot.isBufferDay
                                ? 'bg-[#F7EDDA]/70 border-[#C8922A]/40 text-[#8F6515]'
                                : 'bg-[#F9FCFB] border-[#DCE9E3] text-[#181C1A] hover:bg-[#E5F4EE]'
                            }`}
                          >
                            <span>{isBn ? slot.shortDayBn : slot.shortDayEn}</span>
                            <span className="text-[10px] opacity-85">
                              {isBn ? slot.dayOfMonthBn : slot.dayOfMonthEn}
                            </span>
                            {hasLog && <span className="text-[9.5px] font-extrabold leading-none mt-0.5">{formatGoalNumber(logged)}</span>}
                          </button>
                        );
                      })}
                    </div>
                    <div className="flex items-center justify-between text-[11px] text-[#5C6460]">
                      <span>{t('বারে ক্লিক করে ডেইলি ইনপুট বা সংশোধন করুন', 'Tap a day to log or edit units')}</span>
                      <button
                        type="button"
                        onClick={() => setHistoryGoal(goal)}
                        className="inline-flex items-center gap-1 text-[#0B6B53] font-bold hover:underline cursor-pointer"
                      >
                        <History className="w-3 h-3" />
                        {t(`হিস্ট্রি (${logsCount})`, `History (${logsCount})`)}
                      </button>
                    </div>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      <GoalFormModal
        open={formOpen}
        onClose={() => setFormOpen(false)}
        existingGoals={goals}
        editingGoal={editingGoal}
        onCreate={handleCreateGoal}
        onEdit={handleEditGoal}
      />

      <TrialScheduleModal
        open={trialModalOpen}
        onClose={() => setTrialModalOpen(false)}
        initialTrialStart={profile?.trialStartDateIso}
        initialTrialEnd={profile?.trialEndDateIso}
        initialProgramStart={profile?.programStartDateIso}
        onSave={async (ts, te, ps) => {
          await updateMyProgramSchedule(ts, te, ps);
          applyOptimisticState((prev) => ({
            ...prev,
            profile: prev.profile
              ? { ...prev.profile, trialStartDateIso: ts, trialEndDateIso: te, programStartDateIso: ps }
              : prev.profile,
          }));
          showToast(t('ট্রায়াল শিডিউল আপডেট হয়েছে!', 'Trial schedule saved!'), 'success');
        }}
      />

      {/* Daily Goal Input Modal */}
      <Modal
        open={Boolean(dayLogCtx)}
        onClose={() => setDayLogCtx(null)}
        title={dayLogCtx?.goal.title ?? ''}
        subtitle={
          dayLogCtx
            ? `${formatDateLabel(dayLogCtx.dateIso, isBn, true)} • ${t('একক', 'Unit')}: ${dayLogCtx.goal.unit}`
            : undefined
        }
        maxWidth="max-w-sm"
      >
        <form onSubmit={handleSaveDayLog} className="space-y-4">
          <input
            type="text"
            inputMode="decimal"
            value={dayUnitsInput}
            onChange={(e) => setDayUnitsInput(e.target.value)}
            placeholder="0"
            className="w-full px-4 py-3 rounded-xl border border-[#DCE9E3] text-xl font-extrabold text-center"
            autoFocus
          />
          <input
            type="text"
            value={dayNoteInput}
            onChange={(e) => setDayNoteInput(e.target.value)}
            placeholder={t('নোট (ঐচ্ছিক)', 'Note (Optional)')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
          />
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => setDayUnitsInput('0')}
              className="px-4 py-2.5 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-bold cursor-pointer"
            >
              {t('ক্লিয়ার (০)', 'Clear (0)')}
            </button>
            <button
              type="submit"
              className="flex-1 py-2.5 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer"
            >
              {t('সেভ করুন', 'Save Progress')}
            </button>
          </div>
        </form>
      </Modal>

      {/* Next Week Prompt Modal */}
      <Modal
        open={Boolean(nextWeekCtx)}
        onClose={() => setNextWeekCtx(null)}
        title={t('পরবর্তী সপ্তাহের লক্ষ্য', 'Set Next Week Target')}
        subtitle={nextWeekCtx?.monthlyGoal.title}
        maxWidth="max-w-sm"
      >
        <form onSubmit={handleCreateNextWeek} className="space-y-4">
          <input
            type="text"
            inputMode="decimal"
            value={nextWeekTarget}
            onChange={(e) => setNextWeekTarget(e.target.value)}
            className="w-full px-4 py-3 rounded-xl border border-[#DCE9E3] text-lg font-bold text-center"
            required
          />
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('সাপ্তাহিক গোল তৈরি করুন', 'Create Weekly Goal')}
          </button>
        </form>
      </Modal>

      {/* Log History Modal */}
      <Modal
        open={Boolean(historyGoal)}
        onClose={() => setHistoryGoal(null)}
        title={t('ইনপুট হিস্ট্রি', 'Progress Log History')}
        subtitle={historyGoal?.title}
      >
        <div className="space-y-2">
          {progressLogs
            .filter((l) => l.weeklyGoalId === historyGoal?.id)
            .sort((a, b) => (a.logDateIso < b.logDateIso ? 1 : -1))
            .map((l) => (
              <div key={l.id} className="flex items-center justify-between p-3 rounded-xl bg-[#F2FAF7] border border-[#DCE9E3] text-sm">
                <div>
                  <div className="font-bold text-[#181C1A]">{formatDateLabel(l.logDateIso, isBn, true)}</div>
                  {l.note && <div className="text-xs text-[#5C6460]">{l.note}</div>}
                </div>
                <span className="font-extrabold text-[#0B6B53]">
                  +{formatGoalNumber(l.completedUnits)} {historyGoal?.unit}
                </span>
              </div>
            ))}
          {progressLogs.filter((l) => l.weeklyGoalId === historyGoal?.id).length === 0 && (
            <p className="text-xs text-[#5C6460] text-center py-6">
              {t('এখনো কোনো ইনপুট রেকর্ড নেই।', 'No progress logs yet.')}
            </p>
          )}
        </div>
      </Modal>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onClose={() => setDeleteTarget(null)}
        onConfirm={handleConfirmDelete}
        title={
          selfDeleteUnlocked || !group
            ? t('গোলটি হিস্ট্রিতে পাঠাবেন?', 'Archive Goal to History?')
            : t('ডিলিট অনুমোদনের আবেদন?', 'Request Deletion Approval?')
        }
        message={
          selfDeleteUnlocked || !group
            ? t(
                `"${deleteTarget?.title ?? ''}" গোলটি আর্কাইভ হয়ে পূর্বের গোল (History) তালিকায় চলে যাবে।`,
                `"${deleteTarget?.title ?? ''}" will be archived into History.`
              )
            : t(
                `ম্যানেজার নিজে ডিলিট করা লক রেখেছেন। "${deleteTarget?.title ?? ''}" ডিলিটের আবেদন ম্যানেজারের কাছে যাবে।`,
                `Self-delete is locked. A deletion request for "${deleteTarget?.title ?? ''}" will be sent to your Manager.`
              )
        }
        confirmLabel={selfDeleteUnlocked || !group ? t('হ্যাঁ, আর্কাইভ', 'Archive') : t('আবেদন পাঠান', 'Send Request')}
        destructive
      />
    </div>
  );
}
