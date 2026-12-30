import React, { useEffect, useState } from 'react';
import {
  computeTrialDurationDays,
  computeTrialEndDateIso,
  formatDateLabel,
  MAX_TRIAL_DAYS,
  MIN_TRIAL_DAYS,
  todayLocalIso,
  validateTrialDurationDays,
} from '../../domain';
import { Modal } from '../../components/Modal';
import { ToggleSwitch } from '../../components/ToggleSwitch';
import { useT } from '../../i18n/useT';

interface Props {
  open: boolean;
  onClose: () => void;
  initialTrialStart: string | null | undefined;
  initialTrialEnd: string | null | undefined;
  initialProgramStart: string | null | undefined;
  onSave: (trialStart: string | null, trialEnd: string | null, programStart: string | null) => Promise<void>;
}

export function TrialScheduleModal({
  open,
  onClose,
  initialTrialStart,
  initialTrialEnd,
  initialProgramStart,
  onSave,
}: Props) {
  const { t, isBn } = useT();
  const [enabled, setEnabled] = useState(false);
  const [startDate, setStartDate] = useState(todayLocalIso());
  const [durationText, setDurationText] = useState('7');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!open) return;
    setError(null);
    const hasTrial = Boolean(initialTrialStart && initialTrialEnd);
    setEnabled(hasTrial);
    setStartDate(initialTrialStart || todayLocalIso());
    const days = computeTrialDurationDays(initialTrialStart, initialTrialEnd);
    setDurationText(String(days ?? 7));
  }, [open, initialTrialStart, initialTrialEnd]);

  const parsedCheck = validateTrialDurationDays(durationText, isBn);
  const computedEnd =
    enabled && parsedCheck.days ? computeTrialEndDateIso(startDate, parsedCheck.days) : null;

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (enabled && !parsedCheck.days) {
      setError(parsedCheck.error);
      return;
    }
    setBusy(true);
    try {
      await onSave(
        enabled ? startDate : null,
        enabled && parsedCheck.days ? computeTrialEndDateIso(startDate, parsedCheck.days) : null,
        initialProgramStart ?? null
      );
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={t('ট্রায়াল পিরিয়ড সেটিংস', 'Trial Period Settings')}
      subtitle={t(
        'ট্রায়াল চলাকালীন কোনো ফান্ড জরিমানা হবে না (১–৩০ দিন)।',
        'No fund penalty applies during Trial Period (1–30 days).'
      )}
      maxWidth="max-w-md"
    >
      <form onSubmit={submit} className="space-y-4">
        {error && <div className="p-3 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-semibold">{error}</div>}

        <div className="flex items-center justify-between gap-3 p-3.5 rounded-2xl bg-[#F2FAF7] border border-[#DCE9E3]">
          <div>
            <div className="text-sm font-bold text-[#181C1A]">
              {t('ট্রায়াল পিরিয়ড চালু রাখুন', 'Enable Trial Period')}
            </div>
            <div className="text-[11px] text-[#5C6460]">
              {t('নতুন সদস্যদের প্র্যাকটিস সময়', 'Practice window before formal pledge cycle')}
            </div>
          </div>
          <ToggleSwitch checked={enabled} onChange={setEnabled} ariaLabel="Toggle Trial Period" />
        </div>

        {enabled && (
          <div className="space-y-3 p-4 rounded-2xl bg-white border border-[#DCE9E3]">
            <div>
              <label className="block text-xs font-bold mb-1">{t('শুরুর তারিখ', 'Trial Start Date')}</label>
              <input
                type="date"
                value={startDate}
                onChange={(e) => setStartDate(e.target.value)}
                className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
                required
              />
            </div>

            <div>
              <label className="block text-xs font-bold mb-1">
                {t(
                  `কত দিনের ট্রায়াল (${MIN_TRIAL_DAYS}–${MAX_TRIAL_DAYS} দিন)`,
                  `Trial Duration (${MIN_TRIAL_DAYS}–${MAX_TRIAL_DAYS} days)`
                )}
              </label>
              <input
                type="text"
                inputMode="numeric"
                value={durationText}
                onChange={(e) => setDurationText(e.target.value)}
                placeholder="7"
                className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
                required
              />
              <div className="flex gap-2 mt-2">
                {[3, 7, 14, 30].map((d) => (
                  <button
                    key={d}
                    type="button"
                    onClick={() => setDurationText(String(d))}
                    className="px-3 py-1 rounded-lg bg-[#E5F4EE] text-[#074E3C] text-xs font-bold cursor-pointer hover:bg-[#DCE9E3]"
                  >
                    {d}d
                  </button>
                ))}
              </div>
            </div>

            {computedEnd && (
              <div className="text-xs font-semibold text-[#0B6B53] bg-[#E5F4EE] px-3 py-2 rounded-xl">
                {t(
                  `শেষ হবে: ${formatDateLabel(computedEnd, true, true)}`,
                  `Ends on: ${formatDateLabel(computedEnd, false, true)}`
                )}
              </div>
            )}
          </div>
        )}

        <button
          type="submit"
          disabled={busy}
          className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer disabled:opacity-50"
        >
          {busy ? t('সেভ হচ্ছে...', 'Saving...') : t('সেভ করুন', 'Save Schedule')}
        </button>
      </form>
    </Modal>
  );
}
