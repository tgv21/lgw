import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

/** Loads the module again, as a new visit with the system in dark mode or not. */
async function visit(systemDark: boolean) {
  let onChange: (event: { matches: boolean }) => void = () => {}
  vi.stubGlobal('matchMedia', () => ({ matches: systemDark, addEventListener: (_: string, listener: typeof onChange) => (onChange = listener) }))
  vi.resetModules()
  return { ...(await import('./useDim')), systemTurns: (dark: boolean) => onChange({ matches: dark }) }
}
const dimmed = () => document.documentElement.hasAttribute('data-dim')

describe('useDim', () => {
  beforeEach(() => localStorage.clear())
  afterEach(() => vi.unstubAllGlobals())

  it('follows the system until the player chooses', async () => {
    await visit(false)
    expect(dimmed()).toBe(false)

    const { systemTurns } = await visit(true)
    expect(dimmed()).toBe(true)
    systemTurns(false)
    expect(dimmed()).toBe(false)
  })

  it('keeps the choice of the player, whatever the system', async () => {
    const { toggleDim, systemTurns } = await visit(true)
    toggleDim()
    expect(dimmed()).toBe(false)
    systemTurns(true)
    expect(dimmed()).toBe(false)

    await visit(true)
    expect(dimmed()).toBe(false)
  })
})
