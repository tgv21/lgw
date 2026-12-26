import { afterEach, describe, expect, it } from 'vitest'
import { dimDay, toggleDimDay } from './useDimDay'

describe('useDimDay', () => {
  afterEach(() => {
    if (dimDay.value) toggleDimDay()
  })

  it('dims the days, and keeps the choice', () => {
    expect(document.documentElement.dataset.day).toBeUndefined()

    toggleDimDay()
    expect(document.documentElement.dataset.day).toBe('dim')
    expect(localStorage.getItem('lgw.dimDay')).toBe('true')

    toggleDimDay()
    expect(document.documentElement.dataset.day).toBeUndefined()
    expect(localStorage.getItem('lgw.dimDay')).toBe('false')
  })
})
