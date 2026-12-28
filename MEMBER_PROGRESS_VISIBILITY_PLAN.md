# সদস্যদের অগ্রগতি দৃশ্যমানতা, প্রোফাইল ইন্সপেক্টর ও ম্যানেজার লক/আনলক প্ল্যান

ম্যানেজার যেন যেকোনো সদস্যের প্রোফাইলে ক্লিক করে তার **সব গোল, অগ্রগতি, শুরুর ও শেষের তারিখ, এবং অভ্যাস** বিস্তারিত দেখতে পারেন — সাধারণ সদস্যরাও যেন **বাই-ডিফল্ট সবার Overall %, Goal % ও Habit %** দেখতে পারেন — এবং ম্যানেজার চাইলে একটি **Lock/Unlock সুইচের** মাধ্যমে সবার বিস্তারিত গোল ও অভ্যাস দেখার সুবিধা চালু বা বন্ধ করতে পারেন; তার সম্পূর্ণ আর্কিটেকচার, ডেটাবেস, সিকিউরিটি ও UI প্ল্যান নিচে দেওয়া হলো।

**এখনো কোনো অ্যাপ কোড, Room স্কিমা বা Supabase SQL পরিবর্তন করা হয়নি** — আপনার অনুমোদন ও সিদ্ধান্তের পর বাস্তবায়ন শুরু হবে।

---

## ১. সারসংক্ষেপ ও ভিজিবিলিটি ম্যাট্রিক্স (Visibility Matrix)

| তথ্য / ডেটা | নিজের প্রোফাইল (Owner) | ম্যানেজার / সুপার অ্যাডমিন | সাধারণ সদস্য (**Locked** — Default) | সাধারণ সদস্য (ম্যানেজার **Unlock** করলে) |
| :--- | :---: | :---: | :---: | :---: |
| Overall সাপ্তাহিক % ও মাসিক % | ✅ | ✅ | ✅ (বাই-ডিফল্ট) | ✅ |
| **Goal Score % (৭০% ওয়েটেড)** | ✅ | ✅ | ✅ (বাই-ডিফল্ট) | ✅ |
| **Habit Score % (৩০% ওয়েটেড)** | ✅ | ✅ | ✅ (বাই-ডিফল্ট) | ✅ |
| সব গোল + কোন গোল কতটুকু পূরণ + শুরুর/শেষের তারিখ | ✅ | ✅ | 🔒 লকড | ✅ (Read-Only) |
| সব অভ্যাস + স্ট্রিক + মেজারেবল টার্গেট + ৭-দিনের টিক | ✅ | ✅ | 🔒 লকড | ✅ (Read-Only) |
| গোল/অভ্যাস ডিলিট অ্যাকশন | আবেদন / আনলক হলে | ✅ (অন্য সদস্যের) | ❌ | ❌ (শুধু দেখার অনুমতি) |
| ব্যক্তিগত দৈনিক To-Do (`daily_tasks`) | ✅ | 🔒 গোপন | 🔒 গোপন | 🔒 গোপন |
| মাসিক আয় ও Personal Fund (`private_finances`) | ✅ | 🔒 গোপন | 🔒 গোপন | 🔒 গোপন |

---

## ২. বর্তমান কোডবেসে পাওয়া ৩টি গ্যাপ ও সমাধান

1. **গ্যাপ ১ — Goal % ও Habit % আলাদাভাবে সংরক্ষিত ও সিঙ্ক হয় না:**
   - বর্তমানে `group_members` টেবিলে (Room v17 + Supabase) শুধু `weekly_completion_percent` ও `monthly_completion_percent` রাখা হয়।
   - [AccountabilityRepositoryImpl.kt](app/src/main/java/com/accountabilityos/app/data/repository/AccountabilityRepositoryImpl.kt#L307)-এ `computeLiveWeeklyAndMonthlyPercentages()` হিসাব করার সময় `goalScore.weightedPercent` ও `habitScore.weightedPercent` আলাদাভাবে পাওয়া গেলেও সেগুলো ফেলে দেওয়া হয়।
   - **সমাধান:** `group_members`-এ দুটি নতুন কলাম **`goal_completion_percent`** ও **`habit_completion_percent`** যোগ করা হবে (Room v18 + Supabase Migration 015) এবং লাইভ সিঙ্কে ৪টি পার্সেন্টেজই আপলোড/ডাউনলোড হবে।

2. **গ্যাপ ২ — বর্তমান `MemberInspectionDialog` খুবই সাদামাটা ও Group স্ক্রিন থেকে খোলে না:**
   - বর্তমানে [ManagerConsoleScreen.kt](app/src/main/java/com/accountabilityos/app/feature/manager/ManagerConsoleScreen.kt#L1099-L1215)-এ শুধু সাধারণ বুলেট-পয়েন্ট লিস্ট দেখায় — **শুরুর তারিখ, শেষ তারিখ, হরাইজন ট্যাব, প্রোগ্রেস বার, বা অভ্যাসের ৭-দিনের টিক/স্ট্রিক নেই**।
   - তাছাড়া [GroupScreen.kt](app/src/main/java/com/accountabilityos/app/feature/group/GroupScreen.kt)-এ সদস্যের অ্যাভাটার বা কার্ডে ট্যাপ করে প্রোফাইল খোলার ব্যবস্থা নেই।
   - **সমাধান:** নতুন একটি রিচ, কুল-মিন্ট থিমের **`MemberProgressDetailDialog`** তৈরি করা হবে, যেটি `ManagerConsoleScreen` এবং `GroupScreen` — **দুই জায়গা থেকেই** যেকোনো সদস্যের প্রোফাইলে ক্লিক করলে খুলবে (অনুমতি অনুযায়ী)।

3. **গ্যাপ ৩ — Supabase RLS এখনো আনলকড সদস্যদের (Peers) পড়া অনুমোদন করে না:**
   - বর্তমানে [COMPLETE_SETUP_RUN_ONCE.sql](supabase/COMPLETE_SETUP_RUN_ONCE.sql#L444-L500)-এ `goals`, `daily_progress_logs` ও `habits`-এর RLS শুধু **ম্যানেজার/সুপার অ্যাডমিন** (এবং `group_id is not null` হলে) পড়ার অনুমতি দেয়।
   - **সমাধান:** একটি কেন্দ্রীয় `SECURITY DEFINER` PostgreSQL ফাংশন **`public.can_inspect_member_progress(p_target_user_id uuid)`** তৈরি করা হবে, যা চেক করবে:
     - নিজের ডেটা (`auth.uid() = p_target_user_id`), অথবা
     - সুপার অ্যাডমিন (`public.is_super_admin()`), অথবা
     - টার্গেট ইউজারের গ্রুপের ম্যানেজার, অথবা
     - **একই অ্যাক্টিভ গ্রুপের সদস্য এবং ম্যানেজার `PEER_PROGRESS_VISIBILITY` ফিচারটি Unlock করে রেখেছেন** (গ্রুপ সেটিং বা ওই সদস্যের ব্যক্তিগত ওভাররাইড অনুযায়ী)!

---

## ৩. ডেটাবেস, ডোমেইন ও সিঙ্ক ডিজাইন

### ৩.১ নতুন ফিচার ফ্ল্যাগ (`CoreEnums.kt`)
```kotlin
PEER_PROGRESS_VISIBILITY(
    titleBn = "সদস্যদের বিস্তারিত গোল ও অভ্যাস দৃশ্যমানতা",
    titleEn = "Member Goals & Habits Visibility",
    descriptionBn = "আনলক করলে সাধারণ সদস্যরাও সবার গোল, তারিখ ও অভ্যাস দেখতে পারবে (লক করলে শুধু ম্যানেজার দেখবে)",
    descriptionEn = "When unlocked, all members can view everyone's goals, dates & habits (Manager-only when locked)",
    defaultEnabled = false // বাই-ডিফল্ট LOCKED!
)
```

### ৩.২ Supabase Migration `015_member_progress_visibility.sql` *(+ `COMPLETE_SETUP_RUN_ONCE.sql`-এ মিরর)*
- `public.group_members` টেবিলে ২টি নতুন কলাম:
  - `goal_completion_percent integer not null default 0 check (goal_completion_percent between 0 and 100)`
  - `habit_completion_percent integer not null default 0 check (habit_completion_percent between 0 and 100)`
- নতুন হেল্পার ফাংশন: `public.can_inspect_member_progress(p_target_user_id uuid) returns boolean` (`SECURITY DEFINER`, `set search_path = ''`) — এটি গ্রুপে ম্যানেজাররা যেসব সদস্যের সাথে একই অ্যাক্টিভ গ্রুপে আছে তাদের **গ্রুপে যুক্ত হওয়ার আগের (Solo) গোল ও অভ্যাসও** নিরাপদে দেখার অনুমতি দেবে।
- `goals`, `daily_progress_logs` ও `habits`-এর `SELECT` পলিসি আপডেট করে `public.can_inspect_member_progress(user_id)` যুক্ত করা হবে।
- `pull_cloud_snapshot` ও `update_my_member_progress` RPC-তে `goal_completion_percent` এবং `habit_completion_percent` যোগ করা হবে।

### ৩.৩ Room Database v18 (`MIGRATION_17_18` + `18.json`)
- `group_members` এনটিটিতে ২টি নতুন কলাম:
  - `goalCompletionPercent INTEGER NOT NULL DEFAULT 0`
  - `habitCompletionPercent INTEGER NOT NULL DEFAULT 0`
- `GroupMember` ডোমেইন মডেল ও `EntityMappers.kt`, `CloudSnapshotHydrator.kt`, `OfflineCloudSyncEngine.kt`-এ ৪টি পার্সেন্টেজ একসাথে ম্যাপ ও সিঙ্ক হবে।

---

## ৪. নতুন প্রফেশনাল UI ডিজাইন

### ৪.১ Group স্ক্রিনে সদস্য কার্ড (বাই-ডিফল্ট সবার জন্য)
প্রতিটি সদস্যের (ম্যানেজারসহ!) কার্ডে ও লিডারবোর্ডে এখন সরাসরি ৩টি আলাদা পার্সেন্টেজ দেখাবে:

```text
┌──────────────────────────────────────────────────────┐
│ (AB)  Abdullah                        [ Overall 82% ]│
│       ট্রায়াল (১২–২৫) • মাসিক: ৭৯%                   │
│       [ 🎯 গোল: 86% ]   [ 🔁 অভ্যাস: 73% ]           │
│                                  দেখতে ট্যাপ করুন → │
└──────────────────────────────────────────────────────┘
```
- **ম্যানেজার** ট্যাপ করলে অথবা **`PEER_PROGRESS_VISIBILITY` Unlock** থাকলে যেকোনো সদস্য ট্যাপ করলে সরাসরি নিচের পূর্ণাঙ্গ প্রোফাইল ইন্সপেক্টর খুলবে।
- লকড অবস্থায় সাধারণ সদস্য ট্যাপ করলে ভদ্র বার্তা দেখাবে: *"সদস্যদের বিস্তারিত গোল ও অভ্যাস বর্তমানে ম্যানেজার কর্তৃক লক করা আছে — শুধু পার্সেন্টেজ সবার জন্য খোলা।"*

### ৪.২ রিচ `MemberProgressDetailDialog` (GoalFlow Cool Mint ডিজাইন)
```text
┌──────────────────────────────────────────────────────┐
│ (AB)  Abdullah                           [ ✕ ]       │
│       ম্যানেজার • শুরু: ১২ ডিসে ২০২৬ • ট্রায়াল চালু │
│  ┌──────────────┐ ┌──────────────┐ ┌──────────────┐ │
│  │  Overall     │ │  গোল (৭০%)   │ │ অভ্যাস (৩০%) │ │
│  │     82%      │ │     86%      │ │     73%      │ │
│  └──────────────┘ └──────────────┘ └──────────────┘ │
│  [   গোলসমূহ (৪)   ]   [   অভ্যাসসমূহ (৫)   ]       │
│  ─────────────────────────────────────────────────── │
│  (সব | ৬ মাস | কোয়ার্টার | মাসিক | সাপ্তাহিক)        │
│  ┌────────────────────────────────────────────────┐ │
│  │ 🥇 ১ম প্রাধান্য        [📅 শুরু: ১২ ডিসে]      │ │
│  │ কুরআন মুখস্থ (পৃষ্ঠা)            18 / 25 (72%) │ │
│  │ ████████████░░░░░                              │ │
│  │ 🗓️ ১২ ডিসে ২০২৬ → ১১ জুন ২০২৭  • [ডিলিট]       │ │
│  └────────────────────────────────────────────────┘ │
│                                                      │
│  অভ্যাস ট্যাবে:                                       │
│  P1 Must Do • ফজর জামাত  [🔥 5 দিন স্ট্রিক • 86%]    │
│  🎯 ৫/৫ ওয়াক্ত   (✓)(✓)(✓)(৪/৫)(✓)( )( )            │
└──────────────────────────────────────────────────────┘
```
- **গোলসমূহ ট্যাবে:** হরাইজন ফিল্টার চিপ, প্রতিটি গোলের **শুরুর তারিখ → শেষ তারিখ**, আসন্ন (ফিউচার) ব্যাজ, রোল-আপকৃত **বর্তমান / লক্ষ্য ও একক**, রঙিন প্রোগ্রেস বার (`≥80%` সবুজ / `<80%` লাল)।
- **অভ্যাসসমূহ ট্যাবে:** P1 / P2 / P3 টিয়ার অনুযায়ী সাজানো, মেজারেবল টার্গেট (`৪/৫ ওয়াক্ত`), পেস %, স্ট্রিক কাউন্ট, এবং **রিড-অনলি ৭-দিনের টিক বার**।
- **ডিলিট বাটন:** শুধু ম্যানেজার/সুপার অ্যাডমিন (এবং নিজের আইটেম না হলে) দেখতে পারবেন; সাধারণ সদস্যদের জন্য সম্পূর্ণ **Read-Only**।

### ৪.৩ ম্যানেজার কনসোলে Lock / Unlock কন্ট্রোল
[ManagerConsoleScreen.kt](app/src/main/java/com/accountabilityos/app/feature/manager/ManagerConsoleScreen.kt)-এর **"ফিচার আনলক ও নিয়ন্ত্রণ"** সেকশনে নতুন সুইচটি অটোমেটিক চলে আসবে:
- **বন্ধ (Lock — Default):** শুধু ম্যানেজার সবার বিস্তারিত গোল ও অভ্যাস দেখতে পারবেন; সদস্যরা শুধু পার্সেন্টেজ দেখবে।
- **চালু (Unlock):** গ্রুপের সব সদস্য পরস্পরের (এবং ম্যানেজারের!) বিস্তারিত গোল, তারিখ ও অভ্যাস **Read-Only** মোডে দেখতে পারবে।
- **ব্যক্তিগত ওভাররাইডও** সাপোর্ট করবে (`MemberFeatureOverrideDialog`)।

---

## ৫. সিকিউরিটি ও প্রাইভেসি সুরক্ষা (Zero Data Leak)

- **RLS পর্যায়ে নিরাপত্তা:** শুধু UI-তে বাটন লুকানো নয় — PostgreSQL RLS (`can_inspect_member_progress`) সরাসরি ডেটাবেস লেভেলে অননুমোদিত অ্যাক্সেস ব্লক করবে।
- **কখনোই শেয়ার হবে না:** ব্যক্তিগত মাসিক আয় (`private_finances`), Personal Fund / Sadaqah এন্ট্রি (`monthly_fund_entries`) এবং দৈনিক To-Do (`daily_tasks`)।
- **সকল পিয়ার ভিউ ১০০% Read-Only:** আনলক অবস্থাতেও কোনো সদস্য অন্য কারো গোল বা অভ্যাস এডিট বা ডিলিট করতে পারবে না।

---

## ৬. আপনার সিদ্ধান্ত প্রয়োজন (৫টি পয়েন্ট)

কাজ শুরু করার আগে নিচের ৫টি বিষয়ে আপনার পছন্দ জানিয়ে দিন (সংক্ষেপে **"সব রেকমেন্ডেড"** অথবা যেমন **"১-ক, ২-খ, বাকি সব রেকমেন্ডেড"** লিখলেই হবে):

| # | বিষয় | অপশন ক (রেকমেন্ডেড) | অপশন খ |
| :-: | :--- | :--- | :--- |
| **১** | **কার্ডে দেখানো Goal % ও Habit % কোন মেয়াদের হবে?** | **চলতি সপ্তাহের লাইভ Goal % ও Habit %** + পাশে মাসিক Overall % | মাসিক প্রোরেটেড Goal % ও Habit % |
| **২** | **দৈনিক To-Do তালিকা কি গোপন থাকবে?** | **হ্যাঁ, গোপন রাখুন** (শুধু গোল, তারিখ, প্রোগ্রেস ও অভ্যাস দেখাবে) | To-Do-ও দেখানোর ব্যবস্থা করুন |
| **৩** | **লক অবস্থায় সাধারণ সদস্য প্রোফাইলে ট্যাপ করলে কী হবে?** | **ভদ্র লক নোটিশ দেখাবে** (*"ম্যানেজার বর্তমানে লক করে রেখেছেন"*) | ট্যাপ কাজ করবে না (নন-ক্লিকেবল) |
| **৪** | **গ্রুপে যুক্ত হওয়ার আগে (Solo মোডে) বানানো গোল কি দেখা যাবে?** | **হ্যাঁ, দেখাবে** (সদস্য অ্যাক্টিভ গ্রুপে থাকা অবস্থায়) | শুধু গ্রুপে জয়ের পরের গোল দেখাবে |
| **৫** | **আনলক অবস্থায় সাধারণ সদস্যদের ক্ষমতা** | **শুধু দেখতে পারবে (Read-Only)** — ডিলিট শুধু ম্যানেজার করবে | অন্যের ওপর কমেন্ট/নোট দিতে পারবে |

---

## ৭. অনুমোদনের পর ধাপে ধাপে বাস্তবায়ন রোডম্যাপ

1. **ধাপ ১ (ডোমেইন ও ফিচার ফ্ল্যাগ):** `UnlockableFeature.PEER_PROGRESS_VISIBILITY`, `GroupMember`-এ `goalCompletionPercent` ও `habitCompletionPercent`, `MemberInspectionSnapshot`-এ `isReadOnlyPeerView` ও `todayIso` সাপোর্ট।
2. **ধাপ ২ (Supabase Migration 015):** `supabase/migrations/015_member_progress_visibility.sql` + `COMPLETE_SETUP_RUN_ONCE.sql` (`group_members` কলাম, `can_inspect_member_progress()`, আপডেটেড RLS ও RPCs)।
3. **ধাপ ৩ (Room v18 ও ক্লাউড সিঙ্ক):** `MIGRATION_17_18` (`18.json`), `EntityMappers.kt`, `CloudSnapshotHydrator.kt`, `OfflineCloudSyncEngine.kt`, `SupabaseSyncService.kt` ও `AccountabilityRepositoryImpl.kt` (৪টি লাইভ পার্সেন্টেজ সিঙ্ক + পিয়ার ইন্সপেকশন ফ্লো)।
4. **ধাপ ৪ (রিচ `MemberProgressDetailDialog` ও UI):** নতুন শেয়ার্ড প্রোফাইল ইন্সপেক্টর ডায়ালগ (গোল/অভ্যাস ট্যাব, হরাইজন ফিল্টার, শুরুর–শেষ তারিখ, প্রোগ্রেস বার, স্ট্রিক ও ৭-দিনের টিক বার), `GroupScreen` কার্ড ও অ্যাভাটারে Goal % + Habit % প্রদর্শন ও ট্যাপ-টু-ওপেন, এবং `ManagerConsoleScreen`-এর ইন্টিগ্রেশন।
5. **ধাপ ৫ (টেস্ট ও ভেরিফিকেশন):** RLS/লক-আনলক অ্যাক্সেস লজিক, ৪টি পার্সেন্টেজ সিঙ্ক, এবং `MemberInspection` স্টেটের ইউনিট টেস্ট + `:domain:test :app:testDebugUnitTest :app:assembleDebug` যাচাই।
