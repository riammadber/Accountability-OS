# Accountability OS — Android App

দুটি অ্যাকাউন্ট্যাবিলিটি সিস্টেম ডকুমেন্টের ওপর ভিত্তি করে তৈরি পূর্ণাঙ্গ **Native Android (Kotlin + Jetpack Compose + Material 3 + Clean Architecture + Room + Supabase)** অ্যাপ্লিকেশন।

---

## মূল ফিচারসমূহ

1. **অপরিবর্তনীয় অঙ্গীকারনামা (Digital Covenant):** গ্রুপে যুক্ত হওয়ার আগে সকল শর্ত পড়া ও সম্মতি প্রদান, এবং সম্পূর্ণ ব্যক্তিগত মাসিক আয় (`৳`) সংরক্ষণ।
2. **Goal Hierarchy ("Breaking Down the Elephant"):**
   - ৬টি **Life Priority** (Spirituality, Relationship, Finance, Health, Academic/Skill/Career, Personal Development)
   - **SMART Goal Wizard** + আত্ম-জিজ্ঞাসা (Goal Feedback)
   - `6-Month → Quarter → Month (Primary Must-Do & Secondary Important) → Week → Linked Daily To-Do`
3. **Goal থেকে আলাদা ৩-স্তরের Habit Tracker:**
   - `1st Priority (Must Do: ১–৩টি)` • `2nd Priority (Important: ১–৩টি)` • `3rd Priority (Good to Do)`
4. **Group, ৪–৫ জনের Squad ও মাসিক রোটেশনাল Captain:**
   - বড় গ্রুপের ভেতরে একাধিক ৪–৫ জনের স্কোয়াড
   - দৈনিক To-Do আপডেট শেয়ার, ৭ দিনের সাপ্তাহিক সাবমিশন, ক্যাপ্টেন ভেরিফিকেশন ও উৎসাহ প্রদান
5. **Manager Console ও মডুলার Feature Unlock ইঞ্জিন:**
   - সদস্য **Add / Remove** করা এবং মাসিক **Captain রোটেশন**
   - গ্রুপ-লেভেল এবং **প্রতিটি সদস্যের জন্য আলাদাভাবে (Per-Member Override)** ফিচার আনলক বা লক করার সুবিধা
   - পরবর্তী মাসের ১০ তারিখের মধ্যে মাসিক ফলাফল ও সাদাকা তালিকা প্রকাশ
6. **৮০% থ্রেশহোল্ড, Personal Vault ও Sadaqah Jariyah লেজার (`৳`):**
   - ১ম মাস ১০% (Personal Fund), পরবর্তী সফল মাসে (`≥80%`) ৫% (Personal Fund)
   - `<80%` হলে শুধু ওই মাসের ১০% সাদাকা ফান্ডে স্থানান্তর (আগের সফল মাসের টাকা সম্পূর্ণ অক্ষত থাকে)
   - সাদাকার সওয়াবের অংশীদার হিসেবে শুধুমাত্র ওই মাসের `≥80%` অর্জনকারীদের তালিকা প্রদর্শন
7. **বাংলা (ডিফল্ট) + English ভাষা সুইচ:** উপরের ভাষা আইকনে এক ট্যাপে তাৎক্ষণিক ভাষা পরিবর্তন।

---

## Android Studio থেকে কীভাবে Build ও Run করবেন

1. **Android Studio** ওপেন করুন → **Open** ক্লিক করে এই ফোল্ডারটি (`E:\codeing\project\Accountability OS`) সিলেক্ট করুন।
2. Gradle Sync শেষ হওয়া পর্যন্ত অপেক্ষা করুন।
3. সরাসরি কোনো সেটআপ ছাড়াই **Run (`▶`)** চাপুন — অ্যাপটি বিল্ট-ইন **Offline-First Room Database + প্রি-সিডেড ডেমো ডাটা** নিয়ে সাথে সাথে চালু হবে!

### ঐচ্ছিক: Live Supabase ব্যাকএন্ড যুক্ত করতে চাইলে
1. আপনার Supabase প্রজেক্টের **SQL Editor**-এ গিয়ে `supabase/migrations/001_initial_schema.sql` ফাইলের পুরো SQL কোডটি রান করুন (সব টেবিল ও Row Level Security পলিসি তৈরি হয়ে যাবে)।
2. প্রজেক্ট রুটের `local.properties` ফাইলে আপনার প্রজেক্টের URL ও Anon Key বসান:
   ```properties
   SUPABASE_URL=https://your-project-id.supabase.co
   SUPABASE_ANON_KEY=your-anon-public-key
   ```
3. পুনরায় **Build / Run** চাপলেই লাইভ Supabase ক্লাউড সিঙ্ক চালু হয়ে যাবে।

---

## নতুন "Unlockable Feature" কীভাবে যোগ করবেন (ভবিষ্যতের জন্য)

শুধুমাত্র `domain/src/main/kotlin/com/accountabilityos/domain/model/CoreEnums.kt` ফাইলের `UnlockableFeature` enum-এ নতুন একটি এন্ট্রি যোগ করলেই সেটি স্বয়ংক্রিয়ভাবে **Manager Console**-এর গ্রুপ টগল এবং প্রতিটি মেম্বারের **Unlock** শিটে চলে আসবে!
