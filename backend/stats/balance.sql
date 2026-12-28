-- How often each team and each role wins, from the games kept by the backend. From the root of the repository:
--   docker compose exec -T db psql -U lgw -d lgw < backend/stats/balance.sql
-- The games that a player left, or where an administrator killed somebody, are left out: they say little of the roles.
-- "margin" is the 95 % margin of error, in points: two percentages closer than that are not known to differ.
CREATE TEMP VIEW fair_game AS
SELECT * FROM finished_game g
WHERE NOT EXISTS (SELECT 1 FROM finished_game_player p WHERE p.game_id = g.id AND p.death_cause IN ('LEFT', 'ADMIN'));

\echo
\echo '== Wins of each team (%), by number of players'
SELECT player_count AS players, count(*) AS games,
       round(100.0 * avg((winning_team IS NOT DISTINCT FROM 'VILLAGER')::int), 1) AS village,
       round(100.0 * avg((winning_team IS NOT DISTINCT FROM 'WEREWOLF')::int), 1) AS werewolves,
       round(100.0 * avg((winning_team IS NOT DISTINCT FROM 'SOLO')::int), 1) AS solo,
       round(100.0 * avg((winning_team IS NOT DISTINCT FROM 'COUPLE')::int), 1) AS couple,
       round(100.0 * avg((winning_team IS NULL)::int), 1) AS nobody,
       round(98.0 / sqrt(count(*))) AS margin,
       round(avg(days), 1) AS days
FROM fair_game GROUP BY player_count ORDER BY player_count;

\echo
\echo '== Each role: how often its players win, and how often the village wins with and without the role in the game (%)'
SELECT r.role, count(DISTINCT p.game_id) AS games,
       round(100.0 * avg(p.won::int), 1) AS players_win,
       (SELECT round(100.0 * avg((g.winning_team IS NOT DISTINCT FROM 'VILLAGER')::int), 1) FROM fair_game g
        WHERE EXISTS (SELECT 1 FROM finished_game_player q WHERE q.game_id = g.id AND q.role = r.role)) AS village_with,
       (SELECT round(100.0 * avg((g.winning_team IS NOT DISTINCT FROM 'VILLAGER')::int), 1) FROM fair_game g
        WHERE NOT EXISTS (SELECT 1 FROM finished_game_player q WHERE q.game_id = g.id AND q.role = r.role)) AS village_without,
       round(98.0 / sqrt(count(DISTINCT p.game_id))) AS margin
FROM (SELECT DISTINCT role FROM finished_game_player WHERE role IS NOT NULL) r
JOIN finished_game_player p ON p.role = r.role
JOIN fair_game f ON f.id = p.game_id
GROUP BY r.role ORDER BY min(p.start_team), r.role;
