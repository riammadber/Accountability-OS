import React, { useState } from 'react';
import {
  ArrowLeft,
  Check,
  Copy,
  RefreshCw,
  Shield,
  UserMinus,
  UserPlus,
  X,
} from 'lucide-react';
import {
  isValidEmail,
  UNLOCKABLE_FEATURES,
  validatePeerManagerDeletionApproval,
  type GroupMember,
  type UnlockableFeature,
} from '../../domain';
import { ConfirmDialog } from '../../components/ConfirmDialog';
import { ToggleSwitch } from '../../components/ToggleSwitch';
import { mapUserFacingError } from '../../data/errorMapper';
import {
  cancelGoalRestoreRequest,
  cancelGroupInvitation,
  inviteOrAddMemberByEmail,
  removeGroupMember,
  resolveGroupJoinRequest,
  resolveItemDeletionRequest,
  setMemberManagerRole,
  setSubTeamCaptain,
  stepDownAsManager,
  updateGroupEnabledFeatures,
} from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';

export function ManagerConsolePage() {
  const {
    profile,
    group,
    isManager,
    isSuperAdmin,
    deletionRequests,
    sentInvitations,
    sentRestoreRequests,
    language,
    setRoute,
    showToast,
    refreshFromCloud,
  } = useApp();
  const { t, isBn } = useT();

  const [inviteEmail, setInviteEmail] = useState('');
  const [busy, setBusy] = useState(false);
  const [kickTarget, setKickTarget] = useState<GroupMember | null>(null);
  const [stepDownOpen, setStepDownOpen] = useState(false);

  if (!group || !isManager) {
    return (
      <div className="card-gf p-8 text-center space-y-3">
        <Shield className="w-8 h-8 mx-auto text-[#5C6460]" />
        <p className="text-sm font-bold text-[#181C1A]">
          {t('ম্যানেজার অনুমতি প্রয়োজন।', 'Manager authorization required.')}
        </p>
        <button
          type="button"
          onClick={() => setRoute('group')}
          className="px-4 py-2 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
        >
          {t('গ্রুপে ফিরে যান', 'Back to Group')}
        </button>
      </div>
    );
  }

  const activeMembers = group.members.filter((m) => m.status === 'ACTIVE');
  const pendingJoins = group.members.filter((m) => m.status === 'PENDING_APPROVAL');
  const pendingDeletions = deletionRequests.filter((d) => d.status === 'PENDING');
  const primaryTeam = group.subTeams[0] ?? null;
  const currentCaptain = activeMembers.find((m) => m.userId === primaryTeam?.currentCaptainUserId) ?? null;

  const handleInviteEmail = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isValidEmail(inviteEmail)) {
      showToast(t('সঠিক ইমেইল ঠিকানা দিন।', 'Enter a valid email address.'), 'error');
      return;
    }
    setBusy(true);
    try {
      const res = await inviteOrAddMemberByEmail(group.id, inviteEmail, primaryTeam?.id ?? null);
      if (res.outcome === 'ADDED_DIRECTLY') {
        showToast(t(`${res.member_name || inviteEmail} সরাসরি গ্রুপে যুক্ত হয়েছেন!`, `${res.member_name || inviteEmail} added directly!`), 'success');
      } else if (res.outcome === 'INVITATION_SENT') {
        showToast(t('সদস্য অন্য গ্রুপে আছেন — আমন্ত্রণ অনুরোধ পাঠানো হয়েছে।', 'User is in another group — invitation sent.'), 'info');
      } else if (res.outcome === 'ALREADY_IN_THIS_GROUP') {
        showToast(t('এই সদস্য ইতিমধ্যেই এই গ্রুপে আছেন।', 'Already an active member in this group.'), 'info');
      } else {
        showToast(t('এই ইমেইলে কোনো অ্যাকাউন্ট পাওয়া যায়নি।', 'No account found with this email.'), 'error');
      }
      setInviteEmail('');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    } finally {
      setBusy(false);
    }
  };

  const handleToggleFeature = async (featureKey: UnlockableFeature, enabled: boolean) => {
    const nextSet = new Set(group.enabledFeatures);
    if (enabled) nextSet.add(featureKey);
    else nextSet.delete(featureKey);
    try {
      await updateGroupEnabledFeatures(group.id, Array.from(nextSet));
      showToast(t('ফিচার সেটিংস আপডেট হয়েছে!', 'Feature setting updated!'), 'success');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleRotateCaptain = async () => {
    if (!primaryTeam || activeMembers.length === 0) return;
    const curIdx = activeMembers.findIndex((m) => m.userId === primaryTeam.currentCaptainUserId);
    const nextMember = activeMembers[(curIdx + 1) % activeMembers.length];
    try {
      await setSubTeamCaptain(primaryTeam.id, nextMember.id);
      showToast(t(`নতুন ক্যাপ্টেন: ${nextMember.fullName}`, `New Captain: ${nextMember.fullName}`), 'success');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  const handleRemoveCaptain = async () => {
    if (!primaryTeam) return;
    try {
      await setSubTeamCaptain(primaryTeam.id, null);
      showToast(t('ক্যাপ্টেন সরানো হয়েছে।', 'Captain cleared.'), 'info');
      await refreshFromCloud(true);
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => setRoute('group')}
            className="p-2 rounded-xl bg-white border border-[#DCE9E3] text-[#181C1A] hover:bg-[#E5F4EE] cursor-pointer"
          >
            <ArrowLeft className="w-5 h-5" />
          </button>
          <div>
            <h1 className="text-2xl font-extrabold text-[#181C1A]">{t('ম্যানেজার কনসোল', 'Manager Console')}</h1>
            <p className="text-xs text-[#5C6460]">{group.name}</p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => setStepDownOpen(true)}
          className="px-3.5 py-2 rounded-xl bg-white border border-[#DCE9E3] text-[#B91C1C] text-xs font-bold hover:bg-[#FEE2E2] cursor-pointer"
        >
          {t('ম্যানেজার পদ ছাড়ুন', 'Step Down as Manager')}
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {/* Add Member by Email & Invite Code */}
        <section className="card-gf p-5 space-y-3.5">
          <div className="flex items-center justify-between">
            <h2 className="font-extrabold text-[#181C1A] flex items-center gap-2">
              <UserPlus className="w-4.5 h-4.5 text-[#0B6B53]" />
              {t('নতুন সদস্য যোগ করুন', 'Add Member')}
            </h2>
            <button
              type="button"
              onClick={async () => {
                await navigator.clipboard.writeText(group.inviteCode);
                showToast(t('কোড কপি হয়েছে!', 'Code copied!'), 'success');
              }}
              className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[#E5F4EE] text-[#074E3C] text-xs font-mono font-bold cursor-pointer"
            >
              {group.inviteCode}
              <Copy className="w-3 h-3" />
            </button>
          </div>
          <form onSubmit={handleInviteEmail} className="flex gap-2">
            <input
              type="email"
              value={inviteEmail}
              onChange={(e) => setInviteEmail(e.target.value)}
              placeholder="member@email.com"
              className="flex-1 px-3.5 py-2.5 rounded-xl border border-[#DCE9E3] text-sm"
              required
            />
            <button
              type="submit"
              disabled={busy}
              className="px-4 py-2.5 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer disabled:opacity-50"
            >
              {t('যোগ/আমন্ত্রণ', 'Invite')}
            </button>
          </form>

          {sentInvitations.length > 0 && (
            <div className="space-y-2 pt-2">
              <div className="text-[11px] font-bold text-[#5C6460]">
                {t('পাঠানো আমন্ত্রণসমূহ', 'Sent Invitations')}
              </div>
              {sentInvitations.map((inv) => (
                <div key={inv.id} className="flex items-center justify-between p-2.5 rounded-xl bg-[#F2FAF7] text-xs">
                  <span className="truncate font-semibold">{inv.invitedUserName || inv.invitedEmail}</span>
                  <button
                    type="button"
                    onClick={async () => {
                      await cancelGroupInvitation(inv.id);
                      void refreshFromCloud(true);
                    }}
                    className="text-[#B91C1C] font-bold hover:underline cursor-pointer"
                  >
                    {t('বাতিল', 'Cancel')}
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* Captain Control */}
        <section className="card-gf p-5 space-y-3.5">
          <h2 className="font-extrabold text-[#181C1A] flex items-center gap-2">
            <RefreshCw className="w-4.5 h-4.5 text-[#C8922A]" />
            {t('মাসিক ক্যাপ্টেন পরিবর্তন', 'Monthly Captain Rotation')}
          </h2>
          <div className="p-3.5 rounded-xl bg-[#F2FAF7] border border-[#DCE9E3]">
            <div className="text-[11px] text-[#5C6460]">{t('বর্তমান ক্যাপ্টেন', 'Current Captain')}</div>
            <div className="text-base font-extrabold text-[#181C1A]">
              {currentCaptain?.fullName ?? t('নির্ধারিত নেই', 'None assigned')}
            </div>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              onClick={handleRotateCaptain}
              className="px-4 py-2 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
            >
              {t('পরবর্তী সদস্যকে ক্যাপ্টেন করুন', 'Rotate Next Captain')}
            </button>
            {currentCaptain && (
              <button
                type="button"
                onClick={handleRemoveCaptain}
                className="px-4 py-2 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-bold cursor-pointer"
              >
                {t('ক্যাপ্টেন সরান', 'Remove Captain')}
              </button>
            )}
          </div>
        </section>
      </div>

      {/* Pending Join Requests */}
      {pendingJoins.length > 0 && (
        <section className="card-gf p-5 space-y-3">
          <h2 className="font-extrabold text-[#181C1A]">
            {t(`জয়েন অনুরোধ (${pendingJoins.length})`, `Pending Join Requests (${pendingJoins.length})`)}
          </h2>
          <div className="space-y-2">
            {pendingJoins.map((pj) => (
              <div key={pj.id} className="flex items-center justify-between gap-2 p-3 rounded-xl bg-[#F7EDDA]/60 border border-[#C8922A]/30">
                <div className="font-bold text-sm text-[#181C1A]">{pj.fullName}</div>
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={async () => {
                      await resolveGroupJoinRequest(pj.id, true);
                      void refreshFromCloud(true);
                    }}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-[#0B6B53] text-white text-xs font-bold cursor-pointer"
                  >
                    <Check className="w-3.5 h-3.5" />
                    {t('গ্রহণ', 'Approve')}
                  </button>
                  <button
                    type="button"
                    onClick={async () => {
                      await resolveGroupJoinRequest(pj.id, false);
                      void refreshFromCloud(true);
                    }}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-white border border-[#DCE9E3] text-[#B91C1C] text-xs font-bold cursor-pointer"
                  >
                    <X className="w-3.5 h-3.5" />
                    {t('বাতিল', 'Reject')}
                  </button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Pending Deletion Approvals */}
      <section className="card-gf p-5 space-y-3">
        <h2 className="font-extrabold text-[#181C1A]">
          {t(`ডিলিট অনুমোদন ড্যাশবোর্ড (${pendingDeletions.length})`, `Deletion Approval Dashboard (${pendingDeletions.length})`)}
        </h2>
        {pendingDeletions.length === 0 ? (
          <p className="text-xs text-[#5C6460]">
            {t('বর্তমানে কোনো পেন্ডিং ডিলিট আবেদন নেই।', 'No pending deletion requests.')}
          </p>
        ) : (
          <div className="space-y-2">
            {pendingDeletions.map((req) => (
              <div key={req.id} className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 p-3.5 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3]">
                <div>
                  <div className="text-sm font-bold text-[#181C1A]">{req.targetTitle}</div>
                  <div className="text-xs text-[#5C6460]">
                    {req.requesterName} • {req.targetType}
                    {req.reason ? ` • "${req.reason}"` : ''}
                  </div>
                </div>
                <div className="flex gap-2 shrink-0">
                  <button
                    type="button"
                    onClick={async () => {
                      const err = validatePeerManagerDeletionApproval(
                        req,
                        profile?.id ?? '',
                        isManager,
                        isSuperAdmin,
                        isBn
                      );
                      if (err) {
                        showToast(err, 'error');
                        return;
                      }
                      try {
                        await resolveItemDeletionRequest(req.id, true);
                        showToast(t('অনুমোদিত!', 'Approved!'), 'success');
                        void refreshFromCloud(true);
                      } catch (e2) {
                        showToast(mapUserFacingError(e2, language), 'error');
                      }
                    }}
                    className="px-3 py-1.5 rounded-xl bg-[#B91C1C] text-white text-xs font-bold cursor-pointer"
                  >
                    {t('অনুমোদন', 'Approve')}
                  </button>
                  <button
                    type="button"
                    onClick={async () => {
                      await resolveItemDeletionRequest(req.id, false);
                      void refreshFromCloud(true);
                    }}
                    className="px-3 py-1.5 rounded-xl bg-white border border-[#DCE9E3] text-[#5C6460] text-xs font-bold cursor-pointer"
                  >
                    {t('প্রত্যাখ্যান', 'Reject')}
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      {/* Sent Goal Restore Requests */}
      {sentRestoreRequests.length > 0 && (
        <section className="card-gf p-5 space-y-2.5">
          <h2 className="font-extrabold text-[#181C1A]">
            {t('পাঠানো Undo (পুনরুদ্ধার) অনুরোধ', 'Sent Goal Restore Requests')}
          </h2>
          {sentRestoreRequests.map((rr) => (
            <div key={rr.id} className="flex items-center justify-between p-3 rounded-xl bg-[#F2FAF7] text-xs">
              <span className="font-bold text-[#181C1A]">{rr.goalTitle}</span>
              <button
                type="button"
                onClick={async () => {
                  await cancelGoalRestoreRequest(rr.id);
                  void refreshFromCloud(true);
                }}
                className="text-[#B91C1C] font-bold hover:underline cursor-pointer"
              >
                {t('বাতিল', 'Cancel')}
              </button>
            </div>
          ))}
        </section>
      )}

      {/* Members Roster Management */}
      <section className="card-gf p-5 space-y-3">
        <h2 className="font-extrabold text-[#181C1A]">
          {t(`গ্রুপের সদস্যবৃন্দ (${activeMembers.length})`, `Members (${activeMembers.length})`)}
        </h2>
        <div className="space-y-2">
          {activeMembers.map((m) => (
            <div key={m.id} className="flex flex-wrap items-center justify-between gap-2 p-3 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3]">
              <div>
                <div className="font-bold text-sm text-[#181C1A]">{m.fullName}</div>
                <div className="text-[11px] text-[#5C6460]">
                  {m.role} • {m.currentMonthCompletionPercent}%
                </div>
              </div>
              {m.userId !== profile?.id && (
                <div className="flex items-center gap-2">
                  <button
                    type="button"
                    onClick={async () => {
                      try {
                        await setMemberManagerRole(m.id, m.role !== 'MANAGER');
                        showToast(t('পদবী আপডেট হয়েছে!', 'Role updated!'), 'success');
                        void refreshFromCloud(true);
                      } catch (err) {
                        showToast(mapUserFacingError(err, language), 'error');
                      }
                    }}
                    className="px-3 py-1.5 rounded-xl bg-[#E5F4EE] text-[#074E3C] text-xs font-bold cursor-pointer"
                  >
                    {m.role === 'MANAGER' ? t('সদস্য করুন', 'Demote') : t('ম্যানেজার করুন', 'Make Manager')}
                  </button>
                  <button
                    type="button"
                    onClick={() => setKickTarget(m)}
                    className="p-1.5 rounded-xl text-[#B91C1C] hover:bg-[#FEE2E2] cursor-pointer"
                    aria-label="Remove member"
                  >
                    <UserMinus className="w-4 h-4" />
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      </section>

      {/* Feature Lock & Unlock Controls */}
      <section className="card-gf p-5 space-y-3.5">
        <h2 className="font-extrabold text-[#181C1A]">
          {t('ফিচার আনলক ও প্রাইভেসি নিয়ন্ত্রণ', 'Feature Unlock & Privacy Controls')}
        </h2>
        <div className="divide-y divide-[#E8F3EE]">
          {UNLOCKABLE_FEATURES.map((feat) => {
            const enabled = group.enabledFeatures.includes(feat.key);
            return (
              <div key={feat.key} className="flex items-start justify-between gap-4 py-3.5">
                <div className="min-w-0">
                  <div className="text-sm font-bold text-[#181C1A]">{isBn ? feat.titleBn : feat.titleEn}</div>
                  <div className="text-xs text-[#5C6460] mt-0.5 leading-snug">
                    {isBn ? feat.descriptionBn : feat.descriptionEn}
                  </div>
                </div>
                <ToggleSwitch
                  checked={enabled}
                  onChange={(next) => handleToggleFeature(feat.key, next)}
                  ariaLabel={feat.titleEn}
                />
              </div>
            );
          })}
        </div>
      </section>

      <ConfirmDialog
        open={Boolean(kickTarget)}
        onClose={() => setKickTarget(null)}
        onConfirm={async () => {
          if (!kickTarget) return;
          const target = kickTarget;
          setKickTarget(null);
          try {
            await removeGroupMember(target.id);
            showToast(t(`${target.fullName} গ্রুপ থেকে সরানো হয়েছে।`, `${target.fullName} removed.`), 'info');
            void refreshFromCloud(true);
          } catch (err) {
            showToast(mapUserFacingError(err, language), 'error');
          }
        }}
        title={t('সদস্যকে গ্রুপ থেকে বের করবেন?', 'Remove Member?')}
        message={t(
          `আপনি কি নিশ্চিত যে ${kickTarget?.fullName ?? ''}-কে গ্রুপ থেকে সরাতে চান?`,
          `Are you sure you want to remove ${kickTarget?.fullName ?? ''} from this group?`
        )}
        confirmLabel={t('হ্যাঁ, সরান', 'Remove')}
        destructive
      />

      <ConfirmDialog
        open={stepDownOpen}
        onClose={() => setStepDownOpen(false)}
        onConfirm={async () => {
          setStepDownOpen(false);
          try {
            await stepDownAsManager(group.id);
            showToast(t('আপনি ম্যানেজার পদ থেকে সরে দাঁড়িয়েছেন।', 'You stepped down as Manager.'), 'info');
            setRoute('group');
            void refreshFromCloud(true);
          } catch (err) {
            showToast(mapUserFacingError(err, language), 'error');
          }
        }}
        title={t('ম্যানেজার পদ ছাড়বেন?', 'Step Down as Manager?')}
        message={t(
          'অন্য একজন অ্যাক্টিভ ম্যানেজার থাকলেই আপনি এই পদ ছাড়তে পারবেন। আপনি কি নিশ্চিত?',
          'Another active Manager must exist before stepping down. Continue?'
        )}
        confirmLabel={t('হ্যাঁ, পদ ছাড়ুন', 'Step Down')}
        destructive
      />
    </div>
  );
}
