# lgw-frontend — Web client

Web client of Loup Garou World: Discord login, lobbies, and the game on the map.

- **Stack**: Vue 3 + TypeScript, Vite, Tailwind CSS 4, Vue Router; tests with Vitest + Vue Test Utils
- **Communication**: backend REST API (see `backend/README.md`); the list of lobbies, the lobby and the game are
  pushed by the backend (Server-Sent Events, `useLive`): no request while nothing changes. While the stream is down, they are
  read with plain requests until it comes back.
  The stream is read with `fetch` (not `EventSource`, which cannot send the dev login headers)

## Run

Requirements: Node.js 20+ (npm).

```bash
npm install
npm run dev        # http://localhost:5173
```

The core and the backend must run too (see their READMEs). In dev, Vite forwards `/api`, `/oauth2`
and `/login/oauth2` to the backend (`http://localhost:8080`, or `LGW_BACKEND_URL`): the browser only
talks to `localhost:5173`, so the session and CSRF cookies work without CORS.

### Log in

- **Discord** (backend without the `dev` profile): in the Discord developer portal, the redirect URI
  is `http://localhost:5173/login/oauth2/code/discord` (the Vite origin, since the login goes through
  the proxy). After login, the backend sends the browser back to `FRONTEND_URL` (`http://localhost:5173`).
- **Dev login** (backend with the `dev` profile): no Discord, type a player name. Each browser tab is a
  player (kept in `sessionStorage`), so a whole game can be played alone with a few tabs:

```powershell
java -jar core/target/lgw-core.jar 9000                                                         # terminal 1
cd backend; mvn spring-boot:run "-Dspring-boot.run.arguments=9000" "-Dspring-boot.run.profiles=dev"  # terminal 2
cd frontend; npm run dev                                                                         # terminal 3
```

The login page asks the backend which logins it offers (`GET /api/auth/options`).

## How a game goes

1. **Lobbies** (`/`): the open lobbies; create one on a map, or join one.
2. **Lobby** (`/lobbies/:id`): the members; the host chooses the map, the roles (from `GET /api/roles`, grouped by team: Villageois, Loups-Garous, Solo;
   automatic: one werewolf per 4 players), the length of a day and of a night, and whether to hide the composition ("Cacher la composition", off by default: hidden, only the host sees the roles in the lobby, and the roles still in play are not shown during the game; "Montrer le nombre de joueurs par camp" then tells the size of each side only). The roles may also be left to chance ("Au hasard et cachés, par camp"): the host only gives the number of Villageois, Loups-Garous and Solo, the roles are drawn at the start, and nobody knows them, not even the host. With "Au hasard et équilibré", the host chooses no role: the backend draws a balanced composition at the start (weights of the roles in its `composition.yml`), shown to everybody once the game runs, or to nobody, the host included, with "Cacher la composition". "Voyante bavarde" turns every Voyante of the game into a chatty one, which every member of the lobby is told; she is not a role to choose. What prevents the start is listed (e.g. not enough players for the map);
   the host starts once it is empty, and every member is taken to the game. Leaving the page (other than to the
   game) leaves the lobby; a closed tab is noticed by the backend, which removes the member after a short
   delay (a reload keeps the place). When the host leaves, another member becomes the host (told by a toast);
   the host can also hand the lobby over ("Donner" next to a member, click twice to confirm). The last
   member leaving deletes the lobby.
3. **Game** (`/games/:id`): the map as a graph (places sized by capacity, `n/capacity`), the phase ("Jour 1", "Nuit 1") and the time left before it changes;
   next to it, a living player votes to skip the rest of the phase (anonymous, every living player must agree);
   the game starts by day, and the whole page is bright by day and dark at night; over the map, the sun or the moon crosses the sky as the phase goes by. While alive, you only see the players on the same place as you: the other
   places show `?/capacity`, and the player list says "lieu inconnu"; the dead see
   everyone, and the spectators only what is public. Hover a token to see the player's name.
   The **role panel** shows your role ("Simple Villageois" and "Loup-Garou Simple" are the roles without power;
   "Villageois" and "Loup-Garou" are the sides), the side you win with and what the role does; for a werewolf, a red
   line "Camp des loups : …" lists the pack (the backend only tells a werewolf the side of the others, not their
   exact role). A square frame in the top right corner, next to the name, holds the emblem of the side (`SideEmblem`) until each role has its picture. Then one block per action you can take: a title with the name of the
   action ("Protéger, jour 2") and only what is needed to use it (whom to choose, what is still possible, what
   was done). The flair of Warwick (on the map), the vote (in the log) and your place (on the map) are not there.
   Where the viewer knows a player's side but not the exact role, the list and the map show the side.
   Click a place in dotted lines (linked to yours) to go there, then wait before the next move (`moveCooldownSeconds` of the game, chosen
   by the host in the lobby, from 1 s to the length of a phase; 20 s by default). A player
   moves at most `speed` times per day and per night (2, Warwick and the assassin 3; one more at night for the werewolves): the role panel tells it, and
   the line above the map counts the moves left this phase (`movesLeft`) and the wait (`nextMoveAt`). At
   night, a living werewolf marks players on the same place ("Marquer" in the player list, click twice to
   confirm; each player once, a mark cannot be taken back). The werewolves follow the marks of the pack
   (`GET /api/games/{id}/marks`, asked again after each change of the game): how many marks each player has ("2
   marques (dont la tienne)"), never who marked whom, in the player list, on the map and in the "Marquer" block of the
   role panel. At dawn, the player marked by the most werewolves is devoured (drawn
   at random on a tie): the log announces it, and the list shows "dévoré pendant la nuit". By day
   (from day 2, "Le vote est ouvert" is announced in the log at each daybreak), every living
   player who can still vote (not the revealed idiot) votes against a living player, wherever they are ("Voter" in the
   player list; voting again replaces the vote). Votes are secret: the list only shows
   your own vote. At dusk the result is announced in the log (the eliminated player, or nobody on a tie the mayor did not break), and the eliminated player is shown "éliminé par
   le village". On day 1, the vote elects the **mayor** instead ("Élire maire"), shown by a medal in the list and on the map.
   `MayorChoice`, above the map, lets them choose who is eliminated on a tie (the others see who is tied), and, once
   dead and their corpse gone, name the next mayor (click twice to confirm; also "Nommer maire" in the player list) within 30 s, or one is drawn at random. The other roles act from the role panel (a player to choose), the player list, or the card of a
   player on the map:
   - **Voyante** / **Voyante bavarde**: by day (day 1 included), once per day, "Sonder" on a living player of their place
     shows their role (toast, "Sonder" block, and their role in the list from then on). The role seen by
     the chatty seer is announced to everybody in the log, without saying whose.
   - **Salvateur**: by day, once per day, "Protéger" on a living player of their place (themselves included), never the same
     two days in a row; the panel, the list ("protégé") and the map (a shield on the token) say who is protected for
     the coming night.
   - **Warwick**: a werewolf; at night, the map rings in red the places where a single player stands ("seul"), even where he does not see who it is; his own place is left out (the core
     counts him when he is alone). No button: the backend asks again at
     nightfall and after every move and death of the night, and counts the changed places itself meanwhile.
   - **Petite fille**: at night, the map tells her how many players stand on every place ("3/4" instead of "?/4"), but not
     who they are: a grey, see-through silhouette stands for each. No button: like Warwick's flair, the backend keeps the counts up to date.
   - **Idiot du village**: votes; the first time the village designates them, they survive: the log reveals them
     to everybody and they lose the vote ("révélé, ne vote plus" in the list).
   - **Assassin**: plays alone (team `SOLO`, "Solitaire"): every solo player is a side of their own and wins
     only as the last one alive ("X a gagné seul !"). At night, "Assassiner" (two clicks) kills at once a
     player on the same place, in secret and without a corpse: nobody is told (a secret entry in the log of the
     assassin and the victim only). Once per night, never two nights in a row (the panel says when the next one is
     possible and lists the murders). The salvateur does not protect from it.
   - **Sorcière**: once per game, day or night, brings back to life a player whose corpse lies on her place (if
     the place is not full), instead of reporting it: "Ressusciter" in the corpse menu on the map, the "Corps
     sur ton lieu" panel or the list. Nothing is announced: only she and the revived player are told.

   - **Chasseur**: at dawn, the role panel and a secret entry of the log tell how many werewolves marked them. Once dead,
     they get one shot, during the phase of their death and the next one: a gold banner above the map (with the time
     left), a "Il te reste une balle" block at the top of the role panel (where they are taken at once), and "Tirer"
     in the list (two clicks). The victim's death is announced to everybody, with the role.
   - **Montreur d'ours**: from day 2, each daybreak the log tells everybody how many times the bear growls: once per
     werewolf on the tamer's place (white, in a couple and infected included, even the tamer), not whose bear
     it is nor where.
   - **Cupidon** (solo): the first night only, "Unir" two players (themselves allowed, two clicks). The lovers (team
     `COUPLE`, "Couple") are told who the other one is, see each other with a heart in the list and on the map, and get a
     "Chat" tab: a chat only they read (500 characters per message, Enter sends), whose new messages pop up. The
     cupid joins the couple and wins with it without dying with it. If a lover dies, the other dies of grief; the couple
     is broken and every member, the dead lovers included, goes back to the side they would have had (told in the
     log), the cupid to the Villageois. Each couple is a side of its own. With "Couple aléatoire" in the lobby, there is no
     cupid: two players drawn at random are lovers from the start.
   - **Kira** (solo): at night, once per night, names the role of any player ("Deviner un rôle" block: the role is typed, with
     suggestions, accents and case ignored, picked with a click or the arrows and Enter); if right, the player dies at
     dawn, in secret (a corpse to report), if Kira is still alive: "mort d'une crise cardiaque".
   - **Loup-Garou Trublion**: a werewolf who, once per night, "Téléporter": he picks a place (the button on its
     rim on the map, confirmed, or the list of the role tab) and every living player there, himself included, lands on a
     random other place. They are told (pop-up and log), not by whom; the werewolf does not learn whom it moved nor where.
   - **Infect Père des Loups**: a werewolf who, once per game at night, "Infecter": the pack's victim is infected
     instead of killed. Everybody learns that someone was infected; the infected player (told in secret) keeps their
     role, marks with the pack and moves once more at night; a lover stays in their couple and wins with it, and is a
     werewolf once it breaks. The announcement of the death of an infected player says it ("Il avait été infecté").
   - **Loup-Garou Blanc** (solo): marks with the pack, which sees him as a werewolf; a night out of two, "Dévorer" a
     player of his place, who dies at dawn in secret. The salvateur protects from neither Kira nor him.

   A game may end in a **draw** ("Égalité : personne ne gagne"): the last players died at the same time.

   **Playing again**: once the game is over (or interrupted), "Rejouer" (`RematchButton`) takes its players to a new lobby with
   the same settings. The first one who clicks is its host, the others join it by clicking too.

   **The log** ("Journal" tab, which counts the entries not read yet) tells every announcement. A death says how the
   player died on one line, then their role on another (and whether they had been infected). Only the start of a day
   or a night pops up at the bottom of the screen; the other announcements wait in the log.

   **Dead players and their corpse**: while the corpse of a dead player lies on the map (a secret death, not reported
   yet: the witch may still bring them back), they see nothing more than before their death: the map is veiled ("Ton
   corps gît à …"). Once it is reported or gone, they watch the whole game.

   **Secret deaths and corpses**: a death by the werewolves or the assassin is not announced; for the others the
   victim still looks alive (the backend hides it), only the victim, the werewolves or the assassin, and whoever
   found the corpse know. The werewolves' victim leaves a corpse where they died, for one day, that only the
   players of that place see: a skull on the rim of the place on the map, "corps à …, pas encore signalé" in the
   list, and the "Corps sur ton lieu" panel. Hovering the skull opens its menu, like the card of a player (a click
   locks it). Anyone there may "Signaler" it (corpse menu on the map, the panel
   or the list; two clicks outside the map): the death is announced to everybody, with the role, and the corpse
   is taken away. Not during the first 10 s, when the button shows a countdown ("Signaler dans 0:07"): the witch may
   already bring the player back. A corpse takes no room on its place.

   **Full places**: a place next to the player's that is full shows "plein" with a red border (the backend tells
   it without saying who is there); the player cannot go there.

   **Departures**: when a player leaves the viewer's place, their faded token and a dashed arrow show where they
   went, for the wait between two moves at most (`departures`, until `until`: the earliest they may move again). Only those who were on
   the place are told.

   **Latest state**: the game carries a `revision`; an answer to an action older than the last live update (e.g.
   Warwick's flair, counted again right after his move) is ignored.

   The "Rôles encore en jeu" card counts the living players of each role (without saying who),
   unless the lobby hid it. The roles are revealed at the end, with the winners.

The interface only avoids sending what would be refused; the backend and the core decide.

## Docker

```bash
docker build -t lgw-frontend .
docker run -p 5173:80 -e BACKEND_URL=http://backend:8080 lgw-frontend
```

The image builds the app (Node stage), then serves `dist/` with nginx
([`docker/default.conf.template`](docker/default.conf.template)): unknown paths fall back to
`index.html`, and `/api`, `/oauth2`, `/login/oauth2` go to `BACKEND_URL` with the browser's Host
header, like the Vite proxy. So the Discord redirect URI stays `http://localhost:5173/login/oauth2/code/discord`.
The event streams (`/api/lobbies/events`, `/api/lobbies/{id}/events`, `/api/games/{id}/events`) are forwarded without buffering.
The whole project runs with `docker compose up` from the repository root.

## Build and tests

```bash
npm run build      # type check (vue-tsc), then dist/
npm run typecheck  # type check only
npm test           # Vitest, once
npm run test:watch
```

Run the tests with `npm test` (not `npx vitest` from Git Bash: a `c:` / `C:` drive-letter mismatch makes
Vitest load itself twice and every suite fails with `Cannot read properties of undefined (reading 'config')`).

## Structure

```
frontend/
├── index.html
├── vite.config.ts        # Vue, Tailwind, proxy to the backend, Vitest
├── tsconfig*.json        # TypeScript (strict): app (src/) and tooling (vite.config.ts)
├── public/               # static assets (moon icon)
└── src/
    ├── main.ts, App.vue, router.ts   # routes; every page but /login needs a logged-in player
    ├── style.css         # Tailwind theme (colors named by their use, for the night and for the day) and small utilities (btn, card, input)
    ├── api/              # types of the REST answers (types.ts), fetch client (cookies, CSRF, dev login headers, problem+json errors), endpoints, event streams (events.ts)
    ├── auth/             # session (logged-in player), dev login of the tab
    ├── composables/      # live updates (useLive), toasts, dimmed colors (useDim)
    ├── lib/              # pure logic: graph layout (force-directed), firs of the map (scenery), icons, game rules shown by the UI
    ├── components/       # MapBoard (SVG map), PlaceGlyph (drawing of each place), PhaseSky, Icon, PlayerList, PlayerToken, AppHeader, ToastList
    └── views/            # LoginView, LobbiesView, LobbyView, GameView
```

The maps have no coordinates: `lib/layout.ts` places them with a deterministic force-directed layout
(linked places attract, all places repel), so a map always looks the same. On a narrow screen the same map is laid
out upright.

### Look

The flat colors of a printed village ("image d'Épinal"). Every color is a variable of `style.css` named by its use
(`ground`, `panel`, `ink`, `wolf`, `village`…), with a value for the night (the default) and one for the day
(`<html data-phase="day">`, set by `GameView`), and both again, dimmed (a blue day, a darker night), for a player who
turned the switch of the header (`<html data-dim>`, `useDim`, kept in the browser; until then, the dark mode of their system decides): use these, never a fixed shade, or
the text gets unreadable in one of the printings. The colors fade from one to the other (`--fade`). The icons are ours (`lib/icons.ts`, `<Icon name="wolf" />`): no
emoji, whose look changes with the system. A new place of the core gets its drawing in `PlaceGlyph.vue` (a house otherwise). The fonts (Grenze Gotisch for the
titles, Alegreya Sans for the text) are bundled, nothing is loaded from another site.
