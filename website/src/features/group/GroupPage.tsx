import React, { useState } from 'react';
import {
  Check,
  CheckCircle2,
  Copy,
  Crown,
  Heart,
  LogOut,
  Plus,
  Shield,
  Trophy,
  Users,
  Wallet,
  X,
} from 'lucide-react';
import {
  formatBdt,
  memberCycleStatusLabel,
  toBanglaDigits,
  type GroupMember,
  type WeeklySubmission,
} from '../../domain';
import { CircularThresholdGauge } from '../../components/CircularThresholdGauge';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { Modal } from '../../components/Modal';
import { generateUuid } from '../../data/mappers';
import { mapUserFacingError } from '../../data/errorMapper';
import {
  captainVerifyWeeklySubmission,
  createAccountabilityGroup,
  encourageWeeklySubmission,
  leaveAccountabilityGroup,
  requestJoinGroupByCode,
  respondToGroupInvitation,
  upsertWeeklySubmission,
} from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';
import { MemberProgressModal } from './MemberProgressModal';

export function GroupPage() {
  const {
    profile,
    group,
    hasPendingJoin,
    isManager,
    isSuperAdmin,
    weeklySubmissions,
    incomingInvitations,
    todaySummary,
    setRoute,
    language,
    showToast,
    refreshFromCloud,
  } = useApp();
  const { t, isBn } = useT();

  const [subTab, setSubTab] = useState<'daily' | 'weekly' | 'leaderboard'>('daily');
  const [inspectMember, setInspectMember] = useState<GroupMember | null>(null);
  const [leaveOpen, setLeaveOpen] = useState(false);

  // Solo forms
  const [newGroupName, setNewGroupName] = useState('');
  const [newGroupDesc, setNewGroupDesc] = useState('');
  const [joinCode, setJoinCode] = useState('');
  const [busy, setBusy] = useState(false);

  // Weekly submit modal
  const [submitModalOpen, setSubmitModalOpen] = useState(false);
  const [weekLabel, setWeekLabel] = useState('');
  const [weekTarget, setWeekTarget] = useState('');
  const [weekDone, setWeekDone] = useState('');
  const [weekNext, setWeekNext] = useState('');
  const [weekWhyNot, setWeekWhyNot] = useState('');

  const handleCopyCode = async () => {
    if (!group?.inviteCode) return;
    try {
      await navigator.clipboard.writeText(group.inviteCode);
      showToast(t('গ্রুপ কোড কপি হয়েছে!', 'Group invite code copied!'), 'success');
    } catch {
      showToast(group.inviteCode, 'info');
    }
  };

  const handleCreateGroup = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!newGroupName.trim()) return;
    setBusy(true);
    try {
      await createAccountabilityGroup(newGroupName, newGroupDesc);
      showToast(t('নতুন গ্রুপ তৈরি হয়েছে!', 'Group created successfully!'), 'success');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    } finally {
      setBusy(false);
    }
  };

  const handleJoinGroup = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!joinCode.trim()) return;
    setBusy(true);
    try {
      await requestJoinGroupByCode(joinCode);
      showToast(t('গ্রুপে জয়েনের অনুরোধ পাঠানো হয়েছে!', 'Join request submitted!'), 'success');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    } finally {
      setBusy(false);
    }
  };

  const handleRespondInvite = async (invitationId: string, accept: boolean) => {
    try {
      await respondToGroupInvitation(invitationId, accept);
      showToast(
        accept ? t('গ্রুপে যুক্ত হয়েছেন!', 'Joined group!') : t('আমন্ত্রণ বাতিল করা হয়েছে।', 'Invitation declined.'),
        accept ? 'success' : 'info'
      );
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleWeeklySubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!group || !profile) return;
    const myMember = group.members.find((m) => m.userId === profile.id);
    if (!myMember) return;
    const pct = Math.round(todaySummary.overallPercent);
    const sub: WeeklySubmission = {
      id: generateUuid(),
      groupId: group.id,
      subTeamId: myMember.subTeamId,
      memberId: myMember.id,
      memberName: myMember.fullName,
      memberInitials: myMember.avatarInitials,
      weekLabel: weekLabel.trim() || 'Current Week',
      weeklyTarget: weekTarget.trim(),
      completedSummary: weekDone.trim(),
      completionPercentage: pct,
      isTargetMet: pct >= 80,
      whyNotMet: weekWhyNot.trim(),
      nextWeekImprovement: weekNext.trim() || '-',
      encouragementsCount: 0,
      captainVerified: false,
    };
    try {
      await upsertWeeklySubmission(sub);
      setSubmitModalOpen(false);
      setWeekTarget('');
      setWeekDone('');
      setWeekNext('');
      setWeekWhyNot('');
      showToast(t('সাপ্তাহিক আপডেট জমা দেওয়া হয়েছে!', 'Weekly submission posted!'), 'success');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const activeMembers = (group?.members ?? []).filter((m) => m.status === 'ACTIVE');
  const sortedLeaderboard = [...activeMembers].sort(
    (a, b) => b.currentMonthCompletionPercent - a.currentMonthCompletionPercent
  );
  const myMember = activeMembers.find((m) => m.userId === profile?.id);
  const isCaptain = group?.subTeams.some((st) => st.currentCaptainUserId === profile?.id) ?? false;

  return (
    <div className="space-y-5">
      {/* Incoming Group Invitations Banner */}
      {incomingInvitations.length > 0 && (
        <div className="space-y-2">
          {incomingInvitations.map((inv) => (
            <div
              key={inv.id}
              className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 rounded-2xl bg-[#E5F4EE] border border-[#0B6B53]/30"
            >
              <div>
                <div className="text-xs font-extrabold text-[#074E3C]">
                  {t('নতুন গ্রুপের আমন্ত্রণ', 'Group Invitation')}
                </div>
                <div className="text-sm font-bold text-[#181C1A]">{inv.groupName}</div>
                <div className="text-xs text-[#5C6460]">
                  {t(`${inv.invitedByName} আপনাকে আমন্ত্রণ জানিয়েছেন`, `Invited by ${inv.invitedByName}`)}
                </div>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <button
                  type="button"
                  onClick={() => handleRespondInvite(inv.id, true)}
                  className="inline-flex items-center gap-1 px-3.5 py-2 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
                >
                  <Check className="w-3.5 h-3.5" />
                  {t('গ্রহণ করুন', 'Accept')}
                </button>
                <button
                  type="button"
                  onClick={() => handleRespondInvite(inv.id, false)}
                  className="inline-flex items-center gap-1 px-3 py-2 rounded-xl bg-white border border-[#DCE9E3] text-[#5C6460] text-xs font-bold cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                  {t('বাতিল', 'Decline')}
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      {!group ? (
        /* Solo Mode / Pending Join View */
        <div className="space-y-5">
          <div>
            <h1 className="text-2xl font-extrabold text-[#181C1A]">
              {t('অ্যাকাউন্টেবিলিটি গ্রুপ', 'Accountability Group')}
            </h1>
            <p className="text-xs text-[#5C6460] mt-0.5">
              {hasPendingJoin
                ? t('আপনার গ্রুপ জয়েন অনুরোধ ম্যানেজারের অনুমোদনের অপেক্ষায় আছে।', 'Your join request is awaiting Manager approval.')
                : t('নতুন গ্রুপ তৈরি করুন অথবা গ্রুপ কোড দিয়ে জয়েন করুন।', 'Create a new group or join one using an invite code.')}
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <form onSubmit={handleJoinGroup} className="card-gf p-5 space-y-3.5">
              <div className="w-10 h-10 rounded-2xl bg-[#E5F4EE] text-[#0B6B53] flex items-center justify-center">
                <Users className="w-5 h-5" />
              </div>
              <h2 className="text-lg font-extrabold text-[#181C1A]">{t('কোড দিয়ে জয়েন করুন', 'Join with Invite Code')}</h2>
              <input
                type="text"
                value={joinCode}
                onChange={(e) => setJoinCode(e.target.value.toUpperCase())}
                placeholder="AOS-XXXXXXXX"
                className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] font-mono uppercase text-sm"
                required
              />
              <button
                type="submit"
                disabled={busy}
                className="w-full py-2.5 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer disabled:opacity-50"
              >
                {t('জয়েন রিকোয়েস্ট পাঠান', 'Request to Join')}
              </button>
            </form>

            <form onSubmit={handleCreateGroup} className="card-gf p-5 space-y-3.5">
              <div className="w-10 h-10 rounded-2xl bg-[#F7EDDA] text-[#8F6515] flex items-center justify-center">
                <Plus className="w-5 h-5" />
              </div>
              <h2 className="text-lg font-extrabold text-[#181C1A]">{t('নতুন গ্রুপ তৈরি করুন', 'Create New Group')}</h2>
              <input
                type="text"
                value={newGroupName}
                onChange={(e) => setNewGroupName(e.target.value)}
                placeholder={t('গ্রুপের নাম', 'Group Name')}
                className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
                required
              />
              <input
                type="text"
                value={newGroupDesc}
                onChange={(e) => setNewGroupDesc(e.target.value)}
                placeholder={t('সংক্ষিপ্ত বিবরণ (ঐচ্ছিক)', 'Short description (optional)')}
                className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
              />
              <button
                type="submit"
                disabled={busy}
                className="w-full py-2.5 rounded-xl bg-[#074E3C] hover:bg-[#0B6B53] text-white font-bold text-sm cursor-pointer disabled:opacity-50"
              >
                {t('গ্রুপ তৈরি করুন', 'Create Group')}
              </button>
            </form>
          </div>
        </div>
      ) : (
        /* Active Group View */
        <div className="space-y-5">
          {/* Group Header */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <h1 className="text-2xl font-extrabold text-[#181C1A] tracking-tight">{group.name}</h1>
              <div className="flex flex-wrap items-center gap-2 mt-1 text-xs text-[#5C6460]">
                <span>
                  {isBn
                    ? `${toBanglaDigits(activeMembers.length)} সদস্য`
                    : `${activeMembers.length} members`}
                </span>
                <span>•</span>
                <button
                  type="button"
                  onClick={handleCopyCode}
                  className="inline-flex items-center gap-1 font-mono font-bold text-[#0B6B53] hover:underline cursor-pointer"
                >
                  {group.inviteCode}
                  <Copy className="w-3.5 h-3.5" />
                </button>
              </div>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              {isManager && (
                <button
                  type="button"
                  onClick={() => setRoute('manager')}
                  className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
                >
                  <Shield className="w-4 h-4" />
                  {t('ম্যানেজার কনসোল', 'Manager Console')}
                </button>
              )}
              {isSuperAdmin && (
                <button
                  type="button"
                  onClick={() => setRoute('superadmin')}
                  className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#F7EDDA] text-[#8F6515] text-xs font-bold cursor-pointer"
                >
                  <Crown className="w-4 h-4" />
                  {t('সুপার অ্যাডমিন', 'Super Admin')}
                </button>
              )}
              <button
                type="button"
                onClick={() => setLeaveOpen(true)}
                className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl bg-white border border-[#DCE9E3] text-[#B91C1C] text-xs font-bold hover:bg-[#FEE2E2] cursor-pointer"
              >
                <LogOut className="w-3.5 h-3.5" />
                {t('লিভ', 'Leave')}
              </button>
            </div>
          </div>

          {/* Member Progress Cards Grid */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3.5">
            {activeMembers.map((member) => {
              const cycle = memberCycleStatusLabel(member, isBn);
              return (
                <button
                  key={member.id}
                  type="button"
                  onClick={() => setInspectMember(member)}
                  className="card-gf p-4 text-left hover:border-[#0B6B53]/50 transition-colors cursor-pointer flex items-center gap-3.5"
                >
                  <CircularThresholdGauge
                    percent={member.currentMonthCompletionPercent}
                    size={62}
                    strokeWidth={6}
                    darkSurface={false}
                    showSubLabel={false}
                  />
                  <div className="min-w-0 flex-1 space-y-1">
                    <div className="font-bold text-sm text-[#181C1A] truncate">{member.fullName}</div>
                    <div className="flex flex-wrap items-center gap-1 text-[10px] font-bold">
                      <span
                        className={`px-2 py-0.5 rounded-full ${
                          member.role === 'MANAGER'
                            ? 'bg-[#E5F4EE] text-[#074E3C]'
                            : member.role === 'CAPTAIN'
                            ? 'bg-[#F7EDDA] text-[#8F6515]'
                            : 'bg-[#F2FAF7] text-[#5C6460]'
                        }`}
                      >
                        {member.role}
                      </span>
                      {cycle && (
                        <span className="px-2 py-0.5 rounded-full bg-[#E8F3EE] text-[#0B6B53]">{cycle}</span>
                      )}
                    </div>
                    <div className="flex items-center gap-2 text-[11px] text-[#5C6460] font-semibold">
                      <span>{t('গোল', 'G')}: {member.goalCompletionPercent}%</span>
                      <span>•</span>
                      <span>{t('অভ্যাস', 'H')}: {member.habitCompletionPercent}%</span>
                    </div>
                    {member.visibleMonthlyIncomeBdt !== null && member.visibleMonthlyIncomeBdt !== undefined && (
                      <div className="inline-flex items-center gap-1 text-[11px] font-bold text-[#0B6B53]">
                        <Wallet className="w-3 h-3" />
                        {formatBdt(member.visibleMonthlyIncomeBdt, isBn)}
                      </div>
                    )}
                  </div>
                </button>
              );
            })}
          </div>

          {/* Sub-Tabs */}
          <div className="grid grid-cols-3 p-1 rounded-2xl bg-[#E8F3EE] max-w-md">
            {[
              { id: 'daily' as const, bn: 'দৈনিক আপডেট', en: 'Daily' },
              { id: 'weekly' as const, bn: 'সাপ্তাহিক সাবমিট', en: 'Weekly' },
              { id: 'leaderboard' as const, bn: 'লিডারবোর্ড', en: 'Leaderboard' },
            ].map((tb) => (
              <button
                key={tb.id}
                type="button"
                onClick={() => setSubTab(tb.id)}
                className={`py-2 rounded-xl text-xs font-bold cursor-pointer ${
                  subTab === tb.id ? 'bg-[#0B6B53] text-white shadow-sm' : 'text-[#5C6460]'
                }`}
              >
                {isBn ? tb.bn : tb.en}
              </button>
            ))}
          </div>

          {subTab === 'daily' && (
            <div className="card-gf p-5 text-sm text-[#5C6460]">
              {t(
                'যেকোনো সদস্যের কার্ডে ক্লিক করে তার চলতি ক্যালেন্ডার মাসের বিস্তারিত রিপোর্ট দেখুন।',
                'Click any member card above to view their Calendar-Month progress report.'
              )}
            </div>
          )}

          {subTab === 'weekly' && (
            <div className="space-y-4">
              <button
                type="button"
                onClick={() => setSubmitModalOpen(true)}
                className="w-full sm:w-auto inline-flex items-center justify-center gap-2 px-5 py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer"
              >
                <Plus className="w-4 h-4" />
                {t('আমার সাপ্তাহিক আপডেট জমা দিন', 'Post Weekly Check-in')}
              </button>

              {weeklySubmissions.length === 0 ? (
                <div className="card-gf p-8 text-center text-sm text-[#5C6460]">
                  {t('এখনো কোনো সাপ্তাহিক আপডেট জমা হয়নি।', 'No weekly submissions yet.')}
                </div>
              ) : (
                <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
                  {weeklySubmissions.map((sub) => (
                    <div key={sub.id} className="card-gf p-5 space-y-3">
                      <div className="flex items-start justify-between gap-2">
                        <div>
                          <div className="font-bold text-sm text-[#181C1A]">{sub.memberName}</div>
                          <div className="text-[11px] text-[#5C6460]">{sub.weekLabel}</div>
                        </div>
                        <span
                          className={`px-2.5 py-1 rounded-full text-xs font-extrabold ${
                            sub.completionPercentage >= 80
                              ? 'bg-[#E5F4EE] text-[#074E3C]'
                              : 'bg-[#FEE2E2] text-[#B91C1C]'
                          }`}
                        >
                          {sub.completionPercentage}%
                        </span>
                      </div>
                      <div className="text-xs text-[#181C1A] space-y-1">
                        <p>
                          <strong>{t('টার্গেট:', 'Target:')}</strong> {sub.weeklyTarget}
                        </p>
                        <p>
                          <strong>{t('সম্পন্ন:', 'Done:')}</strong> {sub.completedSummary}
                        </p>
                        {sub.nextWeekImprovement && sub.nextWeekImprovement !== '-' && (
                          <p>
                            <strong>{t('পরবর্তী উন্নতি:', 'Next Week:')}</strong> {sub.nextWeekImprovement}
                          </p>
                        )}
                      </div>
                      <div className="flex items-center justify-between pt-2 border-t border-[#E8F3EE]">
                        <button
                          type="button"
                          onClick={async () => {
                            await encourageWeeklySubmission(sub.id);
                            void refreshFromCloud(true);
                          }}
                          className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#F2FAF7] text-[#0B6B53] text-xs font-bold hover:bg-[#E5F4EE] cursor-pointer"
                        >
                          <Heart className="w-3.5 h-3.5" />
                          {sub.encouragementsCount}
                        </button>
                        {sub.captainVerified ? (
                          <span className="inline-flex items-center gap-1 text-xs font-bold text-[#0B6B53]">
                            <CheckCircle2 className="w-4 h-4" />
                            {t('ভেরিফাইড', 'Verified')}
                          </span>
                        ) : (isCaptain || isManager) && myMember?.id !== sub.memberId ? (
                          <button
                            type="button"
                            onClick={async () => {
                              await captainVerifyWeeklySubmission(sub.id);
                              void refreshFromCloud(true);
                            }}
                            className="px-3 py-1.5 rounded-xl bg-[#E5F4EE] text-[#074E3C] text-xs font-bold cursor-pointer"
                          >
                            {t('ভেরিফাই করুন', 'Verify')}
                          </button>
                        ) : null}
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {subTab === 'leaderboard' && (
            <div className="card-gf overflow-hidden">
              {sortedLeaderboard.map((m, idx) => (
                <div
                  key={m.id}
                  onClick={() => setInspectMember(m)}
                  className="flex items-center justify-between gap-3 px-5 py-3.5 border-b last:border-b-0 border-[#E8F3EE] hover:bg-[#F2FAF7] cursor-pointer"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <span className="w-7 text-center font-extrabold text-sm text-[#5C6460]">
                      {idx === 0 ? <Trophy className="w-5 h-5 text-[#C8922A] mx-auto" /> : `#${idx + 1}`}
                    </span>
                    <div className="min-w-0">
                      <div className="font-bold text-sm text-[#181C1A] truncate">{m.fullName}</div>
                      <div className="text-[11px] text-[#5C6460]">
                        {t('গোল', 'Goal')}: {m.goalCompletionPercent}% • {t('অভ্যাস', 'Habit')}: {m.habitCompletionPercent}%
                      </div>
                    </div>
                  </div>
                  <span
                    className={`px-3 py-1 rounded-full text-xs font-extrabold ${
                      m.currentMonthCompletionPercent >= 80
                        ? 'bg-[#E5F4EE] text-[#074E3C]'
                        : 'bg-[#FEE2E2] text-[#B91C1C]'
                    }`}
                  >
                    {m.currentMonthCompletionPercent}%
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      <MemberProgressModal member={inspectMember} onClose={() => setInspectMember(null)} />

      <Modal
        open={submitModalOpen}
        onClose={() => setSubmitModalOpen(false)}
        title={t('সাপ্তাহিক আপডেট জমা দিন', 'Weekly Check-in')}
      >
        <form onSubmit={handleWeeklySubmit} className="space-y-3.5">
          <input
            type="text"
            value={weekLabel}
            onChange={(e) => setWeekLabel(e.target.value)}
            placeholder={t('সপ্তাহের নাম (যেমন: ডিসেম্বর সপ্তাহ ৪)', 'Week Label')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
          <textarea
            rows={2}
            value={weekTarget}
            onChange={(e) => setWeekTarget(e.target.value)}
            placeholder={t('এই সপ্তাহের মূল টার্গেট কী ছিল?', 'Weekly Target')}
            className="w-full px-3.5 py-2 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
          <textarea
            rows={2}
            value={weekDone}
            onChange={(e) => setWeekDone(e.target.value)}
            placeholder={t('কতটুকু সম্পন্ন হয়েছে?', 'What was completed?')}
            className="w-full px-3.5 py-2 rounded-xl border border-[#DCE9E3] text-sm"
            required
          />
          <input
            type="text"
            value={weekWhyNot}
            onChange={(e) => setWeekWhyNot(e.target.value)}
            placeholder={t('বাকি থাকলে কারণ (ঐচ্ছিক)', 'If below 80%, why? (optional)')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
          />
          <input
            type="text"
            value={weekNext}
            onChange={(e) => setWeekNext(e.target.value)}
            placeholder={t('আগামী সপ্তাহে উন্নতির পরিকল্পনা', 'Next week improvement plan')}
            className="w-full px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
          />
          <button type="submit" className="w-full py-3 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
            {t('জমা দিন', 'Submit Check-in')}
          </button>
        </form>
      </Modal>

      <ConfirmDialog
        open={leaveOpen}
        onClose={() => setLeaveOpen(false)}
        onConfirm={async () => {
          if (!group) return;
          setLeaveOpen(false);
          try {
            await leaveAccountabilityGroup(group.id);
            showToast(t('গ্রুপ থেকে সফলভাবে বের হয়েছেন।', 'You left the group.'), 'info');
            await refreshFromCloud(true);
          } catch (err) {
            showToast(mapUserFacingError(err, language), 'error');
          }
        }}
        title={t('গ্রুপ থেকে লিভ নেবেন?', 'Leave Group?')}
        message={t(
          'আপনি কি নিশ্চিত যে এই গ্রুপ থেকে বের হতে চান? আপনার ব্যক্তিগত গোল ও অভ্যাস সুরক্ষিত থাকবে।',
          'Are you sure you want to leave this group? Your personal goals and habits remain safe.'
        )}
        confirmLabel={t('হ্যাঁ, লিভ নিন', 'Yes, Leave')}
        destructive
      />
    </div>
  );
}
