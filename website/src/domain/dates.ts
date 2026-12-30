/**
 * Pure local calendar-date helpers.
 * NEVER uses Date.toISOString().slice(0, 10) because UTC shifts local dates (e.g. GMT+6).
 */

export function pad2(n: number): string {
  return String(Math.floor(Math.abs(n))).padStart(2, '0');
}

export function formatLocalDate(year: number, month1: number, day: number): string {
  return `${year}-${pad2(month1)}-${pad2(day)}`;
}

export function todayLocalIso(now: Date = new Date()): string {
  return formatLocalDate(now.getFullYear(), now.getMonth() + 1, now.getDate());
}

export interface ParsedDate {
  year: number;
  month: number; // 1..12
  day: number;   // 1..31
}

export function parseLocalDate(iso: string | null | undefined): ParsedDate | null {
  if (!iso) return null;
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso.trim());
  if (!match) return null;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (month < 1 || month > 12 || day < 1 || day > 31) return null;
  const test = new Date(year, month - 1, day);
  if (test.getFullYear() !== year || test.getMonth() !== month - 1 || test.getDate() !== day) {
    return null;
  }
  return { year, month, day };
}

export function isValidIsoDate(iso: string | null | undefined): boolean {
  return parseLocalDate(iso) !== null;
}

export function toLocalDateObj(iso: string): Date {
  const p = parseLocalDate(iso);
  if (!p) {
    const now = new Date();
    return new Date(now.getFullYear(), now.getMonth(), now.getDate());
  }
  return new Date(p.year, p.month - 1, p.day);
}

export function daysInMonth(year: number, month1: number): number {
  return new Date(year, month1, 0).getDate();
}

export function addDaysIso(iso: string, deltaDays: number): string {
  const d = toLocalDateObj(iso);
  d.setDate(d.getDate() + deltaDays);
  return formatLocalDate(d.getFullYear(), d.getMonth() + 1, d.getDate());
}

export function addMonthsIso(iso: string, deltaMonths: number): string {
  const p = parseLocalDate(iso);
  if (!p) return todayLocalIso();
  const totalMonths = (p.year * 12 + (p.month - 1)) + deltaMonths;
  const newYear = Math.floor(totalMonths / 12);
  const newMonth1 = (totalMonths % 12 + 12) % 12 + 1;
  const maxDay = daysInMonth(newYear, newMonth1);
  const newDay = Math.min(p.day, maxDay);
  return formatLocalDate(newYear, newMonth1, newDay);
}

/** Returns (endIso - startIso) in whole calendar days. */
export function daysBetweenIso(startIso: string, endIso: string): number {
  const s = parseLocalDate(startIso);
  const e = parseLocalDate(endIso);
  if (!s || !e) return 0;
  const msS = Date.UTC(s.year, s.month - 1, s.day);
  const msE = Date.UTC(e.year, e.month - 1, e.day);
  return Math.round((msE - msS) / 86_400_000);
}

/** Whole calendar months between year-months (end - start). */
export function yearMonthsBetween(startIso: string, endIso: string): number {
  const s = parseLocalDate(startIso);
  const e = parseLocalDate(endIso);
  if (!s || !e) return 0;
  return (e.year - s.year) * 12 + (e.month - s.month);
}

/** Whole calendar months elapsed (like java.time.temporal.ChronoUnit.MONTHS.between). */
export function wholeMonthsBetween(startIso: string, endIso: string): number {
  const s = parseLocalDate(startIso);
  const e = parseLocalDate(endIso);
  if (!s || !e) return 0;
  let months = (e.year - s.year) * 12 + (e.month - s.month);
  if (months > 0 && e.day < s.day) months -= 1;
  if (months < 0 && e.day > s.day) months += 1;
  return months;
}

export function yearMonthKey(iso: string): string {
  const p = parseLocalDate(iso);
  if (!p) {
    const now = new Date();
    return `${now.getFullYear()}-${pad2(now.getMonth() + 1)}`;
  }
  return `${p.year}-${pad2(p.month)}`;
}

export function monthStartIso(iso: string): string {
  const p = parseLocalDate(iso);
  if (!p) return monthStartIso(todayLocalIso());
  return formatLocalDate(p.year, p.month, 1);
}

export function monthEndIso(iso: string): string {
  const p = parseLocalDate(iso);
  if (!p) return monthEndIso(todayLocalIso());
  return formatLocalDate(p.year, p.month, daysInMonth(p.year, p.month));
}

export function compareIso(a: string, b: string): number {
  if (a === b) return 0;
  return a < b ? -1 : 1;
}

/** Returns ISO day of week: Mon=1, Tue=2, ..., Sat=6, Sun=7. */
export function isoDayOfWeek(iso: string): number {
  const d = toLocalDateObj(iso);
  const js = d.getDay(); // Sun=0..Sat=6
  return js === 0 ? 7 : js;
}

/** Returns RoutineDay index where Saturday=0, Sunday=1, ..., Friday=6. */
export function routineDayIndexFromIso(iso: string): number {
  const isoDow = isoDayOfWeek(iso);
  return (isoDow + 1) % 7;
}

export function weekSaturdayIso(iso: string): string {
  const daysSinceSat = routineDayIndexFromIso(iso);
  return addDaysIso(iso, -daysSinceSat);
}

export function isBeforeNextDayMidnight(targetDateIso: string, now: Date = new Date()): boolean {
  const target = parseLocalDate(targetDateIso);
  if (!target) return false;
  const todayIso = todayLocalIso(now);
  if (compareIso(targetDateIso, todayIso) > 0) return false;
  const cutoffIso = addDaysIso(targetDateIso, 2);
  const cp = parseLocalDate(cutoffIso)!;
  const cutoff = new Date(cp.year, cp.month - 1, cp.day, 0, 0, 0, 0);
  return now.getTime() < cutoff.getTime();
}
