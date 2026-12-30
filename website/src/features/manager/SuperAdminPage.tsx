import React, { useEffect, useState } from 'react';
import { ArrowLeft, Crown, Upload } from 'lucide-react';
import { mapUserFacingError } from '../../data/errorMapper';
import { fetchAllGroupsForSuperAdmin, publishAppRelease } from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';

export function SuperAdminPage() {
  const { profile, isSuperAdmin, setRoute, language, showToast } = useApp();
  const { t } = useT();
  const [allGroups, setAllGroups] = useState<{ group: Record<string, unknown>; members: Record<string, unknown>[] }[]>([]);
  const [versionCode, setVersionCode] = useState('3');
  const [versionName, setVersionName] = useState('1.2.0');
  const [downloadUrl, setDownloadUrl] = useState('');
  const [changelogBn, setChangelogBn] = useState('');
  const [changelogEn, setChangelogEn] = useState('');
  const [isMandatory, setIsMandatory] = useState(false);

  useEffect(() => {
    if (!isSuperAdmin) return;
    fetchAllGroupsForSuperAdmin()
      .then(setAllGroups)
      .catch(() => {});
  }, [isSuperAdmin]);

  if (!isSuperAdmin) {
    return (
      <div className="card-gf p-8 text-center">
        <p className="text-sm font-bold text-[#B91C1C]">Super Admin access only.</p>
      </div>
    );
  }

  const handlePublish = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!profile) return;
    try {
      await publishAppRelease(
        {
          versionCode: Number(versionCode),
          versionName,
          downloadUrl,
          changelogBn,
          changelogEn,
          isMandatory,
          minSupportedVersionCode: 1,
        },
        profile.id
      );
      showToast(t('নতুন Android রিলিজ প্রকাশিত হয়েছে!', 'Android release published!'), 'success');
    } catch (err) {
      showToast(mapUserFacingError(err, language), 'error');
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={() => setRoute('group')}
          className="p-2 rounded-xl bg-white border border-[#DCE9E3] cursor-pointer"
        >
          <ArrowLeft className="w-5 h-5" />
        </button>
        <div>
          <h1 className="text-2xl font-extrabold text-[#181C1A] flex items-center gap-2">
            <Crown className="w-6 h-6 text-[#C8922A]" />
            {t('সুপার অ্যাডমিন প্যানেল', 'Super Admin Console')}
          </h1>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <section className="card-gf p-5 space-y-3">
          <h2 className="font-extrabold text-[#181C1A]">
            {t(`সব গ্রুপসমূহ (${allGroups.length})`, `All Groups (${allGroups.length})`)}
          </h2>
          <div className="space-y-2 max-h-96 overflow-y-auto">
            {allGroups.map((item) => (
              <div key={String(item.group.id)} className="p-3 rounded-xl bg-[#F9FCFB] border border-[#DCE9E3] flex items-center justify-between text-sm">
                <div>
                  <div className="font-bold text-[#181C1A]">{String(item.group.name)}</div>
                  <div className="text-xs font-mono text-[#5C6460]">{String(item.group.invite_code)}</div>
                </div>
                <span className="text-xs font-bold text-[#0B6B53]">
                  {item.members.filter((m) => m.status === 'ACTIVE').length} {t('সদস্য', 'members')}
                </span>
              </div>
            ))}
          </div>
        </section>

        <section className="card-gf p-5 space-y-3.5">
          <h2 className="font-extrabold text-[#181C1A] flex items-center gap-2">
            <Upload className="w-4.5 h-4.5 text-[#0B6B53]" />
            {t('Android অ্যাপ আপডেট প্রকাশ', 'Publish Android Update')}
          </h2>
          <form onSubmit={handlePublish} className="space-y-3">
            <div className="grid grid-cols-2 gap-3">
              <input type="number" value={versionCode} onChange={(e) => setVersionCode(e.target.value)} placeholder="Version Code" className="px-3 py-2 rounded-xl border border-[#DCE9E3] text-sm" required />
              <input type="text" value={versionName} onChange={(e) => setVersionName(e.target.value)} placeholder="1.2.0" className="px-3 py-2 rounded-xl border border-[#DCE9E3] text-sm" required />
            </div>
            <input type="url" value={downloadUrl} onChange={(e) => setDownloadUrl(e.target.value)} placeholder="Google Drive Direct Download URL" className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] text-sm" required />
            <textarea rows={2} value={changelogBn} onChange={(e) => setChangelogBn(e.target.value)} placeholder="Changelog (Bangla)" className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] text-sm" />
            <textarea rows={2} value={changelogEn} onChange={(e) => setChangelogEn(e.target.value)} placeholder="Changelog (English)" className="w-full px-3 py-2 rounded-xl border border-[#DCE9E3] text-sm" />
            <label className="flex items-center gap-2 text-xs font-semibold">
              <input type="checkbox" checked={isMandatory} onChange={(e) => setIsMandatory(e.target.checked)} />
              {t('বাধ্যতামূলক আপডেট', 'Mandatory Update')}
            </label>
            <button type="submit" className="w-full py-2.5 rounded-xl bg-[#0B6B53] text-white font-bold text-sm cursor-pointer">
              {t('রিলিজ প্রকাশ করুন', 'Publish Release')}
            </button>
          </form>
        </section>
      </div>
    </div>
  );
}
