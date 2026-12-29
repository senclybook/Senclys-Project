package plan.sencly.stellaris;

/** Change perspective once per ride. During a jump the client may lose, reacquire
 * and lose the same vehicle several times. Only an actual exit ends the ride. */
final class FlightView<T> {
    private T original;
    private boolean leaving;

    void pilotStatus(boolean continuing) {
        // The exit notification can arrive on either side of the vanilla passenger update.
        leaving = !continuing && original != null;
    }

    T update(boolean aboard, T current, T follow) {
        if (aboard && original == null) {
            original = current;
            return follow;
        }
        if (!aboard && leaving) return reset();
        return current;
    }

    T reset() {
        T previous = original;
        original = null;
        leaving = false;
        return previous;
    }
}
