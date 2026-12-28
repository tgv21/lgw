package com.lgw.core.game;

import com.lgw.core.domain.PlayerId;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A couple of a running game. Mutable: it is owned and confined to the thread of its game.
 *
 * <p>A couple is built on two <b>lovers</b>, who live and die together: when one dies, the other dies at
 * once, and the couple is <b>broken</b>. It may hold more members, who are not lovers (e.g. the cupid who
 * formed it): they win with the couple but do not die with it. When the couple breaks, every member goes
 * back to their own team. Each couple is a side of its own: two couples never win together.
 */
public final class Couple {

    private final int number;
    private final PlayerId firstLover;
    private final PlayerId secondLover;
    private final List<PlayerId> others = new ArrayList<>();
    private boolean broken;

    /**
     * @param number      number of the couple in its game, from 1
     * @param firstLover  one lover
     * @param secondLover the other lover, not the same player
     */
    public Couple(int number, PlayerId firstLover, PlayerId secondLover) {
        if (number < 1) {
            throw new IllegalArgumentException("couple number must be at least 1: " + number);
        }
        this.number = number;
        this.firstLover = Objects.requireNonNull(firstLover, "firstLover");
        this.secondLover = Objects.requireNonNull(secondLover, "secondLover");
        if (firstLover.equals(secondLover)) {
            throw new IllegalArgumentException("a player cannot be both lovers of a couple: " + firstLover);
        }
    }

    public int number() {
        return number;
    }

    /**
     * @return the two lovers, in the order they were chosen
     */
    public List<PlayerId> lovers() {
        return List.of(firstLover, secondLover);
    }

    public boolean isLover(PlayerId player) {
        return firstLover.equals(player) || secondLover.equals(player);
    }

    /**
     * @return the other lover of a lover
     * @throws IllegalArgumentException if the player is not a lover of this couple
     */
    public PlayerId partnerOf(PlayerId lover) {
        if (firstLover.equals(lover)) {
            return secondLover;
        }
        if (secondLover.equals(lover)) {
            return firstLover;
        }
        throw new IllegalArgumentException("player " + lover + " is not a lover of couple " + number);
    }

    /**
     * @return the members who are not lovers, in joining order
     */
    public List<PlayerId> others() {
        return List.copyOf(others);
    }

    /**
     * @return the lovers, then the other members: the winners when the couple wins
     */
    public List<PlayerId> members() {
        List<PlayerId> members = new ArrayList<>(lovers());
        members.addAll(others);
        return List.copyOf(members);
    }

    /**
     * Adds a member who is not a lover.
     *
     * @throws IllegalArgumentException if the player is already a member
     * @throws IllegalStateException    if the couple is broken
     */
    public void join(PlayerId player) {
        Objects.requireNonNull(player, "player");
        if (broken) {
            throw new IllegalStateException("couple " + number + " is broken");
        }
        if (isLover(player) || others.contains(player)) {
            throw new IllegalArgumentException("player " + player + " is already in couple " + number);
        }
        others.add(player);
    }

    /**
     * @return whether its lovers died
     */
    public boolean isBroken() {
        return broken;
    }

    /**
     * Breaks the couple: its lovers died.
     *
     * @return the members who are not lovers, released from the couple
     * @throws IllegalStateException if the couple is already broken
     */
    public List<PlayerId> breakUp() {
        if (broken) {
            throw new IllegalStateException("couple " + number + " is already broken");
        }
        broken = true;
        List<PlayerId> released = List.copyOf(others);
        others.clear();
        return released;
    }

    @Override
    public String toString() {
        return "Couple[" + number + ", lovers " + lovers() + ", others " + others + (broken ? ", broken" : "") + "]";
    }
}
