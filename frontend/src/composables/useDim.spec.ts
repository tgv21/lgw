import { afterEach, describe, expect, it } from 'vitest'
import { dim, toggleDim } from './useDim'

describe('useDim', () => {
  afterEach(() => {
    if (dim.value) toggleDim()
  })

  it('dims the colors, and keeps the choice', () => {
    const root = document.documentElement
    expect(root.hasAttribute('data-dim')).toBe(false)

    toggleDim()
    expect(root.hasAttribute('data-dim')).toBe(true)
    expect(localStorage.getItem('lgw.dim')).toBe('true')

    toggleDim()
    expect(root.hasAttribute('data-dim')).toBe(false)
    expect(localStorage.getItem('lgw.dim')).toBe('false')
  })
})
