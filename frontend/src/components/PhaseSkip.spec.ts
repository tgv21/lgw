import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PhaseSkip from './PhaseSkip.vue'

describe('PhaseSkip', () => {
  it('votes to skip the phase, and shows how many players did', async () => {
    const skip = mount(PhaseSkip, { props: { phase: 'NIGHT', skip: { votes: 0, voted: false } } })
    const button = skip.find('[data-test="phase-skip"]')
    expect(button.text()).toBe('Passer la nuit')
    await button.trigger('click')
    expect(skip.emitted('vote')).toEqual([[true]])

    await skip.setProps({ phase: 'DAY', skip: { votes: 1, voted: false } })
    expect(button.text()).toContain('Passer le jour')
    expect(skip.find('[data-test="phase-skip-votes"]').text()).toBe('1 vote')
  })

  it('lets a player withdraw their vote', async () => {
    const skip = mount(PhaseSkip, { props: { phase: 'DAY', skip: { votes: 2, voted: true } } })
    expect(skip.find('[data-test="phase-skip"]').text()).toContain('Retirer mon vote')
    expect(skip.find('[data-test="phase-skip-votes"]').text()).toBe('2 votes')
    await skip.find('[data-test="phase-skip"]').trigger('click')
    expect(skip.emitted('vote')).toEqual([[false]])
  })
})
