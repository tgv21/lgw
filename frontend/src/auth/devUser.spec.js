import { describe, expect, it } from 'vitest'
import { devIdOf } from './devUser.js'

describe('devIdOf', () => {
  it('keeps letters, digits, - and _ only', () => {
    expect(devIdOf('Alice')).toBe('alice')
    expect(devIdOf('  Élodie la Louve! ')).toBe('elodie-la-louve')
    expect(devIdOf('bob_42')).toBe('bob_42')
    expect(devIdOf('!!!')).toBe('')
    expect(devIdOf('x'.repeat(40))).toHaveLength(32)
  })
})
