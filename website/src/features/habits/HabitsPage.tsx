import React, { useState } from 'react';
import { Flame, Pencil, Plus, Trash2 } from 'lucide-react';
import {
  addDaysIso,
  calculateHabitStreak,
  effectiveScoringStartDate,
  evaluateHabitScore,
  formatGoalNumber,
  formatHabitTargetLabel,
  getLifePriorityMeta,
  HABIT_TIERS,
  habitDailyPercent,
  habitIsCompletedOnDate,
  habitLoggedUnitsOnDate,
  isBeforeNextDayMidnight,
  isFeatureUnlocked,
  isHabitMeasurable,
  parseDecimalInput,
  ROUTINE_DAYS,
  toBanglaDigits,
  todayLocalIso,
  validateHabitDateToggle,
  weekSaturdayIso,
  type DeletionRequest,
  type Habit,
  type HabitMeasurementMode,
  type HabitTier,
  type LifePriority,
  type RoutineDay,
} from '../../domain';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { Modal } from '../../components/Modal';
import { generateUuid } from '../../data/mappers';
import { mapUserFacingError } from '../../data/errorMapper';
import { selfDeleteUnlockedItem, upsertDeletionRequest, upsertHabit } from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';
import { HabitFormModal } from './HabitFormModal';

export function HabitsPage() {
  const {
    profile,
    group,
    habits,
    language,
    applyOptimisticState,
    showToast,
    refreshFromCloud,
  } = useApp();
  const { t, isBn } = useT();

  const todayIso = todayLocalIso();
  const weekSatIso = weekSaturdayIso(todayIso);
  const effStart = effectiveScoringStartDate(profile, todayIso);
  const score = evaluateHabitScore(habits, todayIso, effStart, false);

  const myMember = group?.members.find((m) => m.userId === profile?.id) ?? null;
  const selfDeleteUnlocked = isFeatureUnlocked('SELF_EDIT_DELETE_GOALS_HABITS', group, myMember);

  const [formOpen, setFormOpen] = useState(false);
  const [editingHabit, setEditingHabit] = useState<Habit | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Habit | null>(null);
  const [deleteReason, setDeleteReason] = useState('');
  const [measureCtx, setMeasureCtx] = useState<{ habit: Habit; dateIso: string } | null>(null);
  const [measureInput, setMeasureInput] = useState('');

  const handleSaveHabit = async (data: {
    title: string;
    tier: HabitTier;
    lifePriority: LifePriority;
    scheduledDays: RoutineDay[];
    measurementMode: HabitMeasurementMode;
    dailyTargetValue: number;
    unit: string;
  }) => {
    if (!profile) return;
    if (editingHabit) {
      const updated: Habit = {
        ...editingHabit,
        ...data,
        targetDaysPerWeek: data.scheduledDays.length,
      };
      applyOptimisticState((prev) => ({
        ...prev,
        habits: prev.habits.map((h) => (h.id === editingHabit.id ? updated : h)),
      }));
      await upsertHabit(updated);
      showToast(t('অভ্যাস আপডেট হয়েছে!', 'Habit updated!'), 'success');
    } else {
      const created: Habit = {
        id: generateUuid(),
        userId: profile.id,
        groupId: group?.id ?? null,
        lifePriority: data.lifePriority,
        tier: data.tier,
        title: data.title,
        targetDaysPerWeek: data.scheduledDays.length,
        completedDaysThisWeek: [false, false, false, false, false, false, false],
        scheduledDays: data.scheduledDays,
        completedDates: [],
        currentStreakDays: 0,
        measurementMode: data.measurementMode,
        dailyTargetValue: data.dailyTargetValue,
        unit: data.unit,
        dailyLoggedUnits: {},
      };
      applyOptimisticState((prev) => ({ ...prev, habits: [...prev.habits, created] }));
      await upsertHabit(created);
      showToast(t('নতুন অভ্যাস যুক্ত হয়েছে!', 'New habit added!'), 'success');
    }
  };

  const handleDayClick = async (habit: Habit, dateIso: string) => {
    const check = validateHabitDateToggle(habit, dateIso, new Date(), isBn);
    if (!check.ok) {
      showToast(check.message, 'error');
      return;
    }
    if (isHabitMeasurable(habit)) {
      const cur = habitLoggedUnitsOnDate(habit, dateIso, weekSatIso);
      setMeasureCtx({ habit, dateIso });
      setMeasureInput(cur > 0 ? formatGoalNumber(cur) : '');
      return;
    }
    const isDone = habitIsCompletedOnDate(habit, dateIso, weekSatIso);
    const nextDates = isDone
      ? habit.completedDates.filter((d) => d !== dateIso)
      : [...new Set([...habit.completedDates, dateIso])];
    const nextDays = [...habit.completedDaysThisWeek];
    const dayIdx = ROUTINE_DAYS.findIndex((d) => addDaysIso(weekSatIso, d.orderIndex) === dateIso);
    if (dayIdx >= 0) nextDays[dayIdx] = !isDone;
    const updated: Habit = {
      ...habit,
      completedDates: nextDates,
      completedDaysThisWeek: nextDays,
    };
    updated.currentStreakDays = calculateHabitStreak(updated, todayIso);
    applyOptimisticState((prev) => ({
      ...prev,
      habits: prev.habits.map((h) => (h.id === habit.id ? updated : h)),
    }));
    try {
      await upsertHabit(updated);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleSaveMeasure = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!measureCtx) return;
    const val = parseDecimalInput(measureInput);
    if (val === null || val < 0) {
      showToast(t('সঠিক সংখ্যা লিখুন।', 'Enter a valid number.'), 'error');
      return;
    }
    const { habit, dateIso } = measureCtx;
    const nextUnits = { ...habit.dailyLoggedUnits };
    if (val === 0) delete nextUnits[dateIso];
    else nextUnits[dateIso] = val;
    const hitTarget = val + 1e-9 >= habit.dailyTargetValue;
    const nextDates = hitTarget
      ? [...new Set([...habit.completedDates, dateIso])]
      : habit.completedDates.filter((d) => d !== dateIso);
    const nextDays = [...habit.completedDaysThisWeek];
    const dayIdx = ROUTINE_DAYS.findIndex((d) => addDaysIso(weekSatIso, d.orderIndex) === dateIso);
    if (dayIdx >= 0) nextDays[dayIdx] = hitTarget;
    const updated: Habit = {
      ...habit,
      dailyLoggedUnits: nextUnits,
      completedDates: nextDates,
      completedDaysThisWeek: nextDays,
    };
    updated.currentStreakDays = calculateHabitStreak(updated, todayIso);
    applyOptimisticState((prev) => ({
      ...prev,
      habits: prev.habits.map((h) => (h.id === habit.id ? updated : h)),
    }));
    setMeasureCtx(null);
    try {
      await upsertHabit(updated);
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
        if (group) {
          await selfDeleteUnlockedItem('HABIT', target.id);
        } else {
          // Solo fallback
          await selfDeleteUnlockedItem('HABIT', target.id);
        }
        applyOptimisticState((prev) => ({
          ...prev,
          habits: prev.habits.filter((h) => h.id !== target.id),
        }));
        showToast(t('অভ্যাস ডিলিট হয়েছে।', 'Habit deleted.'), 'success');
      } else {
        const req: DeletionRequest = {
          id: generateUuid(),
          groupId: group.id,
          requesterUserId: profile.id,
          requesterName: profile.fullName,
          targetType: 'HABIT',
          targetId: target.id,
          targetTitle: target.title,
          targetMeta: target.tier,
          reason: deleteReason.trim(),
          status: 'PENDING',
          createdDateIso: todayIso,
        };
        await upsertDeletionRequest(req);
        showToast(t('ডিলিট অনুমোদনের আবেদন ম্যানেজারের কাছে পাঠানো হয়েছে!', 'Deletion request sent to Manager!'), 'info');
        void refreshFromCloud(true);
      }
      setDeleteReason('');
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const scorePct = Math.round(score.weightedPercent);

  return (
    <div className="space-y-5">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-extrabold text-[#181C1A] tracking-tight">
            {t('হ্যাবিট ট্র্যাকার', 'Habit Tracker')}
          </h1>
          <p className="text-xs text-[#5C6460] mt-0.5">
            {t('গোল থেকে আলাদা • নিয়মিত ধারাবাহিকতা (আজ ও গতকাল এডিটযোগ্য)', 'Separate from Goals • Consistent daily discipline (Today & Yesterday editable)')}
          </p>
        </div>
        <button
          type="button"
          onClick={() => {
            setEditingHabit(null);
            setFormOpen(true);
          }}
          className="inline-flex items-center justify-center gap-1.5 px-4 py-2.5 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white text-sm font-bold cursor-pointer"
        >
          <Plus className="w-4 h-4" />
          {t('নতুন অভ্যাস', 'Add Habit')}
        </button>
      </div>

      {/* Habit Score Summary */}
      <div className={`card-gf p-5 border-t-4 ${scorePct >= 80 ? 'border-t-[#0B6B53]' : 'border-t-[#B91C1C]'}`}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="text-xs font-bold text-[#5C6460]">
              {t('হ্যাবিট স্কোর (৫০% + ৪০% + ১০%)', 'Habit Score (50% + 40% + 10%)')}
            </div>
            <div className="flex items-center gap-2.5 mt-1">
              <span className={`text-3xl font-extrabold ${scorePct >= 80 ? 'text-[#0B6B53]' : 'text-[#B91C1C]'}`}>
                {isBn ? `${toBanglaDigits(scorePct)}%` : `${scorePct}%`}
              </span>
              <span
                className={`px-2.5 py-1 rounded-full text-xs font-bold ${
                  scorePct >= 80 ? 'bg-[#E5F4EE] text-[#074E3C]' : 'bg-[#FEE2E2] text-[#B91C1C]'
                }`}
              >
                {scorePct >= 80 ? t('লক্ষ্যে আছেন', 'On Target') : t('লক্ষ্যের নিচে', 'Below Target')}
              </span>
            </div>
          </div>
          <div className="flex flex-wrap gap-2 text-xs font-semibold">
            <span className="px-3 py-1.5 rounded-xl bg-[#E5F4EE] text-[#074E3C]">
              P1 (50%): {Math.round(score.firstTierPercent)}% ({score.firstCount}/3)
            </span>
            <span className="px-3 py-1.5 rounded-xl bg-[#F7EDDA] text-[#8F6515]">
              P2 (40%): {Math.round(score.secondTierPercent)}% ({score.secondCount}/3)
            </span>
            <span className="px-3 py-1.5 rounded-xl bg-[#E8F3EE] text-[#5C6460]">
              P3 (10%): {Math.round(score.thirdTierPercent)}% ({score.thirdCount}/3)
            </span>
          </div>
        </div>
      </div>

      {/* 3 Priority Tier Sections */}
      <div className="space-y-5">
        {HABIT_TIERS.map((tier) => {
          const tierHabits = habits.filter((h) => h.tier === tier.key);
          const dotColor =
            tier.key === 'FIRST_MUST_DO'
              ? 'bg-[#0B6B53]'
              : tier.key === 'SECOND_IMPORTANT'
              ? 'bg-[#C8922A]'
              : 'bg-[#5C6460]';
          return (
            <section key={tier.key} className="space-y-3">
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className={`w-3 h-3 rounded-full ${dotColor}`} />
                  <h2 className="font-extrabold text-[#181C1A]">
                    {isBn ? tier.titleBn : tier.titleEn}
                  </h2>
                  <span className="text-xs text-[#5C6460] hidden sm:inline">
                    • {isBn ? tier.subtitleBn : tier.subtitleEn}
                  </span>
                </div>
                <span className="text-xs font-bold text-[#5C6460]">
                  {tierHabits.length}/{tier.maxRecommended}
                </span>
              </div>

              {tierHabits.length === 0 ? (
                <div className="card-gf p-5 text-xs text-[#5C6460] text-center">
                  {t('এই স্তরে এখনো কোনো অভ্যাস নেই।', 'No habits in this tier yet.')}
                </div>
              ) : (
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-3.5">
                  {tierHabits.map((h) => {
                    const lp = getLifePriorityMeta(h.lifePriority);
                    return (
                      <div key={h.id} className="card-gf p-4 sm:p-5 space-y-3.5">
                        <div className="flex items-start justify-between gap-2">
                          <div className="min-w-0">
                            <h3 className="font-bold text-[#181C1A] leading-snug">{h.title}</h3>
                            <div className="flex flex-wrap items-center gap-2 mt-1 text-[11px] text-[#5C6460]">
                              <span>
                                {lp.emoji} {isBn ? lp.titleBn : lp.titleEn}
                              </span>
                              {isHabitMeasurable(h) && (
                                <span className="px-2 py-0.5 rounded-full bg-[#E5F4EE] text-[#074E3C] font-semibold">
                                  {formatHabitTargetLabel(h, isBn)}
                                </span>
                              )}
                              {h.currentStreakDays > 0 && (
                                <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-[#F7EDDA] text-[#8F6515] font-bold">
                                  <Flame className="w-3 h-3" />
                                  {isBn ? `${toBanglaDigits(h.currentStreakDays)} দিন` : `${h.currentStreakDays}d`}
                                </span>
                              )}
                            </div>
                          </div>
                          <div className="flex items-center gap-1 shrink-0">
                            <button
                              type="button"
                              onClick={() => {
                                setEditingHabit(h);
                                setFormOpen(true);
                              }}
                              className="p-2 rounded-lg text-[#5C6460] hover:bg-[#E8F3EE] hover:text-[#074E3C] cursor-pointer"
                              aria-label="Edit"
                            >
                              <Pencil className="w-4 h-4" />
                            </button>
                            <button
                              type="button"
                              onClick={() => {
                                setDeleteReason('');
                                setDeleteTarget(h);
                              }}
                              className="p-2 rounded-lg text-[#5C6460] hover:bg-[#FEE2E2] hover:text-[#B91C1C] cursor-pointer"
                              aria-label="Delete"
                            >
                              <Trash2 className="w-4 h-4" />
                            </button>
                          </div>
                        </div>

                        {/* Interactive Sat..Fri 7-day bar */}
                        <div className="grid grid-cols-7 gap-1.5">
                          {ROUTINE_DAYS.map((day) => {
                            const dateIso = addDaysIso(weekSatIso, day.orderIndex);
                            const scheduled = h.scheduledDays.length === 0 || h.scheduledDays.includes(day.key);
                            const editable = isBeforeNextDayMidnight(dateIso);
                            const isFuture = dateIso > todayIso;
                            const isToday = dateIso === todayIso;
                            const done = habitIsCompletedOnDate(h, dateIso, weekSatIso);
                            const pct = isHabitMeasurable(h) ? habitDailyPercent(h, dateIso, weekSatIso) : done ? 100 : 0;
                            const partial = isHabitMeasurable(h) && pct > 0 && pct < 100;

                            return (
                              <button
                                key={day.key}
                                type="button"
                                disabled={!scheduled || isFuture}
                                onClick={() => handleDayClick(h, dateIso)}
                                className={`flex flex-col items-center justify-center py-2 px-1 rounded-xl border text-[11px] font-bold transition-colors ${
                                  !scheduled
                                    ? 'bg-[#F3F4F6] border-transparent text-[#9CA3AF] opacity-50 cursor-not-allowed'
                                    : isFuture
                                    ? 'bg-[#F9FCFB] border-[#E8F3EE] text-[#9CA3AF] cursor-not-allowed'
                                    : done
                                    ? 'bg-[#0B6B53] border-[#0B6B53] text-white cursor-pointer'
                                    : partial
                                    ? 'bg-[#F7EDDA] border-[#C8922A] text-[#8F6515] cursor-pointer'
                                    : isToday
                                    ? 'bg-white border-[#0B6B53] border-2 text-[#074E3C] cursor-pointer'
                                    : editable
                                    ? 'bg-white border-[#DCE9E3] text-[#181C1A] hover:bg-[#E5F4EE] cursor-pointer'
                                    : 'bg-[#F2FAF7] border-[#E8F3EE] text-[#9CA3AF] cursor-pointer'
                                }`}
                              >
                                <span>{isBn ? day.shortBn : day.shortEn}</span>
                                <span className="text-[10px] mt-0.5">
                                  {isHabitMeasurable(h) && pct > 0 ? `${pct}%` : done ? '✓' : '·'}
                                </span>
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </section>
          );
        })}
      </div>

      <HabitFormModal
        open={formOpen}
        onClose={() => setFormOpen(false)}
        existingHabits={habits}
        editingHabit={editingHabit}
        onSave={handleSaveHabit}
      />

      <Modal
        open={Boolean(measureCtx)}
        onClose={() => setMeasureCtx(null)}
        title={measureCtx?.habit.title ?? ''}
        subtitle={
          measureCtx
            ? `${measureCtx.dateIso} • ${t('লক্ষ্য', 'Target')}: ${formatGoalNumber(measureCtx.habit.dailyTargetValue)} ${measureCtx.habit.unit}`
            : undefined
        }
        maxWidth="max-w-sm"
      >
        <form onSubmit={handleSaveMeasure} className="space-y-4">
          <input
            type="text"
            inputMode="decimal"
            value={measureInput}
            onChange={(e) => setMeasureInput(e.target.value)}
            placeholder="0"
            className="w-full px-4 py-3 rounded-xl border border-[#DCE9E3] text-lg font-bold text-center"
            autoFocus
          />
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('সেভ করুন', 'Save')}
          </button>
        </form>
      </Modal>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onClose={() => setDeleteTarget(null)}
        onConfirm={handleConfirmDelete}
        title={
          selfDeleteUnlocked || !group
            ? t('অভ্যাস ডিলিট করবেন?', 'Delete Habit?')
            : t('ডিলিট অনুমোদনের আবেদন করবেন?', 'Request Deletion Approval?')
        }
        message={
          selfDeleteUnlocked || !group
            ? t(
                `"${deleteTarget?.title ?? ''}" অভ্যাসটি স্থায়ীভাবে ডিলিট হবে। আপনি কি নিশ্চিত?`,
                `Are you sure you want to delete "${deleteTarget?.title ?? ''}"?`
              )
            : t(
                `ম্যানেজার নিজে ডিলিট করা লক রেখেছেন। "${deleteTarget?.title ?? ''}" ডিলিটের আবেদন পাঠানো হবে।`,
                `Self-delete is locked. Send a deletion request for "${deleteTarget?.title ?? ''}" to your Manager?`
              )
        }
        confirmLabel={selfDeleteUnlocked || !group ? t('হ্যাঁ, ডিলিট', 'Delete') : t('আবেদন পাঠান', 'Send Request')}
        destructive
      />
    </div>
  );
}
