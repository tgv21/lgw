-- The games that ended, to balance the roles (backend/stats/balance.sql). Run at each start of the backend
-- (application-postgres.yml), so everything must stand being run again. Nothing tells who played.
CREATE TABLE IF NOT EXISTS finished_game (
	id VARCHAR(100) PRIMARY KEY,
	map VARCHAR(100) NOT NULL,
	player_count INT NOT NULL,
	started_at TIMESTAMPTZ NOT NULL,
	ended_at TIMESTAMPTZ NOT NULL,
	days INT NOT NULL,
	last_phase VARCHAR(10) NOT NULL,
	phase_seconds BIGINT,
	cooldown_seconds BIGINT NOT NULL,
	random_couple BOOLEAN NOT NULL,
	-- Sum of the weights of the roles (composition.yml) when the game was played; NULL if a role had none.
	balance NUMERIC,
	-- VILLAGER, WEREWOLF, SOLO, COUPLE; NULL if nobody won.
	winning_team VARCHAR(20)
);

CREATE TABLE IF NOT EXISTS finished_game_player (
	game_id VARCHAR(100) NOT NULL REFERENCES finished_game (id) ON DELETE CASCADE,
	player_number INT NOT NULL,
	role VARCHAR(50),
	start_team VARCHAR(20),
	-- Another one after an infection, or in a couple.
	final_team VARCHAR(20),
	survived BOOLEAN NOT NULL,
	won BOOLEAN NOT NULL,
	-- VOTE, WEREWOLVES...; LEFT: they left the game; ADMIN: killed by an administrator.
	death_cause VARCHAR(30),
	PRIMARY KEY (game_id, player_number)
);
