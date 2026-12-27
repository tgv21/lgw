import { describe, expect, it } from 'vitest'
import { createServerClock } from './clock'
import { phaseLeftMs } from './game'

const at = Date.parse('2026-12-27T20:00:00Z')
const iso = (ms: number) => new Date(ms).toISOString()

describe('createServerClock', () => {
  it('trusts the browser until the server says its time', () => {
    const clock = createServerClock()
    expect(clock.offset()).toBe(0)
    clock.observe(undefined)
    clock.observe('not a date')
    expect(clock.offset()).toBe(0)
  })

  it('counts down to the end of the phase whatever the clock of the browser', () => {
    // The browser is 5 s late: without the correction, the phase would seem to last 5 s more than it does.
    const clock = createServerClock()
    const browser = at - 5000
    clock.observe(iso(at), browser)
    const endsAt = iso(at + 60_000)
    expect(phaseLeftMs(endsAt, browser)).toBe(65_000)
    expect(phaseLeftMs(endsAt, browser + clock.offset())).toBe(60_000)
  })

  it('keeps the fastest of the last states, and forgets the old ones', () => {
    const clock = createServerClock()
    clock.observe(iso(at), at + 800) // slow
    clock.observe(iso(at), at + 30)
    clock.observe(iso(at), at + 300)
    expect(clock.offset()).toBe(-30)
    // The clock of the browser was set right in the meantime.
    for (let i = 0; i < 5; i++) clock.observe(iso(at), at + 2000)
    expect(clock.offset()).toBe(-2000)
  })
})
