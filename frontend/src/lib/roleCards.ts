// The picture of the card of each role. Kept apart from game.ts, which has no assets.

import cupid from '../assets/cards/Cupidon.png'
import hunter from '../assets/cards/Hunter.png'
import idiot from '../assets/cards/Idiot.png'
import kira from '../assets/cards/Kira.png'
import littleGirl from '../assets/cards/LitteGirl.png'
import seer from '../assets/cards/Seer.png'
import villager from '../assets/cards/Village.png'
import warwick from '../assets/cards/Warwick.png'
import witch from '../assets/cards/Witch.png'
import werewolf from '../assets/cards/Wolf.png'

/** By role name of the core. A role missing here has no picture yet: the emblem of its side is shown instead. */
const ROLE_CARDS: Record<string, string> = {
  villager,
  werewolf,
  idiot,
  seer,
  warwick,
  witch,
  hunter,
  little_girl: littleGirl,
  cupid,
  kira,
}

/** URL of the picture of a role; `null` when it has none. */
export function roleCard(role: string | null | undefined): string | null {
  return (role && ROLE_CARDS[role]) || null
}
