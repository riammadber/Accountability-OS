const BANGLA_DIGITS = ['০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯'];

export function toBanglaDigits(value: string | number): string {
  return String(value).replace(/[0-9]/g, (ch) => BANGLA_DIGITS[Number(ch)]);
}

export function toEnglishDigits(raw: string): string {
  return raw.replace(/[০-৯]/g, (ch) => String(ch.charCodeAt(0) - '০'.charCodeAt(0)));
}

export function roundTo1(value: number): number {
  return Math.round((value + Number.EPSILON) * 10) / 10;
}

export function roundTo2(value: number): number {
  return Math.round((value + Number.EPSILON) * 100) / 100;
}

export function toScaled100(value: number): number {
  return Math.round(value * 100);
}

export function fromScaled100(scaled: number): number {
  return scaled / 100;
}

export function formatGoalNumber(value: number): string {
  if (!Number.isFinite(value)) return '0';
  const rounded = roundTo2(value);
  if (Math.abs(rounded - Math.round(rounded)) < 1e-6) {
    return String(Math.round(rounded));
  }
  return rounded.toFixed(2).replace(/\.?0+$/, '');
}

export function parseDecimalInput(raw: string): number | null {
  const cleaned = toEnglishDigits(raw).trim().replace(/,/g, '');
  if (!cleaned) return null;
  const parsed = Number(cleaned);
  return Number.isFinite(parsed) ? parsed : null;
}

export function formatNumberLocale(value: number | string, isBangla: boolean): string {
  const s = String(value);
  return isBangla ? toBanglaDigits(s) : s;
}

export function formatBdt(amount: number, isBangla: boolean): string {
  const safe = Math.max(0, Math.round(amount));
  const formatted = safe.toLocaleString('en-US');
  return isBangla ? `৳${toBanglaDigits(formatted)}` : `৳${formatted}`;
}
