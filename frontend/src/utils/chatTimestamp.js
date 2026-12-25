/**
 * Parses backend chat timestamps (either explicit ISO-8601 with Z/offset or legacy naive UTC strings)
 * into a UTC-accurate JavaScript Date without manual timezone offset math.
 */
export const parseUtcTimestamp = (value) => {
  if (value === null || value === undefined || value === '') return null;

  if (value instanceof Date) {
    return Number.isNaN(value.getTime()) ? null : new Date(value.getTime());
  }

  if (typeof value === 'number') {
    const d = new Date(value);
    return Number.isNaN(d.getTime()) ? null : d;
  }

  if (Array.isArray(value) && value.length >= 3) {
    const [year, month, day, hour = 0, minute = 0, second = 0, nano = 0] = value;
    const d = new Date(Date.UTC(year, month - 1, day, hour, minute, second, Math.floor(nano / 1e6)));
    return Number.isNaN(d.getTime()) ? null : d;
  }

  if (typeof value !== 'string') return null;

  const trimmed = value.trim();
  if (!trimmed) return null;

  // Normalize SQL/naive space separator ("YYYY-MM-DD HH:mm:ss") to ISO-8601 "T"
  let normalized = /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}/.test(trimmed)
    ? trimmed.replace(' ', 'T')
    : trimmed;

  // Clamp sub-millisecond fractional digits (e.g. .123456 -> .123) for cross-engine Date parsing
  normalized = normalized.replace(/(\.\d{3})\d+/, '$1');

  const hasTimezoneDesignator = /(?:[zZ]|[+-]\d{2}:?\d{2})$/.test(normalized);
  const isoUtcString = hasTimezoneDesignator ? normalized : `${normalized}Z`;

  const parsed = new Date(isoUtcString);
  return Number.isNaN(parsed.getTime()) ? null : parsed;
};

const getCalendarDayKey = (date, timeZone) => {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).formatToParts(date);

  const year = parts.find((p) => p.type === 'year')?.value;
  const month = parts.find((p) => p.type === 'month')?.value;
  const day = parts.find((p) => p.type === 'day')?.value;
  return `${year}-${month}-${day}`;
};

/**
 * Formats a chat timestamp in the user's local timezone using Intl.DateTimeFormat.
 * Includes the local short date whenever the message's local calendar day differs from today's local day
 * (handling UTC <-> local midnight rollovers accurately).
 */
export const formatChatTimestamp = (timeStr, options = {}) => {
  if (!timeStr) return '';

  const { now = new Date(), timeZone, locale } = options;
  const date = parseUtcTimestamp(timeStr);
  if (!date) return typeof timeStr === 'string' ? timeStr : '';

  const refNow = parseUtcTimestamp(now) || new Date();
  const isSameLocalDay = getCalendarDayKey(date, timeZone) === getCalendarDayKey(refNow, timeZone);

  if (isSameLocalDay) {
    return new Intl.DateTimeFormat(locale, {
      timeZone,
      hour: '2-digit',
      minute: '2-digit'
    }).format(date);
  }

  return new Intl.DateTimeFormat(locale, {
    timeZone,
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit'
  }).format(date);
};
