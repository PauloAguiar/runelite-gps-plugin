package gps;

import java.util.*;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * The destination a nearest-bank trip replaced, resumed once the trip completes (a player
 * suggestion: bank mid-route, then carry on). Bank and setup-warning actions can start a trip. Only
 * an active destination is remembered; any other change of destination (a new pin, a clear,
 * another plugin's target) forgets it, so a resume never surprises. A second bank click during a
 * trip keeps the original destination: what that click replaces is the bank trip itself.
 */
final class BankDetour {
    /** A replaced destination: its targets, label, round-trip flag and world-map pin. */
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE) static final class Route {
        final Set<Integer> targets;
        final String source, placeName;
        final boolean roundTrip;
        final int marker;

        /** The route for a destination, or null when none is set. */
        static Route of(Set<Integer> targets, String source, String placeName, boolean roundTrip, int marker) {
            return targets == null || targets.isEmpty() ? null : new Route(Set.copyOf(targets), source, placeName, roundTrip, marker);
        }
    }

    private Route saved;
    private boolean active;

    /** Whether a bank trip is under way. */
    synchronized boolean isActive() { return active; }

    /**
     * The destination this trip will resume, or null: no trip, or a trip that replaced nothing
     * (which is an ordinary destination, labelled and drawn as one).
     */
    synchronized Route pending() { return active ? saved : null; }

    /**
     * Whether a bank click now would add a stop, that is resume a route after the bank: during a
     * trip, when it saved one; otherwise, when a destination is set (the one it would replace).
     */
    synchronized boolean wouldResume(boolean destinationSet) { return active ? saved != null : destinationSet; }

    /**
     * The Bank quick button's tooltip: "Nearest bank", or while a click would add a stop, what that
     * does. Bank (and back) keeps its plain tooltip: it returns to where you are anyway.
     */
    static String bankButtonTooltip(boolean addsStop) {
        return addsStop ? "<html><b>Add a stop</b> at the nearest bank<br>Your current route resumes after the bank</html>"
            : "Nearest bank";
    }

    /**
     * The directions header's destination line: "Destination set by <source>", or while a bank
     * trip will resume a replaced destination, what happens after the bank ("Bank stop, then the
     * route set by map pin"). Null with nothing to say.
     */
    static boolean isBankSource(String source) {
        return "nearest bank".equals(source) || "nearest bank (and back)".equals(source);
    }

    static String headerLine(String source, String placeName, Route pending, boolean roundTrip) {
        if (pending != null) {
            String then = pending.placeName;
            if (then == null) then = pending.source == null ? "your route" : "the route set by " + pending.source;
            if (!isBankSource(source)) return "Stop at " + source + ", then " + then;
            if (placeName != null) return placeName + (roundTrip ? " and back, then " : ", then ") + then;
            return (roundTrip ? "Bank and back, then " : "Bank stop, then ") + then;
        }
        if (placeName != null) return "To " + placeName + (roundTrip ? " and back" : "");
        return source == null ? null : "Destination set by " + source;
    }

    /**
     * What a new bank trip replaces: the original destination while a trip is already under way,
     * otherwise {@code current}. Read before the destination changes, since the change forgets it.
     */
    synchronized Route replacing(Route current) { return active ? saved : current; }

    /** A bank trip started; {@code replaced} is resumed when it completes (null: nothing). */
    synchronized void begin(Route replaced) {
        saved = replaced;
        active = true;
    }

    /** Another destination replaced or cleared the trip: nothing will be resumed. */
    synchronized void cancel() {
        saved = null;
        active = false;
    }

    /** The trip completed: the destination to resume (null if none), forgotten either way. */
    synchronized Route complete() {
        Route route = active ? saved : null;
        cancel();
        return route;
    }
}
