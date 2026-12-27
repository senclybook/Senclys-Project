package plan.sencly.stellaris;

/** One automatic camera change per boarding. Entity tracking can vanish for an arbitrary
 * number of ticks during transit. Only a real dismount, failed transfer or logout ends it. */
final class FlightView<T> {
    private T original;
    private boolean transferring;
    private Object departing;

    void transit(Object seat) {
        transferring = original != null;
        departing = transferring ? seat : null;
    }

    void finishTransit() {
        transferring = false;
        departing = null;
    }

    T update(Object seat, T current, T follow) {
        if (seat != null) {
            if (transferring && seat != departing) finishTransit();
            if (original == null) {
                original = current;
                return follow;
            }
        } else if (transferring) {
            // Do not retain the unloaded ship and its entire world across a loading screen.
            departing = null;
        } else if (original != null) {
            return reset();
        }
        return current;
    }

    T reset() {
        T previous = original;
        original = null;
        finishTransit();
        return previous;
    }
}
