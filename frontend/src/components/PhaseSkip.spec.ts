import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import PhaseSkip from './PhaseSkip.vue'

describe('PhaseSkip', () => {
  it('votes to skip the phase', async () => {
    const skip = mount(PhaseSkip, { props: { phase: 'NIGHT', skip: { voted: false } } })
    const button = skip.find('[data-test="phase-skip"]')
    expect(button.text()).toBe('Passer la nuit')
    await button.trigger('click')
    expect(skip.emitted('vote')).toEqual([[true]])

    await skip.setProps({ phase: 'DAY', skip: { voted: false } })
    expect(button.text()).toBe('Passer le jour')
  })

  it('lets a player withdraw their vote', async () => {
    const skip = mount(PhaseSkip, { props: { phase: 'DAY', skip: { voted: true } } })
    expect(skip.find('[data-test="phase-skip"]').text()).toBe('Retirer mon vote')
    await skip.find('[data-test="phase-skip"]').trigger('click')
    expect(skip.emitted('vote')).toEqual([[false]])
  })
})
