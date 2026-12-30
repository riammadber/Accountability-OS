import type { AppLanguage } from '../domain';

export function mapUserFacingError(error: unknown, language: AppLanguage): string {
  const isBn = language === 'bn';
  const raw =
    typeof error === 'string'
      ? error
      : error instanceof Error
      ? error.message
      : typeof (error as { message?: string })?.message === 'string'
      ? (error as { message: string }).message
      : '';
  const msg = raw.toLowerCase();

  if (msg.includes('failed to fetch') || msg.includes('networkerror') || msg.includes('offline')) {
    return isBn
      ? 'ইন্টারনেট সংযোগ নেই। অনলাইনে এলে অটো-সিঙ্ক হয়ে যাবে।'
      : 'You appear to be offline. Changes will sync once you reconnect.';
  }
  if (msg.includes('email not confirmed')) {
    return isBn
      ? 'আপনার ইমেইল এখনো ভেরিফাই করা হয়নি। ইনবক্স/স্প্যাম ফোল্ডারের লিঙ্কে ক্লিক করে ভেরিফাই করুন।'
      : 'Your email is not verified yet. Please click the verification link in your inbox or spam folder.';
  }
  if (msg.includes('invalid login credentials')) {
    return isBn
      ? 'ইমেইল অথবা পাসওয়ার্ড সঠিক নয়। আবার চেষ্টা করুন।'
      : 'Invalid email or password. Please try again.';
  }
  if (msg.includes('user already registered') || msg.includes('already exists')) {
    return isBn
      ? 'এই ইমেইল দিয়ে আগেই অ্যাকাউন্ট খোলা আছে। লগইন ট্যাবে যান।'
      : 'An account with this email already exists. Please log in instead.';
  }
  if (msg.includes('over_email_send_rate_limit') || msg.includes('rate limit')) {
    return isBn
      ? 'অল্প সময়ের মধ্যে অনেকগুলো ইমেইল পাঠানো হয়েছে। অনুগ্রহ করে কয়েক মিনিট অপেক্ষা করে আবার চেষ্টা করুন।'
      : 'Too many emails sent recently. Please wait a few minutes and try again.';
  }
  if (msg.includes('otp_expired') || msg.includes('expired')) {
    return isBn
      ? 'ভেরিফিকেশন লিঙ্কটির মেয়াদ শেষ হয়ে গেছে। নতুন লিঙ্ক পাঠাতে নিচের বাটনে চাপুন।'
      : 'This verification link has expired. Tap resend to receive a fresh link.';
  }
  if (msg.includes('invalid group invite code')) {
    return isBn
      ? 'গ্রুপ কোডটি সঠিক নয়। ম্যানেজারের কাছ থেকে সঠিক কোড নিয়ে আবার চেষ্টা করুন।'
      : 'Invalid group invite code. Please verify it with your Manager.';
  }
  if (msg.includes('last active manager') || msg.includes('only manager')) {
    return isBn
      ? 'আপনি গ্রুপের একমাত্র ম্যানেজার। পদ ছাড়ার বা বের হওয়ার আগে অন্য কাউকে ম্যানেজার বানিয়ে দিন।'
      : 'You are the sole Manager. Promote another active member to Manager first.';
  }
  if (msg.includes('cannot approve their own')) {
    return isBn
      ? 'ম্যানেজার নিজের ডিলিট আবেদন নিজে অনুমোদন করতে পারবেন না। অন্য ম্যানেজারের অনুমোদন প্রয়োজন।'
      : 'Managers cannot approve their own deletion request. Another Manager must approve.';
  }
  if (msg.includes('self-delete is currently locked')) {
    return isBn
      ? 'ম্যানেজার নিজে ডিলিট করা বন্ধ রেখেছেন। ডিলিট করার জন্য অনুমোদন আবেদন পাঠান।'
      : 'Self-delete is locked by the Manager. Please submit a deletion request instead.';
  }
  if (msg.includes('invalid input syntax for type uuid')) {
    return isBn ? 'অবৈধ আইডি — অনুগ্রহ করে পেজটি রিফ্রেশ করুন।' : 'Invalid item ID — please refresh the page.';
  }

  return raw.trim() || (isBn ? 'কিছু একটা সমস্যা হয়েছে। আবার চেষ্টা করুন।' : 'Something went wrong. Please try again.');
}
