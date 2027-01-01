/** International digits, or null. A nine-digit Spanish number gets its prefix. */
export function phoneDigits(value: string): string | null {
  const plus = value.trim().startsWith("+");
  let digits = value.replace(/\D/g, "");
  if (!plus && digits.startsWith("00")) digits = digits.slice(2);
  else if (!plus && /^[6-9]\d{8}$/.test(digits)) digits = `34${digits}`;
  return /^[1-9]\d{8,14}$/.test(digits) ? digits : null;
}
