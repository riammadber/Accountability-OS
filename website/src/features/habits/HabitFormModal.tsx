import React, { useEffect, useState } from 'react';
import {
  GOAL_UNIT_PRESETS,
  HABIT_TIERS,
  LIFE_PRIORITIES,
  parseDecimalInput,
  ROUTINE_DAYS,
  validateHabitDialogInput,
  type Habit,
  type HabitMeasurementMode,
  type HabitTier,
  type LifePriority,
  type RoutineDay,
} from '../../domain';
import { Modal } from '../../components/Modal';
import { useT } from '../../i18n/useT';

interface Props {
  open: boolean;
  onClose: () => void;
  existingHabits: Habit[];
  editingHabit: Habit | null;
  onSave: (data: {
    title: string;
    tier: HabitTier;
    lifePriority: LifePriority;
    scheduledDays: RoutineDay[];
    measurementMode: HabitMeasurementMode;
    dailyTargetValue: number;
    unit: string;
  }) => Promise<void>;
}

export function HabitFormModal({ open, onClose, existingHabits, editingHabit, onSave }: Props) {
  const { t, isBn } = useT();
  const [title, setTitle] = useState('');
  const [tier, setTier] = useState<HabitTier>('FIRST_MUST_DO');
  const [lifePriority, setLifePriority] = useState<LifePriority>('SPIRITUAL');
  const [selectedDays, setSelectedDays] = useState<RoutineDay[]>(ROUTINE_DAYS.map((d) => d.key));
  const [mode, setMode] = useState<HabitMeasurementMode>('CHECKBOX');
  const [dailyTarget, setDailyTarget] = useState('5');
  const [unit, setUnit] = useState(GOAL_UNIT_PRESETS[0].unitBn);
  const [isCustomUnit, setIsCustomUnit] = useState(false);
  const [customUnit, setCustomUnit] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    if (editingHabit) {
      setTitle(editingHabit.title);
      setTier(editingHabit.tier);
      setLifePriority(editingHabit.lifePriority);
      setSelectedDays(editingHabit.scheduledDays);
      setMode(editingHabit.measurementMode);
      setDailyTarget(String(editingHabit.dailyTargetValue));
      const matchedPreset = GOAL_UNIT_PRESETS.find(
        (p) => p.unitBn === editingHabit.unit || p.unitEn === editingHabit.unit
      );
      if (matchedPreset) {
        setIsCustomUnit(false);
        setUnit(isBn ? matchedPreset.unitBn : matchedPreset.unitEn);
        setCustomUnit('');
      } else if (editingHabit.unit) {
        setIsCustomUnit(true);
        setCustomUnit(editingHabit.unit);
      } else {
        setIsCustomUnit(false);
        setUnit(isBn ? GOAL_UNIT_PRESETS[0].unitBn : GOAL_UNIT_PRESETS[0].unitEn);
      }
    } else {
      setTitle('');
      setTier('FIRST_MUST_DO');
      setLifePriority('SPIRITUAL');
      setSelectedDays(ROUTINE_DAYS.map((d) => d.key));
      setMode('CHECKBOX');
      setDailyTarget('5');
      setIsCustomUnit(false);
      setUnit(isBn ? GOAL_UNIT_PRESETS[1].unitBn : GOAL_UNIT_PRESETS[1].unitEn);
      setCustomUnit('');
    }
  }, [open, editingHabit, isBn]);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    const tierCount = existingHabits.filter((h) => h.tier === tier).length;
    const parsedTarget = parseDecimalInput(dailyTarget);
    const err = validateHabitDialogInput({
      title,
      tier,
      tierCount,
      selectedDays,
      measurementMode: mode,
      parsedDailyTarget: parsedTarget,
      isCustomUnit,
      customUnitText: customUnit,
      isBangla: isBn,
      isEditingExisting: Boolean(editingHabit),
    });
    if (err) {
      setError(err);
      return;
    }
    setBusy(true);
    try {
      await onSave({
        title: title.trim(),
        tier,
        lifePriority,
        scheduledDays: selectedDays,
        measurementMode: mode,
        dailyTargetValue: mode === 'MEASURABLE' ? parsedTarget ?? 1 : 1,
        unit: mode === 'MEASURABLE' ? (isCustomUnit ? customUnit.trim() : unit) : '',
      });
      onClose();
    } catch (e2) {
      setError(e2 instanceof Error ? e2.message : 'Error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={editingHabit ? t('অভ্যাস এডিট করুন', 'Edit Habit') : t('নতুন অভ্যাস যোগ করুন', 'Add New Habit')}
    >
      <form onSubmit={submit} className="space-y-4">
        {error && <div className="p-3 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-semibold">{error}</div>}

        <div>
          <label className="block text-xs font-bold mb-1">{t('অভ্যাসের নাম', 'Habit Name')}</label>
          <input
            type="text"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder={t('যেমন: ৫ ওয়াক্ত নামাজ / ৩০ মিনিট পড়া', 'e.g. 5 Daily Prayers / Read 30 mins')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
        </div>

        <div>
          <label className="block text-xs font-bold mb-1.5">{t('প্রাধান্য স্তর', 'Priority Tier')}</label>
          <div className="space-y-2">
            {HABIT_TIERS.map((ht) => {
              const count = existingHabits.filter((h) => h.tier === ht.key).length;
              const active = tier === ht.key;
              return (
                <button
                  key={ht.key}
                  type="button"
                  onClick={() => setTier(ht.key)}
                  className={`w-full flex items-center justify-between px-3.5 py-2.5 rounded-xl border text-left text-xs cursor-pointer ${
                    active ? 'bg-[#E5F4EE] border-[#0B6B53] text-[#074E3C]' : 'bg-white border-[#DCE9E3] text-[#5C6460]'
                  }`}
                >
                  <div>
                    <div className="font-bold">{isBn ? ht.titleBn : ht.titleEn}</div>
                    <div className="text-[11px] opacity-80">{isBn ? ht.subtitleBn : ht.subtitleEn}</div>
                  </div>
                  <span className="font-bold px-2 py-0.5 rounded-full bg-white/80">
                    {count}/{ht.maxRecommended}
                  </span>
                </button>
              );
            })}
          </div>
        </div>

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
          <label className="block text-xs font-bold mb-1.5">{t('পরিমাপের ধরন', 'Tracking Mode')}</label>
          <div className="grid grid-cols-2 p-1 rounded-xl bg-[#E8F3EE]">
            <button
              type="button"
              onClick={() => setMode('CHECKBOX')}
              className={`py-2 rounded-lg text-xs font-bold cursor-pointer ${
                mode === 'CHECKBOX' ? 'bg-[#0B6B53] text-white' : 'text-[#5C6460]'
              }`}
            >
              {t('সাধারণ টিক (হ্যাঁ/না)', 'Simple Check')}
            </button>
            <button
              type="button"
              onClick={() => setMode('MEASURABLE')}
              className={`py-2 rounded-lg text-xs font-bold cursor-pointer ${
                mode === 'MEASURABLE' ? 'bg-[#0B6B53] text-white' : 'text-[#5C6460]'
              }`}
            >
              {t('সংখ্যাভিত্তিক', 'Measurable')}
            </button>
          </div>
        </div>

        {mode === 'MEASURABLE' && (
          <div className="grid grid-cols-2 gap-3 p-3 rounded-xl bg-[#F2FAF7] border border-[#DCE9E3]">
            <div>
              <label className="block text-xs font-bold mb-1">{t('দৈনিক লক্ষ্য', 'Daily Target')}</label>
              <input
                type="text"
                inputMode="decimal"
                value={dailyTarget}
                onChange={(e) => setDailyTarget(e.target.value)}
                className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm"
              />
            </div>
            <div>
              <label className="block text-xs font-bold mb-1">{t('একক', 'Unit')}</label>
              <select
                value={isCustomUnit ? '__CUSTOM__' : unit}
                onChange={(e) => {
                  if (e.target.value === '__CUSTOM__') setIsCustomUnit(true);
                  else {
                    setIsCustomUnit(false);
                    setUnit(e.target.value);
                  }
                }}
                className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm"
              >
                {GOAL_UNIT_PRESETS.map((p) => (
                  <option key={p.unitEn} value={isBn ? p.unitBn : p.unitEn}>
                    {isBn ? p.unitBn : p.unitEn}
                  </option>
                ))}
                <option value="__CUSTOM__">{t('কাস্টম...', 'Custom...')}</option>
              </select>
            </div>
            {isCustomUnit && (
              <div className="col-span-2">
                <input
                  type="text"
                  value={customUnit}
                  onChange={(e) => setCustomUnit(e.target.value)}
                  placeholder={t('কাস্টম এককের নাম লিখুন', 'Custom unit name')}
                  className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] bg-white text-sm"
                />
              </div>
            )}
          </div>
        )}

        <div>
          <div className="flex items-center justify-between mb-1.5">
            <label className="text-xs font-bold">{t('কোন কোন বারে করবেন?', 'Scheduled Days')}</label>
            <button
              type="button"
              onClick={() => setSelectedDays(ROUTINE_DAYS.map((d) => d.key))}
              className="text-[11px] font-bold text-[#0B6B53] hover:underline cursor-pointer"
            >
              {t('প্রতিদিন (৭)', 'Every Day (7)')}
            </button>
          </div>
          <div className="grid grid-cols-7 gap-1.5">
            {ROUTINE_DAYS.map((d) => {
              const active = selectedDays.includes(d.key);
              return (
                <button
                  key={d.key}
                  type="button"
                  onClick={() =>
                    setSelectedDays((prev) =>
                      prev.includes(d.key) ? prev.filter((x) => x !== d.key) : [...prev, d.key]
                    )
                  }
                  className={`py-2 rounded-xl text-[11px] font-bold border cursor-pointer ${
                    active ? 'bg-[#0B6B53] text-white border-[#0B6B53]' : 'bg-white text-[#5C6460] border-[#DCE9E3]'
                  }`}
                >
                  {isBn ? d.shortBn : d.shortEn}
                </button>
              );
            })}
          </div>
        </div>

        <button
          type="submit"
          disabled={busy}
          className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer disabled:opacity-50"
        >
          {busy ? t('সেভ হচ্ছে...', 'Saving...') : t('অভ্যাস সেভ করুন', 'Save Habit')}
        </button>
      </form>
    </Modal>
  );
}
