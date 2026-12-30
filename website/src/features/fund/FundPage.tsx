import React, { useState } from 'react';
import { HeartHandshake, Lock, PiggyBank, Plus, ShieldCheck, Wallet } from 'lucide-react';
import {
  calculateMonthlyFundEntry,
  formatBdt,
  isInTrialPeriod,
  parseDecimalInput,
  summarizeSixMonthFundCycle,
  todayLocalIso,
  yearMonthKey,
  type SadaqahDisbursement,
} from '../../domain';
import { Modal } from '../../components/Modal';
import { generateUuid } from '../../data/mappers';
import { mapUserFacingError } from '../../data/errorMapper';
import { upsertPrivateIncome, upsertSadaqahDisbursement } from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';

export function FundPage() {
  const {
    profile,
    group,
    isManager,
    fundEntries,
    sadaqahDisbursements,
    monthlyReportSummary,
    language,
    applyOptimisticState,
    showToast,
    refreshFromCloud,
  } = useApp();
  const { t, isBn } = useT();

  const [incomeModalOpen, setIncomeModalOpen] = useState(false);
  const [incomeInput, setIncomeInput] = useState(String(profile?.privateMonthlyIncomeBdt ?? 30000));
  const [sadaqahModalOpen, setSadaqahModalOpen] = useState(false);
  const [projectTitle, setProjectTitle] = useState('');
  const [sadaqahAmount, setSadaqahAmount] = useState('');

  const myMember = group?.members.find((m) => m.userId === profile?.id) ?? null;
  const inTrial = isInTrialPeriod(profile);
  const monthlyPct = Math.round(monthlyReportSummary.overallPercent);
  const summary = summarizeSixMonthFundCycle(fundEntries, myMember?.status ?? 'ACTIVE');

  const estimatedCurrent = calculateMonthlyFundEntry(
    group?.id ?? 'solo',
    myMember?.id ?? 'me',
    yearMonthKey(todayLocalIso()),
    group?.currentCycleNumber ?? 1,
    profile?.privateMonthlyIncomeBdt ?? 0,
    monthlyPct
  );

  const handleSaveIncome = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile) return;
    const val = parseDecimalInput(incomeInput);
    if (val === null || val < 0) {
      showToast(t('সঠিক মাসিক আয়ের পরিমাণ লিখুন।', 'Enter a valid monthly income.'), 'error');
      return;
    }
    const rounded = Math.round(val);
    applyOptimisticState((prev) => ({
      ...prev,
      profile: prev.profile ? { ...prev.profile, privateMonthlyIncomeBdt: rounded } : prev.profile,
    }));
    setIncomeModalOpen(false);
    try {
      await upsertPrivateIncome(profile.id, rounded);
      showToast(t('মাসিক আয় আপডেট হয়েছে!', 'Monthly income updated!'), 'success');
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handlePublishSadaqah = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!group || !profile) return;
    const amt = parseDecimalInput(sadaqahAmount);
    if (!projectTitle.trim() || !amt || amt <= 0) return;
    const record: SadaqahDisbursement = {
      id: generateUuid(),
      groupId: group.id,
      monthKey: yearMonthKey(todayLocalIso()),
      totalSadaqahBdt: Math.round(amt),
      welfareProjectTitle: projectTitle.trim(),
      receiptUrl: 'verified://manager',
      creditedAchieverMemberIds: group.members
        .filter((m) => m.status === 'ACTIVE' && m.currentMonthCompletionPercent >= 80)
        .map((m) => m.id),
      publishedBy: profile.id,
    };
    setSadaqahModalOpen(false);
    setProjectTitle('');
    setSadaqahAmount('');
    try {
      await upsertSadaqahDisbursement(record, profile.id);
      showToast(t('সাদাকা ডিসবার্সমেন্ট প্রকাশিত হয়েছে!', 'Sadaqah disbursement published!'), 'success');
      void refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-end sm:justify-between gap-3">
        <div>
          <h1 className="text-2xl font-extrabold text-[#181C1A] tracking-tight">
            {t('পার্সোনাল ফান্ড ও সাদাকা', 'Personal Fund & Sadaqah')}
          </h1>
          <p className="text-xs text-[#5C6460] mt-0.5">
            {t('≥৮০% হলে ৫% পার্সোনাল সেভিংস • <৮০% হলে ১০% সাদাকা ফান্ড', '≥80%: 5% Personal Fund • <80%: 10% Sadaqah Fund')}
          </p>
        </div>
        <button
          type="button"
          onClick={() => {
            setIncomeInput(String(profile?.privateMonthlyIncomeBdt ?? 30000));
            setIncomeModalOpen(true);
          }}
          className="inline-flex items-center justify-center gap-1.5 px-4 py-2.5 rounded-xl bg-white border border-[#DCE9E3] text-[#074E3C] text-xs font-bold hover:bg-[#E5F4EE] cursor-pointer"
        >
          <Wallet className="w-4 h-4" />
          {t('মাসিক আয় সেট করুন', 'Edit Monthly Income')}
        </button>
      </div>

      {inTrial && (
        <div className="p-4 rounded-2xl bg-[#F7EDDA] border border-[#C8922A]/40 text-xs font-semibold text-[#8F6515]">
          {t(
            'আপনি বর্তমানে ট্রায়াল পিরিয়ডে আছেন — এই সময়ে কোনো ফান্ড জরিমানা প্রযোজ্য হবে না।',
            'You are currently in your Trial Period — no fund penalties apply.'
          )}
        </div>
      )}

      {/* Top 3 Summary Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="card-gf p-5 space-y-1.5">
          <div className="flex items-center gap-2 text-xs font-bold text-[#5C6460]">
            <Lock className="w-3.5 h-3.5 text-[#0B6B53]" />
            {t('বর্তমান মাসিক আয়', 'Monthly Income')}
          </div>
          <div className="text-2xl font-extrabold text-[#181C1A]">
            {formatBdt(profile?.privateMonthlyIncomeBdt ?? 0, isBn)}
          </div>
          <div className="text-[11px] text-[#5C6460]">
            {t('গ্রুপ সেটিংস অনুযায়ী প্রাইভেসি নিয়ন্ত্রিত', 'Controlled by group privacy toggle')}
          </div>
        </div>

        <div className="card-gf p-5 space-y-1.5">
          <div className="flex items-center gap-2 text-xs font-bold text-[#074E3C]">
            <PiggyBank className="w-4 h-4 text-[#0B6B53]" />
            {t('পার্সোনাল ভল্ট ব্যালেন্স', 'Personal Vault')}
          </div>
          <div className="text-2xl font-extrabold text-[#0B6B53]">
            {formatBdt(summary.personalVaultBalanceBdt, isBn)}
          </div>
          <div className="text-[11px] text-[#5C6460]">
            {t('৬-মাস শেষে ১০০% ফেরতযোগ্য', '100% refundable after 6-month cycle')}
          </div>
        </div>

        <div className="card-gf p-5 space-y-1.5">
          <div className="flex items-center gap-2 text-xs font-bold text-[#8F6515]">
            <HeartHandshake className="w-4 h-4 text-[#C8922A]" />
            {t('সাদাকা ফান্ডে জমা', 'Sadaqah Total')}
          </div>
          <div className="text-2xl font-extrabold text-[#8F6515]">
            {formatBdt(summary.forfeitedToSadaqahBdt, isBn)}
          </div>
          <div className="text-[11px] text-[#5C6460]">
            {t('কল্যাণমূলক কাজে ব্যবহৃত', 'Used for verified welfare projects')}
          </div>
        </div>
      </div>

      {/* Current Month Forecast */}
      <div className={`card-gf p-5 border-l-4 ${monthlyPct >= 80 ? 'border-l-[#0B6B53]' : 'border-l-[#B91C1C]'}`}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <div className="text-xs font-bold text-[#5C6460]">
              {t('চলতি মাসের প্রাক্কলিত হিসাব', 'Current Month Estimate')}
            </div>
            <div className="text-base font-extrabold text-[#181C1A] mt-0.5">
              {estimatedCurrent.pledgeRatePercent}% = {formatBdt(estimatedCurrent.amountBdt, isBn)} →{' '}
              {estimatedCurrent.destination === 'PERSONAL_FUND'
                ? t('পার্সোনাল ফান্ড', 'Personal Fund')
                : t('সাদাকা ফান্ড', 'Sadaqah Fund')}
            </div>
          </div>
          <span
            className={`inline-flex items-center gap-1 px-3 py-1.5 rounded-full text-xs font-bold ${
              monthlyPct >= 80 ? 'bg-[#E5F4EE] text-[#074E3C]' : 'bg-[#FEE2E2] text-[#B91C1C]'
            }`}
          >
            <ShieldCheck className="w-4 h-4" />
            {monthlyPct}%
          </span>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {/* Monthly Ledger */}
        <section className="card-gf p-5 space-y-3">
          <h2 className="font-extrabold text-[#181C1A]">{t('মাসিক লেজার', 'Monthly Ledger')}</h2>
          {fundEntries.length === 0 ? (
            <p className="text-xs text-[#5C6460] py-4 text-center">
              {t('এখনো কোনো প্রকাশিত মাসিক এন্ট্রি নেই।', 'No published monthly entries yet.')}
            </p>
          ) : (
            <div className="space-y-2">
              {fundEntries.map((entry) => (
                <div
                  key={entry.id}
                  className="flex items-center justify-between gap-3 p-3 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] text-sm"
                >
                  <div>
                    <div className="font-bold text-[#181C1A]">{entry.monthKey}</div>
                    <div className="text-[11px] text-[#5C6460]">
                      {entry.completionPercentage}% • {entry.pledgeRatePercent}%
                    </div>
                  </div>
                  <div className="text-right">
                    <div className="font-extrabold text-[#181C1A]">{formatBdt(entry.amountBdt, isBn)}</div>
                    <div
                      className={`text-[10.5px] font-bold ${
                        entry.destination === 'PERSONAL_FUND' ? 'text-[#0B6B53]' : 'text-[#8F6515]'
                      }`}
                    >
                      {entry.destination === 'PERSONAL_FUND'
                        ? t('পার্সোনাল', 'Personal')
                        : t('সাদাকা', 'Sadaqah')}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Sadaqah Disbursements */}
        <section className="card-gf p-5 space-y-3">
          <div className="flex items-center justify-between gap-2">
            <h2 className="font-extrabold text-[#181C1A]">
              {t('গ্রুপ সাদাকা প্রজেক্ট', 'Sadaqah Disbursements')}
            </h2>
            {isManager && group && (
              <button
                type="button"
                onClick={() => setSadaqahModalOpen(true)}
                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-[#E5F4EE] text-[#074E3C] text-xs font-bold cursor-pointer"
              >
                <Plus className="w-3.5 h-3.5" />
                {t('প্রকাশ', 'Publish')}
              </button>
            )}
          </div>
          {sadaqahDisbursements.length === 0 ? (
            <p className="text-xs text-[#5C6460] py-4 text-center">
              {t('এখনো কোনো সাদাকা প্রজেক্ট প্রকাশিত হয়নি।', 'No Sadaqah disbursements published yet.')}
            </p>
          ) : (
            <div className="space-y-2">
              {sadaqahDisbursements.map((sd) => (
                <div key={sd.id} className="p-3 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] flex items-center justify-between gap-2">
                  <div>
                    <div className="font-bold text-sm text-[#181C1A]">{sd.welfareProjectTitle}</div>
                    <div className="text-[11px] text-[#5C6460]">{sd.monthKey}</div>
                  </div>
                  <div className="font-extrabold text-sm text-[#8F6515]">
                    {formatBdt(sd.totalSadaqahBdt, isBn)}
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>

      {/* Edit Income Modal */}
      <Modal
        open={incomeModalOpen}
        onClose={() => setIncomeModalOpen(false)}
        title={t('মাসিক আয় সেট করুন', 'Set Monthly Income (BDT)')}
        maxWidth="max-w-sm"
      >
        <form onSubmit={handleSaveIncome} className="space-y-4">
          <input
            type="text"
            inputMode="numeric"
            value={incomeInput}
            onChange={(e) => setIncomeInput(e.target.value)}
            className="w-full px-4 py-3 rounded-xl border border-[#DCE9E3] text-lg font-extrabold text-center"
            required
          />
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('সেভ করুন', 'Save Income')}
          </button>
        </form>
      </Modal>

      {/* Publish Sadaqah Modal */}
      <Modal
        open={sadaqahModalOpen}
        onClose={() => setSadaqahModalOpen(false)}
        title={t('সাদাকা ডিসবার্সমেন্ট প্রকাশ করুন', 'Publish Sadaqah Disbursement')}
        maxWidth="max-w-sm"
      >
        <form onSubmit={handlePublishSadaqah} className="space-y-3.5">
          <input
            type="text"
            value={projectTitle}
            onChange={(e) => setProjectTitle(e.target.value)}
            placeholder={t('কল্যাণ প্রকল্পের নাম', 'Welfare project title')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
          <input
            type="text"
            inputMode="numeric"
            value={sadaqahAmount}
            onChange={(e) => setSadaqahAmount(e.target.value)}
            placeholder={t('টাকার পরিমাণ (৳)', 'Amount (BDT)')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('প্রকাশ করুন', 'Publish')}
          </button>
        </form>
      </Modal>
    </div>
  );
}
