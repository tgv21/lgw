// The clock of the server, as seen from this browser. The dates of a game (end of the phase, end of a wait) are those of
// the server: read with the clock of the browser, often a few seconds off, a countdown would end too early or too late.

/** How many of the last states the difference is measured on. */
const SAMPLES = 5

/** Measures how far ahead of the browser the server is, from the date each state was sent (`serverTime`). */
export function createServerClock() {
  let samples: number[] = []
  return {
    /** A state sent at `serverTime` (ISO date) was just received; ignored when the backend does not say. */
    observe(serverTime: string | null | undefined, receivedAt = Date.now()) {
      const sentAt = serverTime ? Date.parse(serverTime) : NaN
      if (!Number.isNaN(sentAt)) samples = [...samples, sentAt - receivedAt].slice(-SAMPLES)
    },
    /**
     * What to add to the clock of the browser to get the one of the server, in ms. The time a state takes to arrive
     * only makes the server look late: the largest difference is the closest to the truth.
     */
    offset(): number {
      return samples.length ? Math.max(...samples) : 0
    },
  }
}
