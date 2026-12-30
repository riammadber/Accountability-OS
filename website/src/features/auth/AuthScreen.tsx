import React, { useMemo, useState } from 'react';
import { CheckCircle2, Globe, KeyRound, Mail, ShieldCheck, Target, Users } from 'lucide-react';
import { isValidEmail } from '../../domain';
import { mapUserFacingError } from '../../data/errorMapper';
import { isSupabaseConfigured, supabase } from '../../data/supabaseClient';
import {
  resendSignUpVerification,
  sendPasswordReset,
  signInWithPassword,
  signUpWithEmailPassword,
  updatePasswordForSession,
} from '../../data/syncService';
import { useT } from '../../i18n/useT';
import { useApp } from '../../state/AppContext';

type AuthMode = 'login' | 'signup' | 'forgot' | 'verify_pending';

export function AuthScreen() {
  const { language, setLanguage, isPasswordRecovery, clearPasswordRecovery, showToast } = useApp();
  const { t, isBn } = useT();

  const urlAuthError = useMemo(() => {
    const hash = window.location.hash.replace(/^#/, '');
    const params = new URLSearchParams(hash || window.location.search);
    const err = params.get('error_code') || params.get('error');
    if (!err) return null;
    window.history.replaceState({}, '', window.location.pathname);
    return mapUserFacingError(params.get('error_description') || err, language);
  }, [language]);

  const [mode, setMode] = useState<AuthMode>('login');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [inviteCode, setInviteCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [errorText, setErrorText] = useState<string | null>(urlAuthError);
  const [infoText, setInfoText] = useState<string | null>(null);

  if (!isSupabaseConfigured) {
    return (
      <div className="min-h-screen flex items-center justify-center p-6 bg-[#F2FAF7]">
        <div className="card-gf max-w-lg w-full p-6 space-y-4">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-2xl bg-[#0B6B53] text-white flex items-center justify-center">
              <Target className="w-6 h-6" />
            </div>
            <div>
              <h1 className="text-xl font-extrabold text-[#074E3C]">GoalFlow Web</h1>
              <p className="text-xs text-[#5C6460]">Environment Setup Required</p>
            </div>
          </div>
          <p className="text-sm text-[#5C6460] leading-relaxed">
            {t(
              'ওয়েবসাইটটি চালু করতে আপনার Vercel প্রজেক্ট অথবা লোকাল website/.env.local ফাইলে Supabase URL ও Anon Key সেট করুন:',
              'Configure these environment variables in Vercel or website/.env.local to connect GoalFlow:'
            )}
          </p>
          <pre className="p-3.5 rounded-xl bg-[#E8F3EE] text-xs font-mono text-[#074E3C] overflow-x-auto">
{`VITE_SUPABASE_URL=https://your-project.supabase.co
VITE_SUPABASE_ANON_KEY=your-anon-or-publishable-key`}
          </pre>
        </div>
      </div>
    );
  }

  // Password recovery mode
  if (isPasswordRecovery) {
    const onUpdatePassword = async (e: React.FormEvent) => {
      e.preventDefault();
      setErrorText(null);
      if (newPassword.length < 6) {
        setErrorText(t('পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।', 'Password must be at least 6 characters.'));
        return;
      }
      setBusy(true);
      try {
        await updatePasswordForSession(newPassword);
        showToast(t('পাসওয়ার্ড সফলভাবে পরিবর্তন হয়েছে!', 'Password updated successfully!'), 'success');
        clearPasswordRecovery();
      } catch (err) {
        setErrorText(mapUserFacingError(err, language));
      } finally {
        setBusy(false);
      }
    };

    return (
      <div className="min-h-screen flex items-center justify-center p-4 bg-[#F2FAF7]">
        <div className="card-gf max-w-md w-full p-6">
          <div className="w-12 h-12 rounded-2xl bg-[#E5F4EE] text-[#0B6B53] flex items-center justify-center mb-4">
            <KeyRound className="w-6 h-6" />
          </div>
          <h1 className="text-xl font-extrabold text-[#181C1A]">
            {t('নতুন পাসওয়ার্ড সেট করুন', 'Set New Password')}
          </h1>
          <p className="text-sm text-[#5C6460] mt-1 mb-5">
            {t('কমপক্ষে ৬ অক্ষরের একটি শক্তিশালী পাসওয়ার্ড দিন।', 'Enter a strong password of at least 6 characters.')}
          </p>
          {errorText && (
            <div className="mb-4 p-3 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-semibold">{errorText}</div>
          )}
          <form onSubmit={onUpdatePassword} className="space-y-4">
            <input
              type="password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
              placeholder={t('নতুন পাসওয়ার্ড', 'New Password')}
              className="w-full px-4 py-3 rounded-xl border border-[#DCE9E3] bg-[#F9FCFB] text-sm focus:outline-none focus:ring-2 focus:ring-[#0B6B53]/30 focus:border-[#0B6B53]"
              required
            />
            <button
              type="submit"
              disabled={busy}
              className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm transition-colors cursor-pointer disabled:opacity-50"
            >
              {busy ? t('আপডেট হচ্ছে...', 'Updating...') : t('পাসওয়ার্ড সেভ করুন', 'Save Password')}
            </button>
          </form>
        </div>
      </div>
    );
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorText(null);
    setInfoText(null);

    if (!isValidEmail(email)) {
      setErrorText(t('সঠিক ইমেইল ঠিকানা লিখুন।', 'Please enter a valid email address.'));
      return;
    }

    setBusy(true);
    try {
      if (mode === 'login') {
        await signInWithPassword(email, password);
        if (inviteCode.trim()) {
          localStorage.setItem('goalflow_pending_invite_code', inviteCode.trim().toUpperCase());
        }
      } else if (mode === 'signup') {
        if (fullName.trim().length < 2) {
          throw new Error(t('অনুগ্রহ করে পূর্ণ নাম লিখুন।', 'Please enter your full name.'));
        }
        if (password.length < 6) {
          throw new Error(t('পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।', 'Password must be at least 6 characters.'));
        }
        if (inviteCode.trim()) {
          localStorage.setItem('goalflow_pending_invite_code', inviteCode.trim().toUpperCase());
        }
        const { sessionActive } = await signUpWithEmailPassword(fullName, email, password);
        if (!sessionActive) {
          setMode('verify_pending');
          setInfoText(
            t(
              'আপনার ইমেইলে ভেরিফিকেশন লিঙ্ক পাঠানো হয়েছে। ইনবক্স বা স্প্যাম ফোল্ডার চেক করে লিঙ্কে ক্লিক করুন।',
              'A verification link has been sent to your email. Check your inbox or spam folder.'
            )
          );
        }
      } else if (mode === 'forgot') {
        await sendPasswordReset(email);
        setInfoText(
          t(
            'পাসওয়ার্ড রিসেট লিঙ্ক আপনার ইমেইলে পাঠানো হয়েছে।',
            'Password reset link has been sent to your email.'
          )
        );
      }
    } catch (err) {
      setErrorText(mapUserFacingError(err, language));
    } finally {
      setBusy(false);
    }
  };

  const handleCheckVerified = async () => {
    setErrorText(null);
    setInfoText(null);
    setBusy(true);
    try {
      const { data } = (await supabase?.auth.getSession()) ?? { data: { session: null } };
      if (data.session) return;
      await signInWithPassword(email, password);
    } catch (err) {
      const msg = String((err as Error)?.message ?? '').toLowerCase();
      if (msg.includes('email not confirmed')) {
        setErrorText(
          t(
            'আপনার ইমেইল এখনো ভেরিফাই করা হয়নি। ইমেইলের লিঙ্কে ক্লিক করে তারপর আবার চেষ্টা করুন।',
            'Your email is not verified yet. Please tap the verification link first.'
          )
        );
      } else {
        setErrorText(mapUserFacingError(err, language));
      }
    } finally {
      setBusy(false);
    }
  };

  const handleResend = async () => {
    setErrorText(null);
    setInfoText(null);
    setBusy(true);
    try {
      await resendSignUpVerification(email);
      setInfoText(t('নতুন ভেরিফিকেশন লিঙ্ক পাঠানো হয়েছে!', 'A fresh verification link has been sent!'));
    } catch (err) {
      setErrorText(mapUserFacingError(err, language));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="min-h-screen flex flex-col lg:flex-row bg-[#F2FAF7]">
      {/* Left Desktop Showcase Panel */}
      <div className="hidden lg:flex lg:w-[46%] hero-gf m-4 rounded-3xl p-10 text-white flex-col justify-between relative overflow-hidden">
        <div className="absolute -top-24 -right-24 w-72 h-72 rounded-full bg-white/5" />
        <div className="absolute -bottom-24 -left-16 w-64 h-64 rounded-full bg-[#6EE7B7]/10" />
        <div className="relative flex items-center gap-3">
          <div className="w-11 h-11 rounded-2xl bg-white/15 backdrop-blur flex items-center justify-center">
            <Target className="w-6 h-6" />
          </div>
          <div>
            <div className="text-2xl font-extrabold tracking-tight leading-none">GoalFlow</div>
            <div className="text-xs text-white/75 mt-1">Accountability OS • Web & iOS PWA</div>
          </div>
        </div>

        <div className="relative space-y-6 my-12">
          <h1 className="text-3xl xl:text-4xl font-extrabold leading-tight">
            {t(
              'আপনার লক্ষ্য, অভ্যাস ও গ্রুপ জবাবদিহিতা — সব ডিভাইসে একসাথে।',
              'Your Goals, Habits & Group Accountability — synced across every device.'
            )}
          </h1>
          <p className="text-white/80 text-sm leading-relaxed max-w-md">
            {t(
              'Android অ্যাপের সাথে ঠিক একই Supabase ডেটাবেস। iPhone, Android, ট্যাবলেট বা ল্যাপটপ — যেকোনো জায়গা থেকে লগইন করে সরাসরি ব্যবহার করুন।',
              'Connected to the exact same Supabase backend as the Android app. Works seamlessly on iPhone, Android, Tablet, and Desktop.'
            )}
          </p>
          <div className="space-y-3 pt-2">
            {[
              { icon: Target, bn: '৬-মাস → কোয়ার্টার → মাস → সপ্তাহ গোল রোলআপ', en: '6M → Quarter → Month → Week goal rollups' },
              { icon: CheckCircle2, bn: 'Goal (৭০%) + Habit (৩০%) = ১০০% রিয়েল-টাইম স্কোর', en: 'Goal (70%) + Habit (30%) = 100% live score' },
              { icon: Users, bn: 'গ্রুপ প্রাইভেসি কন্ট্রোল ও সাদাকা ফান্ড ট্র্যাকার', en: 'Strict group privacy & Sadaqah pledge tracker' },
              { icon: ShieldCheck, bn: 'অফলাইন-ফার্স্ট ও iOS হোম স্ক্রিন অ্যাপ সাপোর্ট', en: 'Offline-first PWA with iOS Home Screen support' },
            ].map((item, idx) => (
              <div key={idx} className="flex items-center gap-3 text-sm text-white/90">
                <span className="w-8 h-8 rounded-xl bg-white/12 flex items-center justify-center shrink-0">
                  <item.icon className="w-4 h-4 text-[#6EE7B7]" />
                </span>
                <span>{isBn ? item.bn : item.en}</span>
              </div>
            ))}
          </div>
        </div>

        <div className="relative text-xs text-white/60">
          {t('সব ডিভাইসে ১০০% রেসপন্সিভ ও নিরাপদ', '100% responsive & privacy-first across devices')}
        </div>
      </div>

      {/* Right Auth Card */}
      <div className="flex-1 flex flex-col justify-center items-center p-4 sm:p-8 pt-safe pb-safe">
        <div className="w-full max-w-md">
          <div className="flex items-center justify-between mb-6">
            <div className="flex items-center gap-2.5 lg:hidden">
              <div className="w-10 h-10 rounded-2xl bg-gradient-to-br from-[#0B6B53] to-[#074E3C] text-white flex items-center justify-center">
                <Target className="w-5 h-5" />
              </div>
              <div>
                <div className="font-extrabold text-xl text-[#074E3C] leading-none">GoalFlow</div>
                <div className="text-[11px] text-[#5C6460]">Accountability OS</div>
              </div>
            </div>
            <div className="hidden lg:block" />
            <button
              type="button"
              onClick={() => setLanguage(isBn ? 'en' : 'bn')}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-full bg-white border border-[#DCE9E3] text-xs font-bold text-[#074E3C] hover:bg-[#E5F4EE] cursor-pointer"
            >
              <Globe className="w-3.5 h-3.5" />
              {isBn ? 'English' : 'বাংলা'}
            </button>
          </div>

          <div className="card-gf p-6 sm:p-7">
            {mode !== 'verify_pending' && (
              <div className="grid grid-cols-2 p-1 rounded-2xl bg-[#E8F3EE] mb-6">
                <button
                  type="button"
                  onClick={() => {
                    setMode('login');
                    setErrorText(null);
                    setInfoText(null);
                  }}
                  className={`py-2.5 rounded-xl text-sm font-bold transition-all cursor-pointer ${
                    mode === 'login' || mode === 'forgot'
                      ? 'bg-[#0B6B53] text-white shadow-sm'
                      : 'text-[#5C6460] hover:text-[#181C1A]'
                  }`}
                >
                  {t('লগইন', 'Log In')}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setMode('signup');
                    setErrorText(null);
                    setInfoText(null);
                  }}
                  className={`py-2.5 rounded-xl text-sm font-bold transition-all cursor-pointer ${
                    mode === 'signup'
                      ? 'bg-[#0B6B53] text-white shadow-sm'
                      : 'text-[#5C6460] hover:text-[#181C1A]'
                  }`}
                >
                  {t('নতুন অ্যাকাউন্ট', 'Sign Up')}
                </button>
              </div>
            )}

            {mode === 'verify_pending' ? (
              <div className="space-y-4 text-center">
                <div className="w-14 h-14 mx-auto rounded-2xl bg-[#E5F4EE] text-[#0B6B53] flex items-center justify-center">
                  <Mail className="w-7 h-7" />
                </div>
                <h2 className="text-xl font-extrabold text-[#181C1A]">
                  {t('ইমেইল ভেরিফাই করুন', 'Verify Your Email')}
                </h2>
                <p className="text-sm text-[#5C6460] leading-relaxed">
                  {t(
                    `${email} ঠিকানায় একটি লিঙ্ক পাঠানো হয়েছে। লিঙ্কে ক্লিক করে ভেরিফাই সম্পন্ন করুন।`,
                    `We sent a verification link to ${email}. Click the link to activate your account.`
                  )}
                </p>
                {errorText && (
                  <div className="p-3 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-semibold text-left">
                    {errorText}
                  </div>
                )}
                {infoText && (
                  <div className="p-3 rounded-xl bg-[#E5F4EE] text-[#074E3C] text-xs font-semibold text-left">
                    {infoText}
                  </div>
                )}
                <button
                  type="button"
                  onClick={handleCheckVerified}
                  disabled={busy}
                  className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm cursor-pointer disabled:opacity-50"
                >
                  {busy ? t('যাচাই হচ্ছে...', 'Checking...') : t('আমি ভেরিফাই করেছি — লগইন করুন', "I've Verified — Continue")}
                </button>
                <div className="flex items-center justify-between pt-2 text-xs font-semibold">
                  <button
                    type="button"
                    onClick={handleResend}
                    disabled={busy}
                    className="text-[#0B6B53] hover:underline cursor-pointer"
                  >
                    {t('আবার লিঙ্ক পাঠান', 'Resend Email')}
                  </button>
                  <button
                    type="button"
                    onClick={() => {
                      setMode('login');
                      setErrorText(null);
                    }}
                    className="text-[#5C6460] hover:underline cursor-pointer"
                  >
                    {t('লগইনে ফিরুন', 'Back to Login')}
                  </button>
                </div>
              </div>
            ) : (
              <form onSubmit={handleSubmit} className="space-y-4">
                <div>
                  <h2 className="text-xl font-extrabold text-[#181C1A]">
                    {mode === 'login'
                      ? t('স্বাগতম ফিরে আসায়', 'Welcome Back')
                      : mode === 'signup'
                      ? t('আপনার অ্যাকাউন্ট খুলুন', 'Create Your Account')
                      : t('পাসওয়ার্ড রিসেট', 'Reset Password')}
                  </h2>
                  <p className="text-xs text-[#5C6460] mt-1">
                    {mode === 'login'
                      ? t('Android অ্যাপের একই ইমেইল ও পাসওয়ার্ড দিয়ে লগইন করুন।', 'Use the same email & password as your Android app.')
                      : mode === 'signup'
                      ? t('গ্রুপ কোড না থাকলে ফাঁকা রেখেই শুরু করতে পারবেন।', 'Leave Group Code blank if joining solo.')
                      : t('আপনার ইমেইলে পাসওয়ার্ড রিসেট লিঙ্ক পাঠানো হবে।', 'We will email you a link to set a new password.')}
                  </p>
                </div>

                {errorText && (
                  <div className="p-3 rounded-xl bg-[#FEE2E2] text-[#B91C1C] text-xs font-semibold">{errorText}</div>
                )}
                {infoText && (
                  <div className="p-3 rounded-xl bg-[#E5F4EE] text-[#074E3C] text-xs font-semibold">{infoText}</div>
                )}

                {mode === 'signup' && (
                  <div>
                    <label className="block text-xs font-bold text-[#181C1A] mb-1.5">
                      {t('পূর্ণ নাম', 'Full Name')}
                    </label>
                    <input
                      type="text"
                      value={fullName}
                      onChange={(e) => setFullName(e.target.value)}
                      placeholder={t('যেমন: আব্দুল্লাহ নিয়াম', 'e.g. Abdullah Niam')}
                      className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] bg-[#F9FCFB] text-sm focus:outline-none focus:ring-2 focus:ring-[#0B6B53]/30 focus:border-[#0B6B53]"
                      required
                    />
                  </div>
                )}

                <div>
                  <label className="block text-xs font-bold text-[#181C1A] mb-1.5">
                    {t('ইমেইল ঠিকানা', 'Email Address')}
                  </label>
                  <input
                    type="email"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="name@example.com"
                    className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] bg-[#F9FCFB] text-sm focus:outline-none focus:ring-2 focus:ring-[#0B6B53]/30 focus:border-[#0B6B53]"
                    required
                  />
                </div>

                {mode !== 'forgot' && (
                  <div>
                    <label className="block text-xs font-bold text-[#181C1A] mb-1.5">
                      {t('পাসওয়ার্ড', 'Password')}
                    </label>
                    <input
                      type="password"
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      placeholder="••••••"
                      className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] bg-[#F9FCFB] text-sm focus:outline-none focus:ring-2 focus:ring-[#0B6B53]/30 focus:border-[#0B6B53]"
                      required
                    />
                  </div>
                )}

                {mode === 'signup' && (
                  <div>
                    <label className="block text-xs font-bold text-[#181C1A] mb-1.5">
                      {t('গ্রুপ কোড (ঐচ্ছিক)', 'Group Invite Code (Optional)')}
                    </label>
                    <input
                      type="text"
                      value={inviteCode}
                      onChange={(e) => setInviteCode(e.target.value.toUpperCase())}
                      placeholder="AOS-XXXXXXXX"
                      className="w-full px-4 py-2.5 rounded-xl border border-[#DCE9E3] bg-[#F9FCFB] text-sm font-mono uppercase focus:outline-none focus:ring-2 focus:ring-[#0B6B53]/30 focus:border-[#0B6B53]"
                    />
                  </div>
                )}

                <button
                  type="submit"
                  disabled={busy}
                  className="w-full py-3 rounded-xl bg-[#0B6B53] hover:bg-[#074E3C] text-white font-bold text-sm transition-colors cursor-pointer disabled:opacity-50"
                >
                  {busy
                    ? t('অপেক্ষা করুন...', 'Please wait...')
                    : mode === 'login'
                    ? t('লগইন করুন', 'Log In')
                    : mode === 'signup'
                    ? t('অ্যাকাউন্ট খুলুন', 'Create Account')
                    : t('রিসেট লিঙ্ক পাঠান', 'Send Reset Link')}
                </button>

                <div className="flex items-center justify-between text-xs font-semibold pt-1">
                  {mode === 'login' && (
                    <button
                      type="button"
                      onClick={() => {
                        setMode('forgot');
                        setErrorText(null);
                        setInfoText(null);
                      }}
                      className="text-[#0B6B53] hover:underline cursor-pointer"
                    >
                      {t('পাসওয়ার্ড ভুলে গেছেন?', 'Forgot password?')}
                    </button>
                  )}
                  {mode === 'forgot' && (
                    <button
                      type="button"
                      onClick={() => {
                        setMode('login');
                        setErrorText(null);
                        setInfoText(null);
                      }}
                      className="text-[#0B6B53] hover:underline cursor-pointer"
                    >
                      {t('লগইনে ফিরে যান', 'Back to Login')}
                    </button>
                  )}
                </div>
              </form>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
