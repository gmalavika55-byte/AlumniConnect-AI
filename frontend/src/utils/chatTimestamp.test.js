import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { formatChatTimestamp, parseUtcTimestamp } from './chatTimestamp.js';

describe('chatTimestamp UTC -> local timezone formatting', () => {
  it('converts explicit UTC Z timestamp 17:31 UTC to 11:01 PM IST', () => {
    const nowSameIstDay = new Date('2026-12-25T18:00:00Z'); // 11:30 PM IST on Dec 25
    const formatted = formatChatTimestamp('2026-12-25T17:31:00.000Z', {
      now: nowSameIstDay,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    assert.equal(formatted, '11:01 PM');
  });

  it('treats legacy naive timestamps without timezone indicator as UTC', () => {
    const nowSameIstDay = new Date('2026-12-25T18:00:00Z'); // 11:30 PM IST on Dec 25
    const fromIso = formatChatTimestamp('2026-12-25T17:31:00', {
      now: nowSameIstDay,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    const fromMicros = formatChatTimestamp('2026-12-25T17:31:00.123456', {
      now: nowSameIstDay,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    const fromSpace = formatChatTimestamp('2026-12-25 17:31:00', {
      now: nowSameIstDay,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });

    assert.equal(fromIso, '11:01 PM');
    assert.equal(fromMicros, '11:01 PM');
    assert.equal(fromSpace, '11:01 PM');
    assert.equal(parseUtcTimestamp('2026-12-25T17:31:00').toISOString(), '2026-12-25T17:31:00.000Z');
  });

  it('handles UTC -> IST midnight rollover on same UTC date vs local IST day', () => {
    // 2026-12-25T18:45:00Z is 2026-12-26 12:15 AM IST (next calendar day in IST)
    const nowAfterIstMidnight = new Date('2026-12-25T19:00:00Z'); // Dec 26 12:30 AM IST

    // Sent 12:15 AM IST Dec 26 (same IST day as now) -> time only
    const afterMidnight = formatChatTimestamp('2026-12-25T18:45:00Z', {
      now: nowAfterIstMidnight,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    assert.equal(afterMidnight, '12:15 AM');

    // Sent 11:50 PM IST Dec 25 (18:20 UTC Dec 25 -> same UTC date, previous IST day!) -> includes local date
    const beforeMidnight = formatChatTimestamp('2026-12-25T18:20:00Z', {
      now: nowAfterIstMidnight,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    assert.equal(beforeMidnight, 'Dec 25, 11:50 PM');
  });

  it('handles UTC midnight rollover within same IST morning cleanly', () => {
    // 2026-12-25T23:55:00Z = Dec 26 05:25 AM IST; 2026-12-26T00:05:00Z = Dec 26 05:35 AM IST
    const nowIstMorning = new Date('2026-12-26T02:00:00Z'); // Dec 26 07:30 AM IST
    const msgBeforeUtcMidnight = formatChatTimestamp('2026-12-25T23:55:00Z', {
      now: nowIstMorning,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    const msgAfterUtcMidnight = formatChatTimestamp('2026-12-26T00:05:00Z', {
      now: nowIstMorning,
      timeZone: 'Asia/Kolkata',
      locale: 'en-US'
    });
    assert.equal(msgBeforeUtcMidnight, '05:25 AM');
    assert.equal(msgAfterUtcMidnight, '05:35 AM');
  });
});
