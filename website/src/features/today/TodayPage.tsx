import React, { useMemo, useState } from 'react';
import {
  CalendarClock,
  Check,
  CheckSquare,
  Clock,
  Flame,
  Info,
  Plus,
  Share2,
  Trash2,
} from 'lucide-react';
import {
  addDaysIso,
  calculateHabitStreak,
  formatDateLabel,
  formatGoalNumber,
  getRoutineDayMeta,
  habitDailyPercent,
  habitIsCompletedOnDate,
  habitLoggedUnitsOnDate,
  isBeforeNextDayMidnight,
  isHabitMeasurable,
  parseDecimalInput,
  resolveActiveWeeklyPlan,
  ROUTINE_DAYS,
  routineDayFromIso,
  routineDayIndexFromIso,
  toBanglaDigits,
  todayLocalIso,
  validateHabitDateToggle,
  validateTimeTrackingInput,
  weekSaturdayIso,
  type DailyTask,
  type DailyTimeLog,
  type Habit,
  type RoutineDay,
  type ScheduleSlotType,
  type WeeklyScheduleSlot,
} from '../../domain';
import { CircularThresholdGauge } from '../../components/CircularThresholdGauge';
import { Modal } from '../../components/Modal';
import { generateUuid } from '../../data/mappers';
import { mapUserFacingError } from '../../data/errorMapper';
import {
  deleteDailyTask,
  deleteScheduleSlot,
  upsertDailyTask,
  upsertDailyTimeLog,
  upsertHabit,
  upsertScheduleSlot,
} from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';

export function TodayPage() {
  const {
    profile,
    group,
    goals,
    habits,
    dailyTasks,
    timeLogs,
    scheduleSlots,
    todaySummary,
    language,
    applyOptimisticState,
    showToast,
  } = useApp();
  const { t, isBn } = useT();

  const todayIso = todayLocalIso();
  const [subTab, setSubTab] = useState<'today' | 'routine'>('today');
  const [selectedDateIso, setSelectedDateIso] = useState(todayIso);

  const [timeModalOpen, setTimeModalOpen] = useState(false);
  const [plannedHours, setPlannedHours] = useState('4');
  const [plannedMins, setPlannedMins] = useState('0');
  const [workedHours, setWorkedHours] = useState('0');
  const [workedMins, setWorkedMins] = useState('0');
  const [timeMode, setTimeMode] = useState<'add' | 'set'>('add');
  const [timeNote, setTimeNote] = useState('');

  const [todoModalOpen, setTodoModalOpen] = useState(false);
  const [todoTitle, setTodoTitle] = useState('');
  const [todoGoalId, setTodoGoalId] = useState('');

  const [slotModalOpen, setSlotModalOpen] = useState(false);
  const [slotTitle, setSlotTitle] = useState('');
  const [slotType, setSlotType] = useState<ScheduleSlotType>('FIXED_TIME');
  const [slotTimeLabel, setSlotTimeLabel] = useState('07:00 AM');
  const [slotGoalId, setSlotGoalId] = useState('');
  const [slotDays, setSlotDays] = useState<RoutineDay[]>(ROUTINE_DAYS.map((d) => d.key));

  const [measureHabit, setMeasureHabit] = useState<Habit | null>(null);
  const [measureValue, setMeasureValue] = useState('');

  const dateChoices = useMemo(
    () => [
      { iso: todayIso, label: t(`আজ (${formatDateLabel(todayIso, isBn)})`, `Today (${formatDateLabel(todayIso, false)})`) },
      {
        iso: addDaysIso(todayIso, -1),
        label: t(
          `গতকাল (${formatDateLabel(addDaysIso(todayIso, -1), isBn)})`,
          `Yesterday (${formatDateLabel(addDaysIso(todayIso, -1), false)})`
        ),
      },
      {
        iso: addDaysIso(todayIso, -2),
        label: t(
          `২ দিন আগে (${formatDateLabel(addDaysIso(todayIso, -2), isBn)})`,
          `2d Ago (${formatDateLabel(addDaysIso(todayIso, -2), false)})`
        ),
      },
    ],
    [todayIso, isBn, t]
  );

  const isSelectedEditable = isBeforeNextDayMidnight(selectedDateIso);
  const selectedDay = routineDayFromIso(selectedDateIso);
  const selectedDayMeta = getRoutineDayMeta(selectedDay);
  const weekSatIso = weekSaturdayIso(todayIso);

  const scheduledHabits = useMemo(
    () =>
      habits
        .filter((h) => h.scheduledDays.length === 0 || h.scheduledDays.includes(selectedDay))
        .sort((a, b) => a.tier.localeCompare(b.tier)),
    [habits, selectedDay]
  );

  const dateTodos = useMemo(
    () => dailyTasks.filter((tk) => tk.scheduledDateIso === selectedDateIso),
    [dailyTasks, selectedDateIso]
  );
  const completedTodos = dateTodos.filter((tk) => tk.isCompleted).length;

  const selectedTimeLog = timeLogs.find((l) => l.dateIso === selectedDateIso) ?? null;
  const activePlan = useMemo(() => resolveActiveWeeklyPlan(goals, todayIso), [goals, todayIso]);

  const formatDuration = (mins: number) => {
    const h = Math.floor(mins / 60);
    const m = mins % 60;
    if (isBn) return `${toBanglaDigits(h)}ঘ ${toBanglaDigits(m)}মি`;
    return `${h}h ${m}m`;
  };

  const openTimeModal = () => {
    const existing = selectedTimeLog;
    setPlannedHours(String(Math.floor((existing?.plannedMinutes ?? 240) / 60)));
    setPlannedMins(String((existing?.plannedMinutes ?? 240) % 60));
    setWorkedHours('0');
    setWorkedMins('0');
    setTimeMode(existing && existing.actualMinutes > 0 ? 'add' : 'set');
    setTimeNote(existing?.note ?? '');
    setTimeModalOpen(true);
  };

  const handleSaveTime = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile) return;
    const pH = Math.max(0, Math.floor(parseDecimalInput(plannedHours) ?? 0));
    const pM = Math.floor(parseDecimalInput(plannedMins) ?? 0);
    const wH = Math.max(0, Math.floor(parseDecimalInput(workedHours) ?? 0));
    const wM = Math.floor(parseDecimalInput(workedMins) ?? 0);
    const plannedTotal = pH * 60 + pM;
    const enteredWorked = wH * 60 + wM;
    const existingActual = selectedTimeLog?.actualMinutes ?? 0;
    const resultingActual = timeMode === 'add' ? existingActual + enteredWorked : enteredWorked;

    const err = validateTimeTrackingInput({
      plannedTotalMin: plannedTotal,
      enteredWorkedMin: enteredWorked,
      hasExistingActual: existingActual > 0,
      isAddSessionMode: timeMode === 'add',
      plannedMinsPart: pM,
      workedMinsPart: wM,
      resultingActualMin: resultingActual,
      isBangla: isBn,
    });
    if (err) {
      showToast(err, 'error');
      return;
    }

    const log: DailyTimeLog = {
      userId: profile.id,
      dateIso: selectedDateIso,
      plannedMinutes: plannedTotal,
      actualMinutes: resultingActual,
      note: timeNote.trim(),
    };
    applyOptimisticState((prev) => ({
      ...prev,
      timeLogs: [...prev.timeLogs.filter((l) => l.dateIso !== selectedDateIso), log],
    }));
    setTimeModalOpen(false);
    try {
      await upsertDailyTimeLog(log);
      showToast(t('সময় ট্র্যাকিং সেভ হয়েছে!', 'Time log saved!'), 'success');
    } catch (e2) {
      showToast(mapUserFacingError(e2, language), 'error');
    }
  };

  const handleToggleHabit = async (habit: Habit) => {
    const check = validateHabitDateToggle(habit, selectedDateIso, new Date(), isBn);
    if (!check.ok) {
      showToast(check.message, 'error');
      return;
    }
    if (isHabitMeasurable(habit)) {
      const existing = habitLoggedUnitsOnDate(habit, selectedDateIso, weekSatIso);
      setMeasureHabit(habit);
      setMeasureValue(existing > 0 ? formatGoalNumber(existing) : '');
      return;
    }

    const isDone = habitIsCompletedOnDate(habit, selectedDateIso, weekSatIso);
    const nextDates = isDone
      ? habit.completedDates.filter((d) => d !== selectedDateIso)
      : [...new Set([...habit.completedDates, selectedDateIso])];
    const nextDays = [...habit.completedDaysThisWeek];
    if (selectedDateIso >= weekSatIso && selectedDateIso <= addDaysIso(weekSatIso, 6)) {
      nextDays[routineDayIndexFromIso(selectedDateIso)] = !isDone;
    }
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

  const handleSaveMeasureHabit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!measureHabit) return;
    const val = parseDecimalInput(measureValue);
    if (val === null || val < 0) {
      showToast(t('সঠিক সংখ্যা লিখুন (০ বা তার বেশি)।', 'Enter a valid number (0 or greater).'), 'error');
      return;
    }
    const nextUnits = { ...measureHabit.dailyLoggedUnits };
    if (val === 0) delete nextUnits[selectedDateIso];
    else nextUnits[selectedDateIso] = val;

    const hitTarget = val + 1e-9 >= measureHabit.dailyTargetValue;
    const nextDates = hitTarget
      ? [...new Set([...measureHabit.completedDates, selectedDateIso])]
      : measureHabit.completedDates.filter((d) => d !== selectedDateIso);
    const nextDays = [...measureHabit.completedDaysThisWeek];
    if (selectedDateIso >= weekSatIso && selectedDateIso <= addDaysIso(weekSatIso, 6)) {
      nextDays[routineDayIndexFromIso(selectedDateIso)] = hitTarget;
    }
    const updated: Habit = {
      ...measureHabit,
      dailyLoggedUnits: nextUnits,
      completedDates: nextDates,
      completedDaysThisWeek: nextDays,
    };
    updated.currentStreakDays = calculateHabitStreak(updated, todayIso);

    applyOptimisticState((prev) => ({
      ...prev,
      habits: prev.habits.map((h) => (h.id === measureHabit.id ? updated : h)),
    }));
    setMeasureHabit(null);
    try {
      await upsertHabit(updated);
      showToast(t('অভ্যাসের আপডেট সেভ হয়েছে!', 'Habit progress saved!'), 'success');
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleAddTodo = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile || !todoTitle.trim()) return;
    if (!isSelectedEditable) {
      showToast(t('এই তারিখের সময়সীমা শেষ হয়ে গেছে।', 'Deadline for this date has expired.'), 'error');
      return;
    }
    const wg = goals.find((g) => g.id === todoGoalId);
    const newTask: DailyTask = {
      id: generateUuid(),
      userId: profile.id,
      groupId: group?.id ?? null,
      weeklyGoalId: wg?.id ?? '',
      weeklyGoalTitle: wg?.title ?? '',
      lifePriority: wg?.lifePriority ?? 'SPIRITUAL',
      priorityRank: wg?.priorityRank ?? 'PRIMARY_MUST_DO',
      scheduledDateIso: selectedDateIso,
      title: todoTitle.trim(),
      isCompleted: false,
    };
    applyOptimisticState((prev) => ({ ...prev, dailyTasks: [...prev.dailyTasks, newTask] }));
    setTodoTitle('');
    setTodoGoalId('');
    setTodoModalOpen(false);
    try {
      await upsertDailyTask(newTask);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleToggleTodo = async (task: DailyTask) => {
    if (!isSelectedEditable) {
      showToast(t('এই তারিখের সময়সীমা শেষ হয়ে গেছে।', 'Deadline for this date has expired.'), 'error');
      return;
    }
    const updated = { ...task, isCompleted: !task.isCompleted };
    applyOptimisticState((prev) => ({
      ...prev,
      dailyTasks: prev.dailyTasks.map((tk) => (tk.id === task.id ? updated : tk)),
    }));
    try {
      await upsertDailyTask(updated);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleDeleteTodo = async (taskId: string) => {
    applyOptimisticState((prev) => ({
      ...prev,
      dailyTasks: prev.dailyTasks.filter((tk) => tk.id !== taskId),
    }));
    try {
      await deleteDailyTask(taskId);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleAddSlot = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile || !slotTitle.trim() || slotDays.length === 0) return;
    const slot: WeeklyScheduleSlot = {
      id: generateUuid(),
      userId: profile.id,
      groupId: group?.id ?? null,
      weeklyGoalId: slotGoalId || goals.find((g) => g.horizon === 'WEEKLY')?.id || '',
      title: slotTitle.trim(),
      slotType,
      timeLabel: slotType === 'FIXED_TIME' ? slotTimeLabel.trim() : '',
      daysOfWeek: slotDays,
      priorityRank: 'PRIMARY_MUST_DO',
    };
    applyOptimisticState((prev) => ({ ...prev, scheduleSlots: [...prev.scheduleSlots, slot] }));
    setSlotTitle('');
    setSlotModalOpen(false);
    try {
      await upsertScheduleSlot(slot);
      showToast(t('রুটিন স্লট যুক্ত হয়েছে!', 'Routine slot added!'), 'success');
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleDeleteSlot = async (slotId: string) => {
    applyOptimisticState((prev) => ({
      ...prev,
      scheduleSlots: prev.scheduleSlots.filter((s) => s.id !== slotId),
    }));
    try {
      await deleteScheduleSlot(slotId);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleShareUpdate = async () => {
    const overall = Math.round(todaySummary.overallPercent);
    const gPct = Math.round(todaySummary.goalScore.weightedPercent);
    const hPct = Math.round(todaySummary.habitScore.weightedPercent);
    const text = isBn
      ? `আসসালামু আলাইকুম!\nআজকের GoalFlow আপডেট (${formatDateLabel(selectedDateIso, true)})\n• মোট অগ্রগতি: ${toBanglaDigits(overall)}%\n• গোল (৭০%): ${toBanglaDigits(gPct)}%\n• অভ্যাস (৩০%): ${toBanglaDigits(hPct)}%\n• টু-ডু: ${toBanglaDigits(completedTodos)}/${toBanglaDigits(dateTodos.length)}`
      : `Assalamu Alaikum!\nGoalFlow Daily Update (${formatDateLabel(selectedDateIso, false)})\n• Overall Progress: ${overall}%\n• Goals (70%): ${gPct}%\n• Habits (30%): ${hPct}%\n• To-Do: ${completedTodos}/${dateTodos.length}`;

    if (navigator.share) {
      try {
        await navigator.share({ title: 'GoalFlow Daily Update', text });
        return;
      } catch {
        // user cancelled or unsupported; fallback to copy
      }
    }
    try {
      await navigator.clipboard.writeText(text);
      showToast(t('আপডেট ক্লিপবোর্ডে কপি হয়েছে!', 'Update copied to clipboard!'), 'success');
    } catch {
      showToast(t('কপি করা যায়নি।', 'Unable to copy update.'), 'error');
    }
  };

  const overallRounded = Math.round(todaySummary.overallPercent);
  const isOnTarget = overallRounded >= 80;

  return (
    <div className="space-y-5">
      {/* Greeting header */}
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-2">
        <div>
          <p className="text-xs font-semibold text-[#0B6B53]">
            {t('আসসালামু আলাইকুম', 'Assalamu Alaikum')}
            {profile?.fullName ? `, ${profile.fullName.split(' ')[0]}` : ''}
          </p>
          <h1 className="text-2xl font-extrabold text-[#181C1A] tracking-tight">
            {t('আজকের অগ্রগতি', "Today's Dashboard")}
          </h1>
        </div>
        <button
          type="button"
          onClick={handleShareUpdate}
          className="inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white text-sm font-bold shadow-sm transition-colors cursor-pointer"
        >
          <Share2 className="w-4 h-4" />
          {t('আপডেট শেয়ার করুন', "Share Today's Update")}
        </button>
      </div>

      {/* Top Responsive 2-Column Hero Row */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        {/* Hero Progress Card */}
        <div className="hero-gf p-5 sm:p-6 text-white lg:col-span-7 flex flex-col justify-between gap-5">
          <div className="flex items-center gap-4 sm:gap-6">
            <CircularThresholdGauge percent={overallRounded} size={114} strokeWidth={10} darkSurface />
            <div className="min-w-0 flex-1 space-y-2">
              <h2 className="text-lg sm:text-xl font-extrabold leading-tight">
                {t('মোট অগ্রগতি', 'Overall Progress')}
              </h2>
              <span
                className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-bold ${
                  isOnTarget
                    ? 'bg-[#6EE7B7]/20 text-[#6EE7B7]'
                    : 'bg-[#FCA5A5]/20 text-[#FCA5A5]'
                }`}
              >
                {isOnTarget
                  ? t('✓ লক্ষ্যে আছেন (≥৮০%)', '✓ On Target (≥80%)')
                  : t('⚠ লক্ষ্যের নিচে (<৮০%)', '⚠ Below Target (<80%)')}
              </span>
              <p className="text-xs text-white/75 leading-snug">
                {t('গোল ৭০% + অভ্যাস ৩০% = মোট ১০০% স্কেল', 'Goals 70% + Habits 30% = 100% scale')}
              </p>
            </div>
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <div className="rounded-2xl bg-white/12 p-3">
              <div className="text-[11px] text-white/75 font-medium">{t('গোল (৭০%)', 'Goal (70%)')}</div>
              <div className="text-lg font-extrabold mt-0.5">
                {isBn
                  ? `${toBanglaDigits(Math.round(todaySummary.goalScore.weightedPercent))}%`
                  : `${Math.round(todaySummary.goalScore.weightedPercent)}%`}
              </div>
            </div>
            <div className="rounded-2xl bg-white/12 p-3">
              <div className="text-[11px] text-white/75 font-medium">{t('অভ্যাস (৩০%)', 'Habit (30%)')}</div>
              <div className="text-lg font-extrabold mt-0.5">
                {isBn
                  ? `${toBanglaDigits(Math.round(todaySummary.habitScore.weightedPercent))}%`
                  : `${Math.round(todaySummary.habitScore.weightedPercent)}%`}
              </div>
            </div>
            <div className="rounded-2xl bg-white/12 p-3">
              <div className="text-[11px] text-white/75 font-medium">{t('টু-ডু', 'To-Do')}</div>
              <div className="text-lg font-extrabold mt-0.5">
                {isBn
                  ? `${toBanglaDigits(completedTodos)}/${toBanglaDigits(dateTodos.length)}`
                  : `${completedTodos}/${dateTodos.length}`}
              </div>
            </div>
          </div>
        </div>

        {/* Time Tracking Card */}
        <div className="card-gf p-5 lg:col-span-5 flex flex-col justify-between gap-4">
          <div className="flex items-start justify-between gap-3">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-2xl bg-[#E5F4EE] text-[#0B6B53] flex items-center justify-center shrink-0">
                <Clock className="w-5 h-5" />
              </div>
              <div>
                <h3 className="font-bold text-[#181C1A]">
                  {t(
                    `টাইম ট্র্যাকিং (${formatDateLabel(selectedDateIso, true)})`,
                    `Time Tracking (${formatDateLabel(selectedDateIso, false)})`
                  )}
                </h3>
                <p className="text-xs text-[#5C6460]">
                  {t('পরিকল্পিত বনাম প্রকৃত কাজের সময়', 'Planned vs Actual Worked')}
                </p>
              </div>
            </div>
            <span className="px-2.5 py-1 rounded-full bg-[#E8F3EE] text-[#074E3C] text-xs font-bold shrink-0">
              {selectedTimeLog && selectedTimeLog.plannedMinutes > 0
                ? `${Math.round((selectedTimeLog.actualMinutes * 100) / selectedTimeLog.plannedMinutes)}%`
                : t('সেট নেই', 'Not Set')}
            </span>
          </div>

          {selectedTimeLog && selectedTimeLog.plannedMinutes > 0 ? (
            <div className="space-y-2.5">
              <div className="grid grid-cols-2 gap-2.5 text-center">
                <div className="p-3 rounded-xl bg-[#F2FAF7]">
                  <div className="text-[11px] text-[#5C6460]">{t('পরিকল্পিত', 'Planned')}</div>
                  <div className="text-base font-extrabold text-[#181C1A]">
                    {formatDuration(selectedTimeLog.plannedMinutes)}
                  </div>
                </div>
                <div className="p-3 rounded-xl bg-[#E5F4EE]">
                  <div className="text-[11px] text-[#074E3C]">{t('কাজ হয়েছে', 'Worked')}</div>
                  <div className="text-base font-extrabold text-[#074E3C]">
                    {formatDuration(selectedTimeLog.actualMinutes)}
                  </div>
                </div>
              </div>
              <div className="w-full h-2.5 rounded-full bg-[#E8F3EE] overflow-hidden">
                <div
                  className={`h-full rounded-full transition-all ${
                    selectedTimeLog.actualMinutes >= selectedTimeLog.plannedMinutes * 0.8
                      ? 'bg-[#0B6B53]'
                      : 'bg-[#B91C1C]'
                  }`}
                  style={{
                    width: `${Math.min(
                      100,
                      Math.round((selectedTimeLog.actualMinutes * 100) / selectedTimeLog.plannedMinutes)
                    )}%`,
                  }}
                />
              </div>
            </div>
          ) : (
            <div className="p-4 rounded-xl bg-[#F2FAF7] text-xs text-[#5C6460] text-center">
              {t('আজকের কাজের পরিকল্পিত সময় সেট করুন।', 'Set your planned focus time for today.')}
            </div>
          )}

          <button
            type="button"
            onClick={openTimeModal}
            className="w-full py-2.5 rounded-xl bg-[#E5F4EE] hover:bg-[#DCE9E3] text-[#074E3C] font-bold text-sm transition-colors cursor-pointer"
          >
            {selectedTimeLog
              ? t('কাজের সময় আপডেট করুন', 'Update Planned / Worked Time')
              : t('সময় সেট করুন', 'Set Planned & Worked Time')}
          </button>
        </div>
      </div>

      {/* Sub-Tab Toggle */}
      <div className="grid grid-cols-2 p-1 rounded-2xl bg-[#E8F3EE] max-w-md">
        <button
          type="button"
          onClick={() => setSubTab('today')}
          className={`py-2 rounded-xl text-sm font-bold transition-colors cursor-pointer ${
            subTab === 'today' ? 'bg-[#0B6B53] text-white shadow-sm' : 'text-[#5C6460]'
          }`}
        >
          {t('আজকের আপডেট', "Today's Updates")}
        </button>
        <button
          type="button"
          onClick={() => setSubTab('routine')}
          className={`py-2 rounded-xl text-sm font-bold transition-colors cursor-pointer ${
            subTab === 'routine' ? 'bg-[#0B6B53] text-white shadow-sm' : 'text-[#5C6460]'
          }`}
        >
          {t('সাপ্তাহিক রুটিন', 'Weekly Routine')}
        </button>
      </div>

      {subTab === 'today' ? (
        <div className="space-y-4">
          {/* Date Selector + Deadline notice */}
          <div className="flex flex-wrap items-center gap-2">
            {dateChoices.map((c) => (
              <button
                key={c.iso}
                type="button"
                onClick={() => setSelectedDateIso(c.iso)}
                className={`px-3.5 py-2 rounded-xl text-xs font-bold border transition-colors cursor-pointer ${
                  selectedDateIso === c.iso
                    ? 'bg-[#0B6B53] text-white border-[#0B6B53]'
                    : 'bg-white text-[#5C6460] border-[#DCE9E3] hover:bg-[#E5F4EE]'
                }`}
              >
                {c.label}
              </button>
            ))}
          </div>

          <div className="flex items-start gap-2.5 px-4 py-3 rounded-2xl bg-[#E5F4EE] border border-[#0B6B53]/15 text-xs text-[#074E3C]">
            <Info className="w-4 h-4 shrink-0 mt-0.5" />
            <span>
              {isSelectedEditable
                ? t(
                    'হ্যাবিট ও টু-ডু আপডেট পরবর্তী দিন রাত ১২:০০টা পর্যন্ত খোলা থাকে। গোলের জন্য গোল ট্যাবে সর্বদা ৭ দিনের ইনপুট দেওয়া যায়।',
                    'Habit & To-Do updates remain open until 12:00 AM next night. Goals allow a rolling 7-day input bar in the Goals tab.'
                  )
                : t(
                    'এই তারিখের হ্যাবিট ও টু-ডু এডিট করার সময়সীমা শেষ হয়ে গেছে (শুধু দেখা যাবে)।',
                    'The edit window for this date has expired (read-only).'
                  )}
            </span>
          </div>

          {/* 2-Column Responsive Split: Habits + Private To-Do */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            {/* Habits Card */}
            <section className="card-gf p-5 space-y-3.5">
              <div className="flex items-center justify-between gap-2">
                <h2 className="font-extrabold text-[#181C1A]">
                  {t(
                    `অভ্যাস (${selectedDayMeta.fullBn})`,
                    `Habits (${selectedDayMeta.fullEn})`
                  )}
                </h2>
                <span className="px-2.5 py-1 rounded-full bg-[#E8F3EE] text-[#074E3C] text-xs font-bold">
                  {scheduledHabits.filter((h) => habitIsCompletedOnDate(h, selectedDateIso, weekSatIso)).length}/
                  {scheduledHabits.length}
                </span>
              </div>

              {scheduledHabits.length === 0 ? (
                <div className="p-5 rounded-xl bg-[#F2FAF7] text-center text-xs text-[#5C6460]">
                  {t(
                    'এই বারে কোনো অভ্যাস নির্ধারিত নেই। অভ্যাস ট্যাব থেকে যুক্ত করুন।',
                    'No habits scheduled for this day. Add habits from the Habits tab.'
                  )}
                </div>
              ) : (
                <div className="space-y-2">
                  {scheduledHabits.map((h) => {
                    const done = habitIsCompletedOnDate(h, selectedDateIso, weekSatIso);
                    const pct = habitDailyPercent(h, selectedDateIso, weekSatIso);
                    const logged = habitLoggedUnitsOnDate(h, selectedDateIso, weekSatIso);
                    return (
                      <button
                        key={h.id}
                        type="button"
                        onClick={() => handleToggleHabit(h)}
                        className={`w-full flex items-center gap-3 p-3 rounded-xl border text-left transition-colors cursor-pointer ${
                          done
                            ? 'bg-[#E5F4EE] border-[#0B6B53]/30'
                            : 'bg-[#F9FCFB] border-[#DCE9E3] hover:bg-[#EBF6F2]'
                        }`}
                      >
                        <div
                          className={`w-6 h-6 rounded-lg flex items-center justify-center border shrink-0 ${
                            done
                              ? 'bg-[#0B6B53] border-[#0B6B53] text-white'
                              : 'bg-white border-[#BFC7C2]'
                          }`}
                        >
                          {done && <Check className="w-4 h-4" />}
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className={`text-sm font-semibold truncate ${done ? 'text-[#074E3C]' : 'text-[#181C1A]'}`}>
                            {h.title}
                          </div>
                          {isHabitMeasurable(h) && (
                            <div className="text-[11px] text-[#5C6460]">
                              {formatGoalNumber(logged)} / {formatGoalNumber(h.dailyTargetValue)} {h.unit} ({pct}%)
                            </div>
                          )}
                        </div>
                        {h.currentStreakDays > 0 && (
                          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full bg-[#F7EDDA] text-[#8F6515] text-[11px] font-bold shrink-0">
                            <Flame className="w-3 h-3" />
                            {h.currentStreakDays}
                          </span>
                        )}
                      </button>
                    );
                  })}
                </div>
              )}
            </section>

            {/* Private To-Do Card */}
            <section className="card-gf p-5 space-y-3.5">
              <div className="flex items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <CheckSquare className="w-4.5 h-4.5 text-[#0B6B53]" />
                  <h2 className="font-extrabold text-[#181C1A]">
                    {t(`ব্যক্তিগত টু-ডু (${completedTodos}/${dateTodos.length})`, `To-Do (${completedTodos}/${dateTodos.length})`)}
                  </h2>
                </div>
                <button
                  type="button"
                  disabled={!isSelectedEditable}
                  onClick={() => setTodoModalOpen(true)}
                  className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-[#E5F4EE] hover:bg-[#DCE9E3] text-[#074E3C] text-xs font-bold cursor-pointer disabled:opacity-50"
                >
                  <Plus className="w-3.5 h-3.5" />
                  {t('যোগ করুন', 'Add To-Do')}
                </button>
              </div>
              <p className="text-[11px] text-[#5C6460]">
                {t('১০০% ব্যক্তিগত — ম্যানেজার বা অন্য সদস্যরা দেখতে পারবে না।', '100% private — never visible to Managers or peers.')}
              </p>

              {dateTodos.length === 0 ? (
                <div className="p-5 rounded-xl bg-[#F2FAF7] text-center text-xs text-[#5C6460]">
                  {t('এই দিনের জন্য এখনো কোনো টু-ডু নেই।', 'No To-Dos for this date yet.')}
                </div>
              ) : (
                <div className="space-y-2">
                  {dateTodos.map((task) => (
                    <div
                      key={task.id}
                      className={`flex items-center gap-3 p-3 rounded-xl border ${
                        task.isCompleted ? 'bg-[#E5F4EE] border-[#0B6B53]/25' : 'bg-[#F9FCFB] border-[#DCE9E3]'
                      }`}
                    >
                      <button
                        type="button"
                        onClick={() => handleToggleTodo(task)}
                        className={`w-6 h-6 rounded-lg flex items-center justify-center border shrink-0 cursor-pointer ${
                          task.isCompleted
                            ? 'bg-[#0B6B53] border-[#0B6B53] text-white'
                            : 'bg-white border-[#BFC7C2]'
                        }`}
                      >
                        {task.isCompleted && <Check className="w-4 h-4" />}
                      </button>
                      <div className="min-w-0 flex-1">
                        <div className={`text-sm font-medium ${task.isCompleted ? 'line-through text-[#5C6460]' : 'text-[#181C1A]'}`}>
                          {task.title}
                        </div>
                        {task.weeklyGoalTitle && (
                          <div className="text-[11px] text-[#0B6B53] truncate">↳ {task.weeklyGoalTitle}</div>
                        )}
                      </div>
                      <button
                        type="button"
                        onClick={() => handleDeleteTodo(task.id)}
                        className="p-1.5 rounded-lg text-[#5C6460] hover:text-[#B91C1C] hover:bg-[#FEE2E2] cursor-pointer"
                        aria-label="Delete"
                      >
                        <Trash2 className="w-4 h-4" />
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </section>
          </div>

          {/* Active Goals Quick Summary */}
          {activePlan.activeWeeklyGoals.length > 0 && (
            <section className="card-gf p-5 space-y-3">
              <h2 className="font-extrabold text-[#181C1A]">
                {t('চলতি সাপ্তাহিক গোলসমূহ', 'Active Weekly Goals')}
              </h2>
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {activePlan.activeWeeklyGoals.map((g) => {
                  const pct = g.targetValue > 0 ? Math.min(100, Math.round((g.currentValue * 100) / g.targetValue)) : 0;
                  return (
                    <div key={g.id} className="p-3.5 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] space-y-2">
                      <div className="flex items-start justify-between gap-2">
                        <span className="text-sm font-bold text-[#181C1A] leading-snug">{g.title}</span>
                        <span className={`text-xs font-extrabold shrink-0 ${pct >= 80 ? 'text-[#0B6B53]' : 'text-[#B91C1C]'}`}>
                          {pct}%
                        </span>
                      </div>
                      <div className="text-[11px] text-[#5C6460]">
                        {formatGoalNumber(g.currentValue)} / {formatGoalNumber(g.targetValue)} {g.unit}
                      </div>
                      <div className="w-full h-2 rounded-full bg-[#E8F3EE] overflow-hidden">
                        <div
                          className={`h-full rounded-full ${pct >= 80 ? 'bg-[#0B6B53]' : 'bg-[#B91C1C]'}`}
                          style={{ width: `${pct}%` }}
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
            </section>
          )}
        </div>
      ) : (
        /* Weekly Routine Sub-View */
        <div className="space-y-4">
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="text-lg font-extrabold text-[#181C1A]">
                {t('সাপ্তাহিক রুটিন প্ল্যানার', 'Weekly Routine Planner')}
              </h2>
              <p className="text-xs text-[#5C6460]">
                {t('আপনার গোলের জন্য নির্দিষ্ট সময় ও ফ্লেক্সিবল স্লট সেট করুন (সম্পূর্ণ ব্যক্তিগত)।', 'Schedule fixed & flexible blocks for your goals (100% private).')}
              </p>
            </div>
            <button
              type="button"
              onClick={() => setSlotModalOpen(true)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white text-xs font-bold cursor-pointer"
            >
              <Plus className="w-4 h-4" />
              {t('স্লট যোগ', 'Add Slot')}
            </button>
          </div>

          {scheduleSlots.length === 0 ? (
            <div className="card-gf p-8 text-center text-sm text-[#5C6460]">
              <CalendarClock className="w-8 h-8 mx-auto text-[#0B6B53]/50 mb-2" />
              {t('এখনো কোনো সাপ্তাহিক রুটিন স্লট তৈরি করা হয়নি।', 'No weekly routine slots yet.')}
            </div>
          ) : (
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
              {ROUTINE_DAYS.map((day) => {
                const slots = scheduleSlots.filter((s) => s.daysOfWeek.includes(day.key));
                if (slots.length === 0) return null;
                return (
                  <div key={day.key} className="card-gf p-4 space-y-2.5">
                    <div className="font-bold text-sm text-[#074E3C] border-b border-[#E8F3EE] pb-2">
                      {isBn ? day.fullBn : day.fullEn}
                    </div>
                    {slots.map((slot) => (
                      <div key={slot.id} className="flex items-start justify-between gap-2 p-2.5 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3]">
                        <div className="min-w-0">
                          <div className="text-xs font-bold text-[#181C1A]">{slot.title}</div>
                          <div className="text-[11px] text-[#5C6460] mt-0.5">
                            {slot.slotType === 'FIXED_TIME'
                              ? slot.timeLabel
                              : slot.slotType === 'ANYTIME_FLEXIBLE'
                              ? t('যে কোনো সময়', 'Anytime')
                              : t('গ্যাপ মেকআপ', 'Gap / Makeup')}
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => handleDeleteSlot(slot.id)}
                          className="p-1 text-[#5C6460] hover:text-[#B91C1C] cursor-pointer"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    ))}
                  </div>
                );
              })}
            </div>
          )}
        </div>
      )}

      {/* Time Tracking Modal */}
      <Modal
        open={timeModalOpen}
        onClose={() => setTimeModalOpen(false)}
        title={t('কাজের সময় সেট করুন', 'Set Planned & Worked Time')}
      >
        <form onSubmit={handleSaveTime} className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-bold mb-1">{t('পরিকল্পিত ঘণ্টা', 'Planned Hours')}</label>
              <input type="number" min="0" max="24" value={plannedHours} onChange={(e) => setPlannedHours(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" />
            </div>
            <div>
              <label className="block text-xs font-bold mb-1">{t('পরিকল্পিত মিনিট', 'Planned Mins (0-59)')}</label>
              <input type="number" min="0" max="59" value={plannedMins} onChange={(e) => setPlannedMins(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" />
            </div>
          </div>

          {selectedTimeLog && selectedTimeLog.actualMinutes > 0 && (
            <div className="grid grid-cols-2 p-1 rounded-xl bg-[#E8F3EE]">
              <button
                type="button"
                onClick={() => setTimeMode('add')}
                className={`py-1.5 rounded-lg text-xs font-bold cursor-pointer ${timeMode === 'add' ? 'bg-[#0B6B53] text-white' : 'text-[#5C6460]'}`}
              >
                {t('সময় যোগ করুন', 'Add Session')}
              </button>
              <button
                type="button"
                onClick={() => setTimeMode('set')}
                className={`py-1.5 rounded-lg text-xs font-bold cursor-pointer ${timeMode === 'set' ? 'bg-[#0B6B53] text-white' : 'text-[#5C6460]'}`}
              >
                {t('মোট সময় সেট', 'Set Total')}
              </button>
            </div>
          )}

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-bold mb-1">{t('কাজের ঘণ্টা', 'Worked Hours')}</label>
              <input type="number" min="0" max="24" value={workedHours} onChange={(e) => setWorkedHours(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" />
            </div>
            <div>
              <label className="block text-xs font-bold mb-1">{t('কাজের মিনিট', 'Worked Mins (0-59)')}</label>
              <input type="number" min="0" max="59" value={workedMins} onChange={(e) => setWorkedMins(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" />
            </div>
          </div>

          <div>
            <label className="block text-xs font-bold mb-1">{t('নোট (ঐচ্ছিক)', 'Note (Optional)')}</label>
            <input type="text" value={timeNote} onChange={(e) => setTimeNote(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" />
          </div>

          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer">
            {t('সেভ করুন', 'Save Time Log')}
          </button>
        </form>
      </Modal>

      {/* To-Do Modal */}
      <Modal open={todoModalOpen} onClose={() => setTodoModalOpen(false)} title={t('নতুন ব্যক্তিগত টু-ডু', 'Add Private To-Do')}>
        <form onSubmit={handleAddTodo} className="space-y-4">
          <div>
            <label className="block text-xs font-bold mb-1">{t('কাজের নাম', 'Task Title')}</label>
            <input type="text" value={todoTitle} onChange={(e) => setTodoTitle(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" required />
          </div>
          <div>
            <label className="block text-xs font-bold mb-1">{t('সংশ্লিষ্ট সাপ্তাহিক গোল (ঐচ্ছিক)', 'Linked Weekly Goal (Optional)')}</label>
            <select value={todoGoalId} onChange={(e) => setTodoGoalId(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm bg-white">
              <option value="">{t('কোনো গোল লিংক নয়', 'No linked goal')}</option>
              {goals.filter((g) => g.horizon === 'WEEKLY').map((g) => (
                <option key={g.id} value={g.id}>{g.title}</option>
              ))}
            </select>
          </div>
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer">
            {t('যুক্ত করুন', 'Add Task')}
          </button>
        </form>
      </Modal>

      {/* Measurable Habit Input Modal */}
      <Modal
        open={Boolean(measureHabit)}
        onClose={() => setMeasureHabit(null)}
        title={measureHabit?.title ?? ''}
        subtitle={
          measureHabit
            ? `${t('দৈনিক লক্ষ্য', 'Daily Target')}: ${formatGoalNumber(measureHabit.dailyTargetValue)} ${measureHabit.unit}`
            : undefined
        }
        maxWidth="max-w-sm"
      >
        <form onSubmit={handleSaveMeasureHabit} className="space-y-4">
          <input
            type="text"
            inputMode="decimal"
            value={measureValue}
            onChange={(e) => setMeasureValue(e.target.value)}
            placeholder="0"
            className="w-full px-4 py-3 rounded-xl border border-[#DCE9E3] text-lg font-bold text-center"
            autoFocus
          />
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('আপডেট করুন', 'Save Progress')}
          </button>
        </form>
      </Modal>

      {/* Weekly Routine Slot Modal */}
      <Modal open={slotModalOpen} onClose={() => setSlotModalOpen(false)} title={t('রুটিন স্লট যোগ করুন', 'Add Routine Slot')}>
        <form onSubmit={handleAddSlot} className="space-y-4">
          <div>
            <label className="block text-xs font-bold mb-1">{t('স্লটের নাম', 'Slot Title')}</label>
            <input type="text" value={slotTitle} onChange={(e) => setSlotTitle(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" required />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-bold mb-1">{t('ধরন', 'Type')}</label>
              <select value={slotType} onChange={(e) => setSlotType(e.target.value as ScheduleSlotType)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm bg-white">
                <option value="FIXED_TIME">{t('নির্দিষ্ট সময়', 'Fixed Time')}</option>
                <option value="ANYTIME_FLEXIBLE">{t('যে কোনো সময়', 'Anytime')}</option>
                <option value="CONDITIONAL_OR_GAP">{t('গ্যাপ মেকআপ', 'Gap / Makeup')}</option>
              </select>
            </div>
            {slotType === 'FIXED_TIME' && (
              <div>
                <label className="block text-xs font-bold mb-1">{t('সময়', 'Time')}</label>
                <input type="text" value={slotTimeLabel} onChange={(e) => setSlotTimeLabel(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm" />
              </div>
            )}
          </div>
          <div>
            <label className="block text-xs font-bold mb-1.5">{t('কোন কোন বার?', 'Days of Week')}</label>
            <div className="flex flex-wrap gap-1.5">
              {ROUTINE_DAYS.map((d) => {
                const active = slotDays.includes(d.key);
                return (
                  <button
                    key={d.key}
                    type="button"
                    onClick={() =>
                      setSlotDays((prev) =>
                        prev.includes(d.key) ? prev.filter((x) => x !== d.key) : [...prev, d.key]
                      )
                    }
                    className={`px-3 py-1.5 rounded-xl text-xs font-bold border cursor-pointer ${
                      active ? 'bg-[#0B6B53] text-white border-[#0B6B53]' : 'bg-white text-[#5C6460] border-[#DCE9E3]'
                    }`}
                  >
                    {isBn ? d.shortBn : d.shortEn}
                  </button>
                );
              })}
            </div>
          </div>
          <div>
            <label className="block text-xs font-bold mb-1">{t('সংশ্লিষ্ট গোল (ঐচ্ছিক)', 'Linked Goal (Optional)')}</label>
            <select value={slotGoalId} onChange={(e) => setSlotGoalId(e.target.value)} className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm bg-white">
              <option value="">{t('সিলেক্ট করুন', 'Select')}</option>
              {goals.filter((g) => g.horizon === 'WEEKLY').map((g) => (
                <option key={g.id} value={g.id}>{g.title}</option>
              ))}
            </select>
          </div>
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('সেভ করুন', 'Save Slot')}
          </button>
        </form>
      </Modal>
    </div>
  );
}
