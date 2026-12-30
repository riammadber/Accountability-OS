import React, { useEffect, useState } from 'react';
import {
  computeCascadeDates,
  computeProportionalTargets,
  evaluateGoalQuota,
  formatDateLabel,
  formatGoalNumber,
  GOAL_UNIT_PRESETS,
  LIFE_PRIORITIES,
  parseDecimalInput,
  resolveCascadeTargets,
  todayLocalIso,
  validateGoalDialogInput,
  type GoalCreationScope,
  type GoalHorizon,
  type GoalPriorityRank,
  type LifePriority,
  type SmartGoal,
} from '../../domain';
import { Modal } from '../../components/Modal';
import { useT } from '../../i18n/useT';

interface Props {
  open: boolean;
  onClose: () => void;
  existingGoals: SmartGoal[];
  editingGoal: SmartGoal | null;
  onCreate: (payload: {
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
  }) => Promise<void>;
  onEdit: (payload: {
    goalId: string;
    title: string;
    targetValue: number;
    unit: string;
    priorityRank: GoalPriorityRank;
    whyImportant: string;
  }) => Promise<void>;
}

export function GoalFormModal({ open, onClose, existingGoals, editingGoal, onCreate, onEdit }: Props) {
  const { t, isBn } = useT();
  const quota = evaluateGoalQuota(existingGoals);

  const [scope, setScope] = useState<GoalCreationScope>('FULL_CASCADE');
  const [startDateIso, setStartDateIso] = useState(todayLocalIso());
  const [title, setTitle] = useState('');
  const [lifePriority, setLifePriority] = useState<LifePriority>('SPIRITUAL');
  const [priorityRank, setPriorityRank] = useState<GoalPriorityRank>('PRIMARY_MUST_DO');
  const [unit, setUnit] = useState(GOAL_UNIT_PRESETS[0].unitBn);
  const [isCustomUnit, setIsCustomUnit] = useState(false);
  const [customUnit, setCustomUnit] = useState('');
  const [wText, setWText] = useState('5');
  const [mText, setMText] = useState('20');
  const [qText, setQText] = useState('60');
  const [s6Text, setS6Text] = useState('120');
  const [whyText, setWhyText] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    if (editingGoal) {
      setTitle(editingGoal.title);
      setLifePriority(editingGoal.lifePriority);
      setPriorityRank(editingGoal.priorityRank);
      setStartDateIso(editingGoal.startDateIso || todayLocalIso());
      setWhyText(editingGoal.whyImportant || '');
      const valStr = formatGoalNumber(editingGoal.targetValue);
      setWText(valStr);
      setMText(valStr);
      setQText(valStr);
      setS6Text(valStr);
      const preset = GOAL_UNIT_PRESETS.find((p) => p.unitBn === editingGoal.unit || p.unitEn === editingGoal.unit);
      if (preset) {
        setIsCustomUnit(false);
        setUnit(isBn ? preset.unitBn : preset.unitEn);
        setCustomUnit('');
      } else if (editingGoal.unit) {
        setIsCustomUnit(true);
        setCustomUnit(editingGoal.unit);
      }
    } else {
      setScope('FULL_CASCADE');
      setStartDateIso(todayLocalIso());
      setTitle('');
      setLifePriority('SPIRITUAL');
      setPriorityRank('PRIMARY_MUST_DO');
      setIsCustomUnit(false);
      setUnit(isBn ? GOAL_UNIT_PRESETS[0].unitBn : GOAL_UNIT_PRESETS[0].unitEn);
      setCustomUnit('');
      setWText('5');
      setMText('20');
      setQText('60');
      setS6Text('120');
      setWhyText('');
    }
  }, [open, editingGoal, isBn]);

  const applyAnchor = (horizon: GoalHorizon, raw: string) => {
    if (horizon === 'WEEKLY') setWText(raw);
    if (horizon === 'MONTHLY') setMText(raw);
    if (horizon === 'QUARTERLY') setQText(raw);
    if (horizon === 'SIX_MONTH') setS6Text(raw);

    if (editingGoal || scope !== 'FULL_CASCADE') return;
    const val = parseDecimalInput(raw);
    if (!val || val <= 0) return;
    const prop = computeProportionalTargets(horizon, val);
    if (!prop) return;
    if (horizon !== 'WEEKLY') setWText(formatGoalNumber(prop.weekly));
    if (horizon !== 'MONTHLY') setMText(formatGoalNumber(prop.monthly));
    if (horizon !== 'QUARTERLY') setQText(formatGoalNumber(prop.quarter));
    if (horizon !== 'SIX_MONTH') setS6Text(formatGoalNumber(prop.sixMonth));
  };

  const cascadeDates = computeCascadeDates(startDateIso);
  const resolvedUnit = isCustomUnit ? customUnit.trim() : unit;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const pw = parseDecimalInput(wText);
    const pm = parseDecimalInput(mText);
    const pq = parseDecimalInput(qText);
    const ps6 = parseDecimalInput(s6Text);

    if (editingGoal) {
      if (!title.trim()) {
        setError(t('গোলের নাম লিখুন।', 'Enter goal title.'));
        return;
      }
      const targetVal =
        editingGoal.horizon === 'WEEKLY'
          ? pw
          : editingGoal.horizon === 'MONTHLY'
          ? pm
          : editingGoal.horizon === 'QUARTERLY'
          ? pq
          : ps6;
      if (!targetVal || targetVal <= 0) {
        setError(t('সঠিক লক্ষ্য সংখ্যা দিন।', 'Enter a valid target number.'));
        return;
      }
      setBusy(true);
      try {
        await onEdit({
          goalId: editingGoal.id,
          title: title.trim(),
          targetValue: targetVal,
          unit: resolvedUnit || editingGoal.unit,
          priorityRank,
          whyImportant: whyText.trim(),
        });
        onClose();
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Error');
      } finally {
        setBusy(false);
      }
      return;
    }

    const err = validateGoalDialogInput({
      title,
      isCustomUnit,
      customUnitText: customUnit,
      scope,
      parsedSixMonth: ps6,
      parsedQuarter: pq,
      parsedMonthly: pm,
      parsedWeekly: pw,
      priorityRank,
      quotaStatus: quota,
      isBangla: isBn,
      isEditing: false,
    });
    if (err) {
      setError(err);
      return;
    }
    const resolved =
      scope === 'FULL_CASCADE'
        ? resolveCascadeTargets(ps6, pq, pm, pw)!
        : {
            sixMonth: ps6 ?? 0,
            quarter: pq ?? 0,
            monthly: pm ?? 0,
            weekly: pw ?? 0,
          };

    setBusy(true);
    try {
      await onCreate({
        scope,
        startDateIso,
        title: title.trim(),
        lifePriority,
        priorityRank,
        unit: resolvedUnit || '%',
        sixMonthTarget: resolved.sixMonth,
        quarterTarget: resolved.quarter,
        monthlyTarget: resolved.monthly,
        weeklyTarget: resolved.weekly,
        whyImportant: whyText.trim(),
      });
      onClose();
    } catch (e2) {
      setError(e2 instanceof Error ? e2.message : 'Error');
    } finally {
      setBusy(false);
    }
  };

  const remainingQuota = Math.max(0, quota.maxTotalInitiatives - quota.totalActiveInitiatives);

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={editingGoal ? t('গোল এডিট করুন', 'Edit SMART Goal') : t('নতুন SMART গোল সেট করুন', 'Create SMART Goal')}
      subtitle={
        !editingGoal
          ? t(`বাকি গোল কোটা: ${remainingQuota}/${quota.maxTotalInitiatives}`, `Remaining Quota: ${remainingQuota}/${quota.maxTotalInitiatives}`)
          : undefined
      }
      maxWidth="max-w-xl"
    >
      <form onSubmit={submit} className="space-y-4">
        {error && <div className="p-3 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-semibold">{error}</div>}

        {!editingGoal && (
          <>
            <div>
              <label className="block text-xs font-bold mb-1.5">{t('গোলের মেয়াদ', 'Goal Scope')}</label>
              <div className="grid grid-cols-2 sm:grid-cols-4 gap-1.5">
                {[
                  { key: 'FULL_CASCADE' as GoalCreationScope, bn: '৬ মাস (পূর্ণ)', en: '6-Month' },
                  { key: 'QUARTERLY_ONLY' as GoalCreationScope, bn: '৩ মাস', en: 'Quarterly' },
                  { key: 'MONTHLY_ONLY' as GoalCreationScope, bn: '১ মাস', en: 'Monthly' },
                  { key: 'WEEKLY_ONLY' as GoalCreationScope, bn: '১ সপ্তাহ', en: 'Weekly' },
                ].map((opt) => (
                  <button
                    key={opt.key}
                    type="button"
                    onClick={() => setScope(opt.key)}
                    className={`py-2 px-2 rounded-xl text-xs font-bold border cursor-pointer ${
                      scope === opt.key
                        ? 'bg-[#0B6B53] text-white border-[#0B6B53]'
                        : 'bg-white text-[#5C6460] border-[#DCE9E3]'
                    }`}
                  >
                    {isBn ? opt.bn : opt.en}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <label className="block text-xs font-bold mb-1">{t('শুরুর তারিখ (শেষ তারিখ অটো-হিসাব হবে)', 'Start Date (End date auto-calculates)')}</label>
              <input
                type="date"
                value={startDateIso}
                onChange={(e) => setStartDateIso(e.target.value)}
                className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
                required
              />
              <div className="text-[11px] font-semibold text-[#0B6B53] mt-1">
                {scope === 'FULL_CASCADE'
                  ? t(
                      `শেষ: ${formatDateLabel(cascadeDates.sixMonthDueDateIso, true, true)} (১ মাস: ${formatDateLabel(cascadeDates.monthlyDueDateIso, true)})`,
                      `Ends: ${formatDateLabel(cascadeDates.sixMonthDueDateIso, false, true)} (1M: ${formatDateLabel(cascadeDates.monthlyDueDateIso, false)})`
                    )
                  : scope === 'QUARTERLY_ONLY'
                  ? t(`শেষ: ${formatDateLabel(cascadeDates.quarterlyDueDateIso, true, true)}`, `Ends: ${formatDateLabel(cascadeDates.quarterlyDueDateIso, false, true)}`)
                  : scope === 'MONTHLY_ONLY'
                  ? t(`শেষ: ${formatDateLabel(cascadeDates.monthlyDueDateIso, true, true)}`, `Ends: ${formatDateLabel(cascadeDates.monthlyDueDateIso, false, true)}`)
                  : t(`শেষ: ${formatDateLabel(cascadeDates.weeklyDueDateIso, true, true)}`, `Ends: ${formatDateLabel(cascadeDates.weeklyDueDateIso, false, true)}`)}
              </div>
            </div>
          </>
        )}

        <div>
          <label className="block text-xs font-bold mb-1.5">{t('প্রাধান্য (ওয়েট)', 'Priority Rank')}</label>
          <div className="grid grid-cols-2 gap-2">
            <button
              type="button"
              onClick={() => setPriorityRank('PRIMARY_MUST_DO')}
              className={`py-2.5 px-3 rounded-xl border text-xs font-bold cursor-pointer ${
                priorityRank === 'PRIMARY_MUST_DO'
                  ? 'bg-[#F7EDDA] border-[#C8922A] text-[#8F6515]'
                  : 'bg-white border-[#DCE9E3] text-[#5C6460]'
              }`}
            >
              🥇 {t('১ম প্রাধান্য (৭০%)', '1st Priority (70%)')}
            </button>
            <button
              type="button"
              onClick={() => setPriorityRank('SECONDARY_IMPORTANT')}
              className={`py-2.5 px-3 rounded-xl border text-xs font-bold cursor-pointer ${
                priorityRank === 'SECONDARY_IMPORTANT'
                  ? 'bg-[#E5F4EE] border-[#0B6B53] text-[#074E3C]'
                  : 'bg-white border-[#DCE9E3] text-[#5C6460]'
              }`}
            >
              🥈 {t('২য় প্রাধান্য (৩০%)', '2nd Priority (30%)')}
            </button>
          </div>
        </div>

        <div>
          <label className="block text-xs font-bold mb-1">{t('গোলের নাম', 'Goal Title')}</label>
          <input
            type="text"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder={t('যেমন: কুরআন মুখস্থ / ফ্রিল্যান্সিং স্কিল', 'e.g. Memorize Juz Amma / Learn React')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
        </div>

        <div className="grid grid-cols-2 gap-3">
          <div>
            <label className="block text-xs font-bold mb-1">{t('জীবনের খাত', 'Life Sector')}</label>
            <select
              value={lifePriority}
              onChange={(e) => setLifePriority(e.target.value as LifePriority)}
              className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm bg-white"
            >
              {LIFE_PRIORITIES.map((lp) => (
                <option key={lp.key} value={lp.key}>
                  {lp.emoji} {isBn ? lp.titleBn : lp.titleEn}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-bold mb-1">{t('একক (Unit)', 'Unit')}</label>
            <select
              value={isCustomUnit ? '__CUSTOM__' : unit}
              onChange={(e) => {
                if (e.target.value === '__CUSTOM__') setIsCustomUnit(true);
                else {
                  setIsCustomUnit(false);
                  setUnit(e.target.value);
                }
              }}
              className="w-full px-3 py-2.5 rounded-xl border border-[#DCE9E3] text-sm bg-white"
            >
              {GOAL_UNIT_PRESETS.map((p) => (
                <option key={p.unitEn} value={isBn ? p.unitBn : p.unitEn}>
                  {isBn ? p.unitBn : p.unitEn}
                </option>
              ))}
              <option value="__CUSTOM__">{t('কাস্টম...', 'Custom...')}</option>
            </select>
          </div>
        </div>

        {isCustomUnit && (
          <input
            type="text"
            value={customUnit}
            onChange={(e) => setCustomUnit(e.target.value)}
            placeholder={t('কাস্টম এককের নাম লিখুন', 'Type custom unit name')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
          />
        )}

        {/* Target Inputs */}
        {editingGoal ? (
          <div>
            <label className="block text-xs font-bold mb-1">{t('লক্ষ্য সংখ্যা', 'Target Value')}</label>
            <input
              type="text"
              inputMode="decimal"
              value={
                editingGoal.horizon === 'WEEKLY'
                  ? wText
                  : editingGoal.horizon === 'MONTHLY'
                  ? mText
                  : editingGoal.horizon === 'QUARTERLY'
                  ? qText
                  : s6Text
              }
              onChange={(e) => applyAnchor(editingGoal.horizon, e.target.value)}
              className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm font-bold"
            />
          </div>
        ) : scope === 'FULL_CASCADE' ? (
          <div className="grid grid-cols-2 gap-3 p-3.5 rounded-2xl bg-[#F2FAF7] border border-[#DCE9E3]">
            <div>
              <label className="block text-xs font-bold mb-1">{t('সাপ্তাহিক লক্ষ্য', 'Weekly Target')}</label>
              <input type="text" inputMode="decimal" value={wText} onChange={(e) => applyAnchor('WEEKLY', e.target.value)} className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm font-bold" />
            </div>
            <div>
              <label className="block text-xs font-bold mb-1">{t('মাসিক লক্ষ্য (৪×)', 'Monthly (4×)')}</label>
              <input type="text" inputMode="decimal" value={mText} onChange={(e) => applyAnchor('MONTHLY', e.target.value)} className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm font-bold" />
            </div>
            <div>
              <label className="block text-xs font-bold mb-1">{t('কোয়ার্টার (৩ মাস)', 'Quarter (3M)')}</label>
              <input type="text" inputMode="decimal" value={qText} onChange={(e) => applyAnchor('QUARTERLY', e.target.value)} className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm font-bold" />
            </div>
            <div>
              <label className="block text-xs font-bold mb-1">{t('৬ মাসের লক্ষ্য', '6-Month Target')}</label>
              <input type="text" inputMode="decimal" value={s6Text} onChange={(e) => applyAnchor('SIX_MONTH', e.target.value)} className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm font-bold" />
            </div>
          </div>
        ) : scope === 'QUARTERLY_ONLY' ? (
          <div>
            <label className="block text-xs font-bold mb-1">{t('৩ মাসের লক্ষ্য সংখ্যা', 'Quarterly Target')}</label>
            <input type="text" inputMode="decimal" value={qText} onChange={(e) => setQText(e.target.value)} className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm font-bold" />
          </div>
        ) : scope === 'MONTHLY_ONLY' ? (
          <div>
            <label className="block text-xs font-bold mb-1">{t('মাসিক লক্ষ্য সংখ্যা', 'Monthly Target')}</label>
            <input type="text" inputMode="decimal" value={mText} onChange={(e) => setMText(e.target.value)} className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm font-bold" />
          </div>
        ) : (
          <div>
            <label className="block text-xs font-bold mb-1">{t('সাপ্তাহিক লক্ষ্য সংখ্যা', 'Weekly Target')}</label>
            <input type="text" inputMode="decimal" value={wText} onChange={(e) => setWText(e.target.value)} className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm font-bold" />
          </div>
        )}

        <div>
          <label className="block text-xs font-bold mb-1">{t('কেন এটি গুরুত্বপূর্ণ? (ঐচ্ছিক)', 'Why is this important? (Optional)')}</label>
          <textarea
            rows={2}
            value={whyText}
            onChange={(e) => setWhyText(e.target.value)}
            className="w-full px-3.5 py-2 rounded-xl border border-[#DCE9E3] text-sm"
          />
        </div>

        <button
          type="submit"
          disabled={busy}
          className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer disabled:opacity-50"
        >
          {busy ? t('সেভ হচ্ছে...', 'Saving...') : t('গোল সেভ করুন', 'Save Goal')}
        </button>
      </form>
    </Modal>
  );
}
